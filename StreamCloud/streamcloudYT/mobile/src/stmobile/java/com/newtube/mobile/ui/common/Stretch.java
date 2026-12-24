package com.newtube.mobile.ui.common;

import android.content.Context;
import android.graphics.Matrix;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/**
 * MEETUBE(stretch, issue #489): a lone button pulled with the finger leans after it against a rubber
 * band and stretches toward it, like the iPhone's passcode keys, then springs back with a wobble.
 * It is the view's animation matrix (Android 10+), so its own scale, translation and press
 * animations stay untouched, and so does where it takes touches: drag far off it and the press
 * cancels as it always did.
 *
 * <p>The nav bars (MeeTube's and MeeTune's) can stretch too, when Customization's Bar stretch is on:
 * only a pull past their ends, or up and down, since a drag along them moves the tab lens. The lens
 * takes the bar's matrix so it stays on its tab.
 */
public final class Stretch {
    /** How far the button can travel, in dp. */
    private static final float REACH_DP = 8f;
    /** The share of the finger's travel the button follows at first. */
    private static final float FOLLOW = 0.25f;
    /** The longest the button grows along the pull, at full reach. */
    private static final float GROW = 0.06f;
    /** ...and never more than this much longer, in dp: 6% of a nav bar is a lot of bar. */
    private static final float GROW_MAX_DP = 10f;
    private static final String PREFS = "meetube_stretch";

    private final View mView;
    private final View[] mFollowers;
    private final float mReach;
    private final float mGrowMax;
    private final Matrix mMatrix = new Matrix();
    private final FloatValueHolder mBack = new FloatValueHolder(0f);
    private final SpringAnimation mSpring;
    private float mDownX;
    private float mDownY;
    private float mX;
    private float mY;

    private Stretch(View view, View... followers) {
        mView = view;
        mFollowers = followers;
        float density = view.getResources().getDisplayMetrics().density;
        mReach = REACH_DP * density;
        mGrowMax = GROW_MAX_DP * density;
        mSpring = new SpringAnimation(mBack, 0f);
        mSpring.setSpring(new SpringForce(0f).setStiffness(420f).setDampingRatio(0.42f));
        mSpring.addUpdateListener((animation, value, velocity) -> apply(mX * value, mY * value));
        mSpring.addEndListener((animation, canceled, value, velocity) -> {
            if (!canceled) {
                view.setAnimationMatrix(null);
                for (View follower : followers) {
                    if (follower != null) follower.setAnimationMatrix(null);
                }
            }
        });
    }

    /** For a view with no touch listener of its own. */
    public static void attach(View view) {
        Stretch stretch = create(view);
        if (stretch != null) {
            view.setOnTouchListener((v, event) -> {
                stretch.onTouch(event);
                return false; // the press and the click still happen
            });
        }
    }

    /**
     * For a view that has its own touch listener: pass it every event. {@code followers} share its
     * parent and move with it. Null before Android 10.
     */
    public static Stretch create(View view, View... followers) {
        return Build.VERSION.SDK_INT >= 29 ? new Stretch(view, followers) : null;
    }

    /** Customization's Bar stretch: off unless picked. */
    public static boolean barOn(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("bar", false);
    }

    public static void setBarOn(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("bar", on).apply();
    }

    public void onTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down(event);
                break;
            case MotionEvent.ACTION_MOVE:
                pull(event.getRawX() - mDownX, event.getRawY() - mDownY);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
                break;
            default:
                break;
        }
    }

    /**
     * For a bar the finger drags along: every event from the press on. Only the pull past its ends,
     * and up or down, stretches it.
     */
    public void onBarTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down(event);
                break;
            case MotionEvent.ACTION_MOVE: {
                int[] at = new int[2];
                mView.getLocationOnScreen(at);
                float left = at[0];
                float right = left + mView.getWidth() * mView.getScaleX();
                float x = event.getRawX();
                pull(x < left ? x - left : x > right ? x - right : 0f, event.getRawY() - mDownY);
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
                break;
            default:
                break;
        }
    }

    private void down(MotionEvent event) {
        mSpring.cancel();
        mDownX = event.getRawX();
        mDownY = event.getRawY();
        mX = 0f;
        mY = 0f;
    }

    /** The finger's travel since the press. */
    private void pull(float dx, float dy) {
        mX = rubber(dx);
        mY = rubber(dy);
        apply(mX, mY);
    }

    private void release() {
        if (mX != 0f || mY != 0f) {
            mBack.setValue(1f);
            mSpring.setStartValue(1f).animateToFinalPosition(0f);
        }
    }

    /** Follows the finger at first, then less and less, never past the reach. */
    private float rubber(float d) {
        float follow = d * FOLLOW;
        return follow / (1f + Math.abs(follow) / mReach);
    }

    private void apply(float x, float y) {
        if (Build.VERSION.SDK_INT < 29) {
            return;
        }
        float cx = mView.getWidth() / 2f;
        float cy = mView.getHeight() / 2f;
        float distance = (float) Math.hypot(x, y);
        double angle = Math.atan2(y, x);
        float along = (float) (Math.abs(Math.cos(angle)) * mView.getWidth() + Math.abs(Math.sin(angle)) * mView.getHeight());
        float grow = Math.min(GROW, along > 0 ? mGrowMax / along : GROW) * Math.min(1f, distance / mReach);
        float cos = (float) Math.abs(Math.cos(angle));
        float sin = (float) Math.abs(Math.sin(angle));
        mMatrix.reset();
        // Longer along the pull and a little thinner across it, about the centre, then moved. Never
        // turned: a glass pill drawn at a slant showed a seam down its middle.
        mMatrix.postScale(1f + grow * cos - grow / 3f * sin, 1f + grow * sin - grow / 3f * cos, cx, cy);
        mMatrix.postTranslate(x, y);
        mView.setAnimationMatrix(mMatrix);
        for (View follower : mFollowers) {
            if (follower == null) {
                continue;
            }
            // The same move in the follower's own corner: shifted to the view's and back.
            float dx = follower.getLeft() - mView.getLeft();
            float dy = follower.getTop() - mView.getTop();
            Matrix shared = new Matrix(mMatrix);
            shared.preTranslate(dx, dy);
            shared.postTranslate(-dx, -dy);
            follower.setAnimationMatrix(shared);
        }
    }
}
