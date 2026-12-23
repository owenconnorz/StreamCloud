package com.newtube.mobile.notify;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * MEETUBE(notifications): every new-upload notification MeeTube posted, newest first, so a missed
 * one can still be found (the bell page's history). Kept a day: older entries drop on every read
 * and write, and the page can delete one or all.
 */
public final class NotifyHistory {
    private NotifyHistory() {}

    private static final long KEEP_MS = 24L * 60 * 60 * 1000;
    private static final int MAX = 200;

    public static final class Entry {
        public final String videoId, channel, title;
        public final long at;

        Entry(String videoId, String channel, String title, long at) {
            this.videoId = videoId;
            this.channel = channel;
            this.title = title;
            this.at = at;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences("notify_history", Context.MODE_PRIVATE);
    }

    public static synchronized List<Entry> all(Context context) {
        List<Entry> entries = new ArrayList<>();
        long cutoff = System.currentTimeMillis() - KEEP_MS;
        JSONArray array;
        try {
            array = new JSONArray(prefs(context).getString("entries", "[]"));
        } catch (Exception ignored) {
            return entries; // A wholly damaged list reads as empty.
        }
        for (int i = 0; i < array.length(); i++) {
            // Skip a damaged entry and keep parsing the rest: returning a partial list here
            // would make add/remove save it back and drop every entry after the bad one.
            try {
                JSONObject item = array.getJSONObject(i);
                long at = item.getLong("at");
                if (at >= cutoff) entries.add(new Entry(item.getString("id"), item.optString("channel"), item.optString("title"), at));
            } catch (Exception ignored) {
            }
        }
        return entries;
    }

    /** MEETUBE(issue #541): new videos since the notifications were last looked at, for the bell's badge. */
    public static int unseen(Context context) {
        long seen = prefs(context).getLong("seen_at", 0);
        int count = 0;
        for (Entry entry : all(context)) {
            if (entry.at > seen) count++;
        }
        return count;
    }

    public static void markSeen(Context context) {
        prefs(context).edit().putLong("seen_at", System.currentTimeMillis()).apply();
    }

    static synchronized void add(Context context, String videoId, String channel, String title) {
        List<Entry> entries = all(context);
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).videoId.equals(videoId)) entries.remove(i);
        }
        entries.add(0, new Entry(videoId, channel != null ? channel : "", title != null ? title : "", System.currentTimeMillis()));
        save(context, entries.subList(0, Math.min(MAX, entries.size())));
    }

    public static synchronized void remove(Context context, String videoId) {
        List<Entry> entries = all(context);
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).videoId.equals(videoId)) entries.remove(i);
        }
        save(context, entries);
    }

    public static synchronized void clear(Context context) {
        prefs(context).edit().remove("entries").apply();
    }

    private static void save(Context context, List<Entry> entries) {
        JSONArray array = new JSONArray();
        try {
            for (Entry entry : entries) {
                array.put(new JSONObject().put("id", entry.videoId).put("channel", entry.channel)
                        .put("title", entry.title).put("at", entry.at));
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        prefs(context).edit().putString("entries", array.toString()).apply();
    }
}
