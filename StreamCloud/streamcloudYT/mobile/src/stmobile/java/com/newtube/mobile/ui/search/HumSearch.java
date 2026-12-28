package com.newtube.mobile.ui.search;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.color.MaterialColors;
import com.newtube.mobile.ui.common.StreamCloudThemeAttributes;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.app.AppService;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.SheetGlass;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.Buffer;
import okio.BufferedSink;
import okio.BufferedSource;
import okio.Okio;
import okio.Pipe;

/**
 * Issue #637: hum to search, the same service the YouTube app's "search with your sound" uses:
 * a gRPC stream to EmbeddedAssistant.YTAssist that takes 16 kHz PCM and answers with an InnerTube
 * response whose search endpoint carries the song. Signed out, the visitor id is enough.
 * gRPC is framed by hand over an OkHttp duplex HTTP/2 call (5 byte prefix per message).
 */
public final class HumSearch {
    private static final String TAG = "HumSearch";
    private static final String URL =
            "https://embeddedassistant.googleapis.com/google.assistant.embedded.v1.EmbeddedAssistant/YTAssist";
    // The YouTube Android app's own key and version for this service.
    private static final String KEY = "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w";
    private static final String CLIENT_VERSION = "21.50.522";
    private static final int RATE = 16000;
    private static final int CHUNK = 3200; // 100 ms
    private static final long MAX_LISTEN_MS = 12_000;

    private static OkHttpClient sClient;

    private final Activity mActivity;
    private final Consumer<String> mOnQuery;
    private final AlertDialog mDialog;
    private final Bars mBars;
    private final TextView mMessage;
    private volatile boolean mStopRecording;
    private volatile boolean mCancelled;
    @Nullable private volatile Call mCall;

    /** Settings > General > Hum to search: off hides the music note in Search. */
    public static boolean isEnabled(Context context) {
        return com.newtube.mobile.preferences.StreamCloudAppPreferences.get(context).getBoolean("hum_search", true);
    }

    public static void setEnabled(Context context, boolean on) {
        com.newtube.mobile.preferences.StreamCloudAppPreferences.get(context).edit().putBoolean("hum_search", on).apply();
    }

    public static void start(Activity activity, Consumer<String> onQuery) {
        new HumSearch(activity, onQuery);
    }

    private HumSearch(Activity activity, Consumer<String> onQuery) {
        mActivity = activity;
        mOnQuery = onQuery;
        float dp = activity.getResources().getDisplayMetrics().density;
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Math.round(24 * dp), Math.round(12 * dp), Math.round(24 * dp), 0);
        mBars = new Bars(activity);
        content.addView(mBars, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.round(64 * dp)));
        mMessage = new TextView(activity);
        mMessage.setGravity(Gravity.CENTER);
        mMessage.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        mMessage.setTextColor(androidx.core.content.ContextCompat.getColor(activity, R.color.mobile_color_on_surface_secondary));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(12 * dp);
        content.addView(mMessage, lp);
        mDialog = Haptics.watch(new MaterialAlertDialogBuilder(activity, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_search_hum)
                .setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.mobile_comments_try_again, null)
                .setOnDismissListener(d -> cancel())
                .show());
        // Try again replaces the failed attempt in the same dialog (set here so it doesn't close it).
        Button again = mDialog.getButton(AlertDialog.BUTTON_POSITIVE);
        again.setOnClickListener(v -> attempt());
        View panel = mDialog.findViewById(androidx.appcompat.R.id.parentPanel);
        if (panel != null) {
            panel.post(() -> SheetGlass.frost(panel, activity.getWindow(), 28 * dp));
        }
        attempt();
    }

    private void attempt() {
        mStopRecording = false;
        mCall = null;
        mMessage.setText(R.string.mobile_search_hum_listening);
        mBars.setVisibility(View.VISIBLE);
        mBars.level = 0;
        mDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.GONE);
        new Thread(this::run, TAG).start();
    }

    private void cancel() {
        mCancelled = true;
        mStopRecording = true;
        Call call = mCall;
        if (call != null) {
            call.cancel();
        }
    }

    private void run() {
        String query = null;
        boolean reached = false;
        try {
            query = search();
            reached = true;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "hum search failed", e);
        }
        mStopRecording = true;
        String found = query;
        boolean ok = reached;
        mActivity.runOnUiThread(() -> {
            if (mCancelled || mActivity.isFinishing()) {
                return;
            }
            if (found != null) {
                mDialog.dismiss();
                mOnQuery.accept(found);
            } else {
                mMessage.setText(ok ? R.string.mobile_search_hum_none : R.string.mobile_search_hum_error);
                mBars.setVisibility(View.GONE);
                mDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.VISIBLE);
            }
        });
    }

    /** The song as a search query, or null when nothing matched. */
    @Nullable
    private String search() throws IOException {
        String visitor = AppService.instance().getVisitorData();
        Pipe pipe = new Pipe(64 * 1024);
        RequestBody body = new RequestBody() {
            @Override public MediaType contentType() {
                return MediaType.get("application/grpc");
            }
            @Override public boolean isDuplex() {
                return true;
            }
            @Override public void writeTo(BufferedSink sink) throws IOException {
                pipe.fold(sink);
            }
        };
        Request.Builder request = new Request.Builder().url(URL).post(body)
                .header("te", "trailers")
                .header("x-goog-api-key", KEY);
        if (visitor != null) {
            request.header("x-goog-visitor-id", visitor);
        }
        Call call = client().newCall(request.build());
        mCall = call;
        if (mCancelled) {
            return null;
        }
        Thread recorder = new Thread(() -> record(Okio.buffer(pipe.sink())), TAG + "-mic");
        recorder.start();
        try (Response response = call.execute()) {
            BufferedSource source = response.body().source();
            String fallback = null;
            while (!source.exhausted()) {
                source.readByte(); // compression flag, always 0 here
                byte[] message = source.readByteArray(source.readInt() & 0xFFFFFFFFL);
                List<byte[]> events = fields(message, 4);
                if (!events.isEmpty() && varint(events.get(0)) == 1) { // END_OF_UTTERANCE
                    stopListening();
                }
                for (byte[] page : path(message, 7, 9, 1)) {
                    for (byte[] q : path(page, 16, 48687709, 1)) {
                        return new String(q, StandardCharsets.UTF_8);
                    }
                    for (byte[] match : fields(page, 38)) { // {1 videoId, 2 artist, 3 title}
                        List<byte[]> title = fields(match, 3);
                        List<byte[]> artist = fields(match, 2);
                        if (fallback == null && !title.isEmpty()) {
                            fallback = new String(title.get(0), StandardCharsets.UTF_8)
                                    + (artist.isEmpty() ? "" : " " + new String(artist.get(0), StandardCharsets.UTF_8));
                        }
                    }
                }
            }
            if (fallback == null) {
                Log.i(TAG, "no match, grpc-status " + response.header("grpc-status", trailer(response)));
            }
            return fallback;
        } finally {
            mStopRecording = true;
            pipe.cancel(); // a recorder blocked on a full pipe (the call never started reading) ends too
            try {
                recorder.join(1000); // the mic is free again before Try again opens it
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static String trailer(Response response) {
        try {
            return response.trailers().get("grpc-status");
        } catch (IOException | IllegalStateException e) {
            return null;
        }
    }

    private void stopListening() {
        if (!mStopRecording) {
            mStopRecording = true;
            mActivity.runOnUiThread(() -> {
                if (!mCancelled) {
                    mMessage.setText(R.string.mobile_search_hum_searching);
                    mBars.level = -1; // a slow idle wave while the service thinks
                }
            });
        }
    }

    @SuppressLint("MissingPermission") // the activity asks before starting us
    private void record(BufferedSink sink) {
        AudioRecord mic = null;
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, CHUNK * 4));
            mic.startRecording();
            frame(sink, bytesField(2, config()));
            byte[] chunk = new byte[CHUNK];
            long end = System.currentTimeMillis() + MAX_LISTEN_MS;
            while (!mStopRecording && System.currentTimeMillis() < end) {
                int n = mic.read(chunk, 0, CHUNK);
                if (n <= 0) {
                    break;
                }
                frame(sink, bytesField(1, n == CHUNK ? chunk : java.util.Arrays.copyOf(chunk, n)));
                mBars.level = loudness(chunk, n);
            }
            stopListening();
            sink.close(); // half close: the service answers with what it heard
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "mic stream ended", e);
            Call call = mCall;
            if (call != null && !mStopRecording) {
                call.cancel();
            }
        } finally {
            if (mic != null) {
                mic.release();
            }
        }
    }

    /** 0..1 from the chunk's RMS, on a log scale so a soft hum still moves the bars. */
    private static float loudness(byte[] pcm, int n) {
        double sum = 0;
        for (int i = 0; i + 1 < n; i += 2) {
            int s = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            sum += (double) s * s;
        }
        double rms = Math.sqrt(sum / Math.max(1, n / 2)) / 32768;
        double db = 20 * Math.log10(Math.max(rms, 1e-5)); // -100..0
        return (float) Math.max(0, Math.min(1, (db + 55) / 40)); // -55 dB quiet, -15 dB loud
    }

    /** The listening equalizer: bars in the accent colour that follow the mic's loudness. */
    private static final class Bars extends View {
        private static final int COUNT = 5;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] mHeights = new float[COUNT];
        /** 0..1 mic loudness, or -1 for the idle wave; written by the recorder thread. */
        volatile float level;

        Bars(Context context) {
            super(context);
            mPaint.setColor(MaterialColors.getColor(context, StreamCloudThemeAttributes.ACCENT, 0xFFFFC107));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float dp = getResources().getDisplayMetrics().density;
            float barWidth = 8 * dp;
            float gap = 7 * dp;
            float h = getHeight();
            float left = (getWidth() - COUNT * barWidth - (COUNT - 1) * gap) / 2;
            double t = SystemClock.uptimeMillis() / 1000.0;
            float l = level;
            for (int i = 0; i < COUNT; i++) {
                double wave = 0.5 + 0.5 * Math.sin(t * (l < 0 ? 3 : 9 + i * 1.7) + i * 1.3);
                // Centre bars reach highest; with no sound they settle at a small pill.
                float shape = 1f - Math.abs(i - (COUNT - 1) / 2f) * 0.18f;
                float target = l < 0 ? (float) (0.15 + 0.2 * wave)
                        : (float) (0.12 + l * shape * (0.55 + 0.45 * wave));
                mHeights[i] += (target - mHeights[i]) * 0.25f; // ease, the mic only updates every 100 ms
                float bar = Math.max(barWidth, mHeights[i] * h);
                float x = left + i * (barWidth + gap);
                canvas.drawRoundRect(x, (h - bar) / 2, x + barWidth, (h + bar) / 2, barWidth / 2, barWidth / 2, mPaint);
            }
            if (getVisibility() == VISIBLE && isAttachedToWindow()) {
                postInvalidateOnAnimation();
            }
        }
    }

    private static void frame(BufferedSink sink, byte[] message) throws IOException {
        sink.writeByte(0).writeInt(message.length).write(message).flush();
    }

    private static synchronized OkHttpClient client() {
        if (sClient == null) {
            sClient = new OkHttpClient.Builder()
                    .readTimeout(20, TimeUnit.SECONDS)
                    .callTimeout(40, TimeUnit.SECONDS)
                    .build();
        }
        return sClient;
    }

    /** bayc, the stream's first message: audio in/out formats and the YouTube sound search request. */
    private static byte[] config() {
        Locale locale = Locale.getDefault();
        String country = locale.getCountry().isEmpty() ? "US" : locale.getCountry();
        String hl = locale.getLanguage().isEmpty() ? "en" : locale.getLanguage();
        String lang = hl + "-" + country;
        byte[] clientInfo = cat(strField(1, hl), strField(2, country), strField(12, Build.MANUFACTURER),
                strField(13, Build.MODEL), varintField(16, 3 /* ANDROID */), strField(17, CLIENT_VERSION),
                strField(18, "Android"), strField(19, Build.VERSION.RELEASE), varintField(64, Build.VERSION.SDK_INT));
        byte[] request = cat(
                bytesField(1, bytesField(1, clientInfo)),
                bytesField(10, cat(bytesField(1, new byte[0]), bytesField(8, new byte[0]), bytesField(13, varintField(1, 0)))),
                varintField(11, 1),
                floatField(13, 0.7f),
                bytesField(19, cat(strField(2, lang), varintField(4, 1))),
                bytesField(24, varintField(1, 0)));
        byte[] sound = cat(
                bytesField(1, cat(varintField(2, 0), strField(4, lang), strField(7, country), varintField(13, 8))),
                bytesField(2, cat(varintField(1, 5), varintField(2, 0))));
        return cat(
                bytesField(1, cat(varintField(1, 1 /* LINEAR16 */), varintField(2, RATE))),
                bytesField(2, cat(varintField(1, 1), varintField(2, 16000), varintField(3, 100))),
                bytesField(3, strField(2, lang)),
                bytesField(4, cat(strField(1, "PLACEHOLDER"), strField(2, "PLACEHOLDER"))),
                bytesField(10, bytesField(15, cat(bytesField(1, request), bytesField(4, sound)))));
    }

    // ---- minimal protobuf writer/reader ----

    private static void writeVarint(ByteArrayOutputStream out, long v) {
        while ((v & ~0x7FL) != 0) {
            out.write((int) ((v & 0x7F) | 0x80));
            v >>>= 7;
        }
        out.write((int) v);
    }

    private static byte[] varintField(int num, long v) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarint(out, (long) num << 3);
        writeVarint(out, v);
        return out.toByteArray();
    }

    private static byte[] bytesField(int num, byte[] b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarint(out, (long) num << 3 | 2);
        writeVarint(out, b.length);
        out.write(b, 0, b.length);
        return out.toByteArray();
    }

    private static byte[] strField(int num, String s) {
        return bytesField(num, (s == null ? "" : s).getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] floatField(int num, float f) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarint(out, (long) num << 3 | 5);
        int bits = Float.floatToIntBits(f);
        for (int i = 0; i < 4; i++) {
            out.write(bits >>> (8 * i));
        }
        return out.toByteArray();
    }

    private static byte[] cat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) {
            out.write(p, 0, p.length);
        }
        return out.toByteArray();
    }

    /** Every value of field {@code num} at the top level of {@code msg}; varints come back as their bytes. */
    static List<byte[]> fields(byte[] msg, int num) {
        List<byte[]> out = new ArrayList<>();
        Buffer in = new Buffer().write(msg);
        try {
            while (!in.exhausted()) {
                long key = readVarint(in);
                int wire = (int) (key & 7);
                byte[] value;
                if (wire == 0) {
                    ByteArrayOutputStream raw = new ByteArrayOutputStream();
                    writeVarint(raw, readVarint(in));
                    value = raw.toByteArray();
                } else if (wire == 2) {
                    value = in.readByteArray(readVarint(in));
                } else if (wire == 5) {
                    value = in.readByteArray(4);
                } else if (wire == 1) {
                    value = in.readByteArray(8);
                } else {
                    break;
                }
                if (key >>> 3 == num) {
                    out.add(value);
                }
            }
        } catch (IOException | RuntimeException e) {
            // not a message (a string or a truncated value): what was read stays
        }
        return out;
    }

    static List<byte[]> path(byte[] msg, int... nums) {
        List<byte[]> level = new ArrayList<>();
        level.add(msg);
        for (int num : nums) {
            List<byte[]> next = new ArrayList<>();
            for (byte[] m : level) {
                next.addAll(fields(m, num));
            }
            level = next;
        }
        return level;
    }

    static long varint(byte[] b) {
        try {
            return readVarint(new Buffer().write(b));
        } catch (IOException e) {
            return -1;
        }
    }

    private static long readVarint(Buffer in) throws IOException {
        long v = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            byte b = in.readByte();
            v |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return v;
            }
        }
        throw new IOException("varint too long");
    }
}
