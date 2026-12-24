package com.newtube.mobile.ui.common;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.util.Predicate;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.internal.MediaServiceData;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * MEETUBE(issue #582): how many uploads of a subscribed channel are new: from the last few days,
 * since its page or feed was last opened, and not watched yet. The uploads come with the channels'
 * RSS feeds, which Subscriptions reads for its Shorts anyway. Main thread only.
 */
public final class NewUploads {
    /** Counts nothing, but YouTube marks the channel as having something new. */
    public static final int SOME = -1;

    private static final long NEW_MS = 3 * 24 * 60 * 60_000L;
    /** Channel id to its uploads: video id to when it came out. */
    private static final Map<String, Map<String, Long>> sUploads = new HashMap<>();

    private NewUploads() {
    }

    public static void set(@Nullable List<MediaItem> uploads) {
        sUploads.clear();
        if (uploads == null) {
            return;
        }
        boolean noShorts = MediaServiceData.instance().isContentHidden(MediaServiceData.CONTENT_SHORTS_SUBSCRIPTIONS);
        for (MediaItem item : uploads) {
            if (item.getChannelId() == null || item.getVideoId() == null || noShorts && item.isShorts()) {
                continue;
            }
            Map<String, Long> channel = sUploads.get(item.getChannelId());
            if (channel == null) {
                sUploads.put(item.getChannelId(), channel = new HashMap<>());
            }
            channel.put(item.getVideoId(), item.getPublishedDate());
        }
    }

    /** New uploads of {@code channel}, 0 for none, {@link #SOME} when only YouTube's own mark is known. */
    public static int count(@NonNull Context context, @NonNull Video channel) {
        if (channel.channelId == null) {
            return 0;
        }
        long now = System.currentTimeMillis();
        long opened = prefs(context).getLong(channel.channelId, 0);
        Map<String, Long> uploads = sUploads.get(channel.channelId);
        if (uploads == null) { // its feed is not here (yet)
            return channel.hasNewContent && now - opened > NEW_MS ? SOME : 0;
        }
        VideoStateService watched = VideoStateService.instance(context);
        return count(uploads, Math.max(opened, now - NEW_MS), id -> watched.getByVideoId(id) != null);
    }

    static int count(Map<String, Long> uploads, long since, Predicate<String> watched) {
        int count = 0;
        for (Map.Entry<String, Long> upload : uploads.entrySet()) {
            if (upload.getValue() > since && !watched.test(upload.getKey())) {
                count++;
            }
        }
        return count;
    }

    /** The channel was opened: what it has now is no longer new. */
    public static void markSeen(@NonNull Context context, @Nullable String channelId) {
        if (channelId == null) {
            return;
        }
        long now = System.currentTimeMillis();
        SharedPreferences prefs = prefs(context);
        SharedPreferences.Editor editor = prefs.edit();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (now - (Long) entry.getValue() > NEW_MS) {
                editor.remove(entry.getKey()); // too old to hide anything
            }
        }
        editor.putLong(channelId, now).apply();
    }

    /** Customize: the ring in Google's four colours instead of the app's accent. */
    public static boolean isRainbow(@NonNull Context context) {
        return look(context).getBoolean("new_ring_rainbow", false);
    }

    public static void setRainbow(@NonNull Context context, boolean rainbow) {
        look(context).edit().putBoolean("new_ring_rainbow", rainbow).apply();
    }

    private static SharedPreferences look(Context context) {
        return context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE);
    }

    /** The ring around the avatar of a channel with something new, {@code stroke} px wide. */
    @NonNull
    public static Drawable ring(@NonNull Context context, boolean rainbow, int stroke) {
        ShapeDrawable ring = new ShapeDrawable(new OvalShape());
        ring.getPaint().setStyle(Paint.Style.STROKE);
        ring.getPaint().setStrokeWidth(stroke);
        if (rainbow) {
            ring.setShaderFactory(new ShapeDrawable.ShaderFactory() {
                @Override
                public Shader resize(int width, int height) { // clockwise from the right, red on top
                    return new SweepGradient(width / 2f, height / 2f,
                            new int[] {0xFF4285F4, 0xFF34A853, 0xFFFBBC04, 0xFFEA4335, 0xFF4285F4}, null);
                }
            });
        } else {
            ring.getPaint().setColor(ContextCompat.getColor(context, R.color.meetube_accent));
        }
        return new InsetDrawable(ring, (stroke + 1) / 2);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences("meetube_seen_channels", Context.MODE_PRIVATE);
    }
}
