// MeeTube's own rows on the TV's home screen asked for anew while the app is not in front (wanted 2026-12-10: the rows
// brought up to date every few hours, also while nobody is in the app): a job Android runs once in every six hours
// while the home screen shows a row of the app's (plan: HomeCards jobAsRows, as the app leaves the front), also after
// a restart of the device. It loads a page of the app's own with no screen (home-job.html, src/youtube/home-job.ts),
// which asks YouTube as the app does for each row that has grown old, one request a row, and hands the shell the
// videos (HomeCards rows, which from here only writes the videos of rows the home screen shows); the page says when
// it is done and is let go, at the latest after MOST_MS. Nothing is tried again before the next time; what failed is
// written to Android's log.
// Not run: with the app in front (the page there asks as the app is left: api/home-rows.ts rowsDue); where the home app
// is Google TV's, which shows no rows of an app's own (no job is planned there).

package io.yash.meetube.tv;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.UUID;

public final class HomeRefresh extends JobService {
    private static final String TAG = "MeeTubeHome";
    /** The job's number among the app's */
    private static final int JOB = 7102;
    private static final long EVERY_MS = 6 * 3600 * 1000L;
    /** The job runs in the last hour of each six: so not at once when it is planned (the app's own page has just asked
     * for the rows grown old, as it was left: a run then asked for them a second time), and 5 to 7 hours after the
     * run before */
    private static final long FLEX_MS = 3600 * 1000L;
    /** The page is let go after this long whatever it did (each of its requests gives up after 15 s) */
    private static final long MOST_MS = 60 * 1000L;
    /** Google TV's home app */
    private static final String GOOGLE_TV = "com.google.android.apps.tv.launcherx";
    /** What plan last found wanted in this process (null: not yet), so the scheduler is asked once, not each time the
     * app is left */
    private static Boolean wantedLast;

    private final Handler main = new Handler(Looper.getMainLooper());
    /** The page with no screen and Android's word for this run, while it runs */
    private WebView web;
    private JobParameters run;
    /** The key of the page's second copy of what it keeps, as the activity gives its page one (MainActivity copyKey) */
    private final String copyKey = UUID.randomUUID().toString();
    private final Runnable late = () -> {
        Log.w(TAG, "the rows' page had not done after " + MOST_MS + " ms: let go");
        end();
    };

    /** The job planned where the home screen shows a row of the app's (rows) and is one that shows an app's rows, taken
     * away where not; one planned already keeps its times. Called on the cards' own thread (HomeCards jobAsRows) */
    static void plan(Context c, boolean rows) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        try {
            boolean wanted = rows && !googleTv(c);
            if (wantedLast != null && wantedLast == wanted) {
                return;
            }
            JobScheduler jobs = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            boolean planned = jobs.getPendingJob(JOB) != null;
            if (wanted && !planned) {
                // (kept across a restart of the device: the flavour's manifest asks for RECEIVE_BOOT_COMPLETED)
                JobInfo job = new JobInfo.Builder(JOB, new ComponentName(c, HomeRefresh.class))
                        .setPeriodic(EVERY_MS, FLEX_MS)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setPersisted(true)
                        .build();
                if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) {
                    Log.w(TAG, "the rows' job was not taken");
                    return;
                }
            } else if (!wanted && planned) {
                jobs.cancel(JOB);
            }
            wantedLast = wanted;
        } catch (RuntimeException e) {
            // (a device without the scheduler, or a build whose manifest lacks the job: the rows as fresh as the app's
            // use makes them)
            Log.w(TAG, "no rows' job: " + e);
        }
    }

    /** Whether the home app is Google TV's (the manifest's query for the home app lets the app see it, Android 11+) */
    private static boolean googleTv(Context c) {
        ResolveInfo home = c.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY);
        return home != null && home.activityInfo != null && GOOGLE_TV.equals(home.activityInfo.packageName);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        if (MainActivity.inFront || Build.VERSION.SDK_INT < 26) {
            return false;
        }
        try {
            web = new WebView(this);
            MainActivity.asksAsApp(web);
            web.setWebViewClient(new WebViewClient() {
                @Override
                public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                    // (the page's process ended, for memory: this run is over; unanswered, Android ends the app with it)
                    Log.w(TAG, "the rows' page lost its process");
                    end();
                    return true;
                }
            });
            web.addJavascriptInterface(new Shell(), "MeeTubeAndroid");
            web.loadUrl("file:///android_asset/home-job.html#" + copyKey);
        } catch (RuntimeException e) {
            // (no web view to be had now: one being updated. Android is told by the answer: this run is over)
            Log.w(TAG, "no page for the rows: " + e);
            end();
            return false;
        }
        run = params;
        main.postDelayed(late, MOST_MS);
        return true;
    }

    /** Android stops the run (the network gone, its time up): the page is let go, nothing is tried again */
    @Override
    public boolean onStopJob(JobParameters params) {
        run = null;
        end();
        return false;
    }

    @Override
    public void onDestroy() {
        run = null;
        end();
        super.onDestroy();
    }

    /** The page let go, and Android told this run is over where it has not said so itself (on the main thread) */
    private void end() {
        main.removeCallbacks(late);
        if (web != null) {
            web.destroy();
            web = null;
        }
        if (run != null) {
            JobParameters over = run;
            run = null;
            jobFinished(over, false);
        }
    }

    /** What the page with no screen has of the shell (src/youtube/core/platform.ts AndroidShell): what every page has
     * (Subscriptions' reply makes the New cards too), the home screen's rows, and its word that it is done */
    private final class Shell extends MainActivity.PageShell {
        Shell() {
            super(HomeRefresh.this, copyKey);
        }

        /** The rows the home screen shows, their keys as JSON: the page asks for no other */
        @JavascriptInterface
        public String rowsOnScreen() {
            return HomeCards.shownRows(HomeRefresh.this);
        }

        @JavascriptInterface
        public void homeRows(String rows) {
            if (rows != null) {
                HomeCards.rows(HomeRefresh.this, rows, null);
            }
        }

        /** The page has done (failed: what its requests that failed said, "" none): let go once what it gave the home
         * screen is written (the cards' own thread) */
        @JavascriptInterface
        public void jobDone(String failed) {
            if (failed != null && !failed.isEmpty()) {
                Log.w(TAG, "the rows' page: " + failed);
            }
            HomeCards.after(() -> main.post(HomeRefresh.this::end));
        }
    }
}
