package com.newtube.mobile.preferences;

import android.content.Context;
import android.content.SharedPreferences;

public final class StreamCloudAppPreferences {
    public static final String CURRENT_NAME = "streamcloud_app_preferences";
    public static final String LEGACY_NAME = "meetube_app";

    private StreamCloudAppPreferences() {
    }

    public static SharedPreferences get(Context context) {
        return StreamCloudPreferenceStore.shared(context, CURRENT_NAME, LEGACY_NAME);
    }
}
