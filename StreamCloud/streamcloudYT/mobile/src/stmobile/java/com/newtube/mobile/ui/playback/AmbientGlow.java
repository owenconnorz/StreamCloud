package com.newtube.mobile.ui.playback;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * MEETUBE(ambient): YouTube's ambient mode. Every couple of seconds a tiny frame is read off the
 * playing video, box-blurred, saturated, and painted as the watch page's background behind the
 * title - a soft glow that spreads down from the player and fades into the page colour. New frames
 * cross-fade in so the glow drifts with the scene instead of jumping.
 *
 * <p>In the vertical fullscreen the same frames also fill the black bands above and below the
 * video ({@link #setFill}): the frame blown up to the whole screen, dimmed, behind the picture.
 * Both follow the Ambient mode setting (on unless turned off, {@link #isOn}).</p>
 *
 * <p>Upright, the status bar above the video takes the colours of its top edge too, YouTube's
 * ({@link #setBar}).</p>
 */
public final class AmbientGlow implements Runnable {
    private static final int FRAME_W = 48;
    private static final int FRAME_H = 27;
    private static final int BLUR_RADIUS = 3;
    /** Glow speed (issue #367): Instant, Fast, Normal (default, every 2 s), Slow. */
    // Instant keeps up with a fast colour change (issue #452): at 0.25 s plus a 150 ms fade it showed a
    // frame or two behind. Its fade ends before the next copy, so each step lands whole.
    private static final long[] INTERVALS_MS = {100, 500, 2000, 4000};
    private static final long[] FADES_MS = {80, 400, 1200, 2000};
    private static long INTERVAL_MS = INTERVALS_MS[2];
    private static long FADE_MS = FADES_MS[2];
    private static final int GLOW_ALPHA = 210; // ~0.8: YouTube's glow reads strong right under the video

    private static final String PREFS = "meetube_player";
    private static final String KEY_ON = "ambient_mode";
    private static final String KEY_SHORTS = "ambient_mode_shorts";

    private final View mHost;
    private final TextureView mVideo;
    private final GlowDrawable mDrawable;
    private final FillDrawable mFill = new FillDrawable();
    private final BarDrawable mBar = new BarDrawable();
    private final GlowDrawable mSideGlow;
    @Nullable
    private View mBarHost;
    @Nullable
    private View mSideHost;
    @Nullable
    private View mFillHost;
    private boolean mRunning;
    @Nullable
    private SurfaceView mSurface;
    private boolean mCopying;
    /** Copies in a row that brought no frame; at 3 this phone's PixelCopy can't read the texture. */
    private static int sTextureCopyFails;
    @Nullable
    private static Surface sProducer;
    @Nullable
    private static android.graphics.SurfaceTexture sProducerFor;
    @Nullable
    private Bitmap mLastFrame;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final int mPageColor;
    /** The steady frame (cover, accent or custom colour, {@link #colorMode}), or null for the video's own. */
    @Nullable
    private Bitmap mStaticFrame;
    /** Cover mode: the playing video's id, and the id whose cover {@link #mStaticFrame} holds. */
    @Nullable
    private java.util.function.Supplier<String> mVideoId;
    @Nullable
    private String mCoverId;
    private boolean mCoverLoading;
    /** The cover glow's fine grain (issue #533); null for every other colour source. */
    @Nullable
    private Paint mGrain;

    /** Until the user sets it: on in the dark theme, off in the light one (a glow on a white page). */
    public static boolean isOn(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON,
                !com.newtube.mobile.ui.common.ThemeMode.isLight(context));
    }

    /** Shorts: the top and bottom edges sharp and rounded like the sides, instead of fading. Off by default. */
    public static boolean isShortsSharpEnds(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("shorts_sharp_ends", false);
    }

    public static void setShortsSharpEnds(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("shorts_sharp_ends", on).apply();
    }

    /** 0 Instant, 1 Fast, 2 Normal (default), 3 Slow. */
    public static int speed(Context context) {
        int speed = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("ambient_speed", 2);
        return speed >= 0 && speed < INTERVALS_MS.length ? speed : 2;
    }

    public static void setSpeed(Context context, int speed) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("ambient_speed", speed).apply();
    }

    /** MEETUBE(issue #516): where the glow's colour comes from. */
    public static final int COLOR_VIDEO = 0;
    public static final int COLOR_COVER = 1;
    public static final int COLOR_ACCENT = 2;
    public static final int COLOR_CUSTOM = 3;

    public static int colorMode(Context context) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        // "ambient_accent" was a staging-only switch before the modes
        return prefs.getInt("ambient_color", prefs.getBoolean("ambient_accent", false) ? COLOR_ACCENT : COLOR_VIDEO);
    }

    public static void setColorMode(Context context, int mode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("ambient_color", mode).apply();
    }

    /** The custom glow colour; the accent until one is picked. */
    public static int customColor(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("ambient_custom",
                com.newtube.mobile.ui.common.Accent.START[com.newtube.mobile.ui.common.Accent.index(context)]);
    }

    public static void setCustomColor(Context context, int color) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("ambient_custom", color).apply();
    }

    public static void setOn(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply();
    }

    /**
     * MEETUBE(issue #446): Shorts have their own switch; until it is set, they follow {@link #isOn},
     * except on a low-end phone, where they start off (the glow costs frames on every swipe).
     */
    public static boolean isOnShorts(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SHORTS,
                !com.newtube.mobile.ui.common.NavLens.lowEnd(context) && isOn(context));
    }

    public static void setOnShorts(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SHORTS, on).apply();
    }

    /** The switch for what is playing: Shorts' own or the videos' one. */
    public static boolean isOn(Context context, boolean shorts) {
        return shorts ? isOnShorts(context) : isOn(context);
    }

    public static void setOn(Context context, boolean shorts, boolean on) {
        if (shorts) {
            setOnShorts(context, on);
        } else {
            setOn(context, on);
        }
    }

    AmbientGlow(@NonNull View host, @NonNull TextureView video, int pageColor) {
        mHost = host;
        mVideo = video;
        mPageColor = pageColor;
        mDrawable = new GlowDrawable(pageColor, host.getResources().getDisplayMetrics().density);
        mSideGlow = new GlowDrawable(pageColor, host.getResources().getDisplayMetrics().density);
        host.setBackground(mDrawable);
        // the fill paints around the video (videoHole): a moved or resized video re-cuts it
        video.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> mFill.invalidateSelf());
    }

    /**
     * Where the playing video covers the fill host, in the host's coordinates, shrunk top and bottom
     * by its rounded corners (the fill shows in them). False when it covers nothing for sure: hidden,
     * fading, transformed (a pinch, the close morph) or not inside the host.
     */
    private boolean videoHole(@NonNull Rect hole) {
        View host = mFillHost;
        if (host == null || !mVideo.isShown() || mVideo.getAlpha() < 1f || mVideo.getWidth() == 0) {
            return false;
        }
        int x = 0;
        int y = 0;
        View v = mVideo;
        while (v != host) {
            if (!v.getMatrix().isIdentity() || v.getAlpha() < 1f || !(v.getParent() instanceof View)) {
                return false;
            }
            View parent = (View) v.getParent();
            x += v.getLeft() - parent.getScrollX();
            y += v.getTop() - parent.getScrollY();
            v = parent;
        }
        int corner = Math.round(24 * host.getResources().getDisplayMetrics().density);
        hole.set(x, y + corner, x + mVideo.getWidth(), y + mVideo.getHeight() - corner);
        return hole.intersect(mFill.getBounds()) && !hole.isEmpty();
    }

    /**
     * MEETUBE(issue #6, meetube-tv): {@code column} (the tablet's Up next column beside the video)
     * glows from its top too, so the light reaches across the whole page; null gives it back
     * {@code pageColor}.
     */
    void setSide(@Nullable View column, int pageColor) {
        if (column == mSideHost) {
            return;
        }
        if (mSideHost != null) {
            mSideHost.setBackgroundColor(pageColor);
        }
        mSideHost = column;
        if (column != null) {
            column.setBackground(mSideGlow);
        }
    }

    void start() {
        int speed = speed(mHost.getContext()); // a speed picked mid-video applies from the next frame
        INTERVAL_MS = INTERVALS_MS[speed];
        FADE_MS = FADES_MS[speed];
        Context context = mHost.getContext();
        int mode = colorMode(context);
        if (mode == COLOR_ACCENT || mode == COLOR_CUSTOM) {
            // A third of the way to the page colour: soft, not a neon band (Pearl is near white).
            int color = mode == COLOR_CUSTOM ? customColor(context)
                    : com.newtube.mobile.ui.common.Accent.START[com.newtube.mobile.ui.common.Accent.index(context)];
            mStaticFrame = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888);
            mStaticFrame.eraseColor(androidx.core.graphics.ColorUtils.blendARGB(color | 0xFF000000, mPageColor, 0.35f));
        } else if (mode != COLOR_COVER || mCoverId == null) {
            mStaticFrame = null; // the cover's frame stays when switching back to cover for the same video
        }
        mCoverId = mode == COLOR_COVER ? mCoverId : null;
        mGrain = mode == COLOR_COVER ? grain() : null;
        mDrawable.mGrain = mGrain;
        mSideGlow.mGrain = mGrain;
        if (!mRunning) {
            mRunning = true;
            mHost.post(this);
        }
    }

    void stop() {
        mRunning = false;
        mHost.removeCallbacks(this);
    }

    /** {@code area} (the video box) gets the ambient fill as its background; null gives it back black. */
    void setFill(@Nullable View area) {
        if (area == mFillHost) {
            return;
        }
        if (mFillHost != null) {
            mFillHost.setBackgroundColor(Color.BLACK);
        }
        mFillHost = area;
        if (area != null) {
            area.setBackground(mFill);
            if (mRunning) {
                mHost.removeCallbacks(this);
                mHost.post(this); // a frame now, not in up to two seconds
            }
        }
    }

    /**
     * {@code content} (the page under the status bar, padded clear of it) paints its top padding
     * with the video's top edge; null takes it off. Nothing shows where the page has no top padding
     * (sideways, vertical fullscreen, Shorts: the video runs under the bar there).
     */
    void setBar(@Nullable View content) {
        if (mBarHost != null) {
            mBarHost.setBackground(null);
        }
        mBarHost = content;
        if (content != null) {
            content.setBackground(mBar);
        }
    }

    @Override
    public void run() {
        if (!mRunning) {
            return;
        }
        boolean fill = mFillHost != null && mFillHost.isShown();
        boolean side = mSideHost != null && mSideHost.isShown();
        if (mHost.isShown() || fill || side) {
            String id = mVideoId != null && colorMode(mHost.getContext()) == COLOR_COVER ? mVideoId.get() : null;
            if (id != null && !id.equals(mCoverId)) {
                loadCover(id); // the glow holds until the new cover is in
            } else if (mStaticFrame != null) {
                show(mStaticFrame.copy(Bitmap.Config.ARGB_8888, true)); // mutable: blur() writes into it; the same frame again is skipped
            } else if (id != null && mCoverLoading) {
                // the cover is still loading (no cover at all: the video's own colours below)
            } else if (mSurface != null) {
                copySurface(mSurface);
            } else if (mVideo.isAvailable()) {
                copyTexture();
            }
        }
        mHost.postDelayed(this, INTERVAL_MS);
    }

    /** Cover mode reads the playing video's id from here; without it the glow follows the video. */
    void setVideoId(@Nullable java.util.function.Supplier<String> videoId) {
        mVideoId = videoId;
    }

    /** The colours of the video's cover as the steady glow, until another video plays. */
    private void loadCover(String id) {
        mCoverId = id;
        mStaticFrame = null;
        mCoverLoading = true;
        // MEETUBE(issue #601): a downloaded video's saved cover, so the glow works offline too
        com.newtube.mobile.downloads.DownloadItem download = com.newtube.mobile.downloads.DownloadRegistry
                .instance(mHost.getContext()).findDone(id, com.newtube.mobile.downloads.DownloadOption.KIND_VIDEO);
        java.io.File saved = download != null && download.thumbPath != null ? new java.io.File(download.thumbPath) : null;
        com.bumptech.glide.Glide.with(mHost.getContext().getApplicationContext()).asBitmap()
                .load(saved != null && saved.exists() ? saved : "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg")
                .override(FRAME_W, FRAME_H)
                .into(new com.bumptech.glide.request.target.CustomTarget<Bitmap>() {
                    @Override
                    public void onResourceReady(@NonNull Bitmap cover, @Nullable com.bumptech.glide.request.transition.Transition<? super Bitmap> t) {
                        if (!id.equals(mCoverId)) return; // another video since
                        mCoverLoading = false;
                        Bitmap frame = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888);
                        new Canvas(frame).drawBitmap(cover, null, new Rect(0, 0, FRAME_W, FRAME_H),
                                new Paint(Paint.FILTER_BITMAP_FLAG));
                        paintColors(frame);
                        mStaticFrame = frame;
                    }

                    @Override
                    public void onLoadFailed(@Nullable android.graphics.drawable.Drawable error) {
                        if (id.equals(mCoverId)) mCoverLoading = false;
                    }

                    @Override
                    public void onLoadCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
                    }
                });
    }

    /**
     * MEETUBE(#533): the cover in {@code frame} replaced by a gradient of its own main colours. The
     * picture stretched behind the page looked like the video's frames (a thumbnail often is one).
     */
    private void paintColors(Bitmap frame) {
        int[] pixels = new int[FRAME_W * FRAME_H];
        frame.getPixels(pixels, 0, FRAME_W, 0, 0, FRAME_W, FRAME_H);
        int[] colors = coverColors(pixels);
        for (int i = 0; i < colors.length; i++) { // soft: part of the way to the page colour
            colors[i] = androidx.core.graphics.ColorUtils.blendARGB(colors[i], mPageColor, 0.3f);
        }
        Paint paint = new Paint();
        paint.setShader(new LinearGradient(0, 0, FRAME_W, 0, colors, null, Shader.TileMode.CLAMP));
        new Canvas(frame).drawPaint(paint);
    }

    /**
     * Two or three colours of a cover, the one covering most first: its pixels vote for one of 12
     * hues, as for MeeTune's accent, and only hues apart from each other are taken. A one-colour
     * cover gets a deeper shade of it too, a colourless one its own greys.
     */
    static int[] coverColors(int[] pixels) {
        float[] weight = new float[12];
        float[][] sum = new float[12][3];
        float[] hsv = new float[3];
        long light = 0;
        for (int pixel : pixels) {
            light += (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3;
            Color.colorToHSV(pixel, hsv);
            float score = hsv[1] * (0.3f + hsv[2]);
            if (score < 0.12f) continue; // grey, black or white: no vote
            int hue = Math.min(11, (int) (hsv[0] / 30f));
            weight[hue] += score;
            sum[hue][0] += Color.red(pixel) * score;
            sum[hue][1] += Color.green(pixel) * score;
            sum[hue][2] += Color.blue(pixel) * score;
        }
        int[] picked = new int[3];
        int count = 0;
        boolean[] taken = new boolean[12];
        while (count < picked.length) {
            int best = -1;
            for (int hue = 0; hue < 12; hue++) {
                if (!taken[hue] && (best < 0 || weight[hue] > weight[best])) best = hue;
            }
            if (best < 0 || weight[best] < pixels.length * StreamCloudMusicPlayerSkin.MIN_COLOUR_SHARE / 2) break;
            Color.RGBToHSV(Math.round(sum[best][0] / weight[best]), Math.round(sum[best][1] / weight[best]),
                    Math.round(sum[best][2] / weight[best]), hsv);
            hsv[1] = Math.min(hsv[1], 0.8f); // never neon
            hsv[2] = Math.max(0.55f, Math.min(hsv[2], 0.85f)); // a dark cover still glows, softly
            picked[count++] = Color.HSVToColor(hsv);
            for (int near = -1; near <= 1; near++) taken[(best + near + 12) % 12] = true;
        }
        if (count == 0) {
            int grey = Math.max(48, (int) (light / Math.max(1, pixels.length)));
            return new int[] {Color.rgb(grey, grey, grey), Color.rgb(grey / 2, grey / 2, grey / 2)};
        }
        if (count == 1) {
            return new int[] {picked[0], androidx.core.graphics.ColorUtils.blendARGB(picked[0], Color.BLACK, 0.45f)};
        }
        return java.util.Arrays.copyOf(picked, count);
    }

    private static Paint grain() {
        Paint paint = new Paint();
        paint.setShader(new android.graphics.BitmapShader(com.newtube.mobile.ui.common.GlassView.noise(),
                Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        paint.setAlpha(10); // ~4%, the glass's grain
        return paint;
    }

    /**
     * The video draws into this SurfaceView instead of the texture (HDR or above 30 fps, issue
     * #259; most live streams are 60 fps): the texture stops getting frames, so read this one.
     * Null: back to the texture.
     */
    void setSurface(@Nullable SurfaceView surface) {
        mSurface = surface;
    }

    /**
     * The texture's last frame without stopping the main thread: TextureView.getBitmap() waited 8-12 ms
     * there for the render thread, on every tick (a janky frame in each Shorts swipe it landed in).
     * PixelCopy reads the video's own buffer on its own thread instead, as for the HDR SurfaceView.
     */
    private void copyTexture() {
        if (mCopying) {
            return;
        }
        Surface producer = producer(mVideo);
        if (producer == null) {
            show(mVideo.getBitmap(FRAME_W, FRAME_H));
            return;
        }
        mCopying = true;
        Bitmap frame = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888);
        copy(producer, frame, ok -> {
            mCopying = false;
            if (ok && mRunning) {
                show(frame);
            }
        });
    }

    /**
     * {@code video}'s producer side (the Surface the decoder queues into), for {@link #copy}; null
     * where PixelCopy cannot read it. One at a time: the player has one video texture.
     */
    @Nullable
    static Surface producer(TextureView video) {
        android.graphics.SurfaceTexture texture = video.getSurfaceTexture();
        if (sTextureCopyFails >= 3 || texture == null) { // the blocking readback, as before
            return null;
        }
        if (texture != sProducerFor) {
            if (sProducer != null) {
                sProducer.release();
            }
            sProducer = new Surface(texture);
            sProducerFor = texture;
        }
        return sProducer.isValid() ? sProducer : null;
    }

    /** {@code into}, scaled, from the last frame queued to {@code producer}; {@code done} on the main thread. */
    static void copy(Surface producer, Bitmap into, java.util.function.Consumer<Boolean> done) {
        Handler main = new Handler(Looper.getMainLooper());
        try {
            PixelCopy.request(producer, into, result -> {
                sTextureCopyFails = result == PixelCopy.SUCCESS ? 0 : sTextureCopyFails + 1;
                done.accept(result == PixelCopy.SUCCESS);
            }, main);
        } catch (IllegalArgumentException e) { // the surface went away in between
            sTextureCopyFails++;
            done.accept(false);
        }
    }

    private void copySurface(SurfaceView surface) {
        if (mCopying || !surface.getHolder().getSurface().isValid()) {
            return;
        }
        mCopying = true;
        Bitmap frame = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(surface, frame, result -> {
                mCopying = false;
                if (mRunning && result == PixelCopy.SUCCESS) {
                    show(frame);
                }
            }, mMain);
        } catch (IllegalArgumentException e) { // the surface went away in between
            mCopying = false;
        }
    }

    private void show(@Nullable Bitmap frame) {
        // Paused, the same frame comes back every tick: fading it into itself blinked the glow.
        if (frame != null && mLastFrame != null && frame.sameAs(mLastFrame)) {
            return;
        }
        mLastFrame = frame != null ? frame.copy(Bitmap.Config.ARGB_8888, false) : mLastFrame;
        if (frame != null) {
            blur(frame);
            mDrawable.push(frame);
            mSideGlow.push(frame);
            mFill.push(frame);
            mBar.push(frame);
            // The short's side glow takes the colours down its left and right edges.
            int[] left = new int[EDGE_ROWS], right = new int[EDGE_ROWS];
            for (int i = 0; i < EDGE_ROWS; i++) {
                int y = Math.round(i * (FRAME_H - 1) / (float) (EDGE_ROWS - 1));
                left[i] = (GLOW_ALPHA << 24) | (frame.getPixel(1, y) & 0xFFFFFF);
                right[i] = (GLOW_ALPHA << 24) | (frame.getPixel(FRAME_W - 2, y) & 0xFFFFFF);
            }
            sEdgeLeft = left;
            sEdgeRight = right;
            if (mFillHost != null) mFillHost.invalidate();
        }
    }

    private static final int EDGE_ROWS = 6;
    /** The video's colours down its left and right edges, top to bottom; null before a frame. */
    @Nullable static volatile int[] sEdgeLeft;
    @Nullable static volatile int[] sEdgeRight;

    /** MEETUBE(playlist page): shared tiny-bitmap box blur for ambient video frames and playlist covers. */
    public static void blur(Bitmap bitmap) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int[] px = new int[w * h];
        int[] tmp = new int[w * h];
        bitmap.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 2; pass++) {
            boxPass(px, tmp, w, h, 1, w);  // horizontal
            boxPass(tmp, px, h, w, w, 1);  // vertical
        }
        bitmap.setPixels(px, 0, w, 0, 0, w, h);
    }

    /** Blurs `lines` lines of `len` pixels; `step` walks a line, `stride` jumps between lines. */
    private static void boxPass(int[] src, int[] dst, int len, int lines, int step, int stride) {
        for (int line = 0; line < lines; line++) {
            int base = line * stride;
            for (int i = 0; i < len; i++) {
                int r = 0, g = 0, b = 0, n = 0;
                for (int k = Math.max(0, i - BLUR_RADIUS); k <= Math.min(len - 1, i + BLUR_RADIUS); k++) {
                    int c = src[base + k * step];
                    r += (c >> 16) & 0xFF;
                    g += (c >> 8) & 0xFF;
                    b += c & 0xFF;
                    n++;
                }
                dst[base + i * step] = 0xFF000000 | (r / n << 16) | (g / n << 8) | (b / n);
            }
        }
    }

    /** The fill: the frame stretched over the whole video box, dimmed, under the picture. */
    private final class FillDrawable extends Drawable {
        private final Paint mFrame = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect mHole = new Rect();
        @Nullable private Bitmap mCurrent;
        @Nullable private Bitmap mPrevious;
        private float mMix = 1f;
        private ValueAnimator mFadeIn;

        FillDrawable() {
            ColorMatrix look = new ColorMatrix();
            look.setSaturation(1.5f);
            ColorMatrix dim = new ColorMatrix();
            dim.setScale(0.6f, 0.6f, 0.6f, 1f);
            look.postConcat(dim);
            mFrame.setColorFilter(new ColorMatrixColorFilter(look));
        }

        void push(Bitmap frame) {
            mPrevious = mCurrent;
            mCurrent = frame;
            if (mFadeIn != null) {
                mFadeIn.cancel();
            }
            mFadeIn = ValueAnimator.ofFloat(0f, 1f).setDuration(FADE_MS);
            mFadeIn.addUpdateListener(a -> {
                mMix = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            mFadeIn.start();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            // Its own box only: the video area does not clip its children's parent (clipChildren
            // off), so a whole-canvas fill blacked out the comments beside a landscape video.
            Rect box = getBounds();
            if (!videoHole(mHole)) {
                paint(canvas, box.left, box.top, box.right, box.bottom);
                return;
            }
            // MEETUBE(shorts swipe): only the bands the video leaves are painted; under the video
            // plain black. The whole-box fill was two or three full-screen passes a frame, the
            // bulk of a Shorts swipe's GPU time on a 120 Hz phone.
            int save = canvas.save();
            canvas.clipRect(mHole);
            canvas.drawColor(Color.BLACK);
            canvas.restoreToCount(save);
            paint(canvas, box.left, box.top, box.right, mHole.top);
            paint(canvas, box.left, mHole.bottom, box.right, box.bottom);
            paint(canvas, box.left, mHole.top, mHole.left, mHole.bottom);
            paint(canvas, mHole.right, mHole.top, box.right, mHole.bottom);
        }

        /** The frame across the whole box, shown only inside this band. */
        private void paint(Canvas canvas, int left, int top, int right, int bottom) {
            if (left >= right || top >= bottom) {
                return;
            }
            int save = canvas.save();
            canvas.clipRect(left, top, right, bottom);
            boolean mixing = mPrevious != null && mMix < 1f;
            if (mCurrent == null || (mMix < 1f && !mixing)) {
                canvas.drawColor(Color.BLACK);
            }
            if (mCurrent != null) {
                if (mixing) {
                    // the new frame fades in over the old one (opaque), so no black pass under both
                    mFrame.setAlpha(255);
                    canvas.drawBitmap(mPrevious, null, getBounds(), mFrame);
                }
                mFrame.setAlpha(Math.round(255 * mMix));
                canvas.drawBitmap(mCurrent, null, getBounds(), mFrame);
            }
            if (mGrain != null) {
                canvas.drawRect(getBounds(), mGrain);
            }
            canvas.restoreToCount(save);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }

    /** The status bar band: the frame's top rows stretched across the host's top padding. */
    private final class BarDrawable extends Drawable {
        private final Paint mFrame = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect mSource = new Rect();
        private final Rect mBand = new Rect();
        @Nullable private Bitmap mCurrent;
        @Nullable private Bitmap mPrevious;
        private float mMix = 1f;
        private ValueAnimator mFadeIn;
        private int mAlpha = 255; // the swipe down to the mini player fades it with the page

        BarDrawable() {
            ColorMatrix saturate = new ColorMatrix();
            saturate.setSaturation(1.6f); // the glow under the video's look, so the two read as one
            mFrame.setColorFilter(new ColorMatrixColorFilter(saturate));
        }

        void push(Bitmap frame) {
            mPrevious = mCurrent;
            mCurrent = frame;
            if (mFadeIn != null) {
                mFadeIn.cancel();
            }
            mFadeIn = ValueAnimator.ofFloat(0f, 1f).setDuration(mPrevious == null ? FADE_MS / 2 : FADE_MS);
            mFadeIn.addUpdateListener(a -> {
                mMix = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            mFadeIn.start();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (mAlpha == 0) {
                return;
            }
            canvas.drawColor(mAlpha << 24);
            int top = mBarHost != null ? mBarHost.getPaddingTop() : 0;
            if (mCurrent == null || top <= 0) {
                return;
            }
            Rect bounds = getBounds();
            mBand.set(bounds.left, bounds.top, bounds.right, bounds.top + top);
            mSource.set(0, 0, FRAME_W, FRAME_H / 4); // the top quarter: what the bar sits on
            if (mPrevious != null && mMix < 1f) {
                mFrame.setAlpha(Math.round(GLOW_ALPHA * (1f - mMix) * mAlpha / 255f));
                canvas.drawBitmap(mPrevious, mSource, mBand, mFrame);
            }
            mFrame.setAlpha(Math.round(GLOW_ALPHA * mMix * mAlpha / 255f));
            canvas.drawBitmap(mCurrent, mSource, mBand, mFrame);
        }

        @Override
        public void setAlpha(int alpha) {
            if (mAlpha != alpha) {
                mAlpha = alpha;
                invalidateSelf();
            }
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** The glow: the frame scaled to the page's width, faded out into the page colour below. */
    private static final class GlowDrawable extends Drawable {
        private final Paint mFrame = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint mFade = new Paint();
        private final Rect mFrameRect = new Rect();
        private final int mPageColor;
        private final float mDensity;
        @Nullable private Bitmap mCurrent;
        @Nullable private Bitmap mPrevious;
        private float mMix = 1f;
        private ValueAnimator mFadeIn;
        @Nullable private Paint mGrain;

        GlowDrawable(int pageColor, float density) {
            mPageColor = pageColor;
            mDensity = density;
            ColorMatrix saturate = new ColorMatrix();
            saturate.setSaturation(1.6f);
            mFrame.setColorFilter(new ColorMatrixColorFilter(saturate));
        }

        void push(Bitmap frame) {
            mPrevious = mCurrent;
            mCurrent = frame;
            if (mFadeIn != null) {
                mFadeIn.cancel();
            }
            mFadeIn = ValueAnimator.ofFloat(0f, 1f).setDuration(mPrevious == null ? FADE_MS / 2 : FADE_MS);
            mFadeIn.addUpdateListener(a -> {
                mMix = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            mFadeIn.start();
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            // The glow reaches ~420dp down (the design's 620px at 390 wide is ~1.6 widths, capped).
            int height = Math.min(Math.round(bounds.width() * 1.1f), Math.round(420 * mDensity));
            mFrameRect.set(bounds.left - Math.round(30 * mDensity), bounds.top,
                    bounds.right + Math.round(30 * mDensity), bounds.top + height);
            int page = mPageColor & 0x00FFFFFF;
            mFade.setShader(new LinearGradient(0, mFrameRect.top, 0, mFrameRect.bottom,
                    new int[] {page, page | 0x59000000, mPageColor},
                    new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            canvas.drawColor(mPageColor);
            if (mCurrent == null) {
                return;
            }
            canvas.save();
            canvas.clipRect(getBounds());
            if (mPrevious != null && mMix < 1f) {
                mFrame.setAlpha(Math.round(GLOW_ALPHA * (1f - mMix)));
                canvas.drawBitmap(mPrevious, null, mFrameRect, mFrame);
            }
            mFrame.setAlpha(Math.round(GLOW_ALPHA * mMix));
            canvas.drawBitmap(mCurrent, null, mFrameRect, mFrame);
            if (mGrain != null) {
                canvas.drawRect(mFrameRect, mGrain); // under the fade: it dies out with the glow
            }
            canvas.drawRect(mFrameRect, mFade);
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }
}
