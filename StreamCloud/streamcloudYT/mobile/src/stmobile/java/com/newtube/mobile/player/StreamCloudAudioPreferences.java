package com.newtube.mobile.player;

import android.content.Context;
import android.content.SharedPreferences;

import com.newtube.mobile.preferences.StreamCloudPreferenceStore;

/** StreamCloud audio preference file, migrated from and mirrored to the older file. */
public final class StreamCloudAudioPreferences {
    private static final String CURRENT_NAME = "streamcloud_audio_preferences";
    private static final String LEGACY_NAME = "meetube_audio";

    private StreamCloudAudioPreferences() {
    }

    public interface EditorChange extends StreamCloudPreferenceStore.EditorChange {
    }

    public static SharedPreferences get(Context context) {
        return StreamCloudPreferenceStore.get(context, CURRENT_NAME, LEGACY_NAME);
    }

    public static void edit(Context context, EditorChange change) {
        StreamCloudPreferenceStore.edit(context, CURRENT_NAME, LEGACY_NAME, change);
    }
}
