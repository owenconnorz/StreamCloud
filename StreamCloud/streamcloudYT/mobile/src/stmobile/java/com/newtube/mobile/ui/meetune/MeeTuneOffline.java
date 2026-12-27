package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.youtubeapi.service.YouTubeMediaItemService;
import com.newtube.mobile.downloads.AutoDownload;
import com.newtube.mobile.downloads.DownloadDescription;
import com.newtube.mobile.downloads.DownloadItem;
import com.newtube.mobile.downloads.DownloadOption;
import com.newtube.mobile.downloads.DownloadOptions;
import com.newtube.mobile.downloads.DownloadPicker;
import com.newtube.mobile.downloads.DownloadRegistry;
import com.newtube.mobile.downloads.MobileDownloadService;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * MEETUNE(issue #301, its MeeTune phase): Smart Offline for music. Liked Music and the picked
 * playlists and albums are kept downloaded as songs, at MeeTune's own download quality and within
 * their own storage limit, through MeeTube's download queue. Only YouTube Music's: nothing from
 * any other provider is saved. Demand-driven like the video side: it syncs when turned on, when
 * the picks change and on Sync now, never on a timer. Nothing is deleted to make room.
 */
class StreamCloudMusicOfflineBase {
    private static final String TAG = "StreamCloudMusicOffline";
    private static final String WORK = "streamcloud_music_smart_offline";
    private static final String LEGACY_WORK = "meetune_smart_offline";
    private static final String LIKED = "VLLM";
    private static final String SEP = "\u001F";
    public static final int[] LIMITS_GB = {1, 2, 5, 10, 20, 0};

    protected StreamCloudMusicOfflineBase() {
    }

    static boolean enabled(Context context) {
        return prefs(context).getBoolean("offline_on", false);
    }

    static void setEnabled(Context context, boolean on) {
        prefs(context).edit().putBoolean("offline_on", on).apply();
        if (on) sync(context);
        else {
            WorkManager.getInstance(context).cancelUniqueWork(WORK);
            WorkManager.getInstance(context).cancelUniqueWork(LEGACY_WORK);
        }
    }

    static boolean liked(Context context) {
        return prefs(context).getBoolean("offline_liked", true);
    }

    static void setLiked(Context context, boolean on) {
        prefs(context).edit().putBoolean("offline_liked", on).apply();
        if (on && enabled(context)) sync(context);
    }

    /** Playlist or album browse id to title. */
    static Map<String, String> sources(Context context) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String entry : prefs(context).getStringSet("offline_sources", new HashSet<>())) {
            String[] parts = entry.split(SEP, 2);
            if (parts.length == 2) result.put(parts[0], parts[1]);
        }
        return result;
    }

    static void setSources(Context context, Map<String, String> picked) {
        Set<String> all = new HashSet<>();
        for (Map.Entry<String, String> source : picked.entrySet()) all.add(source.getKey() + SEP + source.getValue());
        prefs(context).edit().putStringSet("offline_sources", all).apply();
        if (enabled(context)) sync(context);
    }

    /** In GB, 0 for no limit; MeeTube's video limit is a separate one. */
    static int limitGb(Context context) {
        return prefs(context).getInt("offline_limit_gb", 2);
    }

    static void setLimitGb(Context context, int gb) {
        prefs(context).edit().putInt("offline_limit_gb", gb).apply();
    }

    static boolean mobileData(Context context) {
        return prefs(context).getBoolean("offline_mobile", false);
    }

    static void setMobileData(Context context, boolean on) {
        prefs(context).edit().putBoolean("offline_mobile", on).apply();
    }

    /** The last sync: {songs kept, their bytes, 1 if it stopped at the storage limit}, or null. */
    static long[] status(Context context) {
        String[] parts = prefs(context).getString("offline_status", "").split(",");
        if (parts.length != 3) return null;
        try {
            return new long[]{Long.parseLong(parts[0]), Long.parseLong(parts[1]), Long.parseLong(parts[2])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Queues what the picks hold and isn't here yet; Wi-Fi only unless mobile data is allowed. */
    static void sync(Context context) {
        WorkManager manager = WorkManager.getInstance(context);
        manager.cancelUniqueWork(LEGACY_WORK);
        manager.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(Job.class)
                        .setConstraints(new Constraints.Builder()
                                .setRequiredNetworkType(mobileData(context) && !AutoDownload.wifiOnlyAll(context)
                                        ? NetworkType.CONNECTED : NetworkType.UNMETERED)
                                .setRequiresStorageNotLow(true)
                                .build())
                        .build());
    }

    private static void run(Context context) {
        if (!enabled(context)) return;
        List<String> ids = new ArrayList<>();
        if (liked(context)) ids.add(LIKED);
        ids.addAll(sources(context).keySet());
        Map<String, MusicApi.Item> songs = new LinkedHashMap<>(); // in order, each once
        for (String id : ids) {
            try {
                List<MusicApi.Shelf> shelves = StreamCloudMusicLibrary.isPlaylist(id) ? StreamCloudMusicLibrary.songs(context, id)
                        : MusicApi.browse(context, id, null);
                for (MusicApi.Shelf shelf : shelves) {
                    if (shelf.header) continue;
                    for (MusicApi.Item item : shelf.items) {
                        if (item.playable() && !songs.containsKey(item.videoId)) songs.put(item.videoId, item);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, id + ": " + e);
            }
        }
        if (songs.isEmpty()) return;

        DownloadRegistry registry = DownloadRegistry.instance(context);
        long limit = limitGb(context) * 1_000_000_000L;
        long bytes = 0;
        int kept = 0;
        List<MusicApi.Item> missing = new ArrayList<>();
        for (MusicApi.Item song : songs.values()) { // what is here or coming counts against the limit first
            DownloadItem here = registry.findDone(song.videoId, DownloadOption.KIND_AUDIO);
            if (here == null) here = registry.findActive(song.videoId);
            if (here != null) {
                bytes += Math.max(0, here.bytesTotal);
                kept++;
            } else {
                missing.add(song);
            }
        }
        boolean limited = false;
        int quality = StreamCloudMusic.downloadQuality(context);
        for (MusicApi.Item song : missing) {
            try {
                MediaItemFormatInfo info = YouTubeMediaItemService.instance().getFormatInfo(song.videoId);
                if (info == null || info.isUnplayable()) continue;
                DownloadOption option = quality == DownloadPicker.AUDIO_LOW ? DownloadOptions.lowAudio(info.getAdaptiveFormats()) : null;
                if (option == null) {
                    option = AutoDownload.pick(DownloadOptions.build(info.getAdaptiveFormats(), info.getUrlFormats()), AutoDownload.AUDIO);
                }
                if (option == null || !option.isAudioOnly()) continue;
                long optionBytes = Math.max(0, option.totalBytes);
                if (limit > 0 && bytes + optionBytes > limit) {
                    limited = true; // the limit is reached: stop, never delete to make room
                    break;
                }
                String title = song.title != null ? song.title : info.getTitle();
                DownloadItem item = DownloadItem.create(song.videoId, title != null ? title : song.videoId,
                        song.subtitle != null ? song.subtitle : info.getAuthor(),
                        song.art != null && song.art.startsWith("http") ? song.art
                                : "https://i.ytimg.com/vi/" + song.videoId + "/hqdefault.jpg", option);
                item.song = true;
                registry.add(item);
                DownloadDescription.save(context, song.videoId, info.getDescription());
                bytes += optionBytes;
                kept++;
            } catch (Exception e) {
                Log.w(TAG, song.videoId + ": " + e);
            }
        }
        prefs(context).edit().putString("offline_status", kept + "," + bytes + "," + (limited ? 1 : 0)).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return StreamCloudMusic.prefs(context);
    }

    /** One sync, then the queue drains as any download's does. */
    public static final class Job extends Worker {
        public Job(@NonNull Context context, @NonNull WorkerParameters params) {
            super(context, params);
        }

        @NonNull
        @Override
        public Result doWork() {
            run(getApplicationContext());
            MobileDownloadService.startOrDrain(getApplicationContext(), this::isStopped);
            return Result.success();
        }
    }
}
