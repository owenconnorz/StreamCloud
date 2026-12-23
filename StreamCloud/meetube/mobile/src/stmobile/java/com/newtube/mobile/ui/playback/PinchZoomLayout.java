package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

/**
 * The video-area container that recognizes YouTube's pinch-zoom gesture (pinch out = fill the
 * screen, pinch in = back to original) on top of whatever children are showing.
 *
 * <p>Detection lives HERE, on the container, and not inside
 * {@link com.github.vkay94.dtpv3.DoubleTapPlayerViewImpl}: when the controls overlay is visible it
 * is clickable and consumes every touch before the player view sees it, so a pinch must be caught
 * at the parent level to work in both overlay states (like the official app). The layout only
 * takes over the gesture once a SECOND finger lands ({@code ACTION_POINTER_DOWN}); interception
 * then cancels the children automatically, so a pending single-tap (controls toggle), double-tap
 * (seek) or pressed state is dropped cleanly. Single-finger gestures are never touched, but for a
 * drag over a zoomed picture, which pans it (issue #330).</p>
 *
 * <p>The listener gets a discrete event each time the cumulative pinch span crosses the trigger
 * ratio, and the accumulator resets, so one long gesture can toggle fill -> original -> fill,
 * matching YouTube's mid-gesture snapping.</p>
 *
 * <p>MEETUBE(issue #55): past the snap (or where there is none: the portrait player, Shorts) the
 * pinch zooms the {@link #setZoomTarget target} freely, up to {@link #MAX_ZOOM}, around the
 * fingers, and two fingers pan it; it never shows more than the picture's own edges. Pinching
 * back to 1x lets a further pinch in snap to original again.</p>
 */
public class PinchZoomLayout extends FrameLayout {

    public interface PinchListener {
        /**
         * {@code zoomIn} true = pinched out (fill), false = pinched in (original).
         *
         * @return false when there was nothing to snap to (already there): a pinch out then zooms
         *         freely
         */
        boolean onPinchZoom(boolean zoomIn);

        /** The free zoom changed ({@code zoom} 1 = none). */
        void onZoomChanged(float zoom);
    }

    private static final float MAX_ZOOM = 8f; // MEETUBE(issue #296): 8x like the official app

    /** Span change (vs the reference watermark) that triggers a zoom event. */
    private static final float PINCH_TRIGGER_RATIO = 1.15f;

    private final ScaleGestureDetector mScaleDetector;
    @Nullable
    private PinchListener mListener;
    private boolean mPinchEnabled;
    private float mAccumulatedSpan = 1f;
    /** Watermark the trigger ratio is measured against: gesture-start span, then the extreme
     *  reached after the last fire, so reversing direction needs a REAL 15% back-track and
     *  continuing in the fired direction never re-fires (no chip flicker mid-pinch). */
    private float mSpanRef = 1f;
    /** Direction fired last in this gesture: 0 none, 1 zoom-in, -1 zoom-out. */
    private int mLastDirection;
    /** The free zoom's view (the video's content frame) and its zoom, 1 = none. */
    @Nullable
    private View mZoomTarget;
    private float mZoom = 1f;
    private float mFocusX;
    private float mFocusY;
    private final Rect mZoomBox = new Rect();
    private boolean mSnapEnabled;
    /** MEETUBE(issue #330): one finger pans a zoomed picture, like the official app. */
    private final int mTouchSlop;
    private float mDownX;
    private float mDownY;
    /** A finger went up: the next move restarts the pan from where the finger left is. */
    private boolean mPanRestart;

    /** MEETUBE(shorts): the child whose picture's edges fade into this box's background. */
    @Nullable
    private View mFadeChild;
    /** The picture inside it (the video's frame), whose edges fade; null: the child's own. */
    @Nullable
    private View mFadePicture;
    private int mFadePx;
    private final Paint mFadePaint = new Paint();
    private boolean mFadeBottom = true;
    /** Where the fades were last laid out: the picture's box clipped to the child's. */
    private final Rect mFadeEdges = new Rect();
    private final Rect mFadeAt = new Rect();
    private final RectF mFadePictureAt = new RectF();
    private LinearGradient mFadeBottomShader;
    private final Paint mGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Shader[] mGlowShader = new android.graphics.Shader[2];
    private final int[][] mGlowColors = new int[2][];
    private int mGlowTop, mGlowBottom;
    private final OnLayoutChangeListener mFadeRelayout = (v, l, t, r, b, ol, ot, or, ob) -> invalidate();

    public PinchZoomLayout(Context context) {
        this(context, null);
    }

    public PinchZoomLayout(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PinchZoomLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mTouchSlop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
        mFadePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        mFadePaint.setAntiAlias(true);
        mScaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector detector) {
                        mAccumulatedSpan = 1f;
                        mSpanRef = 1f;
                        mLastDirection = 0;
                        mFocusX = detector.getFocusX();
                        mFocusY = detector.getFocusY();
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector detector) {
                        if (mZoom < 1.05f && mZoom != 1f) {
                            resetZoom(); // a hair over 1x is a pinch that meant none
                        }
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        float factor = detector.getScaleFactor();
                        // After a snap to fill the gesture stays the snap's (its grow animation
                        // runs); the next pinch zooms on.
                        if (mZoomTarget != null && (mZoom > 1f || !mSnapEnabled)) {
                            zoomBy(factor, detector.getFocusX(), detector.getFocusY());
                            if (mZoom == 1f) { // back at 1x: a further pinch in may snap again
                                mAccumulatedSpan = 1f;
                                mSpanRef = 1f;
                                mLastDirection = 0;
                            }
                            return true;
                        }
                        mFocusX = detector.getFocusX();
                        mFocusY = detector.getFocusY();
                        mAccumulatedSpan *= factor;
                        float ratio = mAccumulatedSpan / mSpanRef;
                        if (ratio >= PINCH_TRIGGER_RATIO) {
                            if (mLastDirection != 1 && mListener != null && !mListener.onPinchZoom(true)
                                    && mZoomTarget != null) {
                                zoomBy(ratio, mFocusX, mFocusY); // already filled: zoom on from here
                            }
                            mLastDirection = 1;
                            mSpanRef = mAccumulatedSpan;
                        } else if (ratio <= 1f / PINCH_TRIGGER_RATIO) {
                            if (mLastDirection != -1 && mListener != null) {
                                mListener.onPinchZoom(false);
                            }
                            mLastDirection = -1;
                            mSpanRef = mAccumulatedSpan;
                        } else if (mLastDirection == 1) {
                            mSpanRef = Math.max(mSpanRef, mAccumulatedSpan);
                        } else if (mLastDirection == -1) {
                            mSpanRef = Math.min(mSpanRef, mAccumulatedSpan);
                        }
                        return true;
                    }
                });
        // No press-and-hold delay before scaling starts: a pinch should track the fingers at once.
        mScaleDetector.setQuickScaleEnabled(false);
    }

    /**
     * NEWTUBE(motion): claims a whole touch for the player's tap detector before any child can
     * hit-test it - the second tap of a double tap whose first tap just revealed the controls, which
     * would otherwise land on whatever control appeared under it (back, gear, the seek bar).
     */
    public interface TapRouter {
        boolean claimDown(MotionEvent down);

        void route(MotionEvent event);
    }

    @Nullable
    private TapRouter mTapRouter;
    private boolean mRoutingTap;

    public void setTapRouter(@Nullable TapRouter router) {
        mTapRouter = router;
    }

    public void setPinchListener(@Nullable PinchListener listener) {
        mListener = listener;
    }

    public void setPinchEnabled(boolean enabled) {
        mPinchEnabled = enabled;
    }

    /** Whether a pinch first snaps between fill and original (fullscreen) before it zooms. */
    public void setSnapEnabled(boolean enabled) {
        mSnapEnabled = enabled;
    }

    public void setZoomTarget(@Nullable View target) {
        resetZoom();
        mZoomTarget = target;
    }

    private android.animation.ValueAnimator mPop;

    /**
     * MEETUBE(seek pill): one double-tap seek nudges the picture 3% bigger and 5dp toward the
     * tapped side, peaking at 130 ms and settled by 440 ms, over whatever zoom it is at.
     */
    public void pop(boolean forward) {
        View target = mZoomTarget;
        if (target == null) {
            return;
        }
        stopPop();
        float baseX = target.getTranslationX();
        float shift = (forward ? 1 : -1) * 5 * getResources().getDisplayMetrics().density;
        mPop = android.animation.ValueAnimator.ofFloat(0f, 1f);
        mPop.setDuration(440);
        mPop.setInterpolator(null); // linear: the keyframes below are the curve
        mPop.addUpdateListener(a -> {
            float ms = a.getAnimatedFraction() * 440;
            float n = ms < 130 ? ms / 130 : 1 - (ms - 130) / 310;
            target.setScaleX(mZoom * (1 + 0.03f * n));
            target.setScaleY(mZoom * (1 + 0.03f * n));
            target.setTranslationX(baseX + shift * n);
        });
        mPop.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationCancel(android.animation.Animator animation) {
                settle();
            }
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                settle();
            }
            private void settle() {
                target.setScaleX(mZoom);
                target.setScaleY(mZoom);
                target.setTranslationX(baseX);
            }
        });
        mPop.start();
    }

    private void stopPop() {
        if (mPop != null) {
            android.animation.ValueAnimator pop = mPop;
            mPop = null;
            pop.cancel(); // its listener puts the picture back where the zoom left it
        }
    }

    /** Back to 1x, centred: a new video, a turn of the phone, a new resize mode. */
    public void resetZoom() {
        stopPop();
        if (mZoom == 1f) {
            return;
        }
        mZoom = 1f;
        if (mZoomTarget != null) {
            mZoomTarget.setScaleX(1f);
            mZoomTarget.setScaleY(1f);
            mZoomTarget.setTranslationX(0f);
            mZoomTarget.setTranslationY(0f);
        }
        invalidate(); // the edge fade follows the picture
    }

    /**
     * Zooms by {@code factor} keeping the picture under the fingers' focus there, and pans by how
     * far the focus moved since the last step. The target scales about its centre; it may only
     * move as far as keeps its zoomed picture over its box (the player view), or centred in it
     * where the picture is the smaller.
     */
    private void zoomBy(float factor, float focusX, float focusY) {
        View target = mZoomTarget;
        View box = (View) target.getParent();
        if (target.getWidth() == 0 || box == null) {
            return;
        }
        stopPop();
        float zoom = Math.max(1f, Math.min(MAX_ZOOM, mZoom * factor));
        float f = zoom / mZoom;
        mZoomBox.set(0, 0, box.getWidth(), box.getHeight());
        offsetDescendantRectToMyCoords(box, mZoomBox);
        float cx = mZoomBox.left + target.getLeft() + target.getWidth() / 2f;
        float cy = mZoomBox.top + target.getTop() + target.getHeight() / 2f;
        float tx = (focusX - cx) - f * (focusX - cx - target.getTranslationX()) + (focusX - mFocusX);
        float ty = (focusY - cy) - f * (focusY - cy - target.getTranslationY()) + (focusY - mFocusY);
        float maxX = Math.max(0f, (zoom * target.getWidth() - box.getWidth()) / 2f);
        float maxY = Math.max(0f, (zoom * target.getHeight() - box.getHeight()) / 2f);
        mFocusX = focusX;
        mFocusY = focusY;
        target.animate().cancel();
        target.setScaleX(zoom);
        target.setScaleY(zoom);
        target.setTranslationX(zoom == 1f ? 0f : Math.max(-maxX, Math.min(maxX, tx)));
        target.setTranslationY(zoom == 1f ? 0f : Math.max(-maxY, Math.min(maxY, ty)));
        invalidate(); // the edge fade follows the picture
        if (zoom != mZoom) {
            mZoom = zoom;
            if (mListener != null) {
                mListener.onZoomChanged(zoom);
            }
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mRoutingTap = mTapRouter != null && mTapRouter.claimDown(ev);
            if (mRoutingTap) {
                return true; // the rest of this touch comes to onTouchEvent
            }
        }
        if (!mPinchEnabled || mListener == null) {
            return super.onInterceptTouchEvent(ev);
        }
        // Every event passes through exactly one of intercept/onTouch, so feeding the detector
        // from both keeps it on a single consistent stream.
        mScaleDetector.onTouchEvent(ev);
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            mDownX = ev.getX();
            mDownY = ev.getY();
        } else if (action == MotionEvent.ACTION_MOVE && mZoom > 1f && mZoomTarget != null
                && ev.getPointerCount() == 1 && Math.hypot(ev.getX() - mDownX, ev.getY() - mDownY) > mTouchSlop) {
            // Zoomed in, a one-finger drag pans (a tap still reaches the controls below).
            mFocusX = ev.getX();
            mFocusY = ev.getY();
            return true;
        }
        // Second finger down = this is a pinch; take the gesture (children get ACTION_CANCEL).
        return action == MotionEvent.ACTION_POINTER_DOWN;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (mRoutingTap && mTapRouter != null) {
            mTapRouter.route(ev);
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                mRoutingTap = false;
            }
            return true;
        }
        if (!mPinchEnabled || mListener == null) {
            return super.onTouchEvent(ev);
        }
        mScaleDetector.onTouchEvent(ev);
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_POINTER_UP) {
            mPanRestart = true;
        } else if (action == MotionEvent.ACTION_MOVE && ev.getPointerCount() == 1 && mZoom > 1f
                && mZoomTarget != null && !mScaleDetector.isInProgress()) {
            if (mPanRestart) { // the finger still down, not the one that left
                mPanRestart = false;
                mFocusX = ev.getX();
                mFocusY = ev.getY();
            }
            zoomBy(1f, ev.getX(), ev.getY()); // a pan: the picture follows the finger
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            mPanRestart = false;
        }
        return true;
    }
    /**
     * MEETUBE(shorts): {@code picture} (inside {@code child}) on this box's background (the ambient
     * fill): its top and bottom fade {@code px} into it, its sides stay sharp with a glow (Ambient
     * mode on). With "Sharp top and bottom" on, the whole picture is sharp with rounded corners.
     * Null switches it off. Only that child fades; the overlays above it stay sharp.
     */
    /** MEETUBE(issue #447): off while a long press has hidden the short's buttons (full screen). */
    public void setEdgeFadeBottom(boolean fade) {
        if (fade != mFadeBottom) {
            mFadeBottom = fade;
            invalidate();
        }
    }

    public void setEdgeFade(@Nullable View child, @Nullable View picture, int px) {
        if (child != mFadeChild || picture != mFadePicture || px != mFadePx) {
            mFadeChild = child;
            if (mFadePicture != null) {
                mFadePicture.removeOnLayoutChangeListener(mFadeRelayout);
            }
            mFadePicture = picture;
            if (picture != null) {
                picture.addOnLayoutChangeListener(mFadeRelayout); // its shape is known late
            }
            mFadePx = px;
            mFadeEdges.setEmpty();
            invalidate();
        }
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (child != mFadeChild || mFadePx <= 0 || child.getHeight() <= 0) {
            return super.drawChild(canvas, child, drawingTime);
        }
        int left = child.getLeft();
        int top = child.getTop();
        int right = child.getRight();
        int bottom = child.getBottom();
        mFadeAt.set(left, top, right, bottom);
        if (mFadePicture != null && mFadePicture.getWidth() > 0 && mFadePicture.isAttachedToWindow()) {
            // MEETUBE(issue #117): through each view's matrix, so a zoomed or panned picture fades
            // at its real edges (offsetDescendantRectToMyCoords ignores scale and translation).
            RectF picture = mFadePictureAt;
            picture.set(0, 0, mFadePicture.getWidth(), mFadePicture.getHeight());
            for (View v = mFadePicture; v != this && v.getParent() instanceof View; v = (View) v.getParent()) {
                v.getMatrix().mapRect(picture);
                picture.offset(v.getLeft() - v.getScrollX(), v.getTop() - v.getScrollY());
            }
            if (!mFadeAt.intersect(Math.round(picture.left), Math.round(picture.top),
                    Math.round(picture.right), Math.round(picture.bottom))) {
                mFadeAt.set(left, top, right, bottom);
            }
        }
        int fadeY = Math.min(mFadePx, mFadeAt.height() / 8);
        float radius = mFadePx * 0.6f;
        if (!mFadeAt.equals(mFadeEdges)) {
            mFadeEdges.set(mFadeAt);
            Rect e = mFadeEdges;
            mFadeBottomShader = fade(0, e.bottom, 0, e.bottom - fadeY);
            mGlowPaint.setMaskFilter(new android.graphics.BlurMaskFilter(mFadePx, android.graphics.BlurMaskFilter.Blur.OUTER));
        }
        Rect e = mFadeEdges;
        // The left and right edges stay sharp with a glow; the top and bottom fade into the fill
        // unless "Sharp top and bottom" is on, then the whole picture is a rounded card.
        boolean sharpEnds = AmbientGlow.isShortsSharpEnds(getContext());
        int[] glowLeft = AmbientGlow.sEdgeLeft, glowRight = AmbientGlow.sEdgeRight;
        if (AmbientGlow.isOnShorts(getContext()) && glowLeft != null && glowRight != null) {
            // The glow takes the video's own colours: each side those down its edge.
            int glowTop = sharpEnds ? 0 : e.top, glowBottom = sharpEnds ? getHeight() : e.bottom;
            for (int side = 0; side < 2; side++) {
                if (mGlowShader[side] == null || mGlowColors[side] != (side == 0 ? glowLeft : glowRight)
                        || mGlowTop != e.top || mGlowBottom != e.bottom) {
                    mGlowColors[side] = side == 0 ? glowLeft : glowRight;
                    mGlowShader[side] = new android.graphics.LinearGradient(0, e.top, 0, e.bottom,
                            mGlowColors[side], null, android.graphics.Shader.TileMode.CLAMP);
                }
                canvas.save();
                int mid = e.centerX();
                canvas.clipRect(side == 0 ? 0 : mid, glowTop, side == 0 ? mid : getWidth(), glowBottom);
                mGlowPaint.setShader(mGlowShader[side]);
                canvas.drawRoundRect(e.left, e.top - 2 * radius, e.right, e.bottom + 2 * radius, radius, radius, mGlowPaint); // no corners
                canvas.restore();
            }
            mGlowTop = e.top;
            mGlowBottom = e.bottom;
        }
        if (sharpEnds) {
            // MEETUBE(issue #437): a clip, not an offscreen layer erased outside the picture: on an
            // Android 13 phone that layer left the whole short black. Square corners, as before.
            int clip = canvas.save();
            if (!e.isEmpty()) canvas.clipRect(e);
            boolean more = super.drawChild(canvas, child, drawingTime);
            canvas.restoreToCount(clip);
            return more;
        }
        boolean fadeBottom = mFadeBottom && com.newtube.mobile.ui.browse.NavTabs.shortsNav(getContext());
        if (e.left <= left && e.right >= right) {
            // MEETUBE(shorts swipe): a full-width picture with square ends erases at most a strip at
            // its foot. The whole short in an offscreen layer every frame (even with nothing to
            // erase) was a full-screen pass of GPU time on each frame of a swipe; now only the
            // strip, if any, goes through a layer.
            int strip = fadeBottom ? Math.max(top, e.bottom - fadeY) : bottom;
            int plain = canvas.save();
            canvas.clipRect(left, top, right, strip);
            boolean more = super.drawChild(canvas, child, drawingTime);
            canvas.restoreToCount(plain);
            if (strip < bottom) {
                int layer = canvas.saveLayer(left, strip, right, bottom, null);
                super.drawChild(canvas, child, drawingTime);
                mFadePaint.setShader(mFadeBottomShader);
                canvas.drawRect(e.left, e.bottom - fadeY, e.right, e.bottom, mFadePaint);
                mFadePaint.setShader(null);
                canvas.restoreToCount(layer);
            }
            return more;
        }
        int save = canvas.saveLayer(left, top, right, bottom, null);
        boolean more = super.drawChild(canvas, child, drawingTime);
        // The top stays a hard edge. MEETUBE(issue #447): full screen the bottom is hard too:
        // buttons held away, or no tab bar under the short (turned off, or a low-end phone).
        if (fadeBottom) {
            mFadePaint.setShader(mFadeBottomShader);
            canvas.drawRect(e.left, e.bottom - fadeY, e.right, e.bottom, mFadePaint);
            mFadePaint.setShader(null);
        }
        if (e.left > left) canvas.drawRect(left, e.top, e.left, e.bottom, mFadePaint);
        if (e.right < right) canvas.drawRect(e.right, e.top, right, e.bottom, mFadePaint);
        canvas.restoreToCount(save);
        return more;
    }

    /** Erases fully at the edge (x0, y0) and not at all at (x1, y1), eased at both ends so no line shows. */
    private static LinearGradient fade(float x0, float y0, float x1, float y1) {
        return new LinearGradient(x0, y0, x1, y1,
                new int[] {0xFF000000, 0xD8000000, 0x80000000, 0x28000000, 0},
                new float[] {0f, 0.25f, 0.5f, 0.75f, 1f}, Shader.TileMode.CLAMP);
    }
}
