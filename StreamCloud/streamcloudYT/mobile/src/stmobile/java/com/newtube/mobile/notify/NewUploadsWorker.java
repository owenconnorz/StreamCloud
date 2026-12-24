package com.newtube.mobile.notify;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.bumptech.glide.Glide;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.smartyoutubetv2.tv.BuildConfig;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.channelgroups.PhoneSubs;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import com.newtube.mobile.MobileMainApplication;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * MEETUBE(issue #220): new uploads from your subscriptions in the notification shade, app closed or
 * not. Every hour by default (online, battery not low) this reads the Subscriptions feed (the account's,
 * or the local subscriptions when signed out) and posts each video it hasn't seen; a tap plays it in
 * MeeTube. The first check only remembers what is there. Not push: a video shows up at the next check.
 * MEETUBE(issue #239): each channel has a bell (the channel page, Settings > Notifications); a channel
 * whose bell is off is skipped. Kept locally: YouTube's own bell setting is not readable by this client.
 */
public class NewUploadsWorker extends Worker {
    private static final String TAG = "NewUploads";
    private static final String WORK = "new_uploads";
    private static final String CHANNEL_ID = "meetube_new_uploads";
    private static final String PREFS = "new_uploads";
    private static final String KEY_ON = "on";
    private static final String KEY_SEEN = "seen";
    private static final String KEY_MUTED = "muted";
    private static final String KEY_EVERY = "every_minutes";
    private static final String KEY_CHANNELS = "channels_on";
    private static final String SEP = "";
    /** WorkManager's shortest period is 15 minutes. */
    public static final int[] EVERY_MINUTES = {15, 30, 60, 180, 360};
    /**
     * Each new video gets its own notification, bundled under one summary. Past this many (a phone off for
     * a day) the rest go into the summary and the history page only: Android drops an app's notifications
     * past 50 showing, and five a second.
     */
    private static final int MAX_POSTS = 20;
    private static final String GROUP = "new_uploads";
    private static final int SUMMARY_ID = 1;
    private static final int SEEN_MAX = 400;
    private static final long OLD_MS = TimeUnit.DAYS.toMillis(2);

    public NewUploadsWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ON, true);
    }

    public static void setEnabled(Context context, boolean on) {
        // Off forgets what was seen: turning it back on starts quiet instead of posting the gap
        prefs(context).edit().putBoolean(KEY_ON, on).remove(KEY_SEEN).apply();
        schedule(context);
    }

    /** MEETUBE(issue #333): every channel's bell at once; off keeps each channel's own pick for later. */
    public static boolean isChannelsOn(Context context) {
        return prefs(context).getBoolean(KEY_CHANNELS, true);
    }

    public static void setChannelsOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_CHANNELS, on).apply();
    }

    public static int everyMinutes(Context context) {
        return prefs(context).getInt(KEY_EVERY, 60);
    }

    public static void setEveryMinutes(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_EVERY, minutes).apply();
        schedule(context);
    }

    /** Channels whose bell is off: id to name. Every other subscription notifies. */
    public static java.util.Map<String, String> muted(Context context) {
        java.util.Map<String, String> result = new java.util.LinkedHashMap<>();
        for (String entry : prefs(context).getStringSet(KEY_MUTED, new java.util.HashSet<>())) {
            String[] parts = entry.split(SEP, 2);
            result.put(parts[0], parts.length > 1 ? parts[1] : "");
        }
        return result;
    }

    public static void setMuted(Context context, java.util.Map<String, String> muted) {
        Set<String> all = new java.util.HashSet<>();
        for (java.util.Map.Entry<String, String> channel : muted.entrySet()) {
            all.add(channel.getKey() + SEP + (channel.getValue() != null ? channel.getValue() : ""));
        }
        prefs(context).edit().putStringSet(KEY_MUTED, all).apply();
    }

    public static boolean isBellOn(Context context, String channelId) {
        return !muted(context).containsKey(channelId);
    }

    public static void setBell(Context context, String channelId, String name, boolean on) {
        java.util.Map<String, String> muted = muted(context);
        if (on) {
            muted.remove(channelId);
        } else {
            muted.put(channelId, name);
        }
        setMuted(context, muted);
    }

    /** At app start and when the switch or the interval changes. */
    public static void schedule(Context context) {
        WorkManager work = WorkManager.getInstance(context);
        if (!isEnabled(context)) {
            work.cancelUniqueWork(WORK);
            return;
        }
        // UPDATE: a changed interval takes over the running schedule
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE,
                new PeriodicWorkRequest.Builder(NewUploadsWorker.class, everyMinutes(context), TimeUnit.MINUTES)
                        .setConstraints(new Constraints.Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                .setRequiresBatteryNotLow(true)
                                .build())
                        .build());
        // Debug builds: adb shell setprop debug.arc.new_uploads_now 1, then start the app: one check now
        if (BuildConfig.DEBUG && "1".equals(MobileMainApplication.getDebugSystemProperty("debug.arc.new_uploads_now"))) {
            work.enqueueUniqueWork(WORK + "_now", ExistingWorkPolicy.REPLACE, new OneTimeWorkRequest.Builder(NewUploadsWorker.class).build());
        }
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        if (!isEnabled(context)) {
            return Result.success();
        }
        List<MediaItem> items = new ArrayList<>();
        try {
            addAll(items, YouTubeServiceManager.instance().getContentService().getSubscriptions());
        } catch (Exception e) {
            Log.w(TAG, "feed: " + e); // signed out with no subscriptions, offline: the next check tries again
        }
        if (YouTubeSignInService.instance().isSigned()) { // MEETUBE(phone subs): signed out they were the feed above
            try {
                addAll(items, PhoneSubs.getFeed());
            } catch (Exception e) {
                Log.w(TAG, "phone feed: " + e);
            }
        }
        if (items.isEmpty()) {
            return Result.success();
        }

        String stored = prefs(context).getString(KEY_SEEN, null);
        boolean first = stored == null;
        Set<String> seen = new LinkedHashSet<>(first ? new ArrayList<>() : Arrays.asList(TextUtils.split(stored, ",")));
        List<MediaItem> fresh = new ArrayList<>();
        java.util.Map<String, String> muted = muted(context);
        boolean channelsOn = isChannelsOn(context); // off: still marked seen, so on again starts quiet
        for (MediaItem item : items) { // newest first
            String id = item.getVideoId();
            if (id == null || item.isUpcoming() || isOld(item.getPublishedDate(), System.currentTimeMillis()) || !seen.add(id)) {
                continue;
            }
            if (!first && channelsOn && !isMuted(muted, item)) {
                fresh.add(item);
            }
        }
        List<String> ids = new ArrayList<>(seen);
        prefs(context).edit().putString(KEY_SEEN,
                TextUtils.join(",", ids.subList(Math.max(0, ids.size() - SEEN_MAX), ids.size()))).apply();

        // every new video lands in the history page, posted or not
        for (int i = fresh.size() - 1; i >= 0; i--) {
            MediaItem item = fresh.get(i);
            NotifyHistory.add(context, item.getVideoId(), channelName(item.getAuthor()), item.getTitle());
        }
        if (!fresh.isEmpty() && NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            createChannel(context);
            int posts = Math.min(MAX_POSTS, fresh.size());
            for (int i = posts - 1; i >= 0; i--) { // oldest first, so the newest sits on top
                post(context, fresh.get(i));
                if (i > 0) {
                    android.os.SystemClock.sleep(300); // under Android's five a second, which drops the rest silently
                }
            }
            postSummary(context, fresh);
        }
        return Result.success();
    }

    /** The bundle's header: how many new videos, and a tap opens the history page with all of them. */
    @SuppressLint("MissingPermission") // the caller checked areNotificationsEnabled()
    private static void postSummary(Context context, List<MediaItem> fresh) {
        int count = NotifyHistory.all(context).size(); // the last day's, so a second check adds to the first
        String text = context.getResources().getQuantityString(R.plurals.mobile_new_uploads_summary, count, count);
        NotificationCompat.InboxStyle inbox = new NotificationCompat.InboxStyle().setSummaryText(text);
        for (int i = 0; i < Math.min(5, fresh.size()); i++) {
            inbox.addLine(channelName(fresh.get(i).getAuthor()) + ": " + fresh.get(i).getTitle());
        }
        PendingIntent tap = PendingIntent.getActivity(context, SUMMARY_ID,
                com.newtube.mobile.ui.notifications.MobileNotificationsActivity.historyIntent(context)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationManagerCompat.from(context).notify(TAG, SUMMARY_ID, new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(com.newtube.mobile.ui.common.AppIcon.notificationIcon(context))
                .setContentTitle(text)
                .setContentText(channelName(fresh.get(0).getAuthor()) + ": " + fresh.get(0).getTitle())
                .setStyle(inbox)
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build());
    }

    private static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    context.getString(R.string.mobile_new_uploads_channel), NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription(context.getString(R.string.mobile_new_uploads_channel_desc));
            context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    @SuppressLint("MissingPermission") // the caller checked areNotificationsEnabled()
    private static void post(Context context, MediaItem item) {
        String videoId = item.getVideoId();
        Log.d(TAG, "new upload " + videoId);
        // The same router a shared YouTube link goes through: it opens the player in MeeTube's task
        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + videoId))
                .setComponent(new ComponentName(context, "com.liskovsoft.smartyoutubetv2.tv.ui.main.IntentRouterActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int id = videoId.hashCode();
        PendingIntent tap = PendingIntent.getActivity(context, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(com.newtube.mobile.ui.common.AppIcon.notificationIcon(context))
                .setContentTitle(channelName(item.getAuthor()))
                .setContentText(item.getTitle())
                .setGroup(GROUP)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION);
        // MEETUBE(issue #531): the channel's avatar is the round icon, so a glance tells whose video
        // it is; the thumbnail stays the expanded picture. No avatar: the thumbnail, as before.
        Bitmap thumb = thumbnail(context, videoId);
        Bitmap avatar = avatar(context, item, videoId);
        if (avatar != null || thumb != null) {
            builder.setLargeIcon(avatar != null ? avatar : thumb);
        }
        if (thumb != null) {
            builder.setStyle(new NotificationCompat.BigPictureStyle().bigPicture(thumb)
                    .bigLargeIcon(avatar).setSummaryText(item.getTitle()));
        }
        NotificationManagerCompat.from(context).notify(TAG, id, builder.build());
    }

    private static void addAll(List<MediaItem> items, MediaGroup feed) {
        if (feed != null && feed.getMediaItems() != null) {
            items.addAll(feed.getMediaItems());
        }
    }

    /**
     * A channel just subscribed to on the phone brings its last 15 uploads with it, and those are no
     * news. Only those feeds carry a date; the account's goes by what was seen.
     */
    static boolean isOld(long publishedMs, long now) {
        return publishedMs > 0 && now - publishedMs > OLD_MS;
    }

    /** By channel id, or by name when the feed's tile carries no id. */
    private static boolean isMuted(java.util.Map<String, String> muted, MediaItem item) {
        String channelId = item.getChannelId();
        if (channelId != null) {
            return muted.containsKey(channelId);
        }
        String name = channelName(item.getAuthor());
        return name != null && muted.containsValue(name);
    }

    /** "Zee Tamil • @zeetamil" as "Zee Tamil". */
    private static String channelName(String author) {
        int dot = author != null ? author.indexOf(" • ") : -1;
        return dot > 0 ? author.substring(0, dot) : author;
    }

    private static Bitmap thumbnail(Context context, String videoId) {
        try {
            return Glide.with(context).asBitmap().load("https://i.ytimg.com/vi/" + videoId + "/mqdefault.jpg")
                    .submit(320, 180).get(15, TimeUnit.SECONDS);
        } catch (Exception e) {
            return null; // text only
        }
    }

    private static Bitmap avatar(Context context, MediaItem item, String videoId) {
        String url = com.newtube.mobile.ui.common.ChannelAvatars.getOrFind(context, item.getChannelId(),
                channelName(item.getAuthor()), videoId);
        if (url == null) {
            return null;
        }
        try {
            return Glide.with(context).asBitmap().load(url).circleCrop().submit(192, 192).get(15, TimeUnit.SECONDS);
        } catch (Exception e) {
            return null;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
