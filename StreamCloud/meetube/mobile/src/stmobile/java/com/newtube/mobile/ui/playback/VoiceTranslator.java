package com.newtube.mobile.ui.playback;

import androidx.annotation.Nullable;

import com.google.protobuf.ByteString;
import com.google.protobuf.CodedInputStream;
import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.WireFormat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * MEETUBE(voice-over): a client for Yandex's video voice translation, the API Yandex Browser uses
 * to dub a video into another language. It has no public documentation: the messages, the signing
 * and the constants below follow the open-source vot.js (github.com/FOSWLY/vot.js, MIT, (c) 2024
 * FOSWLY) and the Voice Over Translation extension (github.com/ilyhalight/voice-over-translation, MIT).
 * Yandex can change or close it at any time; when vot.js updates {@link #COMPONENT_VERSION} or
 * {@link #HMAC_KEY} (its shared/src/data/config.ts), copy them here.
 *
 * <p>Blocking calls, for one worker thread. Every call retries a dropped connection (some networks
 * reset a share of the TLS handshakes to this host). {@link #cancel} aborts what is in flight.</p>
 */
final class VoiceTranslator {
    static final String HOST = "https://api.browser.yandex.ru";
    private static final String HMAC_KEY = "bt8xH3VOlb4mqf0nqAibnDOoiPlXsisf";
    private static final String COMPONENT_VERSION = "26.11.3.953";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/154.0.0.0 YaBrowser/26.11.0.0 Safari/537.36";
    private static final MediaType PROTOBUF = MediaType.get("application/x-protobuf");
    private static final MediaType JSON = MediaType.get("application/json");
    private static final int ATTEMPTS = 5;

    /** The video languages Yandex translates from; "auto" lets Yandex detect it. */
    static final String[] SOURCE_LANGUAGES = {"auto", "en", "ru", "zh", "ko", "ar", "fr", "it", "es", "de", "ja"};
    /** The languages Yandex speaks. */
    static final String[] TARGET_LANGUAGES = {"ru", "en", "kk"};

    static final int FAILED = 0;
    static final int FINISHED = 1;
    static final int WAITING = 2;
    static final int LONG_WAITING = 3;
    static final int PART_CONTENT = 5;
    static final int AUDIO_REQUESTED = 6;
    static final int SESSION_REQUIRED = 7;

    /** Bytes per uploaded audio chunk (vot.js config.minChunkSize). */
    static final int AUDIO_CHUNK_BYTES = 5295308;

    static final class Result {
        int status = FAILED;
        @Nullable String url;
        double durationSec;
        /** Seconds Yandex expects the translation to take, or -1. */
        int remainingSec = -1;
        String translationId = "";
        @Nullable String message;
    }

    private final OkHttpClient mClient = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build();
    private final SecureRandom mRandom = new SecureRandom();
    @Nullable private String mUuid;
    @Nullable private String mSecretKey;
    private long mSessionEndsMs;
    private volatile boolean mCancelled;

    static String videoUrl(String videoId) {
        return "https://youtu.be/" + videoId;
    }

    /** Aborts the calls in flight and makes later ones fail until {@link #reset}. */
    void cancel() {
        mCancelled = true;
        mClient.dispatcher().cancelAll();
    }

    void reset() {
        mCancelled = false;
    }

    // ---- calls ----

    Result translate(String videoId, double durationSec, @Nullable String title, String from, String to,
                     boolean firstRequest) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CodedOutputStream out = CodedOutputStream.newInstance(bytes);
        out.writeString(3, videoUrl(videoId));
        out.writeBool(5, firstRequest);
        out.writeDouble(6, durationSec);
        out.writeBool(7, true);
        out.writeString(8, from);
        out.writeBool(9, false); // forceSourceLang
        out.writeBool(10, false);
        out.writeString(14, to);
        out.writeBool(15, true);
        out.writeInt32(16, 2); // configVersion
        if (title != null && !title.isEmpty()) {
            out.writeString(19, title);
        }
        out.flush();
        byte[] response = post("/video-translation/translate", bytes.toByteArray(), "POST");

        Result result = new Result();
        CodedInputStream in = CodedInputStream.newInstance(response);
        for (int tag; (tag = in.readTag()) != 0; ) {
            switch (WireFormat.getTagFieldNumber(tag)) {
                case 1: result.url = in.readString(); break;
                case 2: result.durationSec = in.readDouble(); break;
                case 4: result.status = in.readInt32(); break;
                case 5: result.remainingSec = in.readInt32(); break;
                case 7: result.translationId = in.readString(); break;
                case 9: result.message = in.readString(); break;
                default: in.skipField(tag);
            }
        }
        return result;
    }

    /**
     * One piece of the video's own audio, which Yandex asks for ({@link #AUDIO_REQUESTED}) on a video
     * nobody translated before. {@code partsTotal} is 0 until the last piece, which carries the count.
     */
    void uploadAudioChunk(String videoId, String translationId, String fileId, int chunkId, int partsTotal,
                          byte[] audio, int length) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        CodedOutputStream piece = CodedOutputStream.newInstance(buffer);
        piece.writeInt32(1, chunkId);
        piece.writeBytes(2, ByteString.copyFrom(audio, 0, length));
        piece.flush();

        ByteArrayOutputStream info = new ByteArrayOutputStream();
        CodedOutputStream chunk = CodedOutputStream.newInstance(info);
        chunk.writeByteArray(1, buffer.toByteArray());
        chunk.writeInt32(2, partsTotal);
        chunk.writeString(3, fileId);
        chunk.writeInt32(4, 1); // version
        chunk.flush();

        putAudio(videoId, translationId, 4, info.toByteArray());
    }

    /**
     * The fallback when the audio cannot be sent: tell Yandex the audio failed and send an empty one,
     * as vot.js does. Yandex then translates from its own copy, only more slowly.
     */
    void sendNoAudio(String videoId, String translationId) throws IOException {
        String json = "{\"video_url\":\"" + videoUrl(videoId) + "\"}";
        execute(new Request.Builder()
                .url(HOST + "/video-translation/fail-audio-js")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .put(RequestBody.create(json, JSON))
                .build());

        ByteArrayOutputStream info = new ByteArrayOutputStream();
        CodedOutputStream audio = CodedOutputStream.newInstance(info);
        audio.writeString(1, "fallback-empty-audio:video-translation:" + videoId);
        audio.writeBytes(2, ByteString.EMPTY);
        audio.flush();
        putAudio(videoId, translationId, 6, info.toByteArray());
    }

    private void putAudio(String videoId, String translationId, int field, byte[] audioInfo) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CodedOutputStream out = CodedOutputStream.newInstance(bytes);
        out.writeString(1, translationId);
        out.writeString(2, videoUrl(videoId));
        out.writeByteArray(field, audioInfo);
        out.flush();
        post("/video-translation/audio", bytes.toByteArray(), "PUT");
    }

    // ---- transport ----

    private byte[] post(String path, byte[] body, String method) throws IOException {
        String[] session = session();
        String token = session[0] + ":" + path + ":" + COMPONENT_VERSION;
        Request request = protobufRequest(path, body, method)
                .header("Vtrans-Signature", sign(body))
                .header("Sec-Vtrans-Sk", session[1])
                .header("Sec-Vtrans-Token", sign(token.getBytes(StandardCharsets.UTF_8)) + ":" + token)
                .build();
        return execute(request);
    }

    /** The uuid and secret key of a live session, made when there is none (they last about an hour). */
    private synchronized String[] session() throws IOException {
        if (mUuid == null || mSecretKey == null || System.currentTimeMillis() >= mSessionEndsMs) {
            StringBuilder uuid = new StringBuilder();
            for (int i = 0; i < 32; i++) {
                uuid.append("0123456789ABCDEF".charAt(mRandom.nextInt(16)));
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            CodedOutputStream out = CodedOutputStream.newInstance(bytes);
            out.writeString(1, uuid.toString());
            out.writeString(2, "video-translation");
            out.flush();
            byte[] body = bytes.toByteArray();
            byte[] response = execute(protobufRequest("/session/create", body, "POST")
                    .header("Vtrans-Signature", sign(body))
                    .build());

            String key = null;
            int expires = 0;
            CodedInputStream in = CodedInputStream.newInstance(response);
            for (int tag; (tag = in.readTag()) != 0; ) {
                switch (WireFormat.getTagFieldNumber(tag)) {
                    case 1: key = in.readString(); break;
                    case 2: expires = in.readInt32(); break;
                    default: in.skipField(tag);
                }
            }
            if (key == null || key.isEmpty() || expires <= 0) {
                throw new IOException("no Yandex session");
            }
            mUuid = uuid.toString();
            mSecretKey = key;
            // a minute early, so a session never expires between the check and the call
            mSessionEndsMs = System.currentTimeMillis() + Math.max(60, expires - 60) * 1000L;
        }
        return new String[] {mUuid, mSecretKey};
    }

    private static Request.Builder protobufRequest(String path, byte[] body, String method) {
        return new Request.Builder()
                .url(HOST + path)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/x-protobuf")
                .header("Accept-Language", "en")
                .header("Pragma", "no-cache")
                .header("Cache-Control", "no-cache")
                .method(method, RequestBody.create(body, PROTOBUF));
    }

    private byte[] execute(Request request) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            if (mCancelled) {
                throw new IOException("cancelled");
            }
            try (Response response = mClient.newCall(request).execute()) {
                ResponseBody body = response.body();
                byte[] bytes = body != null ? body.bytes() : new byte[0];
                if (response.code() == 200) {
                    return bytes;
                }
                String what = "HTTP " + response.code() + " " + request.url().encodedPath();
                if (response.code() < 500) {
                    throw new Refused(what); // not a hiccup: asking again changes nothing
                }
                last = new IOException(what);
            } catch (Refused e) {
                throw e;
            } catch (IOException e) {
                if (mCancelled) {
                    throw e;
                }
                last = e;
            }
            try {
                Thread.sleep(400L * (attempt + 1));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("cancelled");
            }
        }
        throw last != null ? last : new IOException("no response");
    }

    private static final class Refused extends IOException {
        Refused(String message) {
            super(message);
        }
    }

    private static String sign(byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HMAC_KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal(data);
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
