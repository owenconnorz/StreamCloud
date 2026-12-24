package com.newtube.mobile.ui.common;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;

import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * MEETUBE(back peek): the page before shows while the finger is still swiping back. The page
 * being left slides off with the swipe as a rounded card, and the one behind drifts in after it and
 * brightens. Both are still pictures the GPU only moves: nothing is scaled or blurred, as either
 * would make every {@link GlassView} on the page draw its frost again each frame. Android tells apps how far a back swipe is only since 14: below that, and for
 * the three buttons and the arrows on screen, {@link #back} runs as it always did.
 *
 * <p>Settings' pages get the same look from {@link FrostTransition}, moved by the fragment library.</p>
 */
public abstract class BackPeek extends OnBackPressedCallback {
    /** A page sliding off, from a tap or from where the finger left it. */
    static final long LEAVE_MS = 300;
    /** A page let go, sliding back. */
    static final long RETURN_MS = 200;
    private static final float CORNER_DP = 28f;
    private static final float LIFT_DP = 16f;
    /** How far back the page behind starts, of its width, and how dim. */
    private static final float DRIFT = 0.25f;
    private static final float DIM = 0.7f;

    /** Which way the page leaves: 1 to the right, after a swipe from the left edge, or -1. */
    static int sSide = 1;
    /** A swipe is moving the pages now (else a tap on an arrow: the animation eases itself). */
    static boolean sSwiping;

    static final Interpolator SETTLE = new DecelerateInterpolator(1.5f);

    private ValueAnimator mSettle;
    private float mAt;
    private View mTop;
    private View mUnder;
    private int mGesture;
    private float mFinger;
    /** A swipe is on and may still show the page behind. */
    private boolean mWaiting;
    private boolean mLeaving;

    protected BackPeek() {
        super(true);
    }

    /** Whether Back now goes to a page that can be shown (false: it puts away a selection, leaves the app...). */
    protected abstract boolean canPeek();

    /** Gets the page behind ready, then runs {@code ready}, now or later. */
    protected void prepare(@NonNull Runnable ready) {
        ready.run();
    }

    /** Puts the page behind in place: {the page being left, the page behind}, or null for no peek. */
    @Nullable
    protected abstract View[] open();

    /** After {@link #open}: the swipe went through ({@code left}: the page behind is the page now), or was let go. */
    protected abstract void close(boolean left);

    /** Back with nothing to show. */
    protected abstract void back();

    @Override
    public final void handleOnBackStarted(@NonNull BackEventCompat event) {
        if (mTop != null) {
            done(); // the last swipe is still settling
        }
        mLeaving = false;
        mFinger = 0f;
        if (!canPeek()) {
            return;
        }
        mWaiting = true;
        int gesture = ++mGesture;
        prepare(() -> {
            if (!mWaiting || gesture != mGesture) {
                return; // already let go
            }
            mWaiting = false;
            View[] pages = open();
            if (pages == null) {
                return;
            }
            mTop = pages[0];
            mUnder = pages[1];
            draw(mFinger);
        });
    }

    @Override
    public final void handleOnBackProgressed(@NonNull BackEventCompat event) {
        mFinger = event.getProgress();
        if (mTop != null && mSettle == null) {
            draw(mFinger);
        }
    }

    @Override
    public final void handleOnBackPressed() {
        mWaiting = false;
        if (mTop == null) {
            back();
        } else {
            mLeaving = true;
            settle();
        }
    }

    @Override
    public final void handleOnBackCancelled() {
        mWaiting = false;
        if (mTop != null && !mLeaving) {
            settle();
        }
    }

    /** Let go past the point of return: the page being left is only sliding off. */
    final boolean isLeaving() {
        return mTop != null && mLeaving;
    }

    private void settle() {
        ValueAnimator last = mSettle;
        mSettle = null;
        if (last != null) {
            last.cancel();
        }
        mSettle = ValueAnimator.ofFloat(mAt, mLeaving ? 1f : 0f);
        mSettle.setDuration(mAt == 0f && !mLeaving ? 0 : mLeaving ? LEAVE_MS : RETURN_MS);
        mSettle.setInterpolator(SETTLE);
        mSettle.addUpdateListener(a -> draw((float) a.getAnimatedValue()));
        mSettle.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (animation == mSettle) { // not cancelled for another way
                    done();
                }
            }
        });
        mSettle.start();
    }

    private void draw(float f) {
        mAt = f;
        top(mTop, f);
        under(mUnder, f);
    }

    private void done() {
        ValueAnimator settle = mSettle;
        mSettle = null;
        if (settle != null) {
            settle.cancel();
        }
        View top = mTop;
        reset(mUnder);
        mTop = null;
        mUnder = null;
        if (!mLeaving) {
            reset(top);
        }
        close(mLeaving);
    }

    /** The page being left, {@code f} of the way out: 0 as it is, 1 gone. */
    static void top(View view, float f) {
        if (f <= 0f) {
            reset(view);
            return;
        }
        if (view.getOutlineProvider() != CARD) {
            view.setOutlineProvider(CARD);
            view.setClipToOutline(true);
            view.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            // over the page behind, whichever was added last, with a shadow on it
            view.setTranslationZ(LIFT_DP * view.getResources().getDisplayMetrics().density);
        }
        view.setTranslationX(sSide * f * view.getWidth());
    }

    /** The page behind, {@code f} of the way in. */
    static void under(View view, float f) {
        if (f >= 1f) {
            reset(view);
            return;
        }
        if (view.getLayerType() != View.LAYER_TYPE_HARDWARE) {
            view.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        }
        view.setTranslationX(-sSide * DRIFT * (1f - f) * view.getWidth());
        view.setAlpha(DIM + (1f - DIM) * f); // dims to the window's own ground, light or dark
    }

    public static void reset(View view) {
        view.setAlpha(1f);
        view.setTranslationX(0f);
        view.setTranslationZ(0f);
        view.setClipToOutline(false);
        view.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        view.setLayerType(View.LAYER_TYPE_NONE, null);
    }

    private static final ViewOutlineProvider CARD = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                    CORNER_DP * view.getResources().getDisplayMetrics().density);
        }
    };

    /**
     * Another screen of the app, stopped behind this one, drawn from its own live views. Making this
     * window see-through instead would start that screen again for a swipe that may be let go, and its
     * onResume takes the mini player's video and its place in ViewManager's stack.
     */
    static final class Mirror extends View {
        private final View mScreen;

        Mirror(@NonNull View screen, @NonNull View host) {
            super(host.getContext());
            mScreen = screen;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (canvas.isHardwareAccelerated()) { // its pictures are hardware bitmaps
                mScreen.draw(canvas);
            }
        }
    }
}
