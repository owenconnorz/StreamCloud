package com.newtube.mobile.ui.playback;

import androidx.annotation.Nullable;

public final class MusicProgressRing extends android.graphics.drawable.Drawable {
    private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF mOval = new android.graphics.RectF();
    private final int mDp;
    private final int mInk;
    private int mColor;
    private float mLevel;
    private boolean mPlaying;
    private float mGlow = 1f;
    private float mPulse;
    private android.animation.ValueAnimator mPulseAnim;
    private float mLap = -1f;
    private float mLapFrom;
    @Nullable private android.animation.ValueAnimator mLapAnim;

    public MusicProgressRing(int dp, int ink) {
        mDp = dp;
        mInk = ink;
        mColor = ink;
        mPaint.setStyle(android.graphics.Paint.Style.STROKE);
        mPaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
    }

    public void setColor(int accent) {
        mColor = accent == 0 ? mInk : accent;
        invalidateSelf();
    }

    public void setLevel(float level, boolean playing) {
        level = Math.max(0f, Math.min(1f, level));
        if (Math.abs(level - mLevel) < 0.0005f && playing == mPlaying) return;
        mLevel = level;
        mPlaying = playing;
        if (mPulseAnim == null || !mPulseAnim.isRunning()) mGlow = playing ? 1f : 0.55f;
        invalidateSelf();
    }

    public void lap() {
        if (mLapAnim != null) mLapAnim.cancel();
        mLapFrom = mLap >= 0f ? 0f : 360f * mLevel;
        mLapAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        mLapAnim.setDuration(700);
        mLapAnim.setInterpolator(new android.view.animation.LinearInterpolator());
        mLapAnim.addUpdateListener(a -> {
            mLap = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        mLapAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                mLap = -1f;
                invalidateSelf();
            }
        });
        mLapAnim.start();
    }

    public void pulse(boolean playing) {
        if (mPulseAnim != null) mPulseAnim.cancel();
        float from = mGlow;
        float to = playing ? 1f : 0.55f;
        mPulseAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        mPulseAnim.setDuration(560);
        mPulseAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        mPulseAnim.addUpdateListener(a -> {
            mPulse = (float) a.getAnimatedValue();
            mGlow = from + (to - from) * mPulse;
            invalidateSelf();
        });
        mPulseAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                mPulse = 0f;
                invalidateSelf();
            }
        });
        mPulseAnim.start();
    }

    @Override
    public void draw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
        android.graphics.Rect b = getBounds();
        float r = Math.min(b.width(), b.height()) / 2f - 5.5f * mDp;
        float cx = b.exactCenterX(), cy = b.exactCenterY();
        mOval.set(cx - r, cy - r, cx + r, cy + r);
        int rgb = mColor & 0x00FFFFFF;
        if (mPulse > 0f && mPulse < 1f) {
            float fade = (1f - mPulse) * (1f - mPulse);
            float edge = Math.min(b.width(), b.height()) / 2f;
            float bloom = Math.min(edge, r * (0.55f + 0.75f * mPulse));
            int core = Math.round(0x80 * fade);
            mPaint.setStyle(android.graphics.Paint.Style.FILL);
            mPaint.setShader(new android.graphics.RadialGradient(cx, cy, bloom,
                    new int[] {rgb | (core << 24), rgb | ((core * 2 / 5) << 24), rgb},
                    new float[] {0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            mPaint.setColor(0xFFFFFFFF);
            canvas.drawCircle(cx, cy, bloom, mPaint);
            mPaint.setShader(null);
            mPaint.setStyle(android.graphics.Paint.Style.STROKE);
            mPaint.setStrokeWidth(3f * mDp * (1f - mPulse));
            mPaint.setColor(rgb | (Math.round(0xCC * (1f - mPulse)) << 24));
            canvas.drawCircle(cx, cy, Math.min(edge - 2f * mDp, r * (1f + 0.22f * mPulse)), mPaint);
        }
        mPaint.setStyle(android.graphics.Paint.Style.STROKE);
        mPaint.setStrokeWidth(2f * mDp);
        mPaint.setColor((mInk & 0x00FFFFFF) | 0x1F000000);
        canvas.drawOval(mOval, mPaint);
        float tail = 0f, head = 360f * mLevel, glow = mGlow;
        if (mLap >= 0f) {
            float t = mLap;
            head = mLapFrom + (360f - mLapFrom) * (1f - (1f - t) * (1f - t) * (1f - t));
            tail = 360f * t * t * t;
            glow = 1f;
        }
        if (head - tail <= 0.5f) return;
        mPaint.setStrokeWidth(6f * mDp);
        mPaint.setColor(rgb | (Math.round(0x38 * glow) << 24));
        canvas.drawArc(mOval, tail - 90f, head - tail, false, mPaint);
        mPaint.setStrokeWidth(2f * mDp);
        mPaint.setColor(rgb | (Math.round(0xF2 * glow) << 24));
        canvas.drawArc(mOval, tail - 90f, head - tail, false, mPaint);
        double a = Math.toRadians(head - 90f);
        float hx = cx + (float) (r * Math.cos(a)), hy = cy + (float) (r * Math.sin(a));
        mPaint.setStyle(android.graphics.Paint.Style.FILL);
        mPaint.setColor(rgb | (Math.round(0x40 * glow) << 24));
        canvas.drawCircle(hx, hy, 4.5f * mDp, mPaint);
        mPaint.setColor(rgb | (Math.round(0xFF * glow) << 24));
        canvas.drawCircle(hx, hy, 2.2f * mDp, mPaint);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(@Nullable android.graphics.ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
    }
}
