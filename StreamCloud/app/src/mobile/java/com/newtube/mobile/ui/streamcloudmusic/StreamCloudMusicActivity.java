package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.content.Intent;

/**
 * Compatibility entry point for older Music links and player actions.
 * The Music screen now lives inside StreamCloud's main navigation.
 */
public final class StreamCloudMusicActivity extends StreamCloudMusicActivityBase {
    public static final String EXTRA_MUSIC_VIDEO_ID = "com.streamcloud.app.EXTRA_MUSIC_VIDEO_ID";
    public static final String EXTRA_MUSIC_POSITION_MS = "com.streamcloud.app.EXTRA_MUSIC_POSITION_MS";
    public static final String EXTRA_MUSIC_BROWSE_ID = "com.streamcloud.app.EXTRA_MUSIC_BROWSE_ID";
    public static final String EXTRA_MUSIC_BROWSE_TYPE = "com.streamcloud.app.EXTRA_MUSIC_BROWSE_TYPE";
    public static final String EXTRA_MUSIC_TITLE = "com.streamcloud.app.EXTRA_MUSIC_TITLE";
    public static final String EXTRA_MUSIC_SUBTITLE = "com.streamcloud.app.EXTRA_MUSIC_SUBTITLE";
    public static final String EXTRA_MUSIC_THUMBNAIL = "com.streamcloud.app.EXTRA_MUSIC_THUMBNAIL";
    public static final String EXTRA_MUSIC_OPEN_AS_PAGE = "com.streamcloud.app.EXTRA_MUSIC_OPEN_AS_PAGE";

    static Intent musicHomeIntent(Context context) {
        return new Intent()
                .setClassName(context, "com.streamcloud.app.MainActivity")
                .putExtra("com.streamcloud.app.EXTRA_NAVIGATION_ROUTE", "music")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    public static void openMusicHome(Context context) {
        context.startActivity(musicHomeIntent(context));
    }
}
