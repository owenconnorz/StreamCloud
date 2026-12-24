package com.newtube.mobile.ui.common;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;

/**
 * MEETUBE(issue #471): a ConstraintLayout that, while {@link #setPanel} names a see-through panel
 * that shows, draws none of the children under it: a background effect behind the page then shows
 * through the panel instead of the feed it covers. They keep their layout and state.
 */
public class PanelLayout extends ConstraintLayout {
    @Nullable
    private View mPanel;

    public PanelLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public void setPanel(@Nullable View panel) {
        if (mPanel == panel) return;
        mPanel = panel;
        invalidate();
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        if (mPanel != null && child != mPanel && mPanel.getVisibility() == VISIBLE
                && indexOfChild(child) < indexOfChild(mPanel)) {
            return false;
        }
        return super.drawChild(canvas, child, drawingTime);
    }
}
