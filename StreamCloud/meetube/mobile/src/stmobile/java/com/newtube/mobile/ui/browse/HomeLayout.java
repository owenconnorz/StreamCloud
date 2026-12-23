package com.newtube.mobile.ui.browse;

import android.content.Context;

/** MEETUBE(home-rows): Settings > General > Home layout - one feed (default) or SmartTube's rows. */
public final class HomeLayout {
    private static final String PREFS = "meetube_ui";
    private static final String KEY_ROWS = "home_rows";
    private static final String KEY_VIDEO_LIST = "video_list";
    private static final String KEY_VIDEO_LAYOUT = "video_layout";
    private static final String KEY_SHORTS_SHELF = "home_shorts_shelf";

    private HomeLayout() {
    }

    public static boolean isRows(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ROWS, false);
    }

    public static void setRows(Context context, boolean rows) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ROWS, rows).apply();
    }

    /**
     * MEETUBE(list layout, issue #82; grid, issue #575): Settings > Video layout - videos as cards
     * (default), list rows or a grid. Before #575 a boolean under {@code video_list}, still read.
     */
    public static int videoLayout(Context context) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return prefs.getInt(KEY_VIDEO_LAYOUT, prefs.getBoolean(KEY_VIDEO_LIST, false) ? LIST : CARDS);
    }

    public static void setVideoLayout(Context context, int layout) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_VIDEO_LAYOUT, layout).apply();
    }

    /** Issue #92: pages that can have their own video layout, else follow {@link #videoLayout(Context)}. */
    public static final String PAGE_HOME = "home";
    public static final String PAGE_SUBSCRIPTIONS = "subscriptions";
    /** History, Downloads and the other tabs. */
    public static final String PAGE_LIBRARY = "library";
    /** Watch later, Liked videos and every other playlist. */
    public static final String PAGE_PLAYLISTS = "playlists";
    public static final String PAGE_CHANNELS = "channels";
    public static final String PAGE_SEARCH = "search";
    public static final String PAGE_UP_NEXT = "up_next";

    public static final int FOLLOW = -1;
    public static final int CARDS = 0;
    public static final int LIST = 1;
    /** Issue #575: cards two to a phone row, title and details under each thumbnail. */
    public static final int GRID = 2;

    /** This page's layout: its own when set, else the app-wide one. */
    public static int layoutOf(Context context, String page) {
        int own = videoLayout(context, page);
        return own == FOLLOW ? videoLayout(context) : own;
    }

    public static boolean isVideoList(Context context, String page) {
        return layoutOf(context, page) == LIST;
    }

    /** Issue #575: 2 in Grid (a video card takes half its usual columns), else 1. */
    public static int gridFactor(Context context, String page) {
        return layoutOf(context, page) == GRID ? 2 : 1;
    }

    /** {@link #FOLLOW}, {@link #CARDS}, {@link #LIST} or {@link #GRID}. */
    public static int videoLayout(Context context, String page) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_VIDEO_LIST + "_" + page, FOLLOW);
    }

    public static void setVideoLayout(Context context, String page, int layout) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_VIDEO_LIST + "_" + page, layout).apply();
    }

    /** MEETUBE(issue #43): Settings > Shorts on Home - Home's Shorts rows as a sideways shelf (default) or left out. */
    public static boolean isShortsShelf(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SHORTS_SHELF, true)
                && !com.newtube.mobile.ui.common.ShortsFilter.off(context);
    }

    public static void setShortsShelf(Context context, boolean shelf) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SHORTS_SHELF, shelf).apply();
    }
}
