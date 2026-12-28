package com.newtube.mobile.ui.common;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.BlurMaskFilter;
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
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.Random;

/**
 * MEETUBE(glass): iOS-style liquid glass over a {@link GlassSource}: a floating bar
 * drawn with plain RenderNodes, with these numbers:
 *
 * <ol>
 *   <li>API 31+: the source's live RenderNode, saturated 1.5x and lightly blurred (8dp), so what
 *       is under the glass stays readable and the lens below visibly bends it;</li>
 *   <li>API 33+: Kyant's backdrop lens - a circle-profile refraction 24dp deep along the rim with
 *       a depth bulge and seven-band chromatic dispersion;</li>
 *   <li>a #121212 tint at 40%, fine grain, and the specular rim: white at 50%, additive, lit along
 *       a 45 degree normal.</li>
 * </ol>
 *
 * Below API 31 there is nothing to sample, so the glass falls back to a near-opaque tint.
 * Children draw on top, unrefracted. Wire it with {@link #setSource}.
 */
public class GlassView extends FrameLayout {
    private static final float BLUR_DP = 8f;
    /** How far past an edge {@link #setBlurReach} looks: the blur's whole kernel. */
    public static final float BLUR_REACH_DP = 2 * BLUR_DP;
    private static final float SATURATION = 1.5f;
    private static final float REFRACTION_HEIGHT_DP = 24f;
    private static final float REFRACTION_AMOUNT_DP = 24f;
    private static final float HIGHLIGHT_ANGLE = 45f;
    private static final int NOISE_ALPHA = 10; // ~4% grain
    private static final int FALLBACK_ALPHA = 0xEB;

    /*
     * The two shaders below are Kyant's backdrop (github.com/Kyant0/backdrop v2.0.0,
     * Copyright 2025 Kyant, Apache License 2.0); see THIRD_PARTY_NOTICES.
     */
    private static final String ROUNDED_RECT_SDF =
            "float sdRoundedRect(float2 coord, float2 halfSize, float radius) {\n"
            + "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n"
            + "    float outside = length(max(cornerCoord, 0.0)) - radius;\n"
            + "    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);\n"
            + "    return outside + inside;\n"
            + "}\n"
            + "float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {\n"
            + "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n"
            + "    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {\n"
            + "        return sign(coord) * normalize(max(cornerCoord, 0.0));\n"
            + "    } else {\n"
            + "        float gradX = step(cornerCoord.y, cornerCoord.x);\n"
            + "        return sign(coord) * float2(gradX, 1.0 - gradX);\n"
            + "    }\n"
            + "}\n";

    static final String REFRACTION_AGSL =
            "uniform shader content;\n"
            + "uniform float2 size;\n"
            + "uniform float radius;\n"
            + "uniform float refractionHeight;\n"
            + "uniform float refractionAmount;\n"
            + "uniform float depthEffect;\n"
            + "uniform float chromaticAberration;\n"
            + ROUNDED_RECT_SDF
            + "float circleMap(float x) {\n"
            + "    return 1.0 - sqrt(1.0 - x * x);\n"
            + "}\n"
            + "half4 main(float2 coord) {\n"
            + "    float2 halfSize = size * 0.5;\n"
            + "    float2 centeredCoord = coord - halfSize;\n"
            + "    float sd = sdRoundedRect(centeredCoord, halfSize, radius);\n"
            + "    if (-sd >= refractionHeight) {\n"
            + "        return content.eval(coord);\n"
            + "    }\n"
            + "    sd = min(sd, 0.0);\n"
            + "    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;\n"
            + "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n"
            + "    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius)"
            + " + depthEffect * normalize(centeredCoord));\n"
            + "    float2 refractedCoord = coord + d * grad;\n"
            + "    float dispersionIntensity = chromaticAberration"
            + " * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));\n"
            + "    float2 dispersedCoord = d * grad * dispersionIntensity;\n"
            + "    half4 color = half4(0.0);\n"
            + "    half4 red = content.eval(refractedCoord + dispersedCoord);\n"
            + "    color.r += red.r / 3.5;\n"
            + "    color.a += red.a / 7.0;\n"
            + "    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));\n"
            + "    color.r += orange.r / 3.5;\n"
            + "    color.g += orange.g / 7.0;\n"
            + "    color.a += orange.a / 7.0;\n"
            + "    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));\n"
            + "    color.r += yellow.r / 3.5;\n"
            + "    color.g += yellow.g / 3.5;\n"
            + "    color.a += yellow.a / 7.0;\n"
            + "    half4 green = content.eval(refractedCoord);\n"
            + "    color.g += green.g / 3.5;\n"
            + "    color.a += green.a / 7.0;\n"
            + "    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));\n"
            + "    color.g += cyan.g / 3.5;\n"
            + "    color.b += cyan.b / 3.0;\n"
            + "    color.a += cyan.a / 7.0;\n"
            + "    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));\n"
            + "    color.b += blue.b / 3.0;\n"
            + "    color.a += blue.a / 7.0;\n"
            + "    half4 purple = content.eval(refractedCoord - dispersedCoord);\n"
            + "    color.r += purple.r / 7.0;\n"
            + "    color.b += purple.b / 3.0;\n"
            + "    color.a += purple.a / 7.0;\n"
            + "    return color;\n"
            + "}\n";

    private static final String HIGHLIGHT_AGSL =
            "uniform float2 size;\n"
            + "uniform float radius;\n"
            + "layout(color) uniform half4 color;\n"
            + "uniform float angle;\n"
            + "uniform float falloff;\n"
            + ROUNDED_RECT_SDF
            + "half4 main(float2 coord) {\n"
            + "    float2 halfSize = size * 0.5;\n"
            + "    float2 centeredCoord = coord - halfSize;\n"
            + "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n"
            + "    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);\n"
            + "    float2 normal = float2(cos(angle), sin(angle));\n"
            + "    float d = dot(grad, normal);\n"
            + "    float intensity = pow(abs(d), falloff);\n"
            + "    return color * intensity;\n"
            + "}\n";

    private static Bitmap sNoise;

    private float mCorner;
    /** The corner and Liquid as the layout set them, before {@link #setShape}. */
    private final float mBaseCorner;
    private final boolean mBaseLiquid;
    private int mTint;
    /** Liquid: lens and specular rim (floating pills). Off: a flat frosted bar (top bar). */
    private boolean mLiquid;
    /** MEETUBE(nav style): false drops the edge highlight (Glassy glass has no outline). */
    private boolean mRimOn = true;
    /** MEETUBE(search fab): false draws no glass and casts no shadow; the children still draw. */
    private boolean mGlassShown = true;
    private boolean mAppGlassEnabled = true;
    private boolean mMusicGlassScope;
    private final float mDensity;
    private final Paint mTintPaint = new Paint();
    private final Paint mNoisePaint = new Paint();
    private final Paint mRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRimRect = new RectF();
    private final int[] mLoc = new int[2];
    private final int[] mSourceLoc = new int[2];
    private int mRecordedX = Integer.MIN_VALUE;
    private int mRecordedY = Integer.MIN_VALUE;
    private int mEffectW;
    private int mEffectH;
    private int mReachTop;
    private int mReachBottom;

    @Nullable private GlassSource mSource;
    /** Sits on glass already (glassOnGlass): its tint is drawn as given, see-through. */
    private boolean mOnGlass;
    private float mBlurDp = BLUR_DP;
    private int mScale = 1;
    /** The widest it grows (glassMaxWidth), 0: no limit. */
    private final int mMaxWidth;
    /** A top bar on a low-end phone: the near-opaque tint, never the live blur (re-blurring the page each frame). */
    private boolean mTintOnly;
    /** The frost fades out over this much of the bottom (glassFadeBottom), 0: a hard edge. */
    private int mFadeBottom;
    private final Paint mFadePaint = new Paint();
    @Nullable private RenderNode mNode;
    /** RuntimeShaders (API 33+), kept as Object so older phones never resolve the class. */
    @Nullable private Object mLens;
    @Nullable private Object mHighlight;

    private final ViewTreeObserver.OnPreDrawListener mTrackPosition = () -> {
        // Only a live frost records its offset. A tint (Battery saving, Android 11 and older, glass
        // hidden) never does, so hasMoved() stayed true and this redrew the screen every frame, idle.
        if (canBeLive() && hasMoved()) {
            invalidate(); // re-record at the new offset
        }
        return true;
    };

    /**
     * MEETUBE(nav style): the blur's layer is only redrawn when this node is dirty, so a page that
     * scrolled under a still bar showed a frost a few frames old (plain on the clear Glassy tint, as
     * a smear trailing the page). Any scroll in the window re-records it.
     */
    private final ViewTreeObserver.OnScrollChangedListener mTrackScroll = () -> {
        if (canBeLive()) {
            invalidate();
        }
    };

    public GlassView(@NonNull Context context) {
        this(context, null);
    }

    public GlassView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.GlassView);
        mCorner = a.getDimension(R.styleable.GlassView_glassCornerRadius, 24 * mDensity);
        mTint = a.getColor(R.styleable.GlassView_glassTint, 0x66121212);
        mLiquid = a.getBoolean(R.styleable.GlassView_glassLiquid, true) && Glass.isLiquid(context);
        mBaseCorner = mCorner;
        mBaseLiquid = mLiquid;
        mOnGlass = a.getBoolean(R.styleable.GlassView_glassOnGlass, false);
        mMaxWidth = a.getDimensionPixelSize(R.styleable.GlassView_glassMaxWidth, 0);
        mFadeBottom = a.getDimensionPixelSize(R.styleable.GlassView_glassFadeBottom, 0);
        mTintOnly = a.getBoolean(R.styleable.GlassView_glassTopBar, false) && NavLens.lowEnd(context);
        a.recycle();
        mFadePaint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));

        setWillNotDraw(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius(view.getWidth(), view.getHeight()));
                outline.setAlpha(isGlassVisible() ? 1f : 0f); // no shadow without the glass
            }
        });
        setClipToOutline(true);

        mNoisePaint.setShader(new BitmapShader(noise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        mNoisePaint.setAlpha(NOISE_ALPHA);
        setUpRim(mRimPaint, mDensity);
    }

    /** Kyant's Highlight.Default: a 0.5dp line (stroked 1dp across the edge), softened by 0.25dp. */
    private static void setUpRim(Paint paint, float density) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setMaskFilter(new BlurMaskFilter(0.25f * density, BlurMaskFilter.Blur.NORMAL));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            paint.setBlendMode(BlendMode.PLUS);
        }
    }

    /** The light rim catching the corners, for its {@code w} x {@code h} rounded rect. */
    private static Shader rimShader(int w, int h, float radius) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return highlight(w, h, radius);
        }
        // No runtime shaders: light from above, a faint bounce at the bottom.
        return new LinearGradient(0, 0, 0, h,
                new int[] {0x66FFFFFF, 0x14FFFFFF, 0x0AFFFFFF, 0x2EFFFFFF},
                new float[] {0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP);
    }

    /**
     * MEETUBE(live chat, issue #32): this glass's specular rim alone, as a foreground for a rounded
     * card that is not a GlassView (the landscape chat and comments cards).
     */
    public static Drawable rim(float cornerPx, float density) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        setUpRim(paint, density);
        RectF rect = new RectF();
        return new Drawable() {
            @Override
            protected void onBoundsChange(@NonNull Rect bounds) {
                rect.set(bounds);
                paint.setShader(bounds.isEmpty() ? null
                        : rimShader(bounds.width(), bounds.height(), Math.min(cornerPx, Math.min(bounds.width(), bounds.height()) / 2f)));
            }

            @Override
            public void draw(@NonNull Canvas canvas) {
                if (paint.getShader() != null) {
                    canvas.drawRoundRect(rect, cornerPx, cornerPx, paint);
                }
            }

            @Override
            public void setAlpha(int alpha) {
                paint.setAlpha(alpha);
            }

            @Override
            public void setColorFilter(@Nullable ColorFilter filter) {
                paint.setColorFilter(filter);
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /**
     * Flat glass only (the lens is laid out on the view's own size): also blur this much of the page
     * past the top / bottom edge. A blur clamps at its edge, so two bars that touch (the channel
     * page's top bar and pinned tabs) met in a line; reaching into each other they blur alike.
     */
    /**
     * MEETUBE(youtube mode): no glass of its own - its content alone, on whatever is under it (the
     * top bar's brand and buttons sit straight on the bar's frost). Call before {@link #setSource}.
     */
    /** The colour laid over the frost (its alpha is how strong), e.g. a song cover's accent. */
    public void setTint(int tint) {
        mTint = tint;
        invalidate();
    }

    public int getTint() {
        return mTint;
    }

    /**
     * MEETUBE(nav style): a new corner ({@code cornerPx}, NaN: the layout's) and lens and rim on or
     * off ({@code liquid} false: a flat frost; true: as the layout and Liquid glass say).
     */
    public void setShape(float cornerPx, boolean liquid) {
        float corner = Float.isNaN(cornerPx) ? mBaseCorner : cornerPx;
        boolean live = liquid && mBaseLiquid;
        if (corner == mCorner && live == mLiquid) {
            return;
        }
        mCorner = corner;
        mLiquid = live;
        mEffectW = -1; // the lens is laid out on the corner: rebuilt on the next draw
        invalidateOutline();
        if (getWidth() > 0) {
            onSizeChanged(getWidth(), getHeight(), getWidth(), getHeight()); // the rim's corner
        }
        invalidate();
    }

    /** MEETUBE(nav style): the edge highlight on or off; the frost and lens stay. */
    public void setRim(boolean on) {
        if (mRimOn != on) {
            mRimOn = on;
            invalidate();
        }
    }

    /**
     * MEETUBE(search fab): the glass itself (frost, tint, rim, shadow) on or off, the children kept, so
     * another glass can stand in for it (the Search bubble morphing into the bar) with one outline.
     */
    public void setGlassShown(boolean shown) {
        if (mGlassShown != shown) {
            mGlassShown = shown;
            invalidateOutline();
            invalidate();
        }
    }

    public void setAppGlassEnabled(boolean enabled) {
        if (mAppGlassEnabled != enabled) {
            mAppGlassEnabled = enabled;
            invalidateOutline();
            invalidate();
        }
    }

    private boolean isGlassVisible() {
        return mGlassShown && mAppGlassEnabled;
    }

    public void setPlain() {
        mTint = 0;
        mLiquid = false;
        mOnGlass = true; // the tint as given, transparent, never the opaque no-backdrop fill
        setElevation(0f);
        setClipToOutline(false);
        invalidate();
    }

    /**
     * MEETUBE(shorts nav): the tint as given over what is behind it, never a live blur. The Shorts
     * bar on a mid-range phone: re-blurring the moving short under it cost frames on every swipe.
     */
    public void setSeeThrough() {
        mTintOnly = true;
        mOnGlass = true;
        invalidate();
    }

    /** A hard bottom edge (or a fade of {@code px}) in place of glassFadeBottom. */
    public void setFadeBottom(int px) {
        if (px == mFadeBottom) return;
        mFadeBottom = px;
        int h = getHeight();
        if (px > 0 && h > 0) { // already laid out: the gradient now, not at the next size change
            mFadePaint.setShader(new LinearGradient(0, h - px, 0, h, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
        }
        invalidate();
    }

    /** MEETUBE(shorts): the frost fades in down the whole view, clear at its top (a gradient blur). */
    public void setFadeUp() {
        mFadeUp = true;
        mEffectW = -1;
        mFadeBottom = Math.max(1, getHeight());
        if (getHeight() > 0) {
            mFadePaint.setShader(fadeUp(getHeight()));
        }
        invalidate();
    }

    private boolean mFadeUp;

    /** Clear at the top, fully frosted at the foot. */
    private static Shader fadeUp(int h) {
        return new LinearGradient(0, 0, 0, h, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
    }

    /**
     * MEETUBE(shorts jank): blurs the backdrop at 1/{@code scale} size and draws it back up. A wide
     * blur over moving video (the Shorts foot) re-blurs every frame; at full size it was half of
     * a swipe's janky frames. A plain frost only: the lens refracts by the pixel.
     */
    public void setDownscale(int scale) {
        mScale = Math.max(1, scale);
        mEffectW = -1;
        invalidate();
    }

    /** MEETUBE(stats): a heavier frost than the default, for a card that sits on glass already. */
    public void setBlur(float dp) {
        if (dp == mBlurDp) return;
        mBlurDp = dp;
        mEffectW = -1; // rebuild the effect on the next draw
        invalidate();
    }

    public void setBlurReach(int topPx, int bottomPx) {
        if (topPx != mReachTop || bottomPx != mReachBottom) {
            mReachTop = topPx;
            mReachBottom = bottomPx;
            mEffectW = -1;
            invalidate();
        }
    }

    /** The page this glass frosts; it must not contain this view. */
    public void setSource(@Nullable GlassSource source) {
        mSource = source;
        if (source != null && source.node != null && mNode == null) {
            mNode = new RenderNode("MeeTube glass");
        }
        mRecordedX = Integer.MIN_VALUE;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (mMaxWidth > 0 && MeasureSpec.getSize(widthMeasureSpec) > mMaxWidth) {
            widthMeasureSpec = MeasureSpec.makeMeasureSpec(mMaxWidth, MeasureSpec.getMode(widthMeasureSpec));
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mMusicGlassScope = Glass.isMusicSurface(this);
        setAppGlassEnabled(Glass.isAppGlassEnabled(getContext(), mMusicGlassScope));
        getViewTreeObserver().addOnPreDrawListener(mTrackPosition);
        getViewTreeObserver().addOnScrollChangedListener(mTrackScroll);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(mTrackPosition);
        getViewTreeObserver().removeOnScrollChangedListener(mTrackScroll);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mRimRect.set(0, 0, w, h);
        // MEETUNE(fold): the mini pill and its two circles resize every frame while the bar folds;
        // compiling a fresh AGSL shader per frame (rim and lens) stuttered. One each, new uniforms.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (mHighlight == null) mHighlight = highlight(w, h, radius(w, h));
            else setHighlight((RuntimeShader) mHighlight, w, h, radius(w, h));
            mRimPaint.setShader((Shader) mHighlight);
        } else {
            mRimPaint.setShader(rimShader(w, h, radius(w, h)));
        }
        if (mFadeUp) {
            mFadeBottom = h;
            mFadePaint.setShader(fadeUp(h));
        } else if (mFadeBottom > 0) {
            mFadePaint.setShader(new LinearGradient(0, h - mFadeBottom, 0, h,
                    0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        setAppGlassEnabled(Glass.isAppGlassEnabled(getContext(), mMusicGlassScope));
        if (!isGlassVisible() || frostAlpha == 0) {
            super.onDraw(canvas);
            return;
        }
        int veiled = frostAlpha < 255 ? canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), frostAlpha) : -1;
        boolean live = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && mNode != null && mSource != null
                && !BatterySaver.lite() && !mTintOnly // MEETUBE(issue #93): the tint alone
                && mSource.node != null && canvas.isHardwareAccelerated() && getWidth() > 0 && getHeight() > 0;
        // The frost (not the bar's children) in a layer, so its bottom can be faded out below.
        int faded = mFadeBottom > 0 && !(live && fadesInNode()) ? canvas.saveLayer(0, 0, getWidth(), getHeight(), null) : -1;
        if (live) {
            drawBackdrop(canvas);
            mTintPaint.setColor(mTint);
        } else if (mOnGlass) {
            mTintPaint.setColor(mTint);
        } else {
            mTintPaint.setColor((mTint & 0x00FFFFFF) | (FALLBACK_ALPHA << 24));
        }
        canvas.drawRect(0, 0, getWidth(), getHeight(), mTintPaint);
        if (mLiquid) {
            // MEETUBE(amoled): only the floating glass is grainy - the flat top bar stays true black.
            canvas.drawRect(0, 0, getWidth(), getHeight(), mNoisePaint);
            if (mRimOn) {
                float r = radius(getWidth(), getHeight());
                canvas.drawRoundRect(mRimRect, r, r, mRimPaint);
            }
        }
        if (faded >= 0) {
            canvas.drawRect(0, getHeight() - mFadeBottom, getWidth(), getHeight(), mFadePaint);
            canvas.restoreToCount(faded);
        }
        if (veiled >= 0) {
            canvas.restoreToCount(veiled);
        }
        super.onDraw(canvas);
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private void drawBackdrop(Canvas canvas) {
        RenderNode node = mNode;
        hasMoved();
        mRecordedX = mLoc[0] - mSourceLoc[0];
        mRecordedY = mLoc[1] - mSourceLoc[1];
        int w = getWidth();
        int h = getHeight();
        int s = mLiquid ? 1 : mScale;
        node.setPosition(0, 0, (w + s - 1) / s, (h + mReachTop + mReachBottom + s - 1) / s);
        if (w != mEffectW || h != mEffectH) {
            mEffectW = w;
            mEffectH = h;
            node.setRenderEffect(effect(w, h));
        }
        Canvas recording = node.beginRecording();
        recording.scale(1f / s, 1f / s);
        recording.translate(-mRecordedX, -mRecordedY + mReachTop);
        // The source's own (opaque) background first: its node holds only the children, and text
        // on a bare background would blur to near-transparent and let the sharp page show through.
        android.graphics.drawable.Drawable ground = mSource.ground();
        if (ground != null) {
            ground.draw(recording);
        }
        recording.drawRenderNode(mSource.node);
        node.endRecording();
        int saved = canvas.save();
        canvas.translate(0, -mReachTop);
        canvas.scale(s, s);
        canvas.drawRenderNode(node);
        canvas.restoreToCount(saved);
    }

    /** Saturate, blur, then (API 33+) refract the blurred backdrop. */
    @RequiresApi(api = Build.VERSION_CODES.S)
    private RenderEffect effect(int w, int h) {
        float blur = mBlurDp * mDensity / (mLiquid ? 1 : mScale);
        ColorMatrix saturate = new ColorMatrix();
        saturate.setSaturation(SATURATION);
        RenderEffect frost = RenderEffect.createBlurEffect(blur, blur,
                RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturate)), Shader.TileMode.CLAMP);
        if (fadesInNode()) {
            // the fade inside the small layer: a full-size saveLayer for it cost as much as the blur
            float top = mReachTop / (float) mScale;
            Shader fade = new LinearGradient(0, top, 0, top + h / (float) mScale,
                    0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
            return RenderEffect.createBlendModeEffect(frost, RenderEffect.createShaderEffect(fade),
                    android.graphics.BlendMode.DST_IN);
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !mLiquid) {
            return frost;
        }
        if (mLens == null) mLens = new RuntimeShader(REFRACTION_AGSL); // MEETUNE(fold): compiled once
        RuntimeShader lens = (RuntimeShader) mLens;
        lens.setFloatUniform("size", w, h);
        lens.setFloatUniform("radius", radius(w, h));
        lens.setFloatUniform("refractionHeight", REFRACTION_HEIGHT_DP * mDensity);
        lens.setFloatUniform("refractionAmount", -REFRACTION_AMOUNT_DP * mDensity);
        lens.setFloatUniform("depthEffect", 1f);
        lens.setFloatUniform("chromaticAberration", 1f);
        return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(lens, "content"), frost);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static Shader highlight(int w, int h, float radius) {
        RuntimeShader shader = new RuntimeShader(HIGHLIGHT_AGSL);
        shader.setColorUniform("color", 0x80FFFFFF);
        shader.setFloatUniform("angle", (float) Math.toRadians(HIGHLIGHT_ANGLE));
        shader.setFloatUniform("falloff", 1f);
        setHighlight(shader, w, h, radius);
        return shader;
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static void setHighlight(RuntimeShader shader, int w, int h, float radius) {
        shader.setFloatUniform("size", w, h);
        shader.setFloatUniform("radius", radius);
    }

    private float radius(int w, int h) {
        return Math.min(mCorner, Math.min(w, h) / 2f);
    }

    /**
     * MEETUBE(nav style): the page this glass frosts, sharp, in this view's coordinates; NavLens
     * draws it where its lens swells past the bar's ends. False before the first live frame.
     */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    boolean drawPage(Canvas canvas) {
        if (!isGlassVisible() || mSource == null || mSource.node == null || mRecordedX == Integer.MIN_VALUE) {
            return false;
        }
        canvas.save();
        canvas.translate(-mRecordedX, -mRecordedY);
        android.graphics.drawable.Drawable ground = mSource.ground();
        if (ground != null) {
            ground.draw(canvas);
        }
        canvas.drawRenderNode(mSource.node);
        canvas.restore();
        return true;
    }

    /** MEETUBE(nav style): how much of the frost a re-draw shows, 0..255; NavLens sets it around its copy of the bar. */
    int frostAlpha = 255;

    /** The corner as drawn, at the current size (NavLens clips the bar it re-draws to it). */
    float corner() {
        return radius(getWidth(), getHeight());
    }

    /** A downscaled clear fade-up frost (the Shorts foot): its layer fades itself, no saveLayer. */
    private boolean fadesInNode() {
        return mScale > 1 && mFadeUp && !mLiquid && mOnGlass && (mTint >>> 24) == 0;
    }

    /** What onDraw needs for the live frost, short of the canvas: a tint alone needs no redraw on a move. */
    private boolean canBeLive() {
        return isGlassVisible() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && mNode != null
                && mSource != null && mSource.node != null && !BatterySaver.lite() && !mTintOnly;
    }

    /** Refreshes the on-screen offsets; true when they differ from the last recording. */
    private boolean hasMoved() {
        if (mSource == null) {
            return false;
        }
        getLocationInWindow(mLoc);
        mSource.getLocationInWindow(mSourceLoc);
        return mLoc[0] - mSourceLoc[0] != mRecordedX || mLoc[1] - mSourceLoc[1] != mRecordedY;
    }

    public static Bitmap noise() {
        if (sNoise == null) {
            int size = 96;
            int[] px = new int[size * size];
            Random random = new Random(7);
            for (int i = 0; i < px.length; i++) {
                int v = random.nextInt(256);
                px[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
            sNoise = Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
        }
        return sNoise;
    }
}
