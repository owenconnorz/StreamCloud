package com.newtube.mobile.downloads;

import android.content.Context;
import android.content.SharedPreferences;

import com.newtube.mobile.preferences.StreamCloudPreferenceStore;

final class StreamCloudDownloadPreferences {
    private static final String CURRENT_NAME = "streamcloud_download_preferences";
    private static final String LEGACY_NAME = "meetube_downloads";

    private StreamCloudDownloadPreferences() {
    }

    static SharedPreferences get(Context context) {
        return StreamCloudPreferenceStore.get(context, CURRENT_NAME, LEGACY_NAME);
    }

    static void edit(Context context, StreamCloudPreferenceStore.EditorChange change) {
        StreamCloudPreferenceStore.edit(context, CURRENT_NAME, LEGACY_NAME, change);
    }
}
