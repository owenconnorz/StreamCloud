package com.newtube.mobile.ui.common;

import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EdgeEffect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * MEETUBE(bounce): iOS-style overscroll on every list in the app, in place of Android 12's stretch.
 * Pulled past its start or end a list follows the finger with growing resistance and stretches a
 * little from the pulled edge; let go, it springs back with a bounce, and a fling into the end
 * bounces off it. A list set to never overscroll keeps that (RecyclerView asks for no effect).
 *
 * <p>The same pass also turns off every view's scroll bars (the thin bar at the side of a list).</p>
 *
 * <p>Installed per window ({@link #install}): every RecyclerView laid out in it gets it, as
 * FocusRing finds its clickables. RecyclerViews only: a NestedScrollView that should bounce too
 * asks for it ({@link #bottom}).</p>
 */
public final class BounceOverscroll extends RecyclerView.EdgeEffectFactory {
    /** Share of the finger's travel the list follows at first; less the further it has gone. */
    private static final float PULL = 0.5f;
    /** The list goes at most this share of its length past the end. */
    private static final float MAX_SHARE = 0.2f;
    /** Share of a fling's speed (px/s) it hits the end with. */
    private static final float FLING = 0.3f;
    /** At the farthest pull the list is this much longer. */
    private static final float STRETCH = 0.06f;
    private static final float DAMPING = 0.55f;
    private static final float STIFFNESS = 380f;
    private static final BounceOverscroll FACTORY = new BounceOverscroll();

    public static void install(@Nullable Window window) {
        View decor = window != null ? window.peekDecorView() : null;
        if (decor == null || decor.getTag(R.id.bounce_overscroll) != null) {
            return;
        }
        decor.setTag(R.id.bounce_overscroll, FACTORY);
        decor.getViewTreeObserver().addOnGlobalLayoutListener(() -> applyTo(decor));
    }

    /**
     * MEETUBE(edge haptics): {@code list} ticks as a drag pulls it past its start or end, and clicks
     * at the farthest pull, while {@code when} says so (settings pages).
     */
    public static void edgeHaptics(@NonNull View list, @NonNull java.util.function.BooleanSupplier when) {
        list.setTag(R.id.bounce_edge_haptics, when);
    }

    private static boolean hapticsOn(View list) {
        Object when = list.getTag(R.id.bounce_edge_haptics);
        return when instanceof java.util.function.BooleanSupplier && ((java.util.function.BooleanSupplier) when).getAsBoolean();
    }

    private static void applyTo(View view) {
        // MEETUBE(scrollbars): no scroll indicator anywhere either - the same pass, every view.
        view.setVerticalScrollBarEnabled(false);
        view.setHorizontalScrollBarEnabled(false);
        if (view instanceof RecyclerView && view.getTag(R.id.bounce_overscroll) == null) {
            view.setTag(R.id.bounce_overscroll, FACTORY);
            ((RecyclerView) view).setEdgeEffectFactory(FACTORY);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyTo(group.getChildAt(i));
            }
        }
    }

    /**
     * MEETUBE(watch bounce): {@code scroll} bounces off its end like the lists, with the edge haptics.
     * The end only: a pull down at the top of the watch page is the swipe to the mini player.
     */
    @android.annotation.SuppressLint("RestrictedApi") // its edge effects are public fields for this
    public static void bottom(@NonNull androidx.core.widget.NestedScrollView scroll) {
        scroll.mEdgeGlowBottom = new Bounce(scroll, DIRECTION_BOTTOM);
        edgeHaptics(scroll, () -> true);
    }

    @NonNull
    @Override
    protected EdgeEffect createEdgeEffect(@NonNull RecyclerView list, int direction) {
        return new Bounce(list, direction);
    }

    /** One edge of one list: the list's translation (and stretch) along its axis is the effect. */
    private static final class Bounce extends EdgeEffect {
        private final View mList;
        private final boolean mVertical;
        /** 1 at the start edge (the list moves toward the end), -1 at the end edge. */
        private final float mSign;
        private final SpringAnimation mSpring;
        /** The list's own translation before the effect moved it. */
        private float mBase;
        private float mOffset;

        Bounce(View list, int direction) {
            super(list.getContext());
            mList = list;
            mVertical = direction == DIRECTION_TOP || direction == DIRECTION_BOTTOM;
            mSign = direction == DIRECTION_TOP || direction == DIRECTION_LEFT ? 1f : -1f;
            mSpring = new SpringAnimation(new FloatValueHolder())
                    .setSpring(new SpringForce(0f).setDampingRatio(DAMPING).setStiffness(STIFFNESS));
            mSpring.addUpdateListener((animation, value, velocity) -> show(value));
            mSpring.addEndListener((animation, canceled, value, velocity) -> {
                if (!canceled) {
                    show(0f); // exactly at rest, unstretched
                }
            });
        }

        @Override
        public void onPull(float deltaDistance) {
            pull(deltaDistance);
        }

        @Override
        public void onPull(float deltaDistance, float displacement) {
            pull(deltaDistance);
        }

        @Override
        public float onPullDistance(float deltaDistance, float displacement) {
            float before = Math.abs(mOffset);
            pull(deltaDistance);
            // Pushed back toward rest it gives back only what it had (the rest scrolls the list).
            return deltaDistance >= 0f ? deltaDistance : (Math.abs(mOffset) - before) / (length() * PULL);
        }

        @Override
        public float getDistance() {
            return Math.abs(mOffset) / length();
        }

        @Override
        public void onRelease() {
            if (mOffset != 0f) {
                mSpring.setStartValue(mOffset);
                mSpring.setStartVelocity(0f);
                mSpring.start();
            }
        }

        @Override
        public void onAbsorb(int velocity) {
            if (hapticsOn(mList)) {
                Haptics.nav(mList, 15, Math.min(110, 50 + Math.abs(velocity) / 100)); // a fling hits the end, softly
            }
            begin();
            mSpring.setStartValue(mOffset);
            mSpring.setStartVelocity(mSign * velocity * FLING);
            mSpring.start();
        }

        @Override
        public boolean isFinished() {
            return mOffset == 0f && !mSpring.isRunning();
        }

        @Override
        public boolean draw(Canvas canvas) {
            return false; // nothing drawn: the list itself moves
        }

        private void pull(float deltaDistance) {
            boolean atRest = mOffset == 0f;
            begin();
            float max = length() * MAX_SHARE;
            // Harder the further out it goes; pushed back toward rest it follows the finger freely.
            float resistance = deltaDistance < 0f ? 1f : 1f - Math.min(1f, Math.abs(mOffset) / max);
            float next = mOffset + mSign * deltaDistance * length() * PULL * resistance;
            boolean wasFull = Math.abs(mOffset) >= max;
            show(mSign * Math.max(0f, Math.min(max, next * mSign))); // never past rest, nor the limit on a fast pull
            if (deltaDistance > 0f && hapticsOn(mList)) {
                if (atRest && mOffset != 0f) {
                    Haptics.nav(mList, 15, 80); // the edge reached: a light touch (the platform TICK was too faint to feel)
                } else if (!wasFull && Math.abs(mOffset) >= max) {
                    Haptics.nav(mList, 15, 100); // pulled as far as it goes
                }
            }
        }

        /** Takes over from a bounce still playing, or notes where the list sits at rest. */
        private void begin() {
            if (mSpring.isRunning()) {
                mSpring.cancel();
            } else if (mOffset == 0f) {
                mBase = mVertical ? mList.getTranslationY() : mList.getTranslationX();
            }
        }

        private void show(float offset) {
            mOffset = offset;
            float stretch = 1f + STRETCH * Math.min(1f, Math.abs(offset) / (length() * MAX_SHARE));
            if (mVertical) {
                mList.setPivotY(mSign > 0f ? 0f : mList.getHeight());
                mList.setTranslationY(mBase + offset);
                mList.setScaleY(stretch);
            } else {
                mList.setPivotX(mSign > 0f ? 0f : mList.getWidth());
                mList.setTranslationX(mBase + offset);
                mList.setScaleX(stretch);
            }
        }

        private float length() {
            return Math.max(1f, mVertical ? mList.getHeight() : mList.getWidth());
        }
    }
}
