package com.newtube.mobile.ui.common;

import android.animation.ValueAnimator;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;

import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedDispatcher;
import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

/**
 * MEETUBE(back peek): stands between the system and the screen's back callbacks. vivo's own back
 * gesture (Android 16, V2404) reports where a swipe starts and how it ends but a progress of 0 all
 * the way, so nothing moved. For a phone like that the swipe is played here: the page behind comes
 * {@link #HOLD} of the way while the finger is down, and goes back when it is let go. A phone that
 * reports its progress gets it passed on as it is.
 */
@RequiresApi(34)
final class BackFeed implements OnBackAnimationCallback {
    private static final float HOLD = 0.3f;
    private static final long PULL_MS = 280;
    /** Time for a phone that tracks the finger to say so first. */
    private static final long WAIT_MS = 60;

    /** This phone has reported progress: never played here again. */
    private static boolean sTracks;

    private final OnBackPressedDispatcher mScreen;
    private ValueAnimator mPlay;
    private float mPlayed;
    private boolean mLettingGo;
    private BackEvent mStart;

    BackFeed(@NonNull OnBackPressedDispatcher screen) {
        mScreen = screen;
    }

    @Override
    public void onBackStarted(@NonNull BackEvent event) {
        finishLettingGo();
        mStart = event;
        BackPeek.sSide = event.getSwipeEdge() == BackEvent.EDGE_RIGHT ? -1 : 1; // with the finger
        BackPeek.sSwiping = true;
        mPlayed = 0f;
        mScreen.dispatchOnBackStarted(new BackEventCompat(event));
        if (!sTracks) {
            play(HOLD, WAIT_MS);
        }
    }

    @Override
    public void onBackProgressed(@NonNull BackEvent event) {
        if (event.getProgress() > 0f) {
            sTracks = true;
            stop();
        }
        if (sTracks) {
            mScreen.dispatchOnBackProgressed(new BackEventCompat(event));
        }
    }

    @Override
    public void onBackCancelled() {
        stop();
        BackPeek.sSwiping = false;
        if (sTracks || mPlayed == 0f) {
            mScreen.dispatchOnBackCancelled();
        } else {
            mLettingGo = true;
            play(0f, 0);
        }
    }

    @Override
    public void onBackInvoked() {
        finishLettingGo();
        stop();
        BackPeek.sSwiping = false;
        mScreen.onBackPressed();
    }

    private void play(float to, long delayMs) {
        mPlay = ValueAnimator.ofFloat(mPlayed, to);
        mPlay.setDuration(mLettingGo ? BackPeek.RETURN_MS : PULL_MS);
        mPlay.setStartDelay(delayMs);
        mPlay.setInterpolator(BackPeek.SETTLE);
        mPlay.addUpdateListener(a -> {
            mPlayed = (float) a.getAnimatedValue();
            mScreen.dispatchOnBackProgressed(new BackEventCompat(
                    mStart.getTouchX(), mStart.getTouchY(), mPlayed, mStart.getSwipeEdge()));
            if (mLettingGo && a.getAnimatedFraction() >= 1f) {
                finishLettingGo();
            }
        });
        mPlay.start();
    }

    private void stop() {
        if (mPlay != null) {
            mPlay.cancel();
            mPlay = null;
        }
    }

    private void finishLettingGo() {
        if (mLettingGo) {
            mLettingGo = false;
            stop();
            mScreen.dispatchOnBackCancelled();
        }
    }
}
