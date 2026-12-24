package com.newtube.mobile.ui.browse;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MobileSnackbar;

import java.util.Calendar;

/**
 * MEETUBE(recap): the You page's "Recap 2026" pill beside the name. Held, it lifts off the page
 * (drawn over the whole window, so nothing on the page covers it) and a little dustbin pops up at
 * the bottom; dropped on the bin, or thrown off a side like the mini player (MiniCardSwipe), it
 * stays hidden for the year. Three quick taps on the name bring it back.
 */
final class RecapPill implements View.OnTouchListener {
    private static final String PREFS = "meetube_app";
    private static final String KEY_HIDDEN_YEAR = "you_recap_hidden_year";
    /** MiniCardSwipe's: a sideways throw this fast (and mostly sideways) throws it away. */
    private static final float CLOSE_VELOCITY_DP = 1800f;
    private static final float LIFT_SCALE = 1.12f;
    private static final float BIN_DP = 52f;
    private static final float BIN_BOTTOM_DP = 140f;
    private static final long TAP_GAP_MS = 500;

    private final TextView mPill;
    private final float mDensity;
    private boolean mDragging;
    private float mDownRawX;
    private float mDownRawY;
    @Nullable
    private VelocityTracker mVelocity;
    @Nullable
    private DragLayer mLayer;
    private int mNameTaps;
    private long mLastNameTapMs;

    static RecapPill attach(@NonNull TextView pill) {
        RecapPill recap = new RecapPill(pill);
        pill.setText(label(pill.getContext()));
        pill.setOnTouchListener(recap);
        pill.setOnLongClickListener(v -> recap.lift());
        return recap;
    }

    private RecapPill(TextView pill) {
        mPill = pill;
        mDensity = pill.getResources().getDisplayMetrics().density;
    }

    static boolean isHidden(Context context) {
        return prefs(context).getInt(KEY_HIDDEN_YEAR, 0) == year();
    }

    /** A tap on the name: the third quick one brings a thrown-away pill back. */
    void onNameTapped(boolean available) {
        long now = SystemClock.elapsedRealtime();
        mNameTaps = now - mLastNameTapMs < TAP_GAP_MS ? mNameTaps + 1 : 1;
        mLastNameTapMs = now;
        if (mNameTaps < 3 || !isHidden(mPill.getContext())) {
            return;
        }
        mNameTaps = 0;
        prefs(mPill.getContext()).edit().remove(KEY_HIDDEN_YEAR).apply();
        if (!available) {
            return;
        }
        mPill.setScaleX(0f);
        mPill.setScaleY(0f);
        mPill.setAlpha(1f);
        mPill.setVisibility(View.VISIBLE);
        mPill.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(new OvershootInterpolator(2.5f)).start();
        Haptics.threshold(mPill, true);
    }

    /** "Recap 2026", the year gold with a glow. */
    private static CharSequence label(Context context) {
        SpannableStringBuilder text = new SpannableStringBuilder(context.getString(R.string.mobile_recap)).append(' ');
        int start = text.length();
        text.append(String.valueOf(year()));
        text.setSpan(new YearGlow(context.getResources().getDisplayMetrics().density), start, text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private boolean lift() {
        View root = mPill.getRootView();
        if (mLayer != null || mPill.getWidth() <= 0 || root.getWidth() <= 0) {
            return false;
        }
        mDragging = true;
        Haptics.longPress(mPill);
        ViewParent parent = mPill.getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(true); // the page must not scroll under it
        }
        Bitmap shot = Bitmap.createBitmap(mPill.getWidth(), mPill.getHeight(), Bitmap.Config.ARGB_8888);
        mPill.draw(new Canvas(shot));
        int[] at = new int[2];
        mPill.getLocationInWindow(at);
        mLayer = new DragLayer(shot, at[0] + mPill.getWidth() / 2f, at[1] + mPill.getHeight() / 2f, root);
        mLayer.setBounds(0, 0, root.getWidth(), root.getHeight());
        root.getOverlay().add(mLayer);
        mPill.setVisibility(View.INVISIBLE); // keeps its room: the name does not move
        mLayer.animate(0f, 1f, 220, new OvershootInterpolator(2f), f -> {
            mLayer.ghostScale = 1f + (LIFT_SCALE - 1f) * f;
            mLayer.binScale = f;
        }, null);
        return true;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDragging = false;
                mDownRawX = event.getRawX();
                mDownRawY = event.getRawY();
                recycleVelocity();
                mVelocity = VelocityTracker.obtain();
                trackVelocity(event);
                return false; // the press, the click and the long press stay the view's
            case MotionEvent.ACTION_MOVE:
                trackVelocity(event);
                if (!mDragging || mLayer == null) {
                    return false;
                }
                DragLayer layer = mLayer;
                layer.dx = event.getRawX() - mDownRawX;
                layer.dy = event.getRawY() - mDownRawY;
                boolean over = layer.overBin();
                if (over != layer.hover) {
                    layer.hover = over;
                    Haptics.tick(mPill);
                    layer.animate(layer.binScale, over ? 1.3f : 1f, 160, new DecelerateInterpolator(),
                            f -> layer.binScale = f, null);
                }
                float edge = Math.min(1f, Math.abs(layer.sideOverhang()) / mPill.getWidth());
                layer.ghostAlpha = over ? 0.75f : 1f - 0.85f * edge;
                layer.invalidateSelf();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (!mDragging) {
                    recycleVelocity();
                    return false;
                }
                mDragging = false;
                MotionEvent cancel = MotionEvent.obtain(event); // drop the press (its ripple)
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                view.onTouchEvent(cancel);
                cancel.recycle();
                float velocityX = 0f;
                float velocityY = 0f;
                if (mVelocity != null && event.getActionMasked() == MotionEvent.ACTION_UP) {
                    trackVelocity(event);
                    mVelocity.computeCurrentVelocity(1000);
                    velocityX = mVelocity.getXVelocity();
                    velocityY = mVelocity.getYVelocity();
                }
                recycleVelocity();
                if (mLayer != null) {
                    release(mLayer, velocityX, velocityY);
                }
                return true;
            }
            default:
                return mDragging;
        }
    }

    private void release(DragLayer layer, float velocityX, float velocityY) {
        if (layer.hover) { // into the bin: the pill shrinks into it, then the bin goes
            Haptics.threshold(mPill, true);
            float fromX = layer.dx, fromY = layer.dy, fromScale = layer.ghostScale;
            float toX = layer.binX - layer.homeX, toY = layer.binY - layer.homeY;
            layer.animate(0f, 1f, 220, new DecelerateInterpolator(), f -> {
                layer.dx = fromX + (toX - fromX) * f;
                layer.dy = fromY + (toY - fromY) * f;
                layer.ghostScale = fromScale * (1f - f);
            }, () -> layer.animate(layer.binScale, 0f, 160, new DecelerateInterpolator(),
                    f -> layer.binScale = f, this::hideForYear));
            return;
        }
        float overhang = layer.sideOverhang();
        boolean thrown = Math.abs(velocityX) > CLOSE_VELOCITY_DP * mDensity
                && Math.abs(velocityX) > Math.abs(velocityY) * 1.5f;
        if (thrown || Math.abs(overhang) > mPill.getWidth() / 2f) { // off that side, the mini player's close
            Haptics.threshold(mPill, true);
            float direction = thrown ? Math.signum(velocityX) : Math.signum(overhang);
            float fromX = layer.dx;
            float toX = direction > 0 ? layer.root.getWidth() - layer.homeX + mPill.getWidth()
                    : -layer.homeX - mPill.getWidth();
            float speed = Math.max(Math.abs(velocityX), 900f * mDensity);
            long durationMs = Math.max(110, Math.min(240, Math.round(1000f * Math.abs(toX - fromX) / speed)));
            float binFrom = layer.binScale;
            layer.animate(0f, 1f, durationMs, null, f -> {
                layer.dx = fromX + (toX - fromX) * f;
                layer.binScale = binFrom * (1f - f);
            }, this::hideForYear);
            return;
        }
        // Not let go on the bin: back into its place.
        float fromX = layer.dx, fromY = layer.dy, fromScale = layer.ghostScale, fromAlpha = layer.ghostAlpha, binFrom = layer.binScale;
        layer.animate(0f, 1f, 300, new OvershootInterpolator(1.2f), f -> {
            layer.dx = fromX * (1f - f);
            layer.dy = fromY * (1f - f);
            layer.ghostScale = fromScale + (1f - fromScale) * f;
            layer.ghostAlpha = fromAlpha + (1f - fromAlpha) * Math.min(1f, f);
            layer.binScale = Math.max(0f, binFrom * (1f - f));
        }, () -> {
            mPill.setVisibility(View.VISIBLE);
            dropLayer();
        });
    }

    private void hideForYear() {
        dropLayer();
        mPill.setVisibility(View.GONE);
        prefs(mPill.getContext()).edit().putInt(KEY_HIDDEN_YEAR, year()).apply();
        MobileSnackbar.show(mPill.getContext(), R.string.mobile_recap_hidden);
    }

    private void dropLayer() {
        if (mLayer != null) {
            mLayer.root.getOverlay().remove(mLayer);
            mLayer.shot.recycle();
            mLayer = null;
        }
    }

    private void trackVelocity(MotionEvent event) {
        if (mVelocity == null) {
            return;
        }
        MotionEvent raw = MotionEvent.obtain(event); // raw: the pill moves under the finger
        raw.setLocation(event.getRawX(), event.getRawY());
        mVelocity.addMovement(raw);
        raw.recycle();
    }

    private void recycleVelocity() {
        if (mVelocity != null) {
            mVelocity.recycle();
            mVelocity = null;
        }
    }

    private static int year() {
        return Calendar.getInstance().get(Calendar.YEAR);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The lifted pill and the dustbin, drawn in the window's overlay, over everything on the page. */
    private final class DragLayer extends Drawable {
        final Bitmap shot;
        final View root;
        final float homeX;
        final float homeY;
        final float binX;
        final float binY;
        final float binRadius;
        float dx;
        float dy;
        float ghostScale = 1f;
        float ghostAlpha = 1f;
        float binScale;
        boolean hover;
        private final Paint mShotPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint mBinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Drawable mIcon;
        @Nullable
        private ValueAnimator mAnimator;

        DragLayer(Bitmap shot, float homeX, float homeY, View root) {
            this.shot = shot;
            this.homeX = homeX;
            this.homeY = homeY;
            this.root = root;
            binRadius = BIN_DP * mDensity / 2f;
            binX = root.getWidth() / 2f;
            binY = root.getHeight() - BIN_BOTTOM_DP * mDensity;
            mBinPaint.setShadowLayer(8f * mDensity, 0f, 2f * mDensity, 0x55000000);
            Drawable icon = ContextCompat.getDrawable(mPill.getContext(), R.drawable.ic_menu_delete);
            mIcon = icon != null ? icon.mutate() : null;
            if (mIcon != null) {
                mIcon.setColorFilter(new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
            }
        }

        boolean overBin() {
            return Math.hypot(homeX + dx - binX, homeY + dy - binY) < binRadius * 1.6f;
        }

        /** How far past a side edge of the window the lifted pill hangs (negative: the left one). */
        float sideOverhang() {
            float half = shot.getWidth() * ghostScale / 2f;
            float left = homeX + dx - half;
            float right = homeX + dx + half;
            return left < 0f ? left : Math.max(0f, right - root.getWidth());
        }

        void animate(float from, float to, long durationMs, @Nullable android.animation.TimeInterpolator interpolator,
                     FloatStep step, @Nullable Runnable end) {
            if (mAnimator != null) {
                mAnimator.removeAllListeners();
                mAnimator.cancel();
            }
            ValueAnimator animator = ValueAnimator.ofFloat(from, to).setDuration(durationMs);
            if (interpolator != null) {
                animator.setInterpolator(interpolator);
            }
            animator.addUpdateListener(a -> {
                step.at((float) a.getAnimatedValue());
                invalidateSelf();
            });
            if (end != null) {
                animator.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(android.animation.Animator animation) {
                        end.run();
                    }
                });
            }
            mAnimator = animator;
            animator.start();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (binScale > 0.01f) {
                int save = canvas.save();
                canvas.scale(binScale, binScale, binX, binY);
                mBinPaint.setColor(hover ? 0xFFD32F2F : 0xFFFF5A6E);
                canvas.drawCircle(binX, binY, binRadius, mBinPaint);
                if (mIcon != null) {
                    int half = Math.round(binRadius * 0.5f);
                    mIcon.setBounds(Math.round(binX) - half, Math.round(binY) - half, Math.round(binX) + half, Math.round(binY) + half);
                    mIcon.draw(canvas);
                }
                canvas.restoreToCount(save);
            }
            if (ghostScale > 0.01f) {
                int save = canvas.save();
                float x = homeX + dx;
                float y = homeY + dy;
                canvas.scale(ghostScale, ghostScale, x, y);
                mShotPaint.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, ghostAlpha))));
                canvas.drawBitmap(shot, x - shot.getWidth() / 2f, y - shot.getHeight() / 2f, mShotPaint);
                canvas.restoreToCount(save);
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private interface FloatStep {
        void at(float value);
    }

    /** The year: the pill's own font, gold with a warm glow. */
    private static final class YearGlow extends android.text.style.CharacterStyle {
        private final float mDensity;

        YearGlow(float density) {
            mDensity = density;
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            paint.setColor(0xFFFFF3B0);
            paint.setShadowLayer(6f * mDensity, 0f, 0f, 0xFFFFC400);
        }
    }
}
