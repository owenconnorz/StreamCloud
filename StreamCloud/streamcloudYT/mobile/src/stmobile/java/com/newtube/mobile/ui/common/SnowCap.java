package com.newtube.mobile.ui.common;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;

/**
 * MEETUBE(issue #471): with the snow effect on, a little snow settled on the brand pill's top,
 * MeeTube's and MeeTune's. The pill clips to its outline, so the cap lives in its parent's overlay
 * and copies the pill every frame: place, scale, alpha, and Stretch's animation matrix.
 */
public final class SnowCap extends View implements ViewTreeObserver.OnPreDrawListener {
    /** Room above and below the pill's top for the drift and its soft shadow. */
    private static final float RISE_DP = 9f;
    private static final float DEPTH_DP = 9f;

    private final View mPill;
    private final float mDp;
    private final Paint mBitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint mShade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mMatrix = new Matrix();
    private Bitmap mSnow;
    private boolean mSnowing;
    private boolean mLight;
    private int mPillW;
    private int mPillH;

    private SnowCap(@NonNull View pill) {
        super(pill.getContext());
        mPill = pill;
        mDp = getResources().getDisplayMetrics().density;
        setVisibility(GONE);
    }

    /** Puts a cap on {@code pill}; it shows only while {@link #setSnowing} says so. */
    @NonNull
    public static SnowCap install(@NonNull View pill) {
        SnowCap cap = new SnowCap(pill);
        ((ViewGroup) pill.getParent()).getOverlay().add(cap);
        pill.getViewTreeObserver().addOnPreDrawListener(cap);
        return cap;
    }

    public void setSnowing(boolean snowing) {
        boolean light = ThemeMode.isLight(getContext());
        if (snowing == mSnowing && light == mLight) return;
        mSnowing = snowing;
        mLight = light;
        mShade.setColor(light ? 0x2E4A6A8C : 0x59000000);
        mEdge.setColor(light ? 0x408FA8C2 : 0);
        mPillW = 0; // shape and gradient again
        onPreDraw();
    }

    @Override
    public boolean onPreDraw() {
        boolean shown = mSnowing && mPill.getVisibility() == VISIBLE && mPill.getWidth() > 0;
        setVisibility(shown ? VISIBLE : GONE);
        if (!shown) return true;
        int rise = Math.round(RISE_DP * mDp);
        int left = mPill.getLeft();
        int top = mPill.getTop() - rise;
        int w = mPill.getWidth();
        int h = rise + Math.round(DEPTH_DP * mDp);
        if (getLeft() != left || getTop() != top || getWidth() != w || getHeight() != h) {
            layout(left, top, left + w, top + h);
        }
        if (w != mPillW || mPill.getHeight() != mPillH) {
            mPillW = w;
            mPillH = mPill.getHeight();
            shape(rise);
        }
        setAlpha(mPill.getAlpha());
        setScaleX(mPill.getScaleX());
        setScaleY(mPill.getScaleY());
        setPivotX(mPill.getPivotX());
        setPivotY(mPill.getPivotY() + rise);
        setTranslationX(mPill.getTranslationX());
        setTranslationY(mPill.getTranslationY());
        if (Build.VERSION.SDK_INT >= 29) {
            Matrix pill = mPill.getAnimationMatrix();
            if (pill == null) {
                if (getAnimationMatrix() != null) setAnimationMatrix(null);
            } else { // Stretch's move, in the cap's corner (as Stretch does for its followers)
                mMatrix.set(pill);
                mMatrix.preTranslate(0, -rise);
                mMatrix.postTranslate(0, rise);
                setAnimationMatrix(mMatrix);
            }
        }
        return true;
    }

    /**
     * MEETUBE(issue #471): Trace the rim first, then come back over one uneven drift.
     * Work in dp from the left end of the flat rim. Both edges meet tangent to the glass
     * at each tip, where the radius points 0.6 across and 0.8 up.
     */
    private void shape(float rise) {
        float r = Math.min(mPillH, mPillW) / (2f * mDp);
        float span = mPillW / mDp - 2f * r;
        Path snow = new Path();
        snow.moveTo(-0.6f * r, 0.2f * r);
        snow.cubicTo(-0.4f * r, 0.05f * r, -0.2f * r, 1.7f, 0, 1.7f);
        snow.cubicTo(0.19f * span, 1.7f, 0.22f * span, 1.3f, 0.3f * span, 2f);
        snow.cubicTo(0.39f * span, 2.95f, 0.36f * span, 1.65f, 0.55f * span, 1.65f);
        snow.cubicTo(0.68f * span, 1.65f, 0.69f * span, 2.25f, 0.75f * span, 2.25f);
        snow.cubicTo(0.83f * span, 2.25f, 0.88f * span, 1.5f, span, 1.5f);
        snow.cubicTo(span + 0.2f * r, 1.5f, span + 0.4f * r, 0.05f * r, span + 0.6f * r, 0.2f * r);

        // Keep the lower curve for shading, including the two shallow overhangs.
        Path underside = new Path(snow);
        underside.lineTo(span + r, DEPTH_DP);
        underside.lineTo(-r, DEPTH_DP);
        underside.close();

        snow.cubicTo(span + 0.4f * r, 0.05f * r, span + 0.2f * r, -1.3f, span, -2.2f);
        snow.cubicTo(span - 0.2f * r, -3.1f, 0.94f * span, -4.6f, 0.85f * span, -4.6f);
        snow.cubicTo(0.79f * span, -4.6f, 0.76f * span, -3.15f, 0.7f * span, -4.05f);
        snow.cubicTo(0.64f * span, -4.95f, 0.62f * span, -5.95f, 0.55f * span, -5.55f);
        snow.cubicTo(0.48f * span, -5.15f, 0.47f * span, -7.25f, 0.37f * span, -7.25f);
        snow.cubicTo(0.27f * span, -7.25f, 0.25f * span, -4.2f, 0.18f * span, -4.85f);
        snow.cubicTo(0.11f * span, -5.5f, 0.2f * r, -3.7f, 0, -2.7f);
        snow.cubicTo(-0.2f * r, -1.7f, -0.4f * r, 0.05f * r, -0.6f * r, 0.2f * r);
        snow.close();

        // Bake the soft edges on a software canvas. The overlay already has the pill's pixel size.
        mSnow = Bitmap.createBitmap(mPillW, getHeight(), Bitmap.Config.ARGB_8888);
        mSnow.setDensity(Bitmap.DENSITY_NONE);
        Canvas canvas = new Canvas(mSnow);
        canvas.translate(r * mDp, rise);
        canvas.scale(mDp, mDp);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(0, -6f, 0, 2f, 0xFFFFFFFF,
                mLight ? 0xFFE7F1F9 : 0xFFF2F7FC, Shader.TileMode.CLAMP));
        canvas.drawPath(snow, fill);

        // Let the cool shade fade up from the rim, confined to the snow.
        fill.setShader(null);
        fill.setColor(mLight ? 0x9091ADC8 : 0x88A1B9D0);
        fill.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        fill.setMaskFilter(new BlurMaskFilter(2.6f, BlurMaskFilter.Blur.NORMAL));
        canvas.drawPath(underside, fill);

        // A little blue haze separates the crest from a white page. The contact shadow sits lower.
        PorterDuffXfermode behind = new PorterDuffXfermode(PorterDuff.Mode.DST_OVER);
        BlurMaskFilter blur = new BlurMaskFilter(1.3f, BlurMaskFilter.Blur.NORMAL);
        if (mLight) {
            mEdge.setXfermode(behind);
            mEdge.setMaskFilter(blur);
            canvas.drawPath(snow, mEdge);
        }
        mShade.setXfermode(behind);
        mShade.setMaskFilter(blur);
        canvas.translate(0, 1f);
        canvas.drawPath(snow, mShade);
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (mSnow != null) canvas.drawBitmap(mSnow, 0, 0, mBitmapPaint);
    }
}
