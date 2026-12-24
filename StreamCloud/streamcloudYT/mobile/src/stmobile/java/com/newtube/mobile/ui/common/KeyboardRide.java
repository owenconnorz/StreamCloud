package com.newtube.mobile.ui.common;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.List;

/**
 * A bar at the bottom of an edge to edge screen: clear of the gesture bar, and right on top of the
 * keyboard while that is up, moving with it frame by frame as it opens and closes.
 */
public final class KeyboardRide {
    private KeyboardRide() {
    }

    /** What is in the way at the bottom: the keyboard, or the system bar without one. */
    public static int bottom(@NonNull WindowInsetsCompat insets) {
        return Math.max(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom,
                insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom);
    }

    /** {@code bar}'s bottom margin in the layout is the gap it keeps. */
    public static void attach(@NonNull View bar) {
        int gap = ((ViewGroup.MarginLayoutParams) bar.getLayoutParams()).bottomMargin;
        ViewCompat.setOnApplyWindowInsetsListener(bar, (view, insets) -> {
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            int margin = gap + bottom(insets);
            if (params.bottomMargin != margin) {
                params.bottomMargin = margin;
                view.setLayoutParams(params);
            }
            return insets;
        });
        ViewCompat.setWindowInsetsAnimationCallback(bar, new WindowInsetsAnimationCompat.Callback(
                WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            @NonNull
            @Override
            public WindowInsetsCompat onProgress(@NonNull WindowInsetsCompat insets,
                                                 @NonNull List<WindowInsetsAnimationCompat> running) {
                // The margin already stands where the keyboard ends up: shifted to where it is now.
                WindowInsetsCompat end = ViewCompat.getRootWindowInsets(bar);
                if (end != null) {
                    bar.setTranslationY(bottom(end) - bottom(insets));
                }
                return insets;
            }

            @Override
            public void onEnd(@NonNull WindowInsetsAnimationCompat animation) {
                bar.setTranslationY(0f);
            }
        });
    }
}
