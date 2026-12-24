package com.newtube.mobile.downloads;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SponsorBlockOffline;
import com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The process-wide list of downloads, persisted as one JSON file under the app's files dir.
 *
 * <p>Everything the Downloads screen and the notification show comes from here; the service
 * mutates items and calls {@link #notifyChanged}. Listeners are always called on the main
 * thread. Writes are coalesced onto a single background thread.
 *
 * <p>An item found QUEUED, DOWNLOADING or PROCESSING when the registry loads was interrupted by
 * a process death (issue #300): it goes back in the queue, its part files keep whatever was fetched
 * so it goes on rather than restarts, and a resume check is scheduled to pick it up.
 */
public final class DownloadRegistry {
    private static final String TAG = DownloadRegistry.class.getSimpleName();
    private static final String FILE_NAME = "registry.json";

    public interface Listener {
        void onDownloadsChanged();
    }

    private static volatile DownloadRegistry sInstance;

    private final Context mContext;
    private final List<DownloadItem> mItems = new ArrayList<>();
    private final List<Listener> mListeners = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService mWriter = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "newtube-downloads-registry");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean mPersistPending = new AtomicBoolean();
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Runnable mNotify = this::dispatchChanged;
    private boolean mNotifyPending;

    public static DownloadRegistry instance(Context context) {
        if (sInstance == null) {
            synchronized (DownloadRegistry.class) {
                if (sInstance == null) {
                    sInstance = new DownloadRegistry(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private DownloadRegistry(Context context) {
        mContext = context;
        if (load()) {
            AutoDownload.resumeQueue(context);
        }
    }

    public static File dir(Context context) {
        File dir = new File(context.getFilesDir(), "downloads");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    /**
     * MEETUBE(issue #622): parts of unfinished downloads. Not in the cache dir any more: the system and phone
     * cleaners empty that, and a download reopened after a restart began again at 0%.
     */
    public static File partsDir(Context context) {
        File dir = new File(context.getNoBackupFilesDir(), "download-parts");
        File old = new File(context.getCacheDir(), "downloads");
        if (!dir.exists() && old.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            old.renameTo(dir); // same volume: parts of downloads running before the update keep their progress
        }
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    private static boolean sSponsorBlockChecked;

    /** Issue #366: downloads from before SponsorBlock skips were saved with them get theirs, once a run. */
    public static void saveMissingSponsorBlock(Context context) {
        Context app = context.getApplicationContext();
        if (sSponsorBlockChecked || !LoadFailure.hasValidatedNetwork(app)) return;
        sSponsorBlockChecked = true;
        new Thread(() -> {
            for (DownloadItem item : instance(app).items()) {
                if (item.isDone() && !item.isAudioOnly() && !SponsorBlockOffline.has(app, item.videoId)) {
                    SponsorBlockOffline.save(app, item.videoId);
                }
            }
        }, "SponsorBlockBackfill").start();
    }

    public synchronized List<DownloadItem> items() {
        return new ArrayList<>(mItems);
    }

    /** Newest first, the order the screen shows. */
    public synchronized List<DownloadItem> itemsNewestFirst() {
        List<DownloadItem> result = new ArrayList<>(mItems);
        java.util.Collections.reverse(result);
        return result;
    }

    @Nullable
    public synchronized DownloadItem find(String id) {
        for (DownloadItem item : mItems) {
            if (item.id.equals(id)) {
                return item;
            }
        }
        return null;
    }

    /**
     * A finished download of the whole video, if any - so the picker can say "already downloaded"
     * and the player can play it offline. A downloaded part never stands in for the whole video.
     */
    @Nullable
    public synchronized DownloadItem findDone(String videoId, int kind) {
        for (DownloadItem item : mItems) {
            if (item.isDone() && !item.isClip() && item.videoId.equals(videoId) && item.kind == kind) {
                return item;
            }
        }
        return null;
    }

    /**
     * {@link #findDone} whose file is still there. One whose file went (deleted outside the app) leaves
     * the list, so it can be downloaded again: it said "Already downloaded" until the app's data was
     * cleared (issue #468).
     */
    @Nullable
    public DownloadItem findKept(String videoId, int kind) {
        DownloadItem item = findDone(videoId, kind);
        if (item != null && item.outputUri != null && !new DownloadStorage(mContext).exists(item.outputUri)) {
            DownloadMenu.delete(mContext, item);
            return null;
        }
        return item;
    }

    /** The queued/running/paused download of this video, if any - video file or audio track alike. */
    @Nullable
    public synchronized DownloadItem findActive(String videoId) {
        for (DownloadItem item : mItems) {
            if ((item.isActive() || item.isPaused()) && item.videoId.equals(videoId)) {
                return item;
            }
        }
        return null;
    }

    /**
     * The queued/running/paused whole-video download of this kind, if any. Clips and other
     * download kinds do not change the action shown on an ordinary video card.
     */
    @Nullable
    public synchronized DownloadItem findActive(String videoId, int kind) {
        for (DownloadItem item : mItems) {
            if ((item.isActive() || item.isPaused()) && !item.isClip()
                    && item.kind == kind && item.videoId.equals(videoId)) {
                return item;
            }
        }
        return null;
    }

    /**
     * The next queued item, marked downloading in the same lock, so two drains (the service and a
     * background check) never take the same one.
     */
    @Nullable
    synchronized DownloadItem claimNextQueued() {
        DownloadItem next = nextQueued();
        if (next != null) {
            next.state = DownloadItem.STATE_DOWNLOADING;
        }
        return next;
    }

    @Nullable
    public synchronized DownloadItem nextQueued() {
        for (DownloadItem item : mItems) {
            if (item.state == DownloadItem.STATE_QUEUED && !item.cancelRequested) {
                return item;
            }
        }
        return null;
    }

    /** Issue #623: a failed copy waits for Retry; an auto download adding it again failed it again. */
    public synchronized boolean hasFailed(String videoId) {
        for (DownloadItem item : mItems) {
            if (item.isFailed() && item.videoId.equals(videoId)) {
                return true;
            }
        }
        return false;
    }

    public synchronized boolean hasActive() {
        for (DownloadItem item : mItems) {
            if (item.isActive()) {
                return true;
            }
        }
        return false;
    }

    public void add(DownloadItem item) {
        synchronized (this) {
            mItems.add(item);
        }
        notifyChanged();
    }

    public void remove(DownloadItem item) {
        synchronized (this) {
            mItems.remove(item);
        }
        notifyChanged();
    }

    public void addListener(Listener listener) {
        mListeners.add(listener);
    }

    public void removeListener(Listener listener) {
        mListeners.remove(listener);
    }

    /** Persists and tells listeners; safe from any thread, coalesced per main-loop turn. */
    public void notifyChanged() {
        persist();
        synchronized (mNotify) {
            if (mNotifyPending) {
                return;
            }
            mNotifyPending = true;
        }
        mMain.post(mNotify);
    }

    private void dispatchChanged() {
        synchronized (mNotify) {
            mNotifyPending = false;
        }
        for (Listener listener : mListeners) {
            listener.onDownloadsChanged();
        }
    }

    // ---------------------------------------------------------------------------------
    // Persistence
    // ---------------------------------------------------------------------------------

    private File file() {
        return new File(dir(mContext), FILE_NAME);
    }

    /** @return whether an interrupted item went back in the queue */
    private boolean load() {
        File file = file();
        if (!file.exists()) {
            return false;
        }
        boolean requeued = false;

        try {
            String text = readAll(file);
            JSONArray array = new JSONObject(text).optJSONArray("items");
            if (array == null) {
                Log.e(TAG, "registry has no items array, starting empty");
                backupUnreadable(file);
                return false;
            }
            for (int i = 0; i < array.length(); i++) {
                // One corrupt item must not wipe the rest: skip it, keep every valid item.
                try {
                    DownloadItem item = DownloadItem.fromJson(array.getJSONObject(i));
                    if (item.state == DownloadItem.STATE_DOWNLOADING || item.state == DownloadItem.STATE_PROCESSING
                            || item.state == DownloadItem.STATE_QUEUED) {
                        // Interrupted by a process death: nothing is running it any more. Back in the queue.
                        item.state = DownloadItem.STATE_QUEUED;
                        item.error = null;
                        requeued = true;
                    }
                    mItems.add(item);
                } catch (JSONException | RuntimeException e) {
                    Log.e(TAG, "registry item " + i + " unreadable, skipped: " + e);
                }
            }
        } catch (IOException | JSONException | RuntimeException e) {
            Log.e(TAG, "registry unreadable, starting empty: " + e);
            backupUnreadable(file);
        }
        return requeued;
    }

    /** Keeps an unreadable registry aside instead of letting the next persist overwrite it. */
    private static void backupUnreadable(File file) {
        File bak = new File(file.getParentFile(), FILE_NAME + ".bak");
        //noinspection ResultOfMethodCallIgnored
        bak.delete();
        if (!file.renameTo(bak)) {
            Log.e(TAG, "registry backup failed");
        }
    }

    private static String readAll(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /**
     * One write at most waits, and it reads the list when it runs: a snapshot per change (each job
     * reports twice a second) queued faster than it was written, and with a few thousand MeeTune
     * offline songs that queue of multi-MB strings ran the heap out (#609).
     */
    private void persist() {
        if (mPersistPending.compareAndSet(false, true)) {
            mWriter.schedule(this::write, 1, TimeUnit.SECONDS);
        }
    }

    private void write() {
        mPersistPending.set(false); // a change from here on schedules the next write
        final String snapshot;
        try {
            JSONArray array = new JSONArray();
            synchronized (this) {
                for (DownloadItem item : mItems) {
                    array.put(item.toJson());
                }
            }
            snapshot = new JSONObject().put("items", array).toString();
        } catch (JSONException e) {
            Log.e(TAG, "registry not persisted: " + e);
            return;
        }

        File target = file();
        File tmp = new File(target.getParentFile(), FILE_NAME + ".tmp");
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            writer.write(snapshot);
        } catch (IOException e) {
            Log.e(TAG, "registry write failed: " + e);
            return;
        }
        if (!tmp.renameTo(target)) {
            Log.e(TAG, "registry rename failed");
        }
    }
}
