package com.newtube.mobile.player;

import android.content.Context;
import android.content.SharedPreferences;

import com.newtube.mobile.preferences.StreamCloudPreferenceStore;

/** Playback settings migrated from and mirrored to the older shared preference file. */
public final class StreamCloudPlayerPreferences {
    public static final String CURRENT_NAME = "streamcloud_player_preferences";
    public static final String LEGACY_NAME = "meetube_player";

    private StreamCloudPlayerPreferences() {
    }

    public static SharedPreferences get(Context context) {
        return StreamCloudPreferenceStore.get(context, CURRENT_NAME, LEGACY_NAME);
    }

    public static void edit(Context context, StreamCloudPreferenceStore.EditorChange change) {
        StreamCloudPreferenceStore.edit(context, CURRENT_NAME, LEGACY_NAME, change);
    }
}
