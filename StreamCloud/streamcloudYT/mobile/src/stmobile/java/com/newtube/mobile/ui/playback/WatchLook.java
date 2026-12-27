package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.SharedPreferences;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * MEETUBE(watch-look): Settings > Customization - the watch page compact (default) or classic, and
 * which player buttons show (PlayerButton reads them).
 */
public final class WatchLook {
    private static final String PREFS = "meetube_ui";
    private static final String KEY_CLASSIC = "watch_classic";
    private static final String KEY_HIDDEN = "player_button_hidden_";

    private WatchLook() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isClassic(Context context) {
        return prefs(context).getBoolean(KEY_CLASSIC, false);
    }

    public static void setClassic(Context context, boolean classic) {
        prefs(context).edit().putBoolean(KEY_CLASSIC, classic).apply();
    }

    /** Settings > Player buttons > Speed button: the top bar button a speed button takes the place
     *  of ("mobile_player_cast", "mobile_player_subtitles" or "mobile_player_audio"), or "" for none. */
    public static String speedReplaces(Context context) {
        return prefs(context).getString("speed_button_for", "");
    }

    public static void setSpeedReplaces(Context context, String button) {
        prefs(context).edit().putString("speed_button_for", button).apply();
        if (!button.isEmpty()) {
            setShown(context, button, true); // picking a hidden spot would show nothing
        }
    }

    /** {@code button} is the layout id's name ("mobile_player_cast"). */
    public static boolean isShown(Context context, String button) {
        // the Yandex voice button starts hidden: the viewer turns it on in Player buttons
        SharedPreferences prefs = prefs(context);
        String key = KEY_HIDDEN + button;
        if ("mobile_player_streamcloud_music".equals(button) && !prefs.contains(key)) {
            String legacy = KEY_HIDDEN + "mobile_player_meetune";
            if (prefs.contains(legacy)) {
                prefs.edit().putBoolean(key, prefs.getBoolean(legacy, false)).apply();
            }
        }
        return !prefs.getBoolean(key, "mobile_player_voice_pill".equals(button));
    }

    public static void setShown(Context context, String button, boolean shown) {
        prefs(context).edit().putBoolean(KEY_HIDDEN + button, !shown).apply();
    }

    /** The speed, quality and audio track buttons by the seek bar: round icons, or text pills ("1x"). */
    public static boolean iconPills(Context context) {
        return prefs(context).getBoolean("player_pills_icons", false);
    }

    public static void setIconPills(Context context, boolean icons) {
        prefs(context).edit().putBoolean("player_pills_icons", icons).apply();
    }

    // MEETUBE(issue #597): the gear menu's rows, by label, for videos and for Shorts each. "More" has no
    // switch, so the sheet is never empty.
    public static final int[] VIDEO_MENU = {R.string.mobile_player_quality, R.string.mobile_player_audio_track,
            R.string.mobile_player_subtitles, R.string.mobile_transcript, R.string.mobile_ask_title,
            R.string.mobile_player_speed, R.string.mobile_settings_equalizer, R.string.mobile_settings_volume_boost,
            R.string.mobile_player_autoplay, R.string.mobile_player_sleep_timer, R.string.mobile_player_pip,
            R.string.mobile_settings_ambient};
    /** Shorts have all of those, and these. */
    public static final int[] SHORTS_MENU = {R.string.mobile_menu_watch_regular, R.string.mobile_shorts_autoscroll,
            R.string.not_interested, R.string.not_recommend_channel};

    /** What a gear menu row is called in {@link #isShown}. */
    public static String menuKey(Context context, boolean shorts, int label) {
        return (shorts ? "shorts_menu_" : "video_menu_") + context.getResources().getResourceEntryName(label);
    }

    // The watch page's button row in the order picked in Settings > Player buttons (#393).
    public static final String KEY_ORDER = "watch_button_order";
    /** Layout id names, in the layouts' own order; Like stands for its Like / Dislike pill. */
    public static final String[] WATCH_BUTTONS = {"mobile_watch_like", "mobile_watch_save", "mobile_watch_share",
            "mobile_watch_ask", "mobile_watch_music", "mobile_watch_download"};

    public static java.util.List<String> watchOrder(Context context) {
        return order(context, KEY_ORDER, WATCH_BUTTONS);
    }

    public static void setWatchOrder(Context context, java.util.List<String> order) {
        setOrder(context, KEY_ORDER, order);
    }

    // The Shorts player's buttons: the column on the right and the top-right row, each in its own order.
    public static final String KEY_SHORTS_SIDE = "shorts_side_order";
    public static final String KEY_SHORTS_TOP = "shorts_top_order";
    public static final String[] SHORTS_SIDE = {"mobile_shorts_like", "mobile_shorts_dislike", "mobile_shorts_comments",
            "mobile_shorts_share", "mobile_shorts_save", "mobile_shorts_more"};
    public static final String[] SHORTS_TOP = {"mobile_shorts_download", "mobile_shorts_mute", "mobile_shorts_search"};
    // The column's side (left for left-handed use) and the extra space between its buttons, in dp.
    private static final String KEY_SHORTS_LEFT = "shorts_side_left";
    private static final String KEY_SHORTS_GAP = "shorts_side_gap";
    public static final int SHORTS_GAP_MAX = 24;

    public static boolean shortsLeft(Context context) {
        return prefs(context).getBoolean(KEY_SHORTS_LEFT, false);
    }

    public static void setShortsLeft(Context context, boolean left) {
        prefs(context).edit().putBoolean(KEY_SHORTS_LEFT, left).apply();
    }

    public static int shortsGap(Context context) {
        return Math.max(0, Math.min(SHORTS_GAP_MAX, prefs(context).getInt(KEY_SHORTS_GAP, 0)));
    }

    public static void setShortsGap(Context context, int dp) {
        prefs(context).edit().putInt(KEY_SHORTS_GAP, dp).apply();
    }

    /** The saved order of {@code buttons}; unknown names drop out, a button added later goes last. */
    public static java.util.List<String> order(Context context, String key, String[] buttons) {
        java.util.List<String> order = new java.util.ArrayList<>();
        java.util.List<String> known = java.util.Arrays.asList(buttons);
        for (String b : prefs(context).getString(key, "").split(",")) {
            if (known.contains(b) && !order.contains(b)) order.add(b);
        }
        for (String b : buttons) {
            if (!order.contains(b)) order.add(b);
        }
        return order;
    }

    public static void setOrder(Context context, String key, java.util.List<String> order) {
        prefs(context).edit().putString(key, android.text.TextUtils.join(",", order)).apply();
    }

    /** Moves the row's buttons into the saved order and hides the hidden ones; the first keeps the row's lead-in margin. */
    static void arrangeWatchButtons(android.app.Activity activity) {
        android.view.View save = activity.findViewById(com.liskovsoft.smartyoutubetv2.tv.R.id.mobile_watch_save);
        if (save == null || !(save.getParent() instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup row = (android.view.ViewGroup) save.getParent();
        java.util.List<android.view.View> chips = new java.util.ArrayList<>();
        for (String name : watchOrder(activity)) {
            android.view.View v = activity.findViewById(activity.getResources().getIdentifier(name, "id", activity.getPackageName()));
            while (v != null && v.getParent() != row) {
                v = v.getParent() instanceof android.view.View ? (android.view.View) v.getParent() : null;
            }
            if (v != null && !chips.contains(v)) {
                chips.add(v);
                // #400: a button hidden in Settings > Player buttons. Music and Download come and go
                // with the video, so their own code checks isShown too.
                if (!isShown(activity, name)) v.setVisibility(android.view.View.GONE);
                else if (!"mobile_watch_music".equals(name) && !"mobile_watch_download".equals(name)) {
                    v.setVisibility(android.view.View.VISIBLE);
                }
            }
        }
        if (chips.size() < 2) return;
        int first = margin(row.getChildAt(0)), rest = margin(row.getChildAt(1));
        for (android.view.View chip : chips) {
            row.removeView(chip);
            row.addView(chip);
        }
        for (int i = 0; i < row.getChildCount(); i++) {
            android.view.View chip = row.getChildAt(i);
            if (chip.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
                ((android.view.ViewGroup.MarginLayoutParams) chip.getLayoutParams()).setMarginStart(i == 0 ? first : rest);
            }
        }
    }

    private static int margin(android.view.View v) {
        return v.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams
                ? ((android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams()).getMarginStart() : 0;
    }
}
