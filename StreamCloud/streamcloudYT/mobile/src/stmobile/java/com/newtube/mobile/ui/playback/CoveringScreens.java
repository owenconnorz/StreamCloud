package com.newtube.mobile.ui.playback;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * MEETUBE(issue #591): videos that play but never show on Android 8 and older.
 *
 * <p>FLAG_ACTIVITY_REORDER_TO_FRONT there moves the activity but not its window, which stays where
 * it was created. With the mini player kept alive, every screen opened after it (Search, a channel)
 * has its window above the player's. The player does not hide what is behind it (it is translucent,
 * for the swipe down), so the next video opened underneath that screen.
 *
 * <p>So while the player is in front, those later windows are see-through and take no input. They
 * keep drawing, which the minimize hand-off waits for, and keep their state; each one is shown
 * again when it comes to the front itself.
 */
public final class CoveringScreens implements Application.ActivityLifecycleCallbacks {
    private static final int NO_INPUT = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;

    /** Alive activities, oldest first: the order of their windows within a task. */
    private final List<Activity> mByCreation = new ArrayList<>();
    private final List<Activity> mHidden = new ArrayList<>();

    private CoveringScreens() { }

    public static void install(@NonNull Application app) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            app.registerActivityLifecycleCallbacks(new CoveringScreens());
        }
    }

    @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
        mByCreation.add(activity);
    }

    @Override public void onActivityResumed(@NonNull Activity activity) {
        if (mHidden.remove(activity)) {
            setShown(activity, true);
        }
        // A host on its way into PiP resumes the player under it: that window is the PiP card.
        if (!(activity instanceof MobilePlaybackActivity) || MiniPip.isHostEntering()) {
            return;
        }
        for (int i = mByCreation.indexOf(activity) + 1; i < mByCreation.size(); i++) {
            Activity above = mByCreation.get(i);
            if (above.getTaskId() == activity.getTaskId() && !above.isFinishing()
                    && !mHidden.contains(above)) {
                mHidden.add(above);
                setShown(above, false);
            }
        }
    }

    @Override public void onActivityDestroyed(@NonNull Activity activity) {
        mByCreation.remove(activity);
        mHidden.remove(activity);
    }

    private static void setShown(Activity activity, boolean shown) {
        Window window = activity.getWindow();
        WindowManager.LayoutParams attrs = window.getAttributes();
        attrs.alpha = shown ? 1f : 0f;
        attrs.flags = shown ? attrs.flags & ~NO_INPUT : attrs.flags | NO_INPUT;
        window.setAttributes(attrs);
    }

    @Override public void onActivityStarted(@NonNull Activity activity) { }
    @Override public void onActivityPaused(@NonNull Activity activity) { }
    @Override public void onActivityStopped(@NonNull Activity activity) { }
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) { }
}
