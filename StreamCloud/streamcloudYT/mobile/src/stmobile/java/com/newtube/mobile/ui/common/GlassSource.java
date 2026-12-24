package com.newtube.mobile.ui.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RenderNode;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * MEETUBE(glass): the page a {@link GlassView} frosts. On API 31+ its children are recorded into a
 * RenderNode that the glass re-draws through its effect chain; because the glass holds a reference
 * to this node (not a copy), whatever scrolls here shows up under the glass on the RenderThread
 * with no extra invalidation. A GlassView must not sit inside the source it samples.
 */
public class GlassSource extends FrameLayout {
    static final boolean HARDWARE = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;

    @Nullable
    final RenderNode node = HARDWARE ? new RenderNode("MeeTube glass source") : null;
    /**
     * Off, the children draw straight to the window and every glass on this source shows its tint
     * alone. For a SurfaceView child (the player's HDR output, #35): its hole was punched only where
     * the glass re-drew this node, so the video showed through the buttons and nowhere else.
     */
    boolean sampling = true;

    public void setSampling(boolean on) {
        if (sampling != on) {
            sampling = on;
            invalidate();
        }
    }

    public GlassSource(@NonNull Context context) {
        super(context);
    }

    public GlassSource(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /**
     * MEETUBE(issue #471): Home's snow, drawn to the window under the page but never into the node
     * the glass frosts, so a frame of it leaves the glass's blurred layer as it was.
     */
    @Nullable
    private View mEffect;
    @Nullable
    private Canvas mRecording;

    /** The background kept for the glass while the source itself shows through ({@link #setSeeThrough}). */
    @Nullable
    private android.graphics.drawable.Drawable mGround;

    /** What a glass over this source frosts first: its opaque background, kept while it is see-through. */
    @Nullable
    public android.graphics.drawable.Drawable ground() {
        return mGround != null ? mGround : getBackground();
    }

    /**
     * MEETUBE(issue #471): paint no background, so a background effect drawn behind this source
     * shows through it, while the glass over it still frosts the opaque one (or it would show the
     * sharp page through).
     */
    public void setSeeThrough(boolean on) {
        if (on == (mGround != null)) return;
        if (on) {
            mGround = getBackground();
            setBackground(null);
        } else {
            android.graphics.drawable.Drawable ground = mGround;
            mGround = null;
            setBackground(ground);
        }
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        if (child instanceof HomeEffect) mEffect = child;
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (node != null && sampling && !BatterySaver.lite() && canvas.isHardwareAccelerated()) {
            if (mEffect != null && mEffect.getVisibility() == VISIBLE) {
                super.drawChild(canvas, mEffect, getDrawingTime());
            }
            node.setPosition(0, 0, getWidth(), getHeight());
            Canvas recording = node.beginRecording();
            mRecording = recording;
            super.dispatchDraw(recording);
            mRecording = null;
            node.endRecording();
            canvas.drawRenderNode(node);
        } else {
            super.dispatchDraw(canvas);
        }
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        return (child != mEffect || canvas != mRecording) && super.drawChild(canvas, child, drawingTime);
    }
}
