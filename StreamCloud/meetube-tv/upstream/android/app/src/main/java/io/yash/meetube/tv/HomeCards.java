// MeeTube's cards on the TV's home screen made the list the page gives (src/youtube/api/home-cards.ts): Android TV's Play
// Next (the Watch Next programs of the TV provider, Android 8+; Google TV shows an app's there only once Google has
// approved the app), each of its kind (continue: where it stopped; next; new; later: the watch list), or before Android 8
// the home screen's recommendation row (recommendation notifications, the first few). A card the viewer took away on
// the home screen stays away until its video comes again anew. Opening a card starts the app with an intent whose
// address is LINK (MainActivity homeLink). The work is done on a thread of its own, never on the page's or the main one.

package io.yash.meetube.tv;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class HomeCards {
    /** The scheme of a card's address: LINK://watch?v=<id>&t=<seconds> */
    static final String LINK = "meetube-home";
    private static final String TAG = "MeeTubeHome";
    /** Where the cards given last are kept, each video's id with when it was made a card (a card gone from the home
     * screen that is still the same was taken away by the viewer) */
    private static final String KEPT = "homeCards";
    /** Where each row's videos as given last are kept (a row's programs are written anew only when they change), and
     * whether the app's first row was shown */
    private static final String ROWS = "homeRows";
    /** The recommendation notifications' id (each a video's, by its tag) */
    private static final int NOTE = 7101;
    /** The most recommendations (Android 7.1 and before: one row shared by every app) */
    private static final int MOST_NOTES = 3;

    /** The cards' and rows' own thread (started with its first task) */
    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor();

    private HomeCards() {
    }

    /** The home screen's cards made these (JSON: kind, id, title, channel, line, t, whole, at), on the cards' own thread */
    static void show(Context app, String cards) {
        final Context c = app.getApplicationContext();
        THREAD.execute(() -> {
            if (Mode.legacy(c)) {
                return;
            }
            try {
                JSONArray list = new JSONArray(cards);
                SharedPreferences kept = c.getSharedPreferences(KEPT, Context.MODE_PRIVATE);
                Map<String, Long> before = new HashMap<>();
                for (Map.Entry<String, ?> e : kept.getAll().entrySet()) {
                    if (e.getValue() instanceof Long) {
                        before.put(e.getKey(), (Long) e.getValue());
                    }
                }
                if (Build.VERSION.SDK_INT >= 26) {
                    playNext(c, list, before);
                } else if (c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
                    // (a TV's home screen only: elsewhere they would be notifications that stay)
                    recommend(c, list, before);
                }
                // (before Android 8 only the first few are shown)
                int shown = Build.VERSION.SDK_INT >= 26 ? list.length() : Math.min(list.length(), MOST_NOTES);
                SharedPreferences.Editor now = kept.edit().clear();
                for (int i = 0; i < shown; i++) {
                    JSONObject card = list.getJSONObject(i);
                    now.putLong(card.getString("id"), card.getLong("at"));
                }
                now.apply();
            } catch (Throwable e) {
                // (a device without the TV provider, or one that refuses the app: no cards)
                Log.w(TAG, "no cards: " + e);
            }
        });
    }

    /** The address a card opens the app with */
    static Intent open(Context c, String id, long t) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(LINK + "://watch?v=" + Uri.encode(id) + "&t=" + t))
                .setClassName(c, MainActivity.class.getName());
    }

    /** The address a row's own name opens the app with: its page */
    static Intent openPage(Context c, String key) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(LINK + "://page?id=" + Uri.encode(key)))
                .setClassName(c, MainActivity.class.getName());
    }

    /** What a card's or a row's intent asks ("watch <id> <seconds>", "page <key>"), or null for another */
    static String linkOf(Intent intent) {
        Uri u = intent == null ? null : intent.getData();
        if (u == null || !LINK.equals(u.getScheme())) {
            return null;
        }
        if ("page".equals(u.getHost())) {
            String key = u.getQueryParameter("id");
            return key == null || key.isEmpty() ? null : "page " + key;
        }
        String id = u.getQueryParameter("v");
        String t = u.getQueryParameter("t");
        return id == null || id.isEmpty() ? null : "watch " + id + " " + (t == null ? "0" : t);
    }

    /** MeeTube's own rows on the home screen made these (JSON: key, name, videos: id, title, channel, line, whole; gone: a row
     * the viewer took away), on the cards' own thread: Android TV 8+'s app channels, each row's videos its preview
     * programs (written anew only where they changed). The app's first row is shown by itself; another is shown once
     * the viewer says yes to Android's question (asked through the activity, while it is in front: ask), asked as it is
     * made, or as it comes back with videos while not shown, once a run. A row the list does not have (another
     * account's, or one turned off) is only emptied: the home screen hides a row without videos, and keeps whether the
     * viewer showed it for when it comes back (seen on Android 11); one the viewer took away goes.
     * ask null: the list is from the page with no screen (HomeRefresh), which only brings videos: those of the rows the
     * home screen shows are written, and nothing else is done (no row made, named, asked about, emptied or taken away:
     * that is the app's in front) */
    static void rows(Context app, String rows, Asker ask) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        final Context c = app.getApplicationContext();
        THREAD.execute(() -> {
            if (Mode.legacy(c)) {
                return;
            }
            try {
                channels(c, new JSONArray(rows), ask);
            } catch (Throwable e) {
                Log.w(TAG, "no rows: " + e);
            }
        });
    }

    /** The app has left the front (MainActivity onStop): the job that asks for the rows anew from then on (HomeRefresh)
     * is planned where the home screen shows a row of the app's, and taken away where it shows none (the viewer took
     * them off it, or said no to each: nothing would see what the job asked for); read from the home screen's own
     * list (the page gives its rows only as they change, so not at every start), once the rows given before are
     * written, and only where this app has ever made a row (the other MeeTube apps have none: no question for them) */
    static void jobAsRows(Context app) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        final Context c = app.getApplicationContext();
        THREAD.execute(() -> HomeRefresh.plan(c, !Mode.legacy(c) && !c.getSharedPreferences(ROWS, Context.MODE_PRIVATE).getAll().isEmpty()
                && shown(c).length() > 0));
    }

    /** The rows the home screen shows (the viewer said yes to, and has not taken off it), their keys as JSON ("[]":
     * none, or none to be read) */
    static String shownRows(Context c) {
        return shown(c).toString();
    }

    private static JSONArray shown(Context c) {
        JSONArray keys = new JSONArray();
        if (Build.VERSION.SDK_INT >= 26) {
            try (Cursor got = c.getContentResolver().query(TvContract.Channels.CONTENT_URI, new String[] {
                    TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID, TvContract.Channels.COLUMN_BROWSABLE }, null, null, null)) {
                while (got != null && got.moveToNext()) {
                    if (got.getString(0) != null && got.getInt(1) == 1) {
                        keys.put(got.getString(0));
                    }
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "no rows read: " + e);
            }
        }
        return keys;
    }

    /** Nothing of the app's shown on the home screen any more (Mode: the app's other mode is to show its own). The rows
     * themselves stay, without videos, which hides them: the home screen keeps whether the viewer showed each. On the
     * cards' own thread (after) */
    static void empty(Context c) {
        c.getSharedPreferences(KEPT, Context.MODE_PRIVATE).edit().clear().apply();
        SharedPreferences rows = c.getSharedPreferences(ROWS, Context.MODE_PRIVATE);
        SharedPreferences.Editor now = rows.edit();
        for (String key : rows.getAll().keySet()) {
            if (key.startsWith("videos:")) {
                now.remove(key);
            }
        }
        now.apply();
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        try {
            c.getContentResolver().delete(TvContract.PreviewPrograms.CONTENT_URI, null, null);
            c.getContentResolver().delete(TvContract.WatchNextPrograms.CONTENT_URI, null, null);
        } catch (RuntimeException e) {
            // (a device without the TV provider)
            Log.w(TAG, "nothing emptied: " + e);
        }
    }

    /** then run once what was given before it is written (on the cards' own thread) */
    static void after(Runnable then) {
        THREAD.execute(then);
    }

    /** Asks the viewer to show a row on the home screen (Android's own question) */
    interface Asker {
        void ask(long channel);
    }

    /** The rows asked about in this run (once each) */
    private static final Set<Long> asked = new HashSet<>();

    @android.annotation.TargetApi(26)
    private static void channels(Context c, JSONArray list, Asker ask) throws Exception {
        android.content.ContentResolver cr = c.getContentResolver();
        SharedPreferences kept = c.getSharedPreferences(ROWS, Context.MODE_PRIVATE);
        SharedPreferences.Editor now = kept.edit();
        Map<String, Long> had = new HashMap<>();
        Map<Long, String> named = new HashMap<>();
        Set<Long> shown = new HashSet<>();
        try (Cursor got = cr.query(TvContract.Channels.CONTENT_URI, new String[] { TvContract.Channels._ID,
                TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID, TvContract.Channels.COLUMN_BROWSABLE,
                TvContract.Channels.COLUMN_DISPLAY_NAME }, null, null, null)) {
            while (got != null && got.moveToNext()) {
                if (got.getString(1) != null) {
                    had.put(got.getString(1), got.getLong(0));
                    named.put(got.getLong(0), got.getString(3));
                    if (got.getInt(2) == 1) {
                        shown.add(got.getLong(0));
                    }
                }
            }
        }
        // (from the page with no screen: only the videos of rows the home screen shows)
        boolean videosOnly = ask == null;
        for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            String key = row.getString("key");
            Long channel = had.remove(key);
            if (videosOnly && (channel == null || !shown.contains(channel) || row.optBoolean("gone"))) {
                continue;
            }
            if (row.optBoolean("gone")) {
                if (channel != null) {
                    cr.delete(TvContract.buildChannelUri(channel), null, null);
                }
                now.remove("videos:" + key);
                continue;
            }
            JSONArray videos = row.getJSONArray("videos");
            String is = videos.toString();
            String was = kept.getString("videos:" + key, null);
            String name = row.getString("name");
            ContentValues v = new ContentValues();
            v.put(TvContract.Channels.COLUMN_DISPLAY_NAME, name);
            if (channel == null) {
                v.put(TvContract.Channels.COLUMN_TYPE, TvContract.Channels.TYPE_PREVIEW);
                v.put(TvContract.Channels.COLUMN_APP_LINK_INTENT_URI, openPage(c, key).toUri(Intent.URI_INTENT_SCHEME));
                v.put(TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID, key);
                channel = ContentUris.parseId(cr.insert(TvContract.Channels.CONTENT_URI, v));
                logo(c, channel);
                // (new: whatever was kept of a row of that key is not on it)
                was = null;
                // (the app's first: shown by itself, once; any other the viewer says yes to)
                if (!kept.getBoolean("shownOne", false)) {
                    TvContract.requestChannelBrowsable(c, channel);
                    now.putBoolean("shownOne", true);
                } else {
                    asked.add(channel);
                    ask.ask(channel);
                }
            } else {
                // (its name, where it is another: in another language now, a channel renamed)
                if (!videosOnly && !name.equals(named.get(channel))) {
                    cr.update(TvContract.buildChannelUri(channel), v, null, null);
                }
                // (one coming back with videos, not shown: taken away and made again, or turned down before)
                boolean empty = was == null || "[]".equals(was);
                if (empty && videos.length() > 0 && !shown.contains(channel) && asked.add(channel)) {
                    ask.ask(channel);
                }
            }
            if (is.equals(was)) {
                continue;
            }
            cr.delete(TvContract.buildPreviewProgramsUriForChannel(channel), null, null);
            ContentValues[] all = new ContentValues[videos.length()];
            for (int j = 0; j < videos.length(); j++) {
                ContentValues p = program(c, videos.getJSONObject(j), 0);
                p.put(TvContract.PreviewPrograms.COLUMN_CHANNEL_ID, channel);
                // (the row in the page's order)
                p.put(TvContract.PreviewPrograms.COLUMN_WEIGHT, videos.length() - j);
                all[j] = p;
            }
            cr.bulkInsert(TvContract.PreviewPrograms.CONTENT_URI, all);
            now.putString("videos:" + key, is);
        }
        // (rows the list does not have: emptied, which hides them)
        for (Map.Entry<String, Long> off : had.entrySet()) {
            if (!videosOnly && kept.contains("videos:" + off.getKey())) {
                cr.delete(TvContract.buildPreviewProgramsUriForChannel(off.getValue()), null, null);
                now.remove("videos:" + off.getKey());
            }
        }
        now.apply();
    }

    /** A row's picture on the home screen: the app's icon */
    @android.annotation.TargetApi(26)
    private static void logo(Context c, long channel) {
        try (java.io.OutputStream out = c.getContentResolver().openOutputStream(TvContract.buildChannelLogoUri(channel))) {
            android.graphics.drawable.Drawable icon = c.getPackageManager().getApplicationIcon(c.getApplicationInfo());
            Bitmap b = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, 160, 160);
            icon.draw(new android.graphics.Canvas(b));
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception e) {
            // (a row without its picture: the home screen shows its name)
            Log.w(TAG, "no row picture: " + e);
        }
    }

    /** What a row's video and a card in Play Next say alike of a video (both tables name these columns the same,
     * TvContract's PreviewProgramColumns): a clip, its title (its id where none is known), its line (lineOf), its
     * picture, its length where known, the link that plays it from t (s), and its id */
    @android.annotation.TargetApi(26)
    private static ContentValues program(Context c, JSONObject video, long t) throws Exception {
        String id = video.getString("id");
        String title = video.optString("title");
        double whole = video.optDouble("whole", 0);
        ContentValues v = new ContentValues();
        v.put(TvContract.PreviewPrograms.COLUMN_TYPE, TvContract.PreviewPrograms.TYPE_CLIP);
        v.put(TvContract.PreviewPrograms.COLUMN_TITLE, title.isEmpty() ? id : title);
        v.put(TvContract.PreviewPrograms.COLUMN_SHORT_DESCRIPTION, lineOf(video));
        v.put(TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI, poster(id));
        v.put(TvContract.PreviewPrograms.COLUMN_POSTER_ART_ASPECT_RATIO, TvContract.PreviewPrograms.ASPECT_RATIO_16_9);
        if (whole > 0) {
            v.put(TvContract.PreviewPrograms.COLUMN_DURATION_MILLIS, (long) (whole * 1000));
        }
        v.put(TvContract.PreviewPrograms.COLUMN_INTENT_URI, open(c, id, t).toUri(Intent.URI_INTENT_SCHEME));
        v.put(TvContract.PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID, id);
        return v;
    }

    /** The line under a video's title: its length where known (not every home screen shows a clip's own), then its
     * channel, views and date, its channel alone where the page gave no line */
    private static String lineOf(JSONObject video) {
        String line = video.optString("line", video.optString("channel"));
        long whole = (long) video.optDouble("whole", 0);
        if (whole <= 0) {
            return line;
        }
        String length = android.text.format.DateUtils.formatElapsedTime(whole);
        return line.isEmpty() ? length : length + " \u2022 " + line;
    }

    private static String poster(String id) {
        // (16:9, as the card)
        return "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg";
    }

    /** Where a card plays from (s): a video to continue where it stopped, any other from its start */
    private static long from(JSONObject card) {
        return "continue".equals(card.optString("kind")) ? (long) card.optDouble("t", 0) : 0;
    }

    @android.annotation.TargetApi(26)
    private static int typeOf(String kind) {
        switch (kind) {
            case "continue":
                return TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE;
            case "next":
                return TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT;
            case "new":
                return TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_NEW;
            default:
                return TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_WATCHLIST;
        }
    }

    @android.annotation.TargetApi(26)
    private static void playNext(Context c, JSONArray list, Map<String, Long> before) throws Exception {
        Uri all = TvContract.WatchNextPrograms.CONTENT_URI;
        // The app's own cards there now (the provider gives an app only its own), by video
        Map<String, Long> rows = new HashMap<>();
        try (Cursor got = c.getContentResolver().query(all, new String[] { TvContract.WatchNextPrograms._ID,
                TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID, TvContract.WatchNextPrograms.COLUMN_BROWSABLE }, null, null, null)) {
            while (got != null && got.moveToNext()) {
                String id = got.getString(1);
                if (id == null || got.getInt(2) == 0 || rows.containsKey(id)) {
                    // (one the viewer took away, or a second of a video: gone, so that only what the list says stays)
                    c.getContentResolver().delete(ContentUris.withAppendedId(all, got.getLong(0)), null, null);
                } else {
                    rows.put(id, got.getLong(0));
                }
            }
        }
        // The row is in the list's order (continue, next, new, later), as the newest of them now: the home screen puts
        // the most recently engaged first, every app's together
        long top = 0;
        for (int i = 0; i < list.length(); i++) {
            top = Math.max(top, list.getJSONObject(i).getLong("at"));
        }
        for (int i = 0; i < list.length(); i++) {
            JSONObject card = list.getJSONObject(i);
            String id = card.getString("id");
            long at = card.getLong("at");
            Long row = rows.remove(id);
            Long was = before.get(id);
            if (row == null && was != null && was == at) {
                // Given before as it is and gone since: the viewer took it away
                continue;
            }
            long t = from(card);
            ContentValues v = program(c, card, t);
            v.put(TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, typeOf(card.optString("kind")));
            if (t > 0) {
                v.put(TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, t * 1000);
            }
            v.put(TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, top - i);
            if (row != null) {
                c.getContentResolver().update(ContentUris.withAppendedId(all, row), v, null, null);
            } else {
                c.getContentResolver().insert(all, v);
            }
        }
        // (those the list no longer has)
        for (Long row : rows.values()) {
            c.getContentResolver().delete(ContentUris.withAppendedId(all, row), null, null);
        }
    }

    /** Android 7.1 and before: the first cards as the home screen's recommendations, each one's picture fetched here
     * (a notification takes a picture, not an address: one small thumbnail asked for a card new or changed, none for
     * one shown already) */
    @SuppressWarnings("deprecation")
    private static void recommend(Context c, JSONArray list, Map<String, Long> before) throws Exception {
        NotificationManager notes = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        Map<String, Long> gone = new HashMap<>(before);
        for (int i = 0; i < list.length() && i < MOST_NOTES; i++) {
            JSONObject card = list.getJSONObject(i);
            String id = card.getString("id");
            long at = card.getLong("at");
            Long was = gone.remove(id);
            if (was != null && was == at) {
                continue;
            }
            String title = card.optString("title");
            double whole = card.optDouble("whole", 0);
            long t = from(card);
            PendingIntent pi = PendingIntent.getActivity(c, id.hashCode(), open(c, id, t),
                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
            Notification.Builder b = new Notification.Builder(c)
                    .setContentTitle(title.isEmpty() ? id : title)
                    .setContentText(lineOf(card))
                    .setSmallIcon(c.getApplicationInfo().icon)
                    .setContentIntent(pi)
                    .setCategory(Notification.CATEGORY_RECOMMENDATION)
                    .setLocalOnly(true)
                    .setOngoing(true)
                    .setWhen(at)
                    .setPriority(Notification.PRIORITY_DEFAULT - i);
            if (t > 0 && whole > 0) {
                b.setProgress((int) whole, (int) t, false);
            }
            Bitmap picture = fetch(poster(id));
            if (picture != null) {
                b.setLargeIcon(picture);
            }
            notes.notify(id, NOTE, b.build());
        }
        // (those the list no longer has, or past the first few)
        for (String id : gone.keySet()) {
            notes.cancel(id, NOTE);
        }
    }

    private static Bitmap fetch(String address) {
        HttpURLConnection http = null;
        try {
            http = (HttpURLConnection) new URL(address).openConnection();
            http.setConnectTimeout(5000);
            http.setReadTimeout(5000);
            try (InputStream in = http.getInputStream()) {
                return BitmapFactory.decodeStream(in);
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (http != null) {
                http.disconnect();
            }
        }
    }
}
