package com.newtube.mobile.ui.common;

import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * MEETUBE(glass): {@link GlassView}'s frost as a background drawable, for controls whose visibility,
 * alpha and size the code already drives (the player's buttons) - it follows them with no wrapper
 * view. A disc (a pill, on a wide view) inset into the bounds: the {@link GlassSource} under it
 * (the video) saturated and blurred, a dark tint, grain and a light rim, with a ripple on press.
 * No lens: on a 40dp disc it would only magnify. Below API 31 there is nothing to sample, so the
 * tint alone, darker. With no source (the player's controls) the light tint alone: see-through.
 * With Liquid glass off ({@link Glass#isLiquid}) no grain or rim, as GlassView.
 */
public final class GlassDrawable extends Drawable {
    private static final float BLUR_DP = 12f;
    private static final float PILL_BLUR_DP = 28f;
    /** MEETUBE(issue #250): a page pill frosts what scrolls under it to colour, as the search bar. */
    private static final float PAGE_BLUR_DP = 24f;
    /** A dark-theme page pill's tint: the app's glass (meetube_glass_tint), as the search bar. */
    private static final int PAGE_TINT = 0x66000000;
    private static final float SATURATION = 1.5f;
    private static final int TINT = 0x47000000;
    private static final int FALLBACK_TINT = 0x8C000000;
    private static final int NOISE_ALPHA = 10;

    private final View mHost;
    private final GlassSource mSource;
    private final int mInset;
    private final float mDensity;
    private float mCorner = -1; // -1: a disc or pill
    private final boolean mLiquid;
    private final Paint mTint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mNoise = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mShape = new RectF();
    private final int[] mLoc = new int[2];
    private final int[] mSourceLoc = new int[2];
    private int mRecordedX = Integer.MIN_VALUE;
    private int mRecordedY = Integer.MIN_VALUE;
    @Nullable
    private final RenderNode mNode;
    private boolean mPaused;
    private boolean mSampled = true;
    /** 0: {@link #TINT}. */
    private final int mTintColor;
    /** A pill on a page (applyPage), not over the video: heavier frost, the page's own ground. */
    private final boolean mPage;

    /**
     * Off, {@code host}'s glass (from {@link #apply}) stops sampling its source and shows the tint
     * alone. Every disc re-blurs its part of the video each frame: ten of them made 13% of the
     * player's frames late on a vivo T3 Pro while a sheet covered them (#28).
     */
    public static void setLive(@NonNull View host, boolean live) {
        Drawable background = host.getBackground();
        if (background instanceof LayerDrawable
                && ((LayerDrawable) background).getDrawable(0) instanceof GlassDrawable) {
            GlassDrawable glass = (GlassDrawable) ((LayerDrawable) background).getDrawable(0);
            if (glass.mPaused == live) {
                glass.mPaused = !live;
                glass.invalidateSelf();
            }
        }
    }

    /** Makes {@code host}'s background the glass, inset {@code insetPx} from its edges, with a ripple. */
    public static void apply(@NonNull View host, @Nullable GlassSource source, int insetPx) {
        apply(host, source, insetPx, 0);
    }

    /**
     * MEETUBE(minimal buttons): a player, Shorts or mini player control - its disc as {@link #apply},
     * or with Player buttons on Minimal no disc: a round ripple under a press, and over the video
     * ({@code shadow}) a soft dark halo around the icon so it reads on a bright frame, YouTube's look.
     * The halo is a RenderEffect: API 31+, the bare icon below.
     */
    public static void applyButton(@NonNull View host, @Nullable GlassSource source, int insetPx, boolean shadow) {
        applyButton(host, source, insetPx, shadow, !Glass.playerBubbles(host.getContext()));
    }

    /** {@link #applyButton}, bare (no disc) or not as {@code bare} says; safe to call again to switch. */
    public static void applyButton(@NonNull View host, @Nullable GlassSource source, int insetPx, boolean shadow,
                                   boolean bare) {
        if (!bare) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                host.setRenderEffect(null);
            }
            apply(host, source, insetPx);
            return;
        }
        int start = host.getPaddingStart();
        int top = host.getPaddingTop();
        int end = host.getPaddingEnd();
        int bottom = host.getPaddingBottom();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            host.setRenderEffect(null);
        }
        if (shadow && host instanceof android.widget.ImageView) {
            // The halo as a blurred bitmap of the icon, drawn under it: a RenderEffect made every
            // button its own layer, re-rendered each frame (~8 layer passes a frame in Shorts, the
            // bulk of a swipe's janky frames on a 120 Hz phone).
            host.setBackground(new LayerDrawable(new Drawable[] {
                    new Halo((android.widget.ImageView) host), press(host, insetPx)}));
            host.setPaddingRelative(start, top, end, bottom);
            return;
        }
        host.setBackground(press(host, insetPx));
        host.setPaddingRelative(start, top, end, bottom);
        if (shadow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            float blur = 3 * host.getResources().getDisplayMetrics().density;
            RenderEffect halo = RenderEffect.createBlurEffect(blur, blur, RenderEffect.createColorFilterEffect(
                    new android.graphics.PorterDuffColorFilter(0x99000000, android.graphics.PorterDuff.Mode.SRC_IN)),
                    Shader.TileMode.DECAL);
            // the icon (an offset of nothing: the view's own content) over its halo
            host.setRenderEffect(RenderEffect.createBlendModeEffect(halo, RenderEffect.createOffsetEffect(0f, 0f),
                    android.graphics.BlendMode.SRC_OVER));
        }
    }

    /**
     * MEETUBE(glass press): a disc or pill, whatever the bounds, lit like glass under a press (a white
     * sheen from the top and a light rim) that fades in fast and out slowly, in place of a ripple.
     */
    private static Drawable press(@NonNull View host, int insetPx) {
        float density = host.getResources().getDisplayMetrics().density;
        GradientDrawable lit = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x3DFFFFFF, 0x14FFFFFF});
        lit.setCornerRadius(Float.MAX_VALUE / 2);
        lit.setStroke(Math.max(1, Math.round(0.5f * density)), 0x47FFFFFF);
        StateListDrawable states = new StateListDrawable();
        states.setEnterFadeDuration(90);
        states.setExitFadeDuration(380);
        states.addState(new int[] {android.R.attr.state_pressed}, new InsetDrawable(lit, insetPx));
        states.addState(new int[0], new ColorDrawable(0));
        return states;
    }

    /** MEETUBE(light mode): a page's milky light glass, its hairline dark; the video's glass stays dark. */
    public static final int LIGHT_TINT = 0xD9F2F2F4;

    /**
     * A pill on a page (chips, the page's buttons), not over the video: {@link #apply} on the dark
     * theme, light glass ({@link #LIGHT_TINT}) on the light one. Its text: {@link #pageInk}.
     */
    public static void applyPage(@NonNull View host, @Nullable GlassSource source, int insetPx) {
        apply(host, source, insetPx, ThemeMode.isLight(host.getContext()) ? LIGHT_TINT : 0, true);
    }

    /** Text on a page pill: dark on the light glass, white on the dark. */
    public static int pageInk(@NonNull android.content.Context context) {
        return ThemeMode.isLight(context) ? 0xFF1C1C1E : 0xFFFFFFFF;
    }

    /** The picked chip's solid pill and its text: black with white text on the light theme, the reverse on the dark. */
    public static int pickedPill(@NonNull android.content.Context context) {
        return ThemeMode.isLight(context) ? 0xF21C1C1E : 0xF2FFFFFF;
    }

    public static int pickedInk(@NonNull android.content.Context context) {
        return ThemeMode.isLight(context) ? 0xFFFFFFFF : 0xFF000000;
    }

    /** As above, under {@code tint} (0: the buttons' own) - the player's message pills, milkier. */
    public static void apply(@NonNull View host, @Nullable GlassSource source, int insetPx, int tint) {
        apply(host, source, insetPx, tint, false);
    }

    /** A card (the Up next countdown): the message pills' frost with {@code cornerPx} corners, no press. */
    public static void applyCard(@NonNull View host, @Nullable GlassSource source, int tint, float cornerPx) {
        int start = host.getPaddingStart();
        int top = host.getPaddingTop();
        int end = host.getPaddingEnd();
        int bottom = host.getPaddingBottom();
        GlassDrawable glass = new GlassDrawable(host, source, 0, tint, false);
        glass.mCorner = cornerPx;
        host.setBackground(glass);
        // its children (the countdown's bar) end on the rounded corners, not square across them
        host.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerPx);
            }
        });
        host.setClipToOutline(true);
        host.setPaddingRelative(start, top, end, bottom);
    }

    private static void apply(@NonNull View host, @Nullable GlassSource source, int insetPx, int tint, boolean page) {
        int start = host.getPaddingStart();
        int top = host.getPaddingTop();
        int end = host.getPaddingEnd();
        int bottom = host.getPaddingBottom();
        host.setBackground(new LayerDrawable(new Drawable[] {
                new GlassDrawable(host, source, insetPx, tint, page), press(host, insetPx)}));
        host.setPaddingRelative(start, top, end, bottom); // the inset is not padding: the icon stays its size
    }

    private GlassDrawable(View host, @Nullable GlassSource source, int insetPx, int tint, boolean page) {
        mTintColor = tint;
        mPage = page;
        mHost = host;
        mSource = source;
        mInset = insetPx;
        mDensity = host.getResources().getDisplayMetrics().density;
        mLiquid = Glass.isLiquid(host.getContext());
        boolean live = GlassSource.HARDWARE && source != null;
        mNode = live ? new RenderNode("MeeTube glass button") : null;
        mNoise.setShader(new BitmapShader(GlassView.noise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        mNoise.setAlpha(NOISE_ALPHA);
        mRim.setStyle(Paint.Style.STROKE);
        mRim.setStrokeWidth(mDensity);
        if (live) {
            ColorMatrix saturate = new ColorMatrix();
            saturate.setSaturation(SATURATION);
            // a message pill: frosted as heavily as the app's (SheetGlass), the video only colour under it
            float blur = (tint != 0 ? PILL_BLUR_DP : page ? PAGE_BLUR_DP : BLUR_DP) * mDensity;
            mNode.setRenderEffect(RenderEffect.createBlurEffect(blur, blur,
                    RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturate)), Shader.TileMode.CLAMP));
            mNode.setClipToOutline(true);
            // re-sample when the button moves over the video (a rotation re-centres the transport)
            // ...and when the source starts or stops sampling (HDR output)
            host.getViewTreeObserver().addOnPreDrawListener(() -> {
                if (host.isShown() && (mSampled != mSource.sampling || moved())) {
                    invalidateSelf();
                }
                return true;
            });
        }
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        mShape.set(bounds.left + mInset, bounds.top + mInset, bounds.right - mInset, bounds.bottom - mInset);
        if (mTintColor != 0) {
            // a message pill: the app message pill's flat hairline (SheetGlass), not the buttons' light
            mRim.setColor(mTintColor == LIGHT_TINT ? 0x1A000000 // a light page pill: a dark hairline
                    : androidx.core.content.ContextCompat.getColor(mHost.getContext(), com.liskovsoft.smartyoutubetv2.tv.R.color.meetube_toast_rim));
            mRecordedX = Integer.MIN_VALUE;
            return;
        }
        // light from above, a faint bounce at the bottom (GlassView's rim without runtime shaders)
        mRim.setShader(new LinearGradient(0, mShape.top, 0, mShape.bottom,
                new int[] {0x66FFFFFF, 0x14FFFFFF, 0x0AFFFFFF, 0x2EFFFFFF},
                new float[] {0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        mRecordedX = Integer.MIN_VALUE;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (mShape.isEmpty()) {
            return;
        }
        float r = mCorner >= 0 ? mCorner : Math.min(mShape.width(), mShape.height()) / 2f;
        mSampled = mSource != null && mSource.sampling && !BatterySaver.lite(); // MEETUBE(issue #93)
        boolean live = mNode != null && !mPaused && mSampled && canvas.isHardwareAccelerated()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
        mTint.setColor(live || mSource == null || mPaused || !mSampled
                ? (mTintColor != 0 ? mTintColor : mPage ? PAGE_TINT : TINT) : FALLBACK_TINT);
        if (live) {
            moved();
            mRecordedX = mLoc[0] - mSourceLoc[0];
            mRecordedY = mLoc[1] - mSourceLoc[1];
            int w = Math.round(mShape.width());
            int h = Math.round(mShape.height());
            mNode.setPosition(0, 0, w, h);
            Outline outline = new Outline();
            outline.setRoundRect(0, 0, w, h, r);
            mNode.setOutline(outline);
            Canvas recording = mNode.beginRecording();
            recording.translate(-mRecordedX, -mRecordedY);
            // MEETUBE(issue #250): the source's own ground first, as GlassView does: text on a bare
            // background blurs to near-transparent and the sharp page showed through the pill.
            Drawable ground = mSource.ground();
            if (ground != null) {
                ground.draw(recording);
            }
            recording.drawRenderNode(mSource.node);
            mNode.endRecording();
            int save = canvas.save();
            canvas.translate(mShape.left, mShape.top);
            canvas.drawRenderNode(mNode);
            canvas.restoreToCount(save);
        }
        canvas.drawRoundRect(mShape, r, r, mTint);
        if (mTintColor != 0) {
            canvas.drawRoundRect(mShape, r, r, mRim); // a message pill: as the app's, Liquid glass or not
        } else if (mLiquid) {
            canvas.drawRoundRect(mShape, r, r, mNoise);
            canvas.drawRoundRect(mShape, r, r, mRim);
        }
    }

    /** Refreshes where the glass sits on the source; true when that differs from the last recording. */
    private boolean moved() {
        mHost.getLocationInWindow(mLoc);
        mSource.getLocationInWindow(mSourceLoc);
        mLoc[0] += Math.round(mShape.left);
        mLoc[1] += Math.round(mShape.top);
        return mLoc[0] - mSourceLoc[0] != mRecordedX || mLoc[1] - mSourceLoc[1] != mRecordedY;
    }

    @Override
    public void setAlpha(int alpha) {
        // the host's own alpha fades it (the controls' show / hide)
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    /**
     * MEETUBE(minimal buttons): the soft dark halo around a bare icon, YouTube's look, as one cached
     * bitmap: the icon's shape blurred 3dp, drawn in 60% black. Rebuilt when the icon, its size or its
     * level changes, and every frame while an animated icon (play / pause morph) runs.
     */
    private static final class Halo extends Drawable {
        private final android.widget.ImageView mIcon;
        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final int[] mOffset = new int[2];
        @Nullable private android.graphics.Bitmap mShadow;
        @Nullable private Drawable mFor;
        private int mForLevel;
        private int mForW;
        private int mForH;

        Halo(android.widget.ImageView icon) {
            mIcon = icon;
            mPaint.setColor(0x99000000);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Drawable icon = mIcon.getDrawable();
            int w = mIcon.getWidth();
            int h = mIcon.getHeight();
            if (icon == null || w <= 0 || h <= 0) {
                return;
            }
            boolean running = icon instanceof android.graphics.drawable.Animatable
                    && ((android.graphics.drawable.Animatable) icon).isRunning();
            if (mShadow == null || running || icon != mFor || icon.getLevel() != mForLevel || w != mForW || h != mForH) {
                build(icon, w, h);
            }
            if (mShadow != null) {
                canvas.drawBitmap(mShadow, mOffset[0], mOffset[1], mPaint);
            }
        }

        private void build(Drawable icon, int w, int h) {
            mFor = icon;
            mForLevel = icon.getLevel();
            mForW = w;
            mForH = h;
            android.graphics.Bitmap shape;
            try {
                shape = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
            } catch (RuntimeException | OutOfMemoryError e) {
                mShadow = null;
                return;
            }
            Canvas c = new Canvas(shape);
            c.translate(mIcon.getPaddingLeft(), mIcon.getPaddingTop());
            if (mIcon.getImageMatrix() != null) {
                c.concat(mIcon.getImageMatrix());
            }
            icon.draw(c);
            float blur = 3 * mIcon.getResources().getDisplayMetrics().density;
            Paint soft = new Paint();
            soft.setMaskFilter(new android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL));
            // an alpha mask, drawn in the paint's colour; the old one is left to the GC, as the
            // last frame's display list may still hold it
            mShadow = shape.extractAlpha(soft, mOffset);
            shape.recycle();
        }

        @Override
        public void setAlpha(int alpha) {
            mPaint.setAlpha(alpha * 0x99 / 255);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
