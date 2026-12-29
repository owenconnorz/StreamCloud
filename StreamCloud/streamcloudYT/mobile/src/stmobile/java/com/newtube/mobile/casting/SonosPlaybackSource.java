package com.newtube.mobile.casting;

import android.app.Activity;

import androidx.annotation.Nullable;
import androidx.media3.exoplayer.ExoPlayer;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.newtube.mobile.ui.browse.MobileBrowseActivity;
import com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic;
import com.newtube.mobile.ui.playback.MiniPlayerBridge;
import com.newtube.mobile.ui.playback.MobilePlaybackActivity;

import java.lang.ref.WeakReference;

/** Supplies the current StreamCloud Music player to the in-process Sonos service. */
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

    public static boolean isStreamCloudMusic() {
        return player() != null && isStreamCloudMusic(video());
    }

    public static void skipNext() {
        Activity activity = sActivity != null ? sActivity.get() : null;
        if (activity instanceof MobilePlaybackActivity) {
            ((MobilePlaybackActivity) activity).skipStreamCloudMusicNext();
            return;
        }
        ExoPlayer current = player();
        if (current != null && current.hasNextMediaItem()) current.seekToNextMediaItem();
    }

    public static void skipPrevious() {
        Activity activity = sActivity != null ? sActivity.get() : null;
        if (activity instanceof MobilePlaybackActivity) {
            ((MobilePlaybackActivity) activity).skipStreamCloudMusicPrevious();
            return;
        }
        ExoPlayer current = player();
        if (current != null && current.hasPreviousMediaItem()) current.seekToPreviousMediaItem();
    }

    @Nullable
    public static TrackInfo trackInfo() {
        Video current = video();
        if (current == null) return null;
        return new TrackInfo(current.videoId, current.title, isStreamCloudMusic(current));
    }

    private static boolean isStreamCloudMusic(@Nullable Video current) {
        if (StreamCloudMusic.isMusic(current)) return true;
        Activity activity = sActivity != null ? sActivity.get() : null;
        if (!(activity instanceof MobilePlaybackActivity) || current == null) return false;
        MobilePlaybackActivity playback = (MobilePlaybackActivity) activity;
        Video playing = playback.getVideo();
        return playback.isStreamCloudMusicPlayerVisible()
                && playing != null
                && current.videoId.equals(playing.videoId);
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
        private final boolean streamCloudMusic;

        private TrackInfo(@Nullable String videoId, @Nullable String title, boolean streamCloudMusic) {
            this.videoId = videoId != null ? videoId : "";
            this.title = title != null ? title : "";
            this.streamCloudMusic = streamCloudMusic;
        }

        public String getVideoId() {
            return videoId;
        }

        public String getTitle() {
            return title;
        }

        public boolean isStreamCloudMusic() {
            return streamCloudMusic;
        }
    }
}
