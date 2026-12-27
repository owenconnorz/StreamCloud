package com.newtube.mobile.ui.common;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.concurrent.Executors;

/**
 * MEETUBE(issue #378): the app icon's menu (hold the icon): Shorts, Search, Subscriptions and MeeTune,
 * each one draggable onto the home screen. Every one goes through Splash, so a cold start runs its
 * set-up (prefs, master password) as the icon does; Home then hands over ({@link #take}).
 */
public final class AppShortcuts {
    public static final String SHORTS = "shorts";
    public static final String SEARCH = "search";
    public static final String SUBSCRIPTIONS = "subscriptions";
    public static final String STREAMCLOUD_MUSIC = "streamcloud_music";
    /** StreamCloud Music's widgets: open the player at its last song. */
    public static final String STREAMCLOUD_MUSIC_RESUME = "streamcloud_music_resume";
    private static final String LEGACY_MEETUNE = "meetune";
    private static final String LEGACY_MEETUNE_RESUME = "meetune_resume";
    /** Quick actions widget only. */
    public static final String HOME = "home";
    public static final String VOICE = "voice";
    private static final String ACTION = "com.streamcloud.app.action.MUSIC_SHORTCUT";
    private static final String LEGACY_ACTION = "io.yash.meetube.action.SHORTCUT";
    private static final String EXTRA_TARGET = "target";
    private static final String SPLASH = "com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity";
    /** Red of the app's heart. */
    private static final int RED = 0xFFFF2D55;

    @Nullable
    private static String sPending;

    private AppShortcuts() {
    }

    /** Called from Home: sets the menu's entries (a binder call, so off the main thread). */
    public static void publish(Context context) {
        if (true) return; // STREAMCLOUD: no shortcuts on StreamCloud's launcher icon
        Context app = context.getApplicationContext();
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                java.util.List<ShortcutInfoCompat> list = new java.util.ArrayList<>();
                if (!ShortsFilter.off(app)) { // MEETUBE: Settings > Advanced can turn Shorts and MeeTune off
                    list.add(build(app, SHORTS, R.string.header_shorts, glyph(app, R.drawable.ic_nav_shorts_fill), 0));
                }
                list.add(build(app, SEARCH, R.string.title_search, glyph(app, R.drawable.ic_mobile_search), 1));
                list.add(build(app, SUBSCRIPTIONS, R.string.header_subscriptions,
                        glyph(app, R.drawable.ic_nav_subscriptions_fill), 2));
                if (!com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.off(app)) {
                    list.add(streamcloudMusic(app));
                }
                ShortcutManagerCompat.setDynamicShortcuts(app, list);
            } catch (RuntimeException ignored) { // a rate limit or a vendor quirk: the menu is optional
            }
        });
    }

    /** MeeTune settings' Add to Home screen: the launcher asks where to place it. */
    public static boolean pinStreamCloudMusic(Activity activity) {
        return ShortcutManagerCompat.isRequestPinShortcutSupported(activity)
                && ShortcutManagerCompat.requestPinShortcut(activity, streamcloudMusic(activity), null);
    }

    /** Splash got an intent: one of ours waits for Home. */
    public static void fromIntent(@Nullable Intent intent) {
        if (intent != null && (ACTION.equals(intent.getAction()) || LEGACY_ACTION.equals(intent.getAction()))) {
            String target = intent.getStringExtra(EXTRA_TARGET);
            if (LEGACY_MEETUNE.equals(target)) target = STREAMCLOUD_MUSIC;
            else if (LEGACY_MEETUNE_RESUME.equals(target)) target = STREAMCLOUD_MUSIC_RESUME;
            sPending = target;
        }
    }

    /** Home, resumed: the shortcut it should open, once. */
    @Nullable
    public static String take() {
        String target = sPending;
        sPending = null;
        return target;
    }

    private static ShortcutInfoCompat streamcloudMusic(Context context) {
        return build(context, STREAMCLOUD_MUSIC, R.string.streamcloud_music_name, IconCompat.createWithResource(context,
                Build.VERSION.SDK_INT >= 26 ? R.mipmap.ic_streamcloud_music_shortcut : R.drawable.ic_streamcloud_music), 3);
    }

    private static Intent intent(Context context, String target) {
        // CLEAR_TOP: when an earlier shortcut or widget tap started the app's task, the same intent
        // is the task's base intent and Android only brought the task forward (whatever screen was
        // last open, MeeTube's), never delivering the target. With it, Splash is added on top.
        return new Intent(ACTION).setClassName(context, SPLASH).putExtra(EXTRA_TARGET, target)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    /** A widget's tap: the same way in as the icon's menu. */
    public static android.app.PendingIntent open(Context context, String target) {
        return android.app.PendingIntent.getActivity(context, target.hashCode(),
                intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
    }

    private static ShortcutInfoCompat build(Context context, String id, int label, IconCompat icon, int rank) {
        Intent intent = intent(context, id);
        return new ShortcutInfoCompat.Builder(context, id)
                .setShortLabel(context.getString(label))
                .setIcon(icon)
                .setIntent(intent)
                .setRank(rank)
                .build();
    }

    /** A tab's glyph in the app's red on white, as an adaptive icon (the launcher's shape). */
    private static IconCompat glyph(Context context, int drawable) {
        int size = Math.round(108 * context.getResources().getDisplayMetrics().density);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);
        Drawable d = ContextCompat.getDrawable(context, drawable).mutate();
        d.setTint(RED);
        int inset = size * 34 / 108; // a 40dp glyph inside the 72dp safe zone
        d.setBounds(inset, inset, size - inset, size - inset);
        d.draw(canvas);
        return Build.VERSION.SDK_INT >= 26 ? IconCompat.createWithAdaptiveBitmap(bitmap) : IconCompat.createWithBitmap(bitmap);
    }
}
