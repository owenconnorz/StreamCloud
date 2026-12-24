package com.newtube.mobile.ui.common;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.widget.RemoteViews;

import com.liskovsoft.smartyoutubetv2.tv.R;

/** MEETUBE(widget): how solid both home screen widgets' glass is, 0 (clear) to 100 (solid). */
public final class WidgetGlass {
    private static final String PREF = "widget_glass_opacity";
    /** The look the widgets shipped with. */
    public static final int DEFAULT = 63;

    private WidgetGlass() {
    }

    public static int opacity(Context context) {
        return prefs(context).getInt(PREF, DEFAULT);
    }

    /** Saves it and redraws every placed widget. */
    public static void setOpacity(Context context, int percent) {
        prefs(context).edit().putInt(PREF, percent).apply();
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        int[] ids = manager.getAppWidgetIds(new ComponentName(app, QuickActionsWidget.class));
        if (ids.length > 0) new QuickActionsWidget().onUpdate(app, manager, ids);
        com.newtube.mobile.ui.playback.NowPlayingWidget.refresh(app);
    }

    static void applyTo(RemoteViews views, int percent) {
        views.setInt(R.id.widget_glass, "setImageAlpha", Math.round(percent * 2.55f));
    }

    public static void apply(Context context, RemoteViews views) {
        applyTo(views, opacity(context));
    }

    @SuppressWarnings("deprecation")
    private static android.content.SharedPreferences prefs(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }
}
