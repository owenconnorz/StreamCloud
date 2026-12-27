package com.newtube.mobile.ui.streamcloudmusic;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;

/**
 * MEETUNE(local music, issue #383): the songs already on the phone (any app's, any folder the system
 * indexes), read from MediaStore. A song's id is {@code local:<MediaStore id>}: StreamCloud Music offline plays
 * it from its file, so it works in a queue, a phone playlist and History like any song, with no network.
 */
final class StreamCloudMusicLocal {
    /** The Library's Phone music card and page. */
    static final String PAGE = "streamcloud:local";
    private static final String LEGACY_PAGE = "meetune:local";
    private static final String PREFIX = "local:";
    /** Issue #428: the folders the user unticked (call and voice recordings); their files stay out. */
    private static final String HIDDEN = "local_hidden_folders";
    static final int REQUEST = 383;

    private StreamCloudMusicLocal() {
    }

    /** A song YouTube Music knows nothing of: one on the phone, or one only an add-on has. */
    static boolean is(@Nullable String videoId) {
        return videoId != null && videoId.startsWith(PREFIX) || StreamCloudMusicAddons.is(videoId);
    }

    static boolean isPage(@Nullable String browseId) {
        return PAGE.equals(browseId) || LEGACY_PAGE.equals(browseId);
    }

    /** The file of a {@code local:} song; an add-on's song is opened by its id. */
    static String uri(String videoId) {
        if (StreamCloudMusicAddons.is(videoId)) return videoId;
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                Long.parseLong(videoId.substring(PREFIX.length()))).toString();
    }

    static String permission() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static boolean allowed(Context context) {
        return context.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED;
    }

    /** Every song on the phone, A to Z, but those in a hidden folder; empty without the permission. Off the main thread. */
    static List<MusicApi.Shelf> songs(Context context) {
        MusicApi.Shelf shelf = new MusicApi.Shelf();
        if (allowed(context)) {
            Set<String> hidden = hidden(context);
            String[] columns = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.DATA};
            try (Cursor c = query(context, columns, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")) {
                while (c != null && c.moveToNext()) {
                    if (!hidden.isEmpty() && hidden.contains(folder(c.getString(6)))) continue;
                    MusicApi.Item item = new MusicApi.Item();
                    item.kind = MusicApi.SONG;
                    item.videoId = PREFIX + c.getLong(0);
                    item.title = c.getString(1);
                    String artist = c.getString(2);
                    item.artist = artist == null || MediaStore.UNKNOWN_STRING.equals(artist) ? null : artist;
                    item.subtitle = item.artist;
                    item.album = c.getString(3);
                    item.art = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), c.getLong(4)).toString();
                    long ms = c.getLong(5);
                    item.duration = ms > 0 ? String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60) : null;
                    shelf.items.add(item);
                }
            } catch (RuntimeException e) {
                android.util.Log.w("StreamCloudMusicLocal", "query failed: " + e);
            }
        }
        List<MusicApi.Shelf> shelves = new ArrayList<>();
        if (!shelf.items.isEmpty()) shelves.add(shelf);
        return shelves;
    }

    @Nullable
    private static Cursor query(Context context, String[] columns, @Nullable String order) {
        return context.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, columns,
                MediaStore.Audio.Media.IS_MUSIC + " != 0", null, order);
    }

    /** A file's folder. DATA is deprecated but still filled in on every Android this app runs on. */
    @Nullable
    private static String folder(@Nullable String path) {
        return path == null ? null : new File(path).getParent();
    }

    private static Set<String> hidden(Context context) {
        return new HashSet<>(StreamCloudMusic.prefs(context).getStringSet(HIDDEN, new HashSet<>()));
    }

    /**
     * MEETUNE(issue #428): every folder Phone music finds songs in, ticked when shown; untick one (a call
     * or voice recorder's) to keep its files out. {@code done} runs after a change, to reload the list.
     */
    static void pickFolders(android.app.Activity activity, @Nullable Runnable done) {
        if (!allowed(activity)) {
            activity.requestPermissions(new String[]{permission()}, REQUEST);
            return;
        }
        StreamCloudMusic.run(activity, () -> {
            TreeMap<String, Integer> counts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            try (Cursor c = query(activity, new String[]{MediaStore.Audio.Media.DATA}, null)) {
                while (c != null && c.moveToNext()) {
                    String folder = folder(c.getString(0));
                    if (folder != null) counts.merge(folder, 1, Integer::sum);
                }
            }
            return counts;
        }, (counts, error) -> {
            if (counts == null || counts.isEmpty()) {
                android.widget.Toast.makeText(activity, R.string.streamcloud_music_local_folders_none, android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            Set<String> hidden = hidden(activity);
            String root = android.os.Environment.getExternalStorageDirectory().getPath() + "/";
            String[] folders = counts.keySet().toArray(new String[0]);
            String[] labels = new String[folders.length];
            boolean[] shown = new boolean[folders.length];
            for (int i = 0; i < folders.length; i++) {
                String name = folders[i].startsWith(root) ? folders[i].substring(root.length()) : folders[i];
                labels[i] = name + " (" + activity.getResources().getQuantityString(R.plurals.streamcloud_music_playlist_count,
                        counts.get(folders[i]), counts.get(folders[i])) + ")";
                shown[i] = !hidden.contains(folders[i]);
            }
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(activity, R.style.MobileAlertDialog_GlassCheck)
                    .setTitle(R.string.streamcloud_music_local_folders)
                    .setMultiChoiceItems(labels, shown, (d, which, on) -> shown[which] = on)
                    .setPositiveButton(android.R.string.ok, (d, w) -> {
                        Set<String> now = new HashSet<>(hidden); // keeps folders that are empty or gone for now
                        for (int i = 0; i < folders.length; i++) {
                            if (shown[i]) now.remove(folders[i]);
                            else now.add(folders[i]);
                        }
                        if (now.equals(hidden)) return;
                        StreamCloudMusic.prefs(activity).edit().putStringSet(HIDDEN, now).apply();
                        if (done != null) done.run();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        });
    }
}
