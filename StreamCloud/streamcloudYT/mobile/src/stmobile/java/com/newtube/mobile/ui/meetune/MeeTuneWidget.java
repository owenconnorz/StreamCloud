package com.newtube.mobile.ui.streamcloudmusic;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.support.v4.media.session.MediaControllerCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.widget.RemoteViews;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.AppShortcuts;
import com.newtube.mobile.ui.playback.NowPlayingWidget;

import java.util.Arrays;
import java.util.Objects;

/**
 * StreamCloud Music's two home screen widgets, a cover card ({@link Square}) and a glass pill
 * ({@link Pill}). They show the song playing, else the last one, paused where it was
 * (StreamCloudMusic#resumeState): play goes on from there, even after a restart. No app logo on either.
 */
class StreamCloudMusicWidgetBase extends AppWidgetProvider {
    public static class Square extends StreamCloudMusicWidgetBase {
    }

    public static class Pill extends StreamCloudMusicWidgetBase {
    }

    private static final String ACTION_PREVIOUS = "com.streamcloud.app.action.STREAMCLOUD_MUSIC_PREVIOUS";
    private static final String ACTION_PLAY_PAUSE = "com.streamcloud.app.action.STREAMCLOUD_MUSIC_PLAY_PAUSE";
    private static final String ACTION_NEXT = "com.streamcloud.app.action.STREAMCLOUD_MUSIC_NEXT";
    private static final String ACTION_SHUFFLE = "com.streamcloud.app.action.STREAMCLOUD_MUSIC_SHUFFLE";
    private static final String LEGACY_ACTION_PREVIOUS = "io.yash.meetube.meetune.widget.PREVIOUS";
    private static final String LEGACY_ACTION_PLAY_PAUSE = "io.yash.meetube.meetune.widget.PLAY_PAUSE";
    private static final String LEGACY_ACTION_NEXT = "io.yash.meetube.meetune.widget.NEXT";
    private static final String LEGACY_ACTION_SHUFFLE = "io.yash.meetube.meetune.widget.SHUFFLE";
    /** The look the widgets came with, as MeeTube's own. */
    static final int DEFAULT_GLASS = 63;

    private static boolean sPlaying;
    @Nullable
    private static PendingIntent sOpen;
    /** {title, artist, art, playing, live}; {null} with nothing to show. The last drawn, to skip repeats. */
    @Nullable
    private static volatile Object[] sShown;
    /** MEETUNE: widget updates are binder calls and bitmap work, off the main thread (~130 ms as a song opened), in order. */
    private static final java.util.concurrent.Executor WORK = java.util.concurrent.Executors.newSingleThreadExecutor();
    /** The saved song's cover, loaded once (no player has it after a restart). */
    @Nullable
    private static String sIdleArtUrl;
    @Nullable
    private static Bitmap sIdleArt;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refresh(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (ACTION_SHUFFLE.equals(action) || LEGACY_ACTION_SHUFFLE.equals(action)) {
            StreamCloudMusic.setShuffle(context, !StreamCloudMusic.shuffle(context));
            refresh(context);
            return;
        }
        if (!ACTION_PREVIOUS.equals(action) && !LEGACY_ACTION_PREVIOUS.equals(action)
                && !ACTION_PLAY_PAUSE.equals(action) && !LEGACY_ACTION_PLAY_PAUSE.equals(action)
                && !ACTION_NEXT.equals(action) && !LEGACY_ACTION_NEXT.equals(action)) return;
        MediaSessionCompat session = NowPlayingWidget.session();
        if (session == null) { // the app was killed under a playing widget: the saved song, paused
            idle(context);
            return;
        }
        MediaControllerCompat.TransportControls controls = session.getController().getTransportControls();
        if (ACTION_PREVIOUS.equals(action) || LEGACY_ACTION_PREVIOUS.equals(action)) controls.skipToPrevious();
        else if (ACTION_NEXT.equals(action) || LEGACY_ACTION_NEXT.equals(action)) controls.skipToNext();
        else if (sPlaying) controls.pause();
        else controls.play();
    }

    /** Redraws both as they are (the glass changed, a widget was placed). */
    public static void refresh(Context context) {
        Context app = context.getApplicationContext();
        WORK.execute(() -> { // after the draws already asked for
            Object[] shown = sShown;
            sShown = null;
            if (shown == null || shown.length == 1 || !(Boolean) shown[4]) idle(app);
            else show(app, (String) shown[0], (String) shown[1], (Bitmap) shown[2], (Boolean) shown[3], sOpen);
        });
    }

    /** A MeeTune song in the player, playing or paused. */
    public static void show(Context context, String title, @Nullable String artist, @Nullable Bitmap art,
                            boolean playing, @Nullable PendingIntent open) {
        sPlaying = playing;
        sOpen = open;
        draw(context, new Object[] {title, artist, art, playing, true});
    }

    /** No MeeTune song in the player: the last one, paused, its cover loaded when not yet known. */
    public static void idle(Context context) {
        sPlaying = false;
        if (!hasWidgets(context)) return;
        org.json.JSONObject saved = StreamCloudMusic.resumeState(context);
        if (saved == null) {
            draw(context, new Object[] {null});
            return;
        }
        String url = saved.optString("art", null);
        Bitmap art = Objects.equals(url, sIdleArtUrl) ? sIdleArt : null;
        draw(context, new Object[] {saved.optString("t"), saved.optString("a"), art, false, false});
        if (art != null || url == null) return;
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                Bitmap loaded = Glide.with(app).asBitmap().load(url).submit(360, 360).get();
                new Handler(Looper.getMainLooper()).post(() -> {
                    sIdleArtUrl = url;
                    sIdleArt = loaded;
                    Object[] shown = sShown;
                    if (shown != null && shown.length > 1 && !(Boolean) shown[4]) idle(app);
                });
            } catch (Exception e) {
        android.util.Log.w("StreamCloudMusicWidget", "cover: " + e);
            }
        }, "StreamCloudMusicWidget").start();
    }

    private static void draw(Context context, Object[] state) {
        Context app = context.getApplicationContext();
        WORK.execute(() -> {
            if (Arrays.equals(state, sShown) || !hasWidgets(app)) return;
            sShown = state;
            AppWidgetManager manager = AppWidgetManager.getInstance(app);
            push(app, manager, Square.class, R.layout.widget_streamcloud_music_square, state);
            push(app, manager, Pill.class, R.layout.widget_streamcloud_music_pill, state);
        });
    }

    private static void push(Context context, AppWidgetManager manager, Class<?> type, int layout, Object[] state) {
        ComponentName name = new ComponentName(context, type);
        if (manager.getAppWidgetIds(name).length == 0) return;
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        boolean square = type == Square.class;
        boolean any = state.length > 1;
        boolean live = any && (Boolean) state[4];
        boolean playing = any && (Boolean) state[3];
        views.setTextViewText(R.id.streamcloud_music_widget_title, any ? (String) state[0] : context.getString(R.string.streamcloud_music_name));
        views.setTextViewText(R.id.streamcloud_music_widget_artist, any ? Objects.toString(state[1], "")
                : context.getString(R.string.widget_nothing_playing));
        Bitmap art = any ? (Bitmap) state[2] : null;
        // Small copies: a widget's whole update goes through a 1 MB binder parcel.
        if (art != null) views.setImageViewBitmap(R.id.streamcloud_music_widget_art, square ? scaled(art, 360) : round(art, 160));
        else views.setImageViewResource(R.id.streamcloud_music_widget_art, square ? android.R.color.transparent : R.drawable.bg_streamcloud_music_widget_art);
        views.setImageViewResource(R.id.streamcloud_music_widget_play, playing ? R.drawable.ic_streamcloud_music_pause : R.drawable.ic_streamcloud_music_play);
        views.setInt(R.id.streamcloud_music_widget_shuffle, "setColorFilter", ContextCompat.getColor(context,
                StreamCloudMusic.shuffle(context) ? R.color.mobile_color_link : R.color.mobile_color_on_surface));
        int alpha = Math.round(glass(context) * 2.55f);
        views.setInt(R.id.streamcloud_music_widget_glass, "setImageAlpha", alpha);
        if (square) {
            views.setInt(R.id.streamcloud_music_widget_art, "setImageAlpha", alpha);
            views.setInt(R.id.streamcloud_music_widget_scrim, "setImageAlpha", alpha);
        }

        PendingIntent open = live && sOpen != null ? sOpen : AppShortcuts.open(context, AppShortcuts.STREAMCLOUD_MUSIC);
        views.setOnClickPendingIntent(R.id.streamcloud_music_widget_root, open);
        if (live) {
            views.setOnClickPendingIntent(R.id.streamcloud_music_widget_previous, button(context, ACTION_PREVIOUS));
            views.setOnClickPendingIntent(R.id.streamcloud_music_widget_play, button(context, ACTION_PLAY_PAUSE));
            views.setOnClickPendingIntent(R.id.streamcloud_music_widget_next, button(context, ACTION_NEXT));
        } else { // nothing in the player: MeeTune opens and the saved song goes on
            PendingIntent resume = any ? AppShortcuts.open(context, AppShortcuts.STREAMCLOUD_MUSIC_RESUME) : open;
            views.setOnClickPendingIntent(R.id.streamcloud_music_widget_previous, resume);
            views.setOnClickPendingIntent(R.id.streamcloud_music_widget_play, resume);
            views.setOnClickPendingIntent(R.id.streamcloud_music_widget_next, resume);
        }
        views.setOnClickPendingIntent(R.id.streamcloud_music_widget_shuffle, button(context, ACTION_SHUFFLE));
        manager.updateAppWidget(name, views);
    }

    /** How solid the widgets' glass (and the card's cover) is, 0 clear to 100 solid. */
    static int glass(Context context) {
        return StreamCloudMusic.prefs(context).getInt("widget_glass", DEFAULT_GLASS);
    }

    static void setGlass(Context context, int percent) {
        StreamCloudMusic.prefs(context).edit().putInt("widget_glass", percent).apply();
        refresh(context.getApplicationContext());
    }

    private static boolean hasWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        return manager != null && (manager.getAppWidgetIds(new ComponentName(context, Square.class)).length > 0
                || manager.getAppWidgetIds(new ComponentName(context, Pill.class)).length > 0);
    }

    private static Bitmap scaled(Bitmap art, int size) {
        return Bitmap.createScaledBitmap(art, size, Math.max(1, size * art.getHeight() / art.getWidth()), true);
    }

    /** The cover cut to a circle (a widget's ImageView can't clip itself before Android 12). */
    static Bitmap round(Bitmap art, int size) {
        int side = Math.min(art.getWidth(), art.getHeight());
        Bitmap square = Bitmap.createBitmap(art, (art.getWidth() - side) / 2, (art.getHeight() - side) / 2, side, side);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        BitmapShader shader = new BitmapShader(Bitmap.createScaledBitmap(square, size, size, true),
                Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        paint.setShader(shader);
        new Canvas(out).drawCircle(size / 2f, size / 2f, size / 2f, paint);
        return out;
    }

    private static PendingIntent button(Context context, String action) {
        Intent intent = new Intent(context, Square.class).setAction(action);
        return PendingIntent.getBroadcast(context, action.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
