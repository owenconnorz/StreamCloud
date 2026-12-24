package com.newtube.mobile.ui.playback;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;

import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager;

/**
 * MEETUBE: Android 7 (seen on 7.1; 8 has the same reorder quirk, issue #591) marks the activity FLAG_ACTIVITY_REORDER_TO_FRONT moves up as the
 * root of its task. The player is see-through, and under a see-through root the system hides the
 * rest of the task and shows the launcher: tapping the mini player flashed the home screen, and
 * the screen under the watch page was gone. Adding an activity to the task recomputes the root, so
 * this one is started right after the player comes up and finishes at once, never drawn.
 */
public final class TaskRootFix extends Activity {
    public static void install() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            ViewManager.sTaskRootFix = TaskRootFix.class;
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        finish();
    }
}
