package com.newtube.mobile.casting;

import android.app.Activity;

import androidx.annotation.Nullable;
import androidx.media3.exoplayer.ExoPlayer;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.newtube.mobile.ui.browse.MobileBrowseActivity;
import com.newtube.mobile.ui.meetune.MeeTune;
import com.newtube.mobile.ui.playback.MiniPlayerBridge;
import com.newtube.mobile.ui.playback.MobilePlaybackActivity;

import java.lang.ref.WeakReference;

/** Supplies the current MeeTune player to the in-process StreamCloud Sonos service. */
public final class SonosPlaybackSource {
    @Nullable private static volatile ExoPlayer sPlayer;
    @Nullable private static volatile Video sVideo;
    @Nullable private static volatile WeakReference<Activity> sActivity;

    private SonosPlaybackSource() {
    }

    public static void capture(Activity activity) {
        sActivity = new WeakReference<>(activity);
        if (activity instanceof MobilePlaybackActivity) {
            MobilePlaybackActivity playback = (MobilePlaybackActivity) activity;
            sPlayer = playback.getSharedPlayer();
            sVideo = playback.getVideo();
            return;
        }
        if (activity instanceof MobileBrowseActivity) {
            sPlayer = MiniPlayerBridge.getPlayer();
            sVideo = MiniPlayerBridge.getVideo();
            return;
        }
        sPlayer = null;
        sVideo = null;
    }

    @Nullable
    private static Video video() {
        if (MiniPlayerBridge.isActive()) {
            Video current = MiniPlayerBridge.getVideo();
            if (current != null) return current;
        }
        Activity activity = sActivity != null ? sActivity.get() : null;
        if (activity instanceof MobilePlaybackActivity) {
            return ((MobilePlaybackActivity) activity).getVideo();
        }
        if (activity instanceof MobileBrowseActivity) {
            Video current = MiniPlayerBridge.getVideo();
            if (current != null) return current;
        }
        return sVideo;
    }

    public static boolean isMeeTuneMusic() {
        return player() != null && MeeTune.isMusic(video());
    }

    @Nullable
    public static TrackInfo trackInfo() {
        Video current = video();
        if (current == null) return null;
        return new TrackInfo(current.videoId, current.title, MeeTune.isMusic(current));
    }

    @Nullable
    public static ExoPlayer player() {
        if (MiniPlayerBridge.isActive()) {
            ExoPlayer current = MiniPlayerBridge.getPlayer();
            if (current != null) return current;
        }
        Activity activity = sActivity != null ? sActivity.get() : null;
        if (activity instanceof MobilePlaybackActivity) {
            ExoPlayer current = ((MobilePlaybackActivity) activity).getSharedPlayer();
            if (current != null) return current;
        }
        if (activity instanceof MobileBrowseActivity) {
            ExoPlayer current = MiniPlayerBridge.getPlayer();
            if (current != null) return current;
        }
        return sPlayer;
    }

    public static void clear() {
        sPlayer = null;
        sVideo = null;
        sActivity = null;
    }

    public static final class TrackInfo {
        private final String videoId;
        private final String title;
        private final boolean meeTuneMusic;

        private TrackInfo(@Nullable String videoId, @Nullable String title, boolean meeTuneMusic) {
            this.videoId = videoId != null ? videoId : "";
            this.title = title != null ? title : "";
            this.meeTuneMusic = meeTuneMusic;
        }

        public String getVideoId() {
            return videoId;
        }

        public String getTitle() {
            return title;
        }

        public boolean isMeeTuneMusic() {
            return meeTuneMusic;
        }
    }
}
