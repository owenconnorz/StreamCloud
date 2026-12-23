package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.player.Media3PlayerController;
import com.newtube.mobile.player.Media3SourceFactory;
import com.newtube.mobile.player.MediaHttpClient;
import com.liskovsoft.sharedutils.okhttp.OkHttpManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * MEETUBE(voice-over): Yandex's AI voice translation over the playing video (the translate button by
 * the seek bar). Yandex makes an mp3 of the video spoken in another language ({@link VoiceTranslator});
 * a second, sound-only player plays it in step with the video while the video's own sound goes quieter.
 *
 * <ol>
 *     <li>Ask Yandex. A video someone translated before comes back at once; a new one is queued, and
 *     Yandex may first ask for the video's sound: the original audio track is read from googlevideo
 *     and sent in pieces (or, when it cannot be, Yandex is told so and translates from its own copy,
 *     only more slowly).</li>
 *     <li>Ask again when Yandex said it would be ready, until it is. A long video may come back in part
 *     first: that part plays while the rest is made.</li>
 *     <li>Play the mp3 against the video: {@link #tick} follows its play/pause, buffering, seeks and
 *     speed, and nudges the voice's speed by a few percent to stay within a frame or two of it.</li>
 * </ol>
 * Finished translations are remembered for the life of their link (two hours). A new video, closing
 * the player or turning it off stops it all; the original sound comes back.
 */
final class VoiceOver {
    private static final String TAG = "VoiceOver";
    private static final String PREFS = "meetube_voice";
    private static final long TICK_MS = 200;
    private static final long GIVE_UP_MS = 30 * 60_000;
    /** Yandex's links last two hours; keep them a little less. */
    private static final long CACHE_MS = 100 * 60_000;
    private static final int CACHE_SIZE = 16;

    interface Host {
        @Nullable Media3PlayerController controller();

        @Nullable MediaItemFormatInfo formatInfo();

        @Nullable String videoId();

        /** The state changed: redraw the button and an open sheet. */
        void onVoiceOverChanged();
    }

    static final int OFF = 0;
    static final int ASKING = 1;
    static final int SENDING_AUDIO = 2;
    static final int TRANSLATING = 3;
    static final int PLAYING = 4;
    static final int PLAYING_PART = 5;
    static final int FAILED = 6;

    private static final class Cached {
        final String url;
        final long until;

        Cached(String url, long until) {
            this.url = url;
            this.until = until;
        }
    }

    private static final Map<String, Cached> sCache = new LinkedHashMap<String, Cached>(CACHE_SIZE, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    private final Context mContext;
    private final Host mHost;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ExecutorService mWorker = Executors.newSingleThreadExecutor(r -> new Thread(r, "voice-over"));
    private final VoiceTranslator mTranslator = new VoiceTranslator();
    private final Runnable mTick = this::tick;
    @Nullable private java.util.concurrent.Future<?> mTask;

    private int mState = OFF;
    /** Seconds Yandex expects, or -1; percent sent while {@link #SENDING_AUDIO}. */
    private int mProgress = -1;
    @Nullable private String mError;
    /** Bumped by every start and stop: a worker's result for an older run is dropped. */
    private int mRun;
    @Nullable private String mVideoId;
    @Nullable private String mSource;
    @Nullable private String mTarget;
    @Nullable private ExoPlayer mVoice;
    @Nullable private String mVoiceUrl;
    @Nullable private Media3PlayerController mDucked;
    private float mNudge = 1f;
    /** How far past the video a seek aims: what the last one took to load, in video time. */
    private long mLead;
    private boolean mSeeked;

    VoiceOver(Context context, Host host) {
        mContext = context; // built as an activity field: no base context yet, so no getApplicationContext() here
        mHost = host;
    }

    // ---- preferences ----

    private SharedPreferences prefs() {
        return mContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** "auto" (detect it from the video) or a fixed language. */
    String sourcePref() {
        return prefs().getString("source", "auto");
    }

    void setSourcePref(String language) {
        prefs().edit().putString("source", language).apply();
        restartIfOn();
    }

    String target() {
        String fallback = Locale.getDefault().getLanguage();
        if (!Arrays.asList(VoiceTranslator.TARGET_LANGUAGES).contains(fallback)) {
            fallback = "en";
        }
        return prefs().getString("target", fallback);
    }

    void setTarget(String language) {
        prefs().edit().putString("target", language).apply();
        restartIfOn();
    }

    /** The voice's level, 0-1. */
    float voiceVolume() {
        return prefs().getFloat("voice_volume", 1f);
    }

    void setVoiceVolume(float volume) {
        prefs().edit().putFloat("voice_volume", volume).apply();
        if (mVoice != null) {
            mVoice.setVolume(volume);
        }
    }

    /** The video's own sound under the voice, 0-1. */
    float originalVolume() {
        return prefs().getFloat("original_volume", 0.2f);
    }

    void setOriginalVolume(float volume) {
        prefs().edit().putFloat("original_volume", volume).apply();
        if (mDucked != null) {
            mDucked.setOriginalGain(volume);
        }
    }

    // ---- state ----

    int state() {
        return mState;
    }

    boolean isOn() {
        return mState != OFF && mState != FAILED;
    }

    /** Whether this video can be translated at all: Yandex's video translation is for recorded videos. */
    boolean canTranslate() {
        MediaItemFormatInfo info = mHost.formatInfo();
        return info != null && !info.isLive() && mHost.videoId() != null;
    }

    /** The language Yandex is asked to translate from: the setting, or the video's own. */
    String source() {
        String pref = sourcePref();
        return "auto".equals(pref) ? detectedSource() : pref;
    }

    /** The original audio track's language when Yandex knows it, otherwise "auto". */
    String detectedSource() {
        MediaFormat audio = originalAudio(mHost.formatInfo(), false);
        String language = audio != null ? baseLanguage(audio.getLanguage()) : null;
        return language != null && Arrays.asList(VoiceTranslator.SOURCE_LANGUAGES).contains(language) ? language : "auto";
    }

    String status() {
        switch (mState) {
            case ASKING:
                return mContext.getString(R.string.mobile_voice_status_asking);
            case SENDING_AUDIO:
                return mContext.getString(R.string.mobile_voice_status_sending, Math.max(0, mProgress));
            case TRANSLATING:
                return mProgress > 0
                        ? mContext.getString(R.string.mobile_voice_status_translating_eta, Math.max(1, (mProgress + 59) / 60))
                        : mContext.getString(R.string.mobile_voice_status_translating);
            case PLAYING:
                return mContext.getString(R.string.mobile_voice_status_playing);
            case PLAYING_PART:
                return mContext.getString(R.string.mobile_voice_status_part);
            case FAILED:
                return mError != null ? mError : mContext.getString(R.string.mobile_voice_error_generic);
            default:
                return mContext.getString(R.string.mobile_voice_status_off);
        }
    }

    // ---- start / stop ----

    void toggle() {
        if (isOn()) {
            stop();
        } else {
            start();
        }
    }

    void start() {
        String videoId = mHost.videoId();
        MediaItemFormatInfo info = mHost.formatInfo();
        stopRun();
        mVideoId = videoId; // an error below belongs to this video too
        if (videoId == null || info == null || info.isLive()) {
            fail(mContext.getString(R.string.mobile_voice_error_live));
            return;
        }
        String source = source();
        String target = target();
        if (source.equals(target)) {
            fail(mContext.getString(R.string.mobile_voice_error_same, languageName(mContext, target)));
            return;
        }
        mSource = source;
        mTarget = target;
        int run = ++mRun;

        Cached cached;
        synchronized (sCache) {
            cached = sCache.get(key(videoId, source, target));
        }
        if (cached != null && cached.until > System.currentTimeMillis()) {
            play(run, cached.url, false);
            return;
        }

        setState(ASKING, -1);
        double durationSec = durationSec(info);
        String title = info.getTitle();
        mTranslator.reset();
        mTask = mWorker.submit(() -> translate(run, videoId, durationSec, title, source, target, info));
    }

    /** Off: the voice stops and the video's own sound comes back. */
    void stop() {
        stopRun();
        setState(OFF, -1);
    }

    /** The player closes. */
    void release() {
        stopRun();
        mWorker.shutdownNow();
    }

    /** The player moved to another video: what was on (or failed) was for the old one. */
    void checkVideo() {
        if (mState != OFF && (mVideoId == null || !mVideoId.equals(mHost.videoId()))) {
            stop();
        }
    }

    private void restartIfOn() {
        if (isOn()) {
            start();
        }
    }

    private void stopRun() {
        mRun++;
        mTranslator.cancel();
        if (mTask != null) {
            mTask.cancel(true); // out of a wait between asks, so the next start does not queue behind it
            mTask = null;
        }
        mMain.removeCallbacks(mTick);
        if (mVoice != null) {
            mVoice.release();
            mVoice = null;
        }
        mVoiceUrl = null;
        if (mDucked != null) {
            mDucked.setOriginalGain(1f);
            mDucked = null;
        }
        mError = null;
    }

    private void fail(String message) {
        stopRun();
        mError = message;
        setState(FAILED, -1);
    }

    private void setState(int state, int progress) {
        mState = state;
        mProgress = progress;
        mHost.onVoiceOverChanged();
    }

    // ---- the worker: ask, send the sound, wait ----

    private void translate(int run, String videoId, double durationSec, @Nullable String title, String source,
                           String target, MediaItemFormatInfo info) {
        long giveUpAt = SystemClock.elapsedRealtime() + GIVE_UP_MS;
        boolean firstRequest = true;
        boolean audioSent = false;
        try {
            while (run == mRun) {
                VoiceTranslator.Result result = mTranslator.translate(videoId, durationSec, title, source, target, firstRequest);
                Log.d(TAG, "translate " + videoId + " " + source + "->" + target + " status=" + result.status
                        + " eta=" + result.remainingSec + (result.message != null ? " msg=" + result.message : ""));
                switch (result.status) {
                    case VoiceTranslator.FINISHED:
                    case VoiceTranslator.PART_CONTENT:
                        if (result.url == null) {
                            throw new IOException("no audio link");
                        }
                        boolean whole = result.status == VoiceTranslator.FINISHED || result.remainingSec < 1;
                        if (whole) {
                            synchronized (sCache) {
                                sCache.put(key(videoId, source, target), new Cached(result.url, System.currentTimeMillis() + CACHE_MS));
                            }
                        }
                        String url = result.url;
                        mMain.post(() -> play(run, url, !whole));
                        if (whole) {
                            return;
                        }
                        break;
                    case VoiceTranslator.AUDIO_REQUESTED:
                        if (!audioSent) {
                            audioSent = true;
                            firstRequest = false;
                            sendAudio(run, videoId, result.translationId, info);
                            continue; // ask again at once: the sound is there now
                        }
                        post(run, TRANSLATING, result.remainingSec);
                        break;
                    case VoiceTranslator.WAITING:
                    case VoiceTranslator.LONG_WAITING:
                        post(run, TRANSLATING, result.remainingSec);
                        break;
                    case VoiceTranslator.SESSION_REQUIRED:
                        postFail(run, mContext.getString(R.string.mobile_voice_error_account));
                        return;
                    default:
                        postFail(run, mContext.getString(R.string.mobile_voice_error_refused));
                        return;
                }
                if (SystemClock.elapsedRealtime() > giveUpAt) {
                    postFail(run, mContext.getString(R.string.mobile_voice_error_slow));
                    return;
                }
                // Yandex's estimate, within 5-30 s (vot's pacing); a part playing waits the longer end
                int wait = result.remainingSec > 0 ? Math.min(30, Math.max(5, result.remainingSec)) : 10;
                Thread.sleep(wait * 1000L);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            Log.w(TAG, "translate " + videoId + " failed: " + e.getMessage());
            postFail(run, mContext.getString(R.string.mobile_voice_error_network));
        }
    }

    /**
     * Yandex wants the video's sound: the original track, the smallest file, read from googlevideo in
     * pieces of Yandex's chunk size and sent as each arrives. Anything in the way (no direct link on a
     * SABR stream, a refused link) falls back to telling Yandex there is no sound.
     */
    private void sendAudio(int run, String videoId, String translationId, MediaItemFormatInfo info) throws IOException {
        MediaFormat audio = originalAudio(info, true);
        long length = audio != null ? parseLong(audio.getClen()) : 0;
        if (audio == null || length <= 0) {
            Log.d(TAG, "no direct audio to send, fallback");
            mTranslator.sendNoAudio(videoId, translationId);
            return;
        }
        post(run, SENDING_AUDIO, 0);
        OkHttpClient client = MediaHttpClient.create(OkHttpManager.instance().getClient());
        String fileId = "random-android_api-" + UUID.randomUUID();
        int chunk = VoiceTranslator.AUDIO_CHUNK_BYTES;
        int parts = (int) ((length + chunk - 1) / chunk);
        byte[] buffer = new byte[chunk];
        try {
            for (int index = 0; index < parts && run == mRun; index++) {
                long from = (long) index * chunk;
                long to = Math.min(length, from + chunk) - 1;
                int read = readRange(client, audio.getUrl(), from, to, buffer);
                mTranslator.uploadAudioChunk(videoId, translationId, fileId, index,
                        index == parts - 1 ? parts : 0, buffer, read);
                post(run, SENDING_AUDIO, (index + 1) * 100 / parts);
            }
            Log.d(TAG, "sent " + parts + " audio pieces, itag " + audio.getITag());
        } catch (IOException e) {
            if (run != mRun) {
                throw e;
            }
            Log.w(TAG, "audio send failed (" + e.getMessage() + "), fallback");
            mTranslator.sendNoAudio(videoId, translationId);
        }
    }

    private static int readRange(OkHttpClient client, String url, long from, long to, byte[] into) throws IOException {
        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", Media3SourceFactory.MEDIA_USER_AGENT)
                .header("Range", "bytes=" + from + "-" + to)
                .build();
        try (Response response = client.newCall(request).execute()) {
            ResponseBody body = response.body();
            if (response.code() != 206 || body == null) {
                throw new IOException("googlevideo HTTP " + response.code()); // a 403 is routine: fall back
            }
            int want = (int) (to - from + 1);
            int total = 0;
            try (InputStream in = body.byteStream()) {
                for (int n; total < want && (n = in.read(into, total, want - total)) > 0; ) {
                    total += n;
                }
            }
            if (total != want) {
                throw new IOException("short read " + total + "/" + want);
            }
            return total;
        }
    }

    private void post(int run, int state, int progress) {
        mMain.post(() -> {
            if (run == mRun && mState != PLAYING_PART) { // a part playing stays the headline
                setState(state, progress);
            }
        });
    }

    private void postFail(int run, String message) {
        mMain.post(() -> {
            if (run == mRun) {
                fail(message);
            }
        });
    }

    // ---- playing the voice in step with the video ----

    private void play(int run, String url, boolean part) {
        if (run != mRun || url.equals(mVoiceUrl)) {
            return;
        }
        Media3PlayerController controller = mHost.controller();
        ExoPlayer video = controller != null ? controller.getExoPlayer() : null;
        long at = video != null ? video.getCurrentPosition() : 0;
        if (mVoice == null) {
            mVoice = new ExoPlayer.Builder(mContext).build();
            com.newtube.mobile.player.AudioEffects.boost(mContext, mVoice); // as the original's, or it would drown the voice
            // never takes audio focus: it rides on the video's, and the video's pauses pause it (tick)
            mVoice.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(), /* handleAudioFocus= */ false);
            mVoice.setWakeMode(C.WAKE_MODE_NETWORK);
            mVoice.addListener(new Player.Listener() {
                @Override
                public void onPlayerError(PlaybackException error) {
                    Log.w(TAG, "voice playback failed: " + error.getErrorCodeName());
                    synchronized (sCache) {
                        sCache.remove(key(mVideoId, mSource, mTarget)); // an expired link, most likely
                    }
                    fail(mContext.getString(R.string.mobile_voice_error_network));
                }
            });
        }
        mVoice.setVolume(voiceVolume());
        mVoice.setMediaItem(MediaItem.fromUri(url), at);
        mVoice.prepare();
        mVoiceUrl = url;
        mNudge = 1f;
        mSeeked = true; // the first load teaches the lead (kept across links: it is the network's)
        setState(part ? PLAYING_PART : PLAYING, -1);
        mMain.removeCallbacks(mTick);
        mMain.post(mTick);
    }

    /**
     * Five times a second: the voice plays when the video does (not while it buffers or seeks), at its
     * speed, from its position. Past a second apart it jumps (a seek); closer, its speed bends by up
     * to 5% until they meet, so the voice never stutters for small drift.
     */
    private void tick() {
        ExoPlayer voice = mVoice;
        if (voice == null) {
            return;
        }
        if (mVideoId == null || !mVideoId.equals(mHost.videoId())) {
            stop(); // another video: this voice is not its
            return;
        }
        Media3PlayerController controller = mHost.controller();
        ExoPlayer video = controller != null ? controller.getExoPlayer() : null;
        if (controller != mDucked) { // the player was rebuilt: duck the new one
            if (mDucked != null) {
                mDucked.setOriginalGain(1f);
            }
            mDucked = controller;
            if (controller != null) {
                controller.setOriginalGain(originalVolume());
            }
        }
        if (video == null) {
            voice.setPlayWhenReady(false);
            mMain.postDelayed(mTick, TICK_MS);
            return;
        }

        long videoAt = video.getCurrentPosition();
        long voiceLength = voice.getDuration();
        boolean voiceHasIt = voiceLength == C.TIME_UNSET || videoAt < voiceLength;
        boolean play = video.getPlayWhenReady() && video.getPlaybackState() == Player.STATE_READY && voiceHasIt;
        float speed = video.getPlaybackParameters().speed;
        float nudge = 1f;

        // Not while it loads: its position stands still then, so a seek every second kept it loading
        // for good (each seek a new request to Yandex's storage). Once ready, the catch-up seek lands
        // in what it already loaded ahead.
        if (voiceHasIt && (voice.getPlaybackState() == Player.STATE_READY || voice.getPlaybackState() == Player.STATE_ENDED)) {
            long drift = voice.getCurrentPosition() - videoAt;
            if (mSeeked && voice.getPlaybackState() == Player.STATE_READY) {
                // Loading where it was sent took this much video time (behind: aim further next time).
                // A seek outside what it loaded means a new request to Yandex's storage, seconds here.
                mSeeked = false;
                mLead = Math.max(0, Math.min(15_000, mLead - drift));
            }
            if (Math.abs(drift) > 1000 || voice.getPlaybackState() == Player.STATE_ENDED) {
                voice.seekTo(videoAt + mLead);
                mSeeked = true;
            } else if (play && voice.getPlaybackState() == Player.STATE_READY && Math.abs(drift) > 80) {
                // ahead: slower; behind: faster. Whole percents, so a steady drift does not re-set it every tick
                nudge = 1f - Math.round(Math.max(-5f, Math.min(5f, drift / 40f))) / 100f;
            }
        }
        if (nudge != mNudge || Math.abs(voice.getPlaybackParameters().speed - speed * nudge) > 0.001f) {
            mNudge = nudge;
            voice.setPlaybackParameters(new PlaybackParameters(speed * nudge));
        }
        if (voice.getPlayWhenReady() != play) {
            voice.setPlayWhenReady(play);
        }
        mMain.postDelayed(mTick, TICK_MS);
    }

    // ---- helpers ----

    /** "ru" -> "Russian" in the app's language; "auto" -> "Detect automatically". */
    static String languageName(Context context, String code) {
        if ("auto".equals(code)) {
            return context.getString(R.string.mobile_voice_language_auto);
        }
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        String name = new Locale(code).getDisplayLanguage(locale);
        return name.isEmpty() ? code : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static String key(@Nullable String videoId, @Nullable String source, @Nullable String target) {
        return videoId + "|" + source + "|" + target;
    }

    private double durationSec(MediaItemFormatInfo info) {
        double seconds = parseLong(info.getLengthSeconds());
        if (seconds <= 0) {
            Media3PlayerController controller = mHost.controller();
            ExoPlayer video = controller != null ? controller.getExoPlayer() : null;
            if (video != null && video.getDuration() != C.TIME_UNSET) {
                seconds = video.getDuration() / 1000.0;
            }
        }
        return seconds > 0 ? seconds : 343; // vot.js's default for an unknown length
    }

    /**
     * The video's original audio track: tagged "(original)" when the video has dubs, the only language
     * otherwise. Stable-volume (DRC) copies are skipped; the smallest file wins (it is only for Yandex's
     * ears). {@code withLink}: only a format with a direct link and a known size.
     */
    @Nullable
    static MediaFormat originalAudio(@Nullable MediaItemFormatInfo info, boolean withLink) {
        List<MediaFormat> formats = info != null ? info.getAdaptiveFormats() : null;
        if (formats == null) {
            return null;
        }
        boolean tagged = false;
        for (MediaFormat format : formats) {
            if (isAudio(format) && format.getLanguage() != null && format.getLanguage().contains("(original)")) {
                tagged = true;
                break;
            }
        }
        MediaFormat best = null;
        long bestSize = Long.MAX_VALUE;
        for (MediaFormat format : formats) {
            if (!isAudio(format) || format.isDrc()) {
                continue;
            }
            String language = format.getLanguage();
            if (tagged ? language == null || !language.contains("(original)") : language != null && language.contains("(")) {
                continue;
            }
            long size = parseLong(format.getClen());
            if (withLink && (format.getUrl() == null || size <= 0)) {
                continue;
            }
            if (best == null || size > 0 && size < bestSize) {
                best = format;
                bestSize = size > 0 ? size : Long.MAX_VALUE;
            }
        }
        return best;
    }

    private static boolean isAudio(MediaFormat format) {
        return format != null && format.getMimeType() != null && format.getMimeType().startsWith("audio/");
    }

    /** "en-US (original)" -> "en". */
    @Nullable
    static String baseLanguage(@Nullable String language) {
        if (language == null || language.isEmpty()) {
            return null;
        }
        int end = language.length();
        for (int i = 0; i < language.length(); i++) {
            char c = language.charAt(i);
            if (!Character.isLetter(c)) { // YouTube writes "en‐US" with a U+2010 hyphen, not '-'
                end = i;
                break;
            }
        }
        return end > 0 ? language.substring(0, end).toLowerCase(Locale.ROOT) : null;
    }

    private static long parseLong(@Nullable String value) {
        try {
            return value != null ? Long.parseLong(value.trim()) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
