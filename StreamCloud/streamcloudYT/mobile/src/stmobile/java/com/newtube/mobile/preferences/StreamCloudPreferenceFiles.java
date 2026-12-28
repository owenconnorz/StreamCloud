package com.newtube.mobile.preferences;

import android.content.Context;
import android.content.SharedPreferences;

import com.newtube.mobile.player.StreamCloudPlayerPreferences;

public final class StreamCloudPreferenceFiles {
    public static final String UI_LEGACY = "meetube_ui";
    public static final String UI_CURRENT = "streamcloud_ui_preferences";
    public static final String BACKGROUND_LEGACY = "meetube_background";
    public static final String BACKGROUND_CURRENT = "streamcloud_background_preferences";
    public static final String PERFORMANCE_LEGACY = "meetube_performance";
    public static final String PERFORMANCE_CURRENT = "streamcloud_performance_preferences";
    public static final String PLAYER_UI_LEGACY = "meetube_player_ui";
    public static final String PLAYER_UI_CURRENT = "streamcloud_player_ui_preferences";
    public static final String NAV_TABS_LEGACY = "meetube_nav_tabs";
    public static final String NAV_TABS_CURRENT = "streamcloud_nav_tabs_preferences";
    public static final String LOADER_LEGACY = "meetube_loader";
    public static final String LOADER_CURRENT = "streamcloud_loader_preferences";
    public static final String SHORTS_LEGACY = "meetube_shorts";
    public static final String SHORTS_CURRENT = "streamcloud_shorts_preferences";
    public static final String SHORTS_SMOOTH_LEGACY = "meetube_shorts_smooth";
    public static final String SHORTS_SMOOTH_CURRENT = "streamcloud_shorts_smooth_preferences";
    public static final String SETTINGS_SEARCH_LEGACY = "meetube_settings_search";
    public static final String SETTINGS_SEARCH_CURRENT = "streamcloud_settings_search_preferences";
    public static final String SEEN_CHANNELS_LEGACY = "meetube_seen_channels";
    public static final String SEEN_CHANNELS_CURRENT = "streamcloud_seen_channels_preferences";
    public static final String SHAKE_LEGACY = "meetube_shake";
    public static final String SHAKE_CURRENT = "streamcloud_shake_preferences";
    public static final String USAGE_LEGACY = "meetube_usage";
    public static final String USAGE_CURRENT = "streamcloud_usage_preferences";
    public static final String CHANNEL_AVATARS_LEGACY = "meetube_channel_avatars";
    public static final String CHANNEL_AVATARS_CURRENT = "streamcloud_channel_avatars_preferences";
    public static final String STRETCH_LEGACY = "meetube_stretch";
    public static final String STRETCH_CURRENT = "streamcloud_stretch_preferences";

    public static final String[][] MIGRATED_FILES = {
            {StreamCloudAppPreferences.LEGACY_NAME, StreamCloudAppPreferences.CURRENT_NAME},
            {StreamCloudPlayerPreferences.LEGACY_NAME, StreamCloudPlayerPreferences.CURRENT_NAME},
            {UI_LEGACY, UI_CURRENT},
            {BACKGROUND_LEGACY, BACKGROUND_CURRENT},
            {PERFORMANCE_LEGACY, PERFORMANCE_CURRENT},
            {PLAYER_UI_LEGACY, PLAYER_UI_CURRENT},
            {NAV_TABS_LEGACY, NAV_TABS_CURRENT},
            {LOADER_LEGACY, LOADER_CURRENT},
            {SHORTS_LEGACY, SHORTS_CURRENT},
            {SHORTS_SMOOTH_LEGACY, SHORTS_SMOOTH_CURRENT},
            {SETTINGS_SEARCH_LEGACY, SETTINGS_SEARCH_CURRENT},
            {SEEN_CHANNELS_LEGACY, SEEN_CHANNELS_CURRENT},
            {SHAKE_LEGACY, SHAKE_CURRENT},
            {USAGE_LEGACY, USAGE_CURRENT},
            {CHANNEL_AVATARS_LEGACY, CHANNEL_AVATARS_CURRENT},
            {STRETCH_LEGACY, STRETCH_CURRENT}
    };

    private StreamCloudPreferenceFiles() {
    }

    public static SharedPreferences open(Context context, String legacyName) {
        for (String[] names : MIGRATED_FILES) {
            if (names[0].equals(legacyName)) {
                return StreamCloudPreferenceStore.shared(context, names[1], names[0]);
            }
        }
        throw new IllegalArgumentException("Unknown legacy preferences: " + legacyName);
    }
}
