package com.newtube.mobile.ui.common;

import android.view.View;

/** MEETUBE(glass): wires a {@link GlassView} to the {@link GlassSource} it frosts. */
public final class Glass {
    private static final String PREFS = "meetube_app";
    private static final String KEY_LIQUID = "liquid_glass";
    private static final String KEY_YOUTUBE_GLASS = "youtube_glass_enabled";
    private static final String KEY_MUSIC_GLASS = "music_glass_enabled";
    private static volatile Boolean sYoutubeGlassEnabled;
    private static volatile Boolean sMusicGlassEnabled;
    private static volatile android.content.SharedPreferences sGlassPreferences;
    private static final android.content.SharedPreferences.OnSharedPreferenceChangeListener GLASS_SETTINGS_LISTENER =
            (preferences, key) -> {
                if (key == null || KEY_YOUTUBE_GLASS.equals(key)) sYoutubeGlassEnabled = preferences.getBoolean(KEY_YOUTUBE_GLASS, true);
                if (key == null || KEY_MUSIC_GLASS.equals(key)) sMusicGlassEnabled = preferences.getBoolean(KEY_MUSIC_GLASS, true);
            };
    private static final String KEY_PLAYER_FROST = "player_frost"; // before Player buttons: read once, as its default
    private static final String KEY_PLAYER_BUTTONS = "player_buttons";

    private Glass() {
    }

    /** The Liquid glass setting: off, every glass is a plain frosted blur (no lens, light or grain). */
    public static boolean isLiquid(android.content.Context context) {
        return !BatterySaver.lite() // MEETUBE(issue #93)
                && context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean(KEY_LIQUID, true);
    }

    public static void setLiquid(android.content.Context context, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean(KEY_LIQUID, on).apply();
    }

    public static boolean isAppGlassEnabled(android.content.Context context, boolean music) {
        android.content.SharedPreferences preferences = appGlassPreferences(context);
        Boolean cached = music ? sMusicGlassEnabled : sYoutubeGlassEnabled;
        return cached != null ? cached : preferences.getBoolean(music ? KEY_MUSIC_GLASS : KEY_YOUTUBE_GLASS, true);
    }

    public static void setAppGlassEnabled(android.content.Context context, boolean music, boolean enabled) {
        android.content.SharedPreferences preferences = appGlassPreferences(context);
        if (music) sMusicGlassEnabled = enabled; else sYoutubeGlassEnabled = enabled;
        preferences.edit().putBoolean(music ? KEY_MUSIC_GLASS : KEY_YOUTUBE_GLASS, enabled).apply();
    }

    private static android.content.SharedPreferences appGlassPreferences(android.content.Context context) {
        android.content.SharedPreferences preferences = sGlassPreferences;
        if (preferences == null) {
            synchronized (Glass.class) {
                preferences = sGlassPreferences;
                if (preferences == null) {
                    preferences = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
                    sGlassPreferences = preferences;
                    sYoutubeGlassEnabled = preferences.getBoolean(KEY_YOUTUBE_GLASS, true);
                    sMusicGlassEnabled = preferences.getBoolean(KEY_MUSIC_GLASS, true);
                    preferences.registerOnSharedPreferenceChangeListener(GLASS_SETTINGS_LISTENER);
                }
            }
        }
        return preferences;
    }

    public static void refreshAppViews(android.view.View root) {
        if (root instanceof GlassView) {
            GlassView glass = (GlassView) root;
            glass.setAppGlassEnabled(isAppGlassEnabled(glass.getContext(), isMusicSurface(glass)));
        }
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) refreshAppViews(group.getChildAt(i));
        }
    }

    static boolean isMusicSurface(android.view.View view) {
        for (android.view.View current = view; current != null;) {
            if (current.getId() == com.liskovsoft.smartyoutubetv2.tv.R.id.streamcloud_music_root) return true;
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof android.view.View ? (android.view.View) parent : null;
        }
        android.content.Context context = view.getContext();
        while (context instanceof android.content.ContextWrapper) {
            Class<?> type = context.getClass();
            while (type != null) {
                if ("com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicActivity".equals(type.getName())) return true;
                type = type.getSuperclass();
            }
            context = ((android.content.ContextWrapper) context).getBaseContext();
        }
        return false;
    }

    /** The Player buttons setting's two looks for the controls over a video (and a short's). */
    public static final int BUTTONS_SEE_THROUGH = 0;
    /** Every disc re-blurs the video under it each frame. */
    public static final int BUTTONS_FROSTED = 1;
    /** The old third look, no discs: now the Glass circles switches, off (a saved Minimal turns them off). */
    private static final int OLD_MINIMAL = 2;

    /** See-through tinted discs by default; the old Frosted player buttons switch carries over. */
    public static int playerButtons(android.content.Context context) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
        int style = prefs.getInt(KEY_PLAYER_BUTTONS,
                prefs.getBoolean(KEY_PLAYER_FROST, false) ? BUTTONS_FROSTED : BUTTONS_SEE_THROUGH);
        if (style == OLD_MINIMAL) {
            return BUTTONS_SEE_THROUGH;
        }
        return style == BUTTONS_FROSTED && BatterySaver.lite() ? BUTTONS_SEE_THROUGH : style; // MEETUBE(issue #93)
    }

    public static void setPlayerButtons(android.content.Context context, int style) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putInt(KEY_PLAYER_BUTTONS, style).apply();
    }

    /** Settings > Player buttons: the Shorts buttons on their glass discs (on), or bare icons. */
    public static boolean shortsBubbles(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("shorts_bubbles", !wasMinimal(context));
    }

    /** The same for the video player's controls, normal and full screen (read when a video opens). */
    public static boolean playerBubbles(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("player_bubbles", !wasMinimal(context));
    }

    private static boolean wasMinimal(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getInt(KEY_PLAYER_BUTTONS, -1) == OLD_MINIMAL;
    }

    public static void setPlayerBubbles(android.content.Context context, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("player_bubbles", on).apply();
    }

    /**
     * One button's glass circle ({@code id}: its layout id's name), set in Settings > Player buttons;
     * unset, its player's switch above. The lock and its locked twin share one.
     */
    public static boolean buttonBubble(android.content.Context context, String id) {
        if ("mobile_player_unlock".equals(id)) {
            id = "mobile_player_lock";
        }
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("bubble_" + id,
                id.startsWith("mobile_shorts_") ? shortsBubbles(context) : playerBubbles(context));
    }

    public static void setButtonBubble(android.content.Context context, String id, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("bubble_" + id, on).apply();
    }

    /** Every button of the Shorts or the video player to {@code on}: the switch, with each button's own pick dropped. */
    public static void setAllBubbles(android.content.Context context, boolean shorts, boolean on) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
        android.content.SharedPreferences.Editor edit = prefs.edit()
                .putBoolean(shorts ? "shorts_bubbles" : "player_bubbles", on);
        String prefix = shorts ? "bubble_mobile_shorts_" : "bubble_mobile_player_";
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(prefix)) {
                edit.remove(key);
            }
        }
        edit.apply();
    }

    /** MEETUBE(smooth shorts): the Shorts buttons' glass as set now (the all-buttons switch, then each button's own). */
    public static java.util.Map<String, Boolean> shortsGlass(android.content.Context context) {
        java.util.Map<String, Boolean> state = new java.util.HashMap<>();
        state.put("shorts_bubbles", shortsBubbles(context));
        for (java.util.Map.Entry<String, ?> entry
                : context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getAll().entrySet()) {
            if (entry.getKey().startsWith("bubble_mobile_shorts_") && entry.getValue() instanceof Boolean) {
                state.put(entry.getKey(), (Boolean) entry.getValue());
            }
        }
        return state;
    }

    /** Puts back what {@link #shortsGlass} read. */
    public static void setShortsGlass(android.content.Context context, java.util.Map<String, Boolean> state) {
        setAllBubbles(context, true, !Boolean.FALSE.equals(state.get("shorts_bubbles")));
        android.content.SharedPreferences.Editor edit =
                context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit();
        for (java.util.Map.Entry<String, Boolean> entry : state.entrySet()) {
            if (entry.getKey().startsWith("bubble_mobile_shorts_")) {
                edit.putBoolean(entry.getKey(), entry.getValue());
            }
        }
        edit.apply();
    }

    public static void setShortsBubbles(android.content.Context context, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("shorts_bubbles", on).apply();
    }

    /** MEETUBE(glass segmented): Home's topic chips and the search filters, as separate pills or one glass segment. */
    public static final int CHIPS_PILLS = 0;
    public static final int CHIPS_SEGMENT = 1;

    public static int chipStyle(android.content.Context context) {
        // MEETUBE(youtube mode): the track, drawn as YouTube's text tabs, until the user picks a style
        // (issue #287: the pick used to snap back to Segment bubble while YouTube mode was on).
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getInt("chip_style", CHIPS_SEGMENT);
    }

    public static void setChipStyle(android.content.Context context, int style) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putInt("chip_style", style).apply();
    }

    public static boolean isPlayerFrost(android.content.Context context) {
        return playerButtons(context) == BUTTONS_FROSTED;
    }

    /** A top bar's frost tint: the page colour (black, or white in the light theme) at 70%, never washed out. */
    public static int barTint(android.content.Context context) {
        return (androidx.core.content.ContextCompat.getColor(context,
                com.liskovsoft.smartyoutubetv2.tv.R.color.mobile_color_background) & 0xFFFFFF) | 0xB3000000;
    }

    public static void blur(View glass, View source) {
        if (glass instanceof GlassView && source instanceof GlassSource) {
            ((GlassView) glass).setSource((GlassSource) source);
        }
    }
}
