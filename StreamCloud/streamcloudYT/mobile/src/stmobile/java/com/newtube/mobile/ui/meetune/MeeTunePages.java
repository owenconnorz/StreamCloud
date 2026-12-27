package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import com.liskovsoft.youtubeapi.web.CookieStore;
import com.liskovsoft.youtubeapi.web.WebSession;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps recently opened library pages on-device, scoped to the YouTube account that loaded them. */
final class StreamCloudMusicPages {
    static final String LIBRARY = "FEmusic_library_landing";
    private static final String TAG = "StreamCloudMusicPages";
    private static final int MAX_FILES = 200;
    private static final int AHEAD = 30;
    private static final long DAY_MS = 24 * 3_600_000L;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Map<String, Playlist> READ = new ConcurrentHashMap<>();
    private static volatile boolean sAhead;

    private StreamCloudMusicPages() {
    }

    static final class Playlist {
        String browseId;
        String title;
        String art;
        final Set<String> songs = new LinkedHashSet<>();
    }

    static boolean keeps(@Nullable String browseId) {
        return browseId != null && (LIBRARY.equals(browseId) || browseId.startsWith("VL")
                || browseId.startsWith("MPRE") || browseId.startsWith("UC"));
    }

    private static synchronized File dir(Context context) {
        File files = context.getApplicationContext().getFilesDir();
        File current = new File(files, "streamcloud_music_pages");
        File legacy = new File(files, "meetune_pages");
        if (!current.exists() && legacy.isDirectory() && !legacy.renameTo(current)) {
            return legacy;
        }
        return current;
    }

    static String accountKey(Context context) {
        CookieStore store = MusicApi.signedIn(context) ? WebSession.getCookieStore() : null;
        if (store == null) return "0";
        String id;
        synchronized (store) {
            id = MusicApi.sapisid(store.get(MusicApi.ORIGIN + "/"));
        }
        return id == null ? "0" : Integer.toHexString(id.hashCode()) + "_" + StreamCloudMusic.slot(context);
    }

    private static File file(Context context, String browseId, @Nullable String params) {
        String safeId = browseId.replaceAll("[^A-Za-z0-9_-]", "_");
        return new File(dir(context), accountKey(context) + "." + safeId
                + (params != null ? "." + Integer.toHexString(params.hashCode()) : ""));
    }

    private static boolean fresh(Context context, String browseId) {
        File file = file(context, browseId, null);
        return file.isFile() && System.currentTimeMillis() - file.lastModified() < DAY_MS;
    }

    static Set<String> libraryIds(Context context) {
        Set<String> ids = new HashSet<>();
        List<MusicApi.Shelf> shelves = read(context, LIBRARY, null);
        if (shelves == null) return ids;
        for (MusicApi.Shelf shelf : shelves) {
            for (MusicApi.Item item : shelf.items) if (item.browseId != null) ids.add(item.browseId);
        }
        return ids;
    }

    static synchronized void save(Context context, String browseId, @Nullable String params,
                                  List<MusicApi.Shelf> shelves) {
        if (shelves.isEmpty()) return;
        File file = file(context, browseId, params);
        File part = new File(file.getPath() + ".part");
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.isDirectory()) {
                throw new IOException("cache directory unavailable");
            }
            JSONObject record = new JSONObject().put("id", browseId).put("shelves", toJson(shelves));
            try (FileOutputStream out = new FileOutputStream(part)) {
                out.write(record.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!part.renameTo(file)) throw new IOException("cache file could not be replaced");
            prune(parent);
        } catch (Exception e) {
            part.delete();
            Log.w(TAG, browseId + " not kept: " + e);
        }
    }

    private static void prune(@Nullable File dir) {
        if (dir == null) return;
        File[] files = dir.listFiles();
        if (files == null || files.length <= MAX_FILES) return;
        Map<File, Long> dates = new HashMap<>();
        for (File file : files) dates.put(file, file.lastModified());
        Arrays.sort(files, (a, b) -> Long.compare(dates.get(a), dates.get(b)));
        for (int i = 0; i < files.length - MAX_FILES; i++) {
            if (!files[i].getName().endsWith("." + LIBRARY)) files[i].delete();
        }
    }

    @Nullable
    static List<MusicApi.Shelf> read(Context context, String browseId, @Nullable String params) {
        File file = file(context, browseId, params);
        if (!file.isFile()) return null;
        try {
            return fromJson(json(file).getJSONArray("shelves"));
        } catch (Exception e) {
            Log.w(TAG, browseId + " not read: " + e);
            return null;
        }
    }

    static void forget(Context context, String browseId) {
        file(context, browseId, null).delete();
        String prefix = accountKey(context) + "." + browseId.replaceAll("[^A-Za-z0-9_-]", "_");
        READ.keySet().removeIf(key -> key.startsWith(prefix));
    }

    private static JSONObject json(File file) throws IOException, JSONException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream((int) file.length());
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[16 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) bytes.write(buffer, 0, n);
        }
        return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
    }

    static List<Playlist> playlists(Context context) {
        List<Playlist> out = new ArrayList<>();
        String mine = accountKey(context) + ".VL";
        File[] files = dir(context).listFiles((parent, name) -> name.startsWith(mine) && !name.endsWith(".part"));
        if (files == null) return out;
        for (File file : files) {
            String key = file.getName() + "@" + file.lastModified();
            Playlist playlist = READ.get(key);
            if (playlist == null) {
                try {
                    JSONObject record = json(file);
                    playlist = new Playlist();
                    playlist.browseId = record.getString("id");
                    for (MusicApi.Shelf shelf : fromJson(record.getJSONArray("shelves"))) {
                        for (MusicApi.Item item : shelf.items) {
                            if (shelf.header) {
                                playlist.title = item.title;
                                playlist.art = item.art;
                            } else if (item.videoId != null) {
                                playlist.songs.add(item.videoId);
                            }
                        }
                    }
                } catch (Exception e) {
                    continue;
                }
                READ.keySet().removeIf(old -> old.startsWith(file.getName() + "@"));
                READ.put(key, playlist);
            }
            if (playlist.title != null) out.add(playlist);
        }
        return out;
    }

    static void fetchAhead(Context context, List<MusicApi.Item> cards) {
        Context app = context.getApplicationContext();
        List<String> ids = new ArrayList<>();
        for (MusicApi.Item card : cards) {
            String id = card.browseId;
            if (id != null && (id.startsWith("VL") || id.startsWith("MPRE"))
                    && !fresh(app, id) && !ids.contains(id)) ids.add(id);
        }
        if (ids.isEmpty() || sAhead) return;
        sAhead = true;
        WORKER.execute(() -> {
            try {
                android.net.ConnectivityManager net = app.getSystemService(android.net.ConnectivityManager.class);
                for (String id : ids.subList(0, Math.min(AHEAD, ids.size()))) {
                    if (net == null || net.isActiveNetworkMetered()) return;
                    try {
                        MusicApi.browse(app, id, null);
                    } catch (Exception e) {
                        Log.w(TAG, id + " not fetched ahead: " + e);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "library not fetched ahead: " + e);
            } finally {
                sAhead = false;
            }
        });
    }

    static JSONArray toJson(List<MusicApi.Shelf> shelves) throws Exception {
        JSONArray out = new JSONArray();
        for (MusicApi.Shelf shelf : shelves) {
            JSONArray items = new JSONArray();
            for (MusicApi.Item item : shelf.items) items.put(write(item));
            out.put(write(shelf).put("items", items));
        }
        return out;
    }

    static List<MusicApi.Shelf> fromJson(JSONArray json) throws Exception {
        List<MusicApi.Shelf> out = new ArrayList<>();
        for (int i = 0; i < json.length(); i++) {
            JSONObject savedShelf = json.getJSONObject(i);
            MusicApi.Shelf shelf = new MusicApi.Shelf();
            read(savedShelf, shelf);
            JSONArray items = savedShelf.getJSONArray("items");
            for (int j = 0; j < items.length(); j++) {
                MusicApi.Item item = new MusicApi.Item();
                read(items.getJSONObject(j), item);
                shelf.items.add(item);
            }
            out.add(shelf);
        }
        return out;
    }

    private static boolean plain(Field field) {
        Class<?> type = field.getType();
        return !Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()
                && !"icon".equals(field.getName())
                && (type == String.class || type == int.class || type == boolean.class);
    }

    private static JSONObject write(Object from) throws Exception {
        JSONObject out = new JSONObject();
        for (Field field : from.getClass().getDeclaredFields()) {
            if (!plain(field)) continue;
            Object value = field.get(from);
            if (value != null && !Integer.valueOf(0).equals(value) && !Boolean.FALSE.equals(value)) {
                out.put(field.getName(), value);
            }
        }
        return out;
    }

    private static void read(JSONObject from, Object to) throws Exception {
        for (Field field : to.getClass().getDeclaredFields()) {
            if (!plain(field) || !from.has(field.getName())) continue;
            if (field.getType() == int.class) field.setInt(to, from.getInt(field.getName()));
            else if (field.getType() == boolean.class) field.setBoolean(to, from.getBoolean(field.getName()));
            else field.set(to, from.getString(field.getName()));
        }
    }
}
