package com.newtube.mobile.ui.common;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * MEETUBE(you avatar): the account's round picture as a nav tab icon. The bar tints every icon, which
 * would paint the photo one flat colour, so tints are ignored; the lit tab gets a ring instead. No
 * constant state on purpose: the bar copies an icon through it, and the copy would be tinted.
 */
public final class AvatarIcon extends Drawable {
    private final Bitmap mBitmap;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mDst = new RectF();
    private boolean mChecked;

    public AvatarIcon(Resources res, Bitmap circle) {
        mBitmap = circle;
        mRing.setStyle(Paint.Style.STROKE);
        mRing.setStrokeWidth(1.5f * res.getDisplayMetrics().density);
        mRing.setColor(0xFFFFFFFF);
    }

    public Bitmap getBitmap() {
        return mBitmap;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        float inset = mChecked ? mRing.getStrokeWidth() * 1.5f : 0f;
        mDst.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
        canvas.drawBitmap(mBitmap, null, mDst, mPaint);
        if (mChecked) {
            float r = Math.min(b.width(), b.height()) / 2f - mRing.getStrokeWidth() / 2f;
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, mRing);
        }
    }

    @Override
    public int getIntrinsicWidth() {
        return mBitmap.getWidth();
    }

    @Override
    public int getIntrinsicHeight() {
        return mBitmap.getHeight();
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean checked = false;
        for (int s : state) if (s == android.R.attr.state_checked) checked = true;
        if (checked == mChecked) return false;
        mChecked = checked;
        invalidateSelf();
        return true;
    }

    @Override
    public void setTintList(@Nullable ColorStateList tint) {
        // the ring takes the lit colour; the photo keeps its own
        if (tint != null) {
            mRing.setColor(tint.getColorForState(new int[] {android.R.attr.state_checked}, tint.getDefaultColor()));
            invalidateSelf();
        }
    }

    @Override
    public void setTintMode(@Nullable PorterDuff.Mode mode) {
    }

    @Override
    public void setTintBlendMode(@Nullable BlendMode mode) {
    }

    @Override
    public void setAlpha(int alpha) {
        mPaint.setAlpha(alpha);
        mRing.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
