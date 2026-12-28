package com.newtube.mobile.ui.streamcloudmusic;

/**
 * Public StreamCloud Music song-pill API. The implementation stays in the original source file
 * while the source tree is updated, so the screen and playback bridge use one canonical name.
 */
public final class StreamCloudMusicSongPill {
    private StreamCloudMusicSongPill() {
    }

    public static boolean show() {
        return StreamCloudMusicSongPillCore.show();
    }

    public static void hide() {
        StreamCloudMusicSongPillCore.hide();
    }

    public static void quiet() {
        StreamCloudMusicSongPillCore.quiet();
    }
}
