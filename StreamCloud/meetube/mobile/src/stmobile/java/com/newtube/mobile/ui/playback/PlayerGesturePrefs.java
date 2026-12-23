package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * NEWTUBE(gestures): the switches for the player's optional swipes (issue #12), both on by default:
 * up and down on the sides of the fullscreen video set the brightness (left) and the volume
 * (right), and sideways anywhere on the video seeks. The fullscreen swipes (up into it, down out
 * of it) and swipe down to minimize are YouTube's own and always on.
 *
 * <p>A private preferences file, like the mobile flavor's other one-off stores (CastPrefs,
 * ThemeMode). The player reads the switches when a swipe starts, so a change applies to the next
 * swipe without a restart.</p>
 */
public final class PlayerGesturePrefs {

    private static final String PREFS_NAME = "newtube_gestures";
    private static final String KEY_LEVEL_SWIPES = "level_swipes";
    private static final String KEY_SEEK_SWIPE = "seek_swipe";
    private static final String KEY_BRIGHTNESS_SWIPE = "brightness_swipe";
    private static final String KEY_VOLUME_SWIPE = "volume_swipe";
    private static final String KEY_REMEMBER_BRIGHTNESS = "remember_brightness";
    private static final String KEY_BRIGHTNESS = "brightness";
    private static final String KEY_HOLD_SPEED = "hold_speed";
    private static final String KEY_AUTO_FULLSCREEN = "auto_fullscreen";

    private PlayerGesturePrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * MEETUBE(issue #333): swipe up and down on the left of the fullscreen video for brightness, on
     * the right for volume, each its own switch. Both start from the old shared one (KEY_LEVEL_SWIPES).
     */
    public static boolean isBrightnessSwipeOn(Context context) {
        return prefs(context).getBoolean(KEY_BRIGHTNESS_SWIPE, levelSwipes(context));
    }

    public static void setBrightnessSwipeOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_BRIGHTNESS_SWIPE, on).apply();
    }

    public static boolean isVolumeSwipeOn(Context context) {
        return prefs(context).getBoolean(KEY_VOLUME_SWIPE, levelSwipes(context));
    }

    public static void setVolumeSwipeOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_VOLUME_SWIPE, on).apply();
    }

    private static boolean levelSwipes(Context context) {
        return prefs(context).getBoolean(KEY_LEVEL_SWIPES, true);
    }

    /**
     * MEETUBE(issue #420): the swiped brightness comes back on every video, after a restart too.
     * Off, it lasts the app session for a few hours (SwipeLevels).
     */
    public static boolean isRememberBrightnessOn(Context context) {
        return prefs(context).getBoolean(KEY_REMEMBER_BRIGHTNESS, false);
    }

    public static void setRememberBrightnessOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_REMEMBER_BRIGHTNESS, on).apply();
    }

    /** The saved brightness 0..1, or -1 for the phone's own. */
    static float savedBrightness(Context context) {
        return prefs(context).getFloat(KEY_BRIGHTNESS, -1f);
    }

    static void saveBrightness(Context context, float level) {
        prefs(context).edit().putFloat(KEY_BRIGHTNESS, level).apply();
    }

    /** Swipe sideways on the video to seek. */
    public static boolean isSeekSwipeOn(Context context) {
        return prefs(context).getBoolean(KEY_SEEK_SWIPE, true);
    }

    public static void setSeekSwipeOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_SEEK_SWIPE, on).apply();
    }

    /** Press and hold the video for 2x; off, a hold does nothing. */
    public static boolean isHoldSpeedOn(Context context) {
        return prefs(context).getBoolean(KEY_HOLD_SPEED, true);
    }

    public static void setHoldSpeedOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_HOLD_SPEED, on).apply();
    }

    /** A wide video goes straight to landscape full screen when it opens upright; off by default. */
    public static boolean isAutoFullscreenOn(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_FULLSCREEN, false);
    }

    public static void setAutoFullscreenOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_AUTO_FULLSCREEN, on).apply();
    }
}
