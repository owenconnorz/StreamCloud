package com.newtube.mobile.downloads;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;
import com.liskovsoft.youtubeapi.service.YouTubeMediaItemService;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * MEETUBE(issue #301): Smart Offline, off by default. One batch of Home and Shorts videos is saved
 * in feed order, each at most the set quality, within a storage limit. Nothing refreshes on a
 * timer: the next batch comes only when every item of this one was watched or its download was
 * deleted (dismissed, never counted as watched), or when the user asks for a new one. Downloads
 * only fetch the files; no view is reported for them.
 */
public final class SmartOffline {
    private static final String TAG = "SmartOffline";
    private static final String PREFS = "meetube_downloads";
    private static final String WORK = "meetube_smart_offline";
    private static final String FRESH = "fresh";
    /** Batch entries: "s" or "v" (Short or video) then the download's id, in feed order. */
    private static final String KEY_BATCH = "so_batch";
    private static final String KEY_DONE = "so_done";
    private static final String KEY_STATUS = "so_status";
    private static final int MAX_PAGES = 10;
    public static final int[] SIZES = {50, 100, 200, 500};
    public static final int[] LIMITS_GB = {1, 2, 5, 10, 20, 0};

    private SmartOffline() {
    }

    // ---- settings ------------------------------------------------------------------------------

    public static boolean enabled(Context context) {
        return prefs(context).getBoolean("so_on", false);
    }

    public static void setEnabled(Context context, boolean on) {
        prefs(context).edit().putBoolean("so_on", on).apply();
        if (on) {
            fill(context, false);
        } else {
            WorkManager.getInstance(context).cancelUniqueWork(WORK);
        }
    }

    public static boolean home(Context context) {
        return prefs(context).getBoolean("so_home", true);
    }

    public static void setHome(Context context, boolean on) {
        prefs(context).edit().putBoolean("so_home", on).apply();
    }

    public static boolean subscriptions(Context context) {
        return prefs(context).getBoolean("so_subs", false);
    }

    public static void setSubscriptions(Context context, boolean on) {
        prefs(context).edit().putBoolean("so_subs", on).apply();
    }

    /** Playlist id to title, picked as sources too (AutoDownload's list format, its own key). */
    public static Map<String, String> playlists(Context context) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String entry : prefs(context).getStringSet("so_playlists", new HashSet<>())) {
            String[] parts = entry.split("\u001F", 2);
            if (parts.length == 2) result.put(parts[0], parts[1]);
        }
        return result;
    }

    public static void setPlaylists(Context context, Map<String, String> picked) {
        Set<String> all = new HashSet<>();
        for (Map.Entry<String, String> playlist : picked.entrySet()) {
            all.add(playlist.getKey() + "\u001F" + playlist.getValue());
        }
        prefs(context).edit().putStringSet("so_playlists", all).apply();
    }

    public static boolean shorts(Context context) {
        return prefs(context).getBoolean("so_shorts", true);
    }

    public static void setShorts(Context context, boolean on) {
        prefs(context).edit().putBoolean("so_shorts", on).apply();
    }

    public static int size(Context context) {
        return prefs(context).getInt("so_size", 50);
    }

    public static void setSize(Context context, int size) {
        prefs(context).edit().putInt("so_size", size).apply();
    }

    public static int videoQuality(Context context) {
        return prefs(context).getInt("so_q_video", 720);
    }

    public static void setVideoQuality(Context context, int height) {
        prefs(context).edit().putInt("so_q_video", height).apply();
    }

    public static int shortsQuality(Context context) {
        return prefs(context).getInt("so_q_shorts", 720);
    }

    public static void setShortsQuality(Context context, int height) {
        prefs(context).edit().putInt("so_q_shorts", height).apply();
    }

    /** In GB, 0 for no limit. */
    public static int limitGb(Context context) {
        return prefs(context).getInt("so_limit_gb", 5);
    }

    public static void setLimitGb(Context context, int gb) {
        prefs(context).edit().putInt("so_limit_gb", gb).apply();
    }

    public static boolean mobileData(Context context) {
        return prefs(context).getBoolean("so_mobile", false);
    }

    public static void setMobileData(Context context, boolean on) {
        prefs(context).edit().putBoolean("so_mobile", on).apply();
    }

    /** MEETUBE(issue #635): a new batch starts only in the night hours. */
    public static boolean night(Context context) {
        return prefs(context).getBoolean("so_night", false);
    }

    public static void setNight(Context context, boolean on) {
        prefs(context).edit().putBoolean("so_night", on).apply();
        reschedule(context);
    }

    /** The hour the night starts, 0-23. */
    public static int nightFrom(Context context) {
        return prefs(context).getInt("so_night_from", 1);
    }

    public static void setNightFrom(Context context, int hour) {
        prefs(context).edit().putInt("so_night_from", hour).apply();
        reschedule(context);
    }

    /** The hour the night ends, 0-23. */
    public static int nightUntil(Context context) {
        return prefs(context).getInt("so_night_until", 6);
    }

    public static void setNightUntil(Context context, int hour) {
        prefs(context).edit().putInt("so_night_until", hour).apply();
        reschedule(context);
    }

    /** MEETUBE(issue #635): a new batch starts only with the phone plugged in. */
    public static boolean charging(Context context) {
        return prefs(context).getBoolean("so_charging", false);
    }

    public static void setCharging(Context context, boolean on) {
        prefs(context).edit().putBoolean("so_charging", on).apply();
        reschedule(context);
    }

    private static void reschedule(Context context) {
        if (enabled(context)) fill(context, false);
    }

    /** How long until the night hours start, 0 when they are on now or not asked for. */
    static long untilNight(Context context, java.util.Calendar now) {
        if (!night(context)) return 0;
        int from = nightFrom(context), until = nightUntil(context), hour = now.get(java.util.Calendar.HOUR_OF_DAY);
        boolean in = from < until ? hour >= from && hour < until : hour >= from || hour < until;
        if (in || from == until) return 0;
        java.util.Calendar start = (java.util.Calendar) now.clone();
        start.set(java.util.Calendar.HOUR_OF_DAY, from);
        start.set(java.util.Calendar.MINUTE, 0);
        start.set(java.util.Calendar.SECOND, 0);
        start.set(java.util.Calendar.MILLISECOND, 0);
        if (!start.after(now)) start.add(java.util.Calendar.DAY_OF_MONTH, 1);
        return start.getTimeInMillis() - now.getTimeInMillis();
    }

    /** What the last batch fill did: {saved, bytes, 1 if it stopped at the storage limit}, or null. */
    public static long[] status(Context context) {
        String[] parts = prefs(context).getString(KEY_STATUS, "").split(",");
        if (parts.length != 3) return null;
        try {
            return new long[]{Long.parseLong(parts[0]), Long.parseLong(parts[1]), Long.parseLong(parts[2])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The batch items not yet watched or dismissed: {left, of}. */
    public static int[] progress(Context context) {
        List<String> batch = batch(context);
        return new int[]{batch.size() - refreshDone(context, batch).size(), batch.size()};
    }

    // ---- the batch -----------------------------------------------------------------------------

    /**
     * Gets a new batch when this one is used up ({@code fresh}: now, replacing it), then lets the
     * queue drain. Wi-Fi only unless mobile data is allowed. Unless asked for now ({@code fresh}), it
     * waits for the night hours and the charger when those are set (#635).
     */
    public static void fill(Context context, boolean fresh) {
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(Job.class)
                        .setInputData(new Data.Builder().putBoolean(FRESH, fresh).build())
                        .setInitialDelay(fresh ? 0 : untilNight(context, java.util.Calendar.getInstance()),
                                java.util.concurrent.TimeUnit.MILLISECONDS)
                        .setConstraints(new Constraints.Builder()
                                .setRequiredNetworkType(mobileData(context) && !AutoDownload.wifiOnlyAll(context)
                                        ? NetworkType.CONNECTED : NetworkType.UNMETERED)
                                .setRequiresStorageNotLow(true)
                                .setRequiresCharging(!fresh && charging(context))
                                .build())
                        .build());
    }

    /** The app came to the front: a used-up batch is followed by the next one. Off the main thread. */
    public static void onAppVisible(Context context) {
        if (!enabled(context)) return;
        Context app = context.getApplicationContext();
        new Thread(() -> {
            int[] progress = progress(app);
            if (progress[0] == 0) fill(app, false);
        }, TAG).start();
    }

    /** The saved, unwatched batch videos in batch order, as cards that play from their file. */
    public static List<Video> savedCards(Context context) {
        List<String> batch = batch(context);
        Set<String> done = refreshDone(context, batch);
        DownloadRegistry registry = DownloadRegistry.instance(context);
        List<Video> cards = new ArrayList<>();
        for (String entry : batch) {
            DownloadItem item = done.contains(entry) ? null : registry.find(entry.substring(1));
            if (item != null && item.isDone()) {
                cards.add(DownloadsBridge.instance(context).videoFor(item));
            }
        }
        return cards;
    }

    /** The entries watched through or dismissed, kept so a trimmed watch history can't undo them. */
    private static synchronized Set<String> refreshDone(Context context, List<String> batch) {
        Set<String> done = new HashSet<>(prefs(context).getStringSet(KEY_DONE, new HashSet<>()));
        int before = done.size();
        DownloadRegistry registry = DownloadRegistry.instance(context);
        VideoStateService states = VideoStateService.instance(context);
        for (String entry : batch) {
            if (done.contains(entry)) continue;
            DownloadItem item = registry.find(entry.substring(1));
            if (item == null) { // its download was deleted: dismissed
                done.add(entry);
                continue;
            }
            VideoStateService.State state = states.getByVideoId(item.videoId);
            boolean watched = state != null && (entry.startsWith("s") // a Short loops: played is watched
                    || state.durationMs > 0 && state.positionMs >= state.durationMs * 9 / 10);
            if (watched) done.add(entry);
        }
        done.retainAll(batch);
        if (done.size() != before) prefs(context).edit().putStringSet(KEY_DONE, done).apply();
        return done;
    }

    private static List<String> batch(Context context) {
        String saved = prefs(context).getString(KEY_BATCH, "");
        return saved.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(saved.split(",")));
    }

    /** One fill: a new batch, saved in feed order, if this one is used up or {@code fresh}. */
    private static void build(Context context, boolean fresh) {
        if (!enabled(context)) return;
        int[] progress = progress(context);
        if (!fresh && progress[0] > 0) return; // no refresh until the batch is used up
        // Each picked feed, in this order, with its share of the batch; what one can't fill goes to the next.
        ContentService content = YouTubeServiceManager.instance().getContentService();
        int size = size(context);
        List<Map<String, Boolean>> feeds = new ArrayList<>(); // each: video id -> is a Short, feed order
        if (home(context)) feeds.add(feed(content, false, 2 * size));
        if (subscriptions(context)) feeds.add(feed(content, false, 2 * size, SUBSCRIPTIONS));
        for (String playlistId : playlists(context).keySet()) {
            feeds.add(feed(content, false, 2 * size, playlistId));
        }
        if (shorts(context)) feeds.add(feed(content, true, 2 * size));
        boolean any = false;
        for (Map<String, Boolean> feed : feeds) any |= !feed.isEmpty();
        if (!any) return; // offline, signed out or nothing picked: keep the old batch

        DownloadRegistry registry = DownloadRegistry.instance(context);
        long limit = limitGb(context) * 1_000_000_000L;
        long bytes = 0;
        boolean limited = false;
        List<String> batch = new ArrayList<>();
        Set<String> tried = new HashSet<>(); // dedupe across feeds
        for (int f = 0; f < feeds.size() && !limited; f++) {
            int share = (size - batch.size()) / (feeds.size() - f);
            int taken = 0;
            for (Map.Entry<String, Boolean> candidate : feeds.get(f).entrySet()) {
                if (taken >= share) break;
                boolean isShort = candidate.getValue();
                String videoId = candidate.getKey();
                if (!tried.add(videoId) || registry.findDone(videoId, DownloadOption.KIND_VIDEO) != null
                        || registry.findActive(videoId) != null || registry.hasFailed(videoId)) {
                    continue; // already here or on its way: no format request for it
                }
                try {
                    MediaItemFormatInfo info = YouTubeMediaItemService.instance().getFormatInfo(videoId);
                    if (info == null || info.isUnplayable()) continue;
                    DownloadOption option = atMost(DownloadOptions.build(info.getAdaptiveFormats(), info.getUrlFormats(),
                            com.newtube.mobile.player.VideoCodec.forDownloads(context)),
                            isShort ? shortsQuality(context) : videoQuality(context));
                    if (option == null) continue; // nothing at or under the maximum: skipped
                    long optionBytes = Math.max(0, option.totalBytes);
                    if (limit > 0 && bytes + optionBytes > limit) {
                        limited = true; // the limit is reached: stop here, never delete to make room
                        break;
                    }
                    DownloadItem item = DownloadItem.create(videoId, info.getTitle() != null ? info.getTitle() : videoId,
                            info.getAuthor(), "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg", option);
                    registry.add(item);
                    DownloadDescription.save(context, videoId, info.getDescription());
                    batch.add((isShort ? "s" : "v") + item.id);
                    bytes += optionBytes;
                    taken++;
                } catch (Exception e) {
                    Log.w(TAG, videoId + ": " + e);
                }
            }
        }
        prefs(context).edit()
                .putString(KEY_BATCH, TextUtils.join(",", batch))
                .putStringSet(KEY_DONE, new HashSet<>())
                .putString(KEY_STATUS, batch.size() + "," + bytes + "," + (limited ? 1 : 0))
                .apply();
        registry.notifyChanged(); // an open Smart Offline page shows the new batch
    }

    private static final String SUBSCRIPTIONS = "subscriptions";

    /**
     * One feed's videos in order, up to {@code until}, paging on as the app does: Home and Shorts,
     * or {@code source}, the subscriptions or a playlist id. Live and upcoming are left out.
     */
    private static Map<String, Boolean> feed(ContentService content, boolean shorts, int until,
                                             String... source) {
        Map<String, Boolean> wanted = new LinkedHashMap<>();
        try {
            List<MediaGroup> groups = new ArrayList<>();
            if (source.length == 0) {
                if (shorts) groups.add(content.getShortsObserve().blockingFirst());
                else groups.addAll(content.getHome());
            } else if (SUBSCRIPTIONS.equals(source[0])) {
                groups.add(content.getSubscriptions());
            } else {
                Video playlist = new Video();
                playlist.playlistId = source[0];
                groups.add(content.getGroup(playlist.toMediaItem()));
            }
            MediaGroup last = null;
            for (int page = 0; page < MAX_PAGES && wanted.size() < until; page++) {
                if (page > 0) {
                    MediaGroup next = last != null ? content.continueGroup(last) : null;
                    if (next == null) break;
                    groups = new ArrayList<>();
                    groups.add(next);
                }
                last = null;
                for (MediaGroup group : groups) {
                    if (group == null || group.getMediaItems() == null) continue;
                    last = group;
                    for (MediaItem item : group.getMediaItems()) {
                        String id = item.getVideoId();
                        if (id != null && !item.isLive() && !item.isUpcoming() && !wanted.containsKey(id)) {
                            wanted.put(id, shorts || item.isShorts());
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, (source.length > 0 ? source[0] : shorts ? "shorts" : "home") + ": " + e);
        }
        return wanted;
    }

    /**
     * The best video rung at or under {@code max}; a hard maximum, so null when every rung is over it.
     * Measured on the short side, as YouTube names them: a portrait Short of 720x1280 is 720p.
     */
    static DownloadOption atMost(List<DownloadOption> options, int max) {
        DownloadOption best = null;
        for (DownloadOption option : options) {
            if (!option.isAudioOnly() && side(option) <= max && (best == null || side(option) > side(best))) {
                best = option;
            }
        }
        return best;
    }

    private static int side(DownloadOption option) {
        int width = option.video != null ? option.video.getWidth() : 0;
        return width > 0 ? Math.min(width, option.height) : option.height;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The fill, then the queue drains as any download's does. */
    public static final class Job extends Worker {
        public Job(@NonNull Context context, @NonNull WorkerParameters params) {
            super(context, params);
        }

        @NonNull
        @Override
        public Result doWork() {
            boolean fresh = getInputData().getBoolean(FRESH, false);
            if (!fresh && untilNight(getApplicationContext(), java.util.Calendar.getInstance()) > 0) {
                fill(getApplicationContext(), false); // Wi-Fi or the charger came after the night: next night
                return Result.success();
            }
            build(getApplicationContext(), fresh);
            MobileDownloadService.startOrDrain(getApplicationContext(), this::isStopped);
            return Result.success();
        }
    }
}
