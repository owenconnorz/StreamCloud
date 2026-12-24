package com.newtube.mobile.ui.common;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.transition.TransitionValues;
import androidx.transition.Visibility;

/** MEETUBE(frost): settings pages fade through the same frost as Home's tabs. */
public final class FrostTransition extends Visibility {
    /** MEETUBE(back peek): going back, in BackPeek's look, which a back swipe can move by hand. */
    private final boolean mBack;

    public FrostTransition(boolean back) {
        mBack = back;
    }

    @Override
    public boolean isSeekingSupported() {
        return mBack;
    }

    @Nullable
    @Override
    public Animator onAppear(@NonNull ViewGroup sceneRoot, @NonNull View view,
            @Nullable TransitionValues startValues, @Nullable TransitionValues endValues) {
        return mBack ? backAnimator(view, true) : animator(view, true);
    }

    @Nullable
    @Override
    public Animator onDisappear(@NonNull ViewGroup sceneRoot, @NonNull View view,
            @Nullable TransitionValues startValues, @Nullable TransitionValues endValues) {
        return mBack ? backAnimator(view, false) : animator(view, false);
    }

    /** Linear under a swipe, whose progress is the animation's; eased after a tap on the arrow. */
    private static Animator backAnimator(View view, boolean appearing) {
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(BackPeek.LEAVE_MS);
        if (!BackPeek.sSwiping) {
            BackPeek.sSide = 1;
        }
        animator.setInterpolator(BackPeek.sSwiping ? null : BackPeek.SETTLE);
        if (appearing) {
            BackPeek.under(view, 0f);
            animator.addUpdateListener(a -> BackPeek.under(view, (float) a.getAnimatedValue()));
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) { // also after cancel()
                    BackPeek.reset(view);
                }
            });
        } else { // gone at its end; a swipe let go leaves it a hair (1 ms) off its place
            animator.addUpdateListener(a -> BackPeek.top(view, (float) a.getAnimatedValue()));
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationCancel(Animator animation) {
                    BackPeek.reset(view);
                }
            });
        }
        return animator;
    }

    private Animator animator(View view, boolean appearing) {
        float radius = Motion.FROST_BLUR_DP * view.getResources().getDisplayMetrics().density;
        float from = appearing ? 0f : 1f;
        apply(view, from, radius);
        ValueAnimator animator = ValueAnimator.ofFloat(from, appearing ? 1f : 0f);
        animator.setDuration(appearing ? Motion.FROST_MS : Math.round(Motion.FROST_MS * 0.6f));
        animator.setInterpolator(appearing ? Motion.EMPHASIZED_DECELERATE : Motion.EMPHASIZED_ACCELERATE);
        animator.addUpdateListener(a -> apply(view, (float) a.getAnimatedValue(), radius));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(Animator animation) {
                reset(view);
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                reset(view);
            }
        });
        return animator;
    }

    private static void apply(View view, float alpha, float radius) {
        view.setAlpha(alpha);
        if (Build.VERSION.SDK_INT >= 31) {
            float blur = radius * (1f - alpha);
            view.setRenderEffect(blur < 0.5f ? null : RenderEffect.createBlurEffect(
                    blur, blur, Shader.TileMode.CLAMP));
        }
    }

    private static void reset(View view) {
        view.setAlpha(1f);
        if (Build.VERSION.SDK_INT >= 31) {
            view.setRenderEffect(null);
        }
    }
}
