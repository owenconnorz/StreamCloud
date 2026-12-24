// The app's two modes: normal (the web app, MainActivity) and legacy (the Java app MeeTube TV was before 2.0, ../legacy:
// its screens, player and accounts). Legacy mode is on while the file ON is there. Its parts run in a process of their
// own, so neither mode has anything of the other in memory: going to legacy mode ends this process, leaving it ends that
// one. What other apps and the system can start of legacy mode (its receivers, its entries for button mappers, its
// search) is off in the manifest and turned on with the mode. The app's entries on the home screen and the links it
// opens are MainActivity's in both modes: with legacy mode on it hands them over before it makes anything (forward).
// Legacy mode's way back is the Normal mode button of its accounts (../legacy NormalMode: ON renamed to LEFT, then
// MainActivity started).

package io.yash.meetube.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class Mode {
    private static final String TAG = "MeeTubeMode";
    static final String PROCESS = ":legacy";
    private static final String ON = "legacy_mode";
    private static final String LEFT = "legacy_left";
    /** Legacy mode's own classes, and its first screen */
    private static final String OURS = "com.liskovsoft.";
    private static final String START = "com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity";
    private static final String[] SERVICES = {
            "com.liskovsoft.smartyoutubetv2.common.misc.RemoteControlService",
            "com.liskovsoft.smartyoutubetv2.common.misc.BackgroundPlaybackService" };
    /** Legacy mode writes its settings down in this time after its screens are gone */
    private static final int SAVED_MS = 1500;

    private Mode() {
    }

    /** Only the with_legacy build has legacy mode, and its player needs a library built for ARM alone */
    static boolean offered() {
        return BuildConfig.LEGACY && Build.SUPPORTED_ABIS[0].startsWith("arm");
    }

    /** On (the standard build installed over legacy mode: never, normal mode starts) */
    static boolean legacy(Context c) {
        return BuildConfig.LEGACY && new File(c.getFilesDir(), ON).exists();
    }

    /** To legacy mode: its first screen, and this activity gone with its web view and (end) its process */
    static void enter(Activity a) {
        try {
            if (!new File(a.getFilesDir(), ON).createNewFile()) {
                return;
            }
        } catch (IOException e) {
            Log.e(TAG, "legacy mode not turned on: " + e);
            return;
        }
        Context c = a.getApplicationContext();
        HomeCards.after(() -> {
            tidy(c);
            for (ComponentInfo part : parts(c)) {
                // (the libraries' own are turned on by them as they need them)
                if (part.name.startsWith(OURS)) {
                    turn(c, part, PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
                }
            }
        });
        forward(a, new Intent(Intent.ACTION_MAIN));
    }

    /** What the app was opened with (its entry on the home screen, a link), given to legacy mode; this activity goes */
    static void forward(Activity a, Intent intent) {
        Intent to = HomeCards.linkOf(intent) == null ? new Intent(intent) : new Intent(Intent.ACTION_MAIN);
        a.startActivity(to.setClassName(a, START).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        a.finishAndRemoveTask();
        a.overridePendingTransition(0, 0);
    }

    /** This process ended once what it still writes is written: nothing of normal mode is kept in memory */
    static void end() {
        HomeCards.after(() -> Process.killProcess(Process.myPid()));
    }

    /** Back from legacy mode (MainActivity's start): what is left of it is taken away beside the page's own start */
    static void leave(Context app) {
        File left = new File(app.getFilesDir(), LEFT);
        if (!left.exists()) {
            return;
        }
        Context c = app.getApplicationContext();
        HomeCards.after(() -> {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            for (ActivityManager.AppTask task : am.getAppTasks()) {
                ComponentName first = task.getTaskInfo().baseIntent.getComponent();
                if (first != null && first.getClassName().startsWith(OURS)) {
                    task.finishAndRemoveTask();
                }
            }
            for (String service : SERVICES) {
                c.stopService(new Intent().setClassName(c, service));
            }
            SystemClock.sleep(SAVED_MS);
            if (legacy(c)) {
                // (turned on again meanwhile)
                left.delete();
                return;
            }
            List<ActivityManager.RunningAppProcessInfo> running = am.getRunningAppProcesses();
            for (ActivityManager.RunningAppProcessInfo p : running == null ? Collections.<ActivityManager.RunningAppProcessInfo>emptyList() : running) {
                if (p.processName.endsWith(PROCESS) && p.uid == Process.myUid()) {
                    Process.killProcess(p.pid);
                }
            }
            for (ComponentInfo part : parts(c)) {
                turn(c, part, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT);
            }
            tidy(c);
            left.delete();
        });
    }

    /** The mode left behind has nothing more on the home screen, and no job of its own planned */
    private static void tidy(Context c) {
        HomeCards.empty(c);
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancelAll();
        JobScheduler jobs = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        for (JobInfo job : jobs.getAllPendingJobs()) {
            jobs.cancel(job.getId());
        }
    }

    /** The parts of legacy mode that are off in the manifest */
    private static List<ComponentInfo> parts(Context c) {
        List<ComponentInfo> off = new ArrayList<>();
        try {
            PackageInfo all = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_ACTIVITIES | PackageManager.GET_RECEIVERS
                    | PackageManager.GET_SERVICES | PackageManager.GET_PROVIDERS | PackageManager.GET_DISABLED_COMPONENTS);
            for (ComponentInfo[] kind : new ComponentInfo[][] { all.activities, all.receivers, all.services, all.providers }) {
                for (ComponentInfo part : kind == null ? new ComponentInfo[0] : kind) {
                    if (!part.enabled && part.processName.endsWith(PROCESS)) {
                        off.add(part);
                    }
                }
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            Log.e(TAG, "no parts: " + e);
        }
        return off;
    }

    private static void turn(Context c, ComponentInfo part, int state) {
        ComponentName name = new ComponentName(part.packageName, part.name);
        PackageManager pm = c.getPackageManager();
        if (pm.getComponentEnabledSetting(name) != state) {
            pm.setComponentEnabledSetting(name, state, PackageManager.DONT_KILL_APP);
        }
    }
}
