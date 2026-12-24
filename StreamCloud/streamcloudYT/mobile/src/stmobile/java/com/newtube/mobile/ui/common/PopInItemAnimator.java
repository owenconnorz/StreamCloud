package com.newtube.mobile.ui.common;

import android.view.View;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/**
 * A new card grows in with a small overshoot once the cards around it have slid aside; removed
 * cards fade and the rest slide in after them. A card that only got fresh data is rebound in
 * place, with no crossfade (issue #215: that read as a blink on every visit).
 */
public final class PopInItemAnimator extends DefaultItemAnimator {
    private static final long POP_MS = 360;
    private static final long STAGGER_MS = 45;
    private final List<RecyclerView.ViewHolder> mPopping = new ArrayList<>();

    public PopInItemAnimator() {
        setSupportsChangeAnimations(false);
    }

    @Override
    public boolean animateAdd(RecyclerView.ViewHolder holder) {
        View view = holder.itemView;
        view.animate().cancel();
        view.setAlpha(0f);
        view.setScaleX(0.82f);
        view.setScaleY(0.82f);
        mPopping.add(holder);
        dispatchAddStarting(holder);
        int at = Math.max(0, Math.min(6, holder.getLayoutPosition()));
        view.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(getMoveDuration() / 2 + at * STAGGER_MS).setDuration(POP_MS)
                .setInterpolator(new OvershootInterpolator(1.6f))
                .withEndAction(() -> finishPop(holder)).start();
        return false; // runs on its own; nothing waits for runPendingAnimations
    }

    private void finishPop(RecyclerView.ViewHolder holder) {
        View view = holder.itemView;
        view.setAlpha(1f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        if (mPopping.remove(holder)) dispatchAddFinished(holder);
    }

    @Override
    public void endAnimation(@NonNull RecyclerView.ViewHolder holder) {
        if (mPopping.contains(holder)) {
            holder.itemView.animate().cancel();
            finishPop(holder);
        }
        super.endAnimation(holder);
    }

    @Override
    public void endAnimations() {
        for (RecyclerView.ViewHolder holder : new ArrayList<>(mPopping)) {
            holder.itemView.animate().cancel();
            finishPop(holder);
        }
        super.endAnimations();
    }

    @Override
    public boolean isRunning() {
        return !mPopping.isEmpty() || super.isRunning();
    }
}
