// Videos kept on the device: the page hands one over with its picture format and its sound format (Shell.download), and
// they are loaded into files here, one video at a time, in pieces as the player asks for them (Ranged). The player plays
// them back from the disk by the addresses told to the page (SCHEME). A video has a folder of its own, named by its id:
// "video", "audio", "picture" and "about.json", what the page sent. How far a load has come is the length of its files,
// so a load cut anywhere (the line, the app ended) goes on from there. An address YouTube refuses, or whose time is up,
// makes the download "stale": the page hands the same video over again with new ones.
// The loading is a thread of the app's process, the list and the thread this class's own (static); the service itself
// is only what makes Android let the app run while it loads off the screen, with the notice it asks for. Where Android
// refuses the service, the thread goes on for as long as the process lives. Legacy mode's process has none of this:
// only MainActivity calls it, and what was cut by the switch goes on with the next start of normal mode.

package io.yash.meetube.tv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.HttpUrl;

public final class Downloads extends Service {
    /** Hears of every change: the whole list, as list gives it */
    interface Page {
        void downloads(String list);
    }

    /** A request answered with something else than what it asked for */
    private static final class Refused extends IOException {
        final int status;

        Refused(int status) {
            super("HTTP " + status);
            this.status = status;
        }
    }

    /** The files cannot be written: the disk full, or gone */
    private static final class Disk extends IOException {
        Disk(IOException cause) {
            super("disk: " + cause, cause);
        }
    }

    private static final String TAG = "MeeTubeDownloads";
    /** The address of a kept format, as the page is told it: this, the video's id, and /video or /audio */
    static final String SCHEME = "meetube-file:";
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern FILE = Pattern.compile(SCHEME + "([A-Za-z0-9_-]{11})/(video|audio)");
    private static final String ABOUT = "about.json";
    private static final String[] PICTURES = { "ytimg.com", "ggpht.com", "googleusercontent.com" };
    private static final int PICTURE_MOST = 4 * 1024 * 1024;

    private static final String QUEUED = "queued";
    private static final String LOADING = "loading";
    private static final String STALE = "stale";
    private static final String FAILED = "failed";
    private static final String DONE = "done";

    /** Room left free on the disk beside the download (bytes) */
    private static final long SPARE = 200L * 1024 * 1024;
    /** No file is this long: more is no length */
    private static final long LENGTH_MOST = 1L << 40;
    /** While it loads, the page hears of it this often (ms) */
    private static final long TELL_MS = 1000;
    /** The wait after a dropped line, doubled for each time in a row up to the most (ms). It is asked again until the
     * addresses' time is up; an answer that is no file fails the download after ANSWERS in a row */
    private static final long PAUSE_MS = 2000;
    private static final long PAUSE_MOST_MS = 60000;
    private static final int ANSWERS = 6;
    /** With nothing left to load but stale addresses, the page has this long (ms) to send new ones before the service
     * ends (off the screen Android would not take its start again) */
    private static final long RENEW_MS = 30000;

    private static final String CHANNEL = "downloads";
    private static final int NOTICE = 7104;

    /** Over the list, the files' coming and going, and the order the page is told in */
    private static final Object LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Oldest first */
    private static final Map<String, Item> ITEMS = new LinkedHashMap<>();
    /** The folder of them all (null: not read yet) */
    private static volatile File root;
    private static volatile Page page;
    /** The one loading (null: none), and the thread that loads */
    private static volatile Item current;
    private static Thread worker;
    private static volatile long told;
    /** The service, while it runs */
    private static volatile Downloads service;

    /** A download, by what the page sent last: handed over again it is a new one in the old one's place */
    private static final class Item {
        final String id;
        final long at;
        final Sent video;
        final Sent audio;
        final String title;
        /** Where its picture comes from, and the address of its file (empty: not there) */
        final String from;
        volatile String picture = "";
        /** What the page is told of it that never changes, as JSON after the first brace */
        final String rest;
        String state;
        volatile long gotVideo;
        volatile long gotAudio;
        /** When its addresses' time is up (ms) */
        long until;
        /** Removed, or handed over again: nothing of it is written any more */
        volatile boolean gone;
        /** The request on its way (null: none) */
        volatile Net.Http http;

        Item(JSONObject o) throws JSONException {
            id = o.getString("id");
            if (!ID.matcher(id).matches()) {
                throw new JSONException("no id");
            }
            at = o.optLong("at");
            JSONObject v = o.getJSONObject("video");
            JSONObject a = o.getJSONObject("audio");
            video = format(v, true);
            audio = format(a, false);
            from = o.optString("picture");
            JSONObject info = o.optJSONObject("info");
            title = info != null ? info.optString("title") : "";
            until = Math.min(expiry(video.url), expiry(audio.url));
            String json = new JSONObject().put("info", info != null ? info : new JSONObject())
                    .put("video", new JSONObject(v.toString()).put("url", SCHEME + id + "/video"))
                    .put("audio", new JSONObject(a.toString()).put("url", SCHEME + id + "/audio")).toString();
            // (these two end a line in the script of an older web view)
            rest = json.substring(1).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        }

        private static Sent format(JSONObject o, boolean video) throws JSONException {
            Sent format = Sent.list(new JSONArray().put(o), video).get(0);
            if (!on(format.url, "googlevideo.com") || format.length <= 0 || format.length > LENGTH_MOST) {
                throw new JSONException("no format");
            }
            return format;
        }

        File file(String name) {
            return new File(new File(root, id), name);
        }

        long size() {
            return video.length + audio.length;
        }

        long got() {
            return gotVideo + gotAudio;
        }

        /** How far its files are, and what that makes it */
        void look() {
            long v = file("video").length();
            long a = file("audio").length();
            // (longer than it should be: not its file, begun again by fetch)
            gotVideo = v <= video.length ? v : 0;
            gotAudio = a <= audio.length ? a : 0;
            File kept = file("picture");
            picture = kept.exists() ? Uri.fromFile(kept).toString() : "";
            state = got() == size() ? DONE : QUEUED;
        }

        /** Its request cut, and nothing more written */
        void drop() {
            gone = true;
            Net.cut(http, false);
        }
    }

    // The page's calls (MainActivity's Shell; on the web view's thread for them)

    /** A video handed over: '' taken, 'space', or 'failed' */
    static String download(Context c, String json) {
        try {
            JSONObject o = new JSONObject(json);
            synchronized (LOCK) {
                read(c);
                Item old = ITEMS.get(o.getString("id"));
                o.put("at", old != null ? old.at : System.currentTimeMillis());
                Item item = new Item(o);
                // (an address just made whose time is up: the TV's clock is wrong, YouTube's refusal is waited for)
                if (item.until <= System.currentTimeMillis()) {
                    item.until = Long.MAX_VALUE;
                }
                // (what its files hold already goes on, or makes room)
                if (root.getUsableSpace() + item.file("video").length() + item.file("audio").length() < item.size() + SPARE) {
                    return "space";
                }
                if (old != null) {
                    old.drop();
                }
                try {
                    // (before the new about.json: a stop between the two leaves no file of another format under it)
                    if (old != null && !same(old.video, item.video)) {
                        delete(item.file("video"));
                    }
                    if (old != null && !same(old.audio, item.audio)) {
                        delete(item.file("audio"));
                    }
                    File folder = new File(root, item.id);
                    if (!folder.isDirectory() && !folder.mkdirs()) {
                        throw new IOException("no folder");
                    }
                    write(item.file(ABOUT), o.toString().getBytes(StandardCharsets.UTF_8));
                    item.look();
                } catch (IOException e) {
                    Log.w(TAG, "not taken: " + e);
                    if (old == null) {
                        empty(item.id);
                    } else {
                        // (its old addresses are dropped: the page may hand it over again)
                        item.look();
                        item.state = FAILED;
                        ITEMS.put(item.id, item);
                        tell();
                    }
                    return "failed";
                }
                ITEMS.put(item.id, item);
                go(c);
                tell();
                return "";
            }
        } catch (JSONException | RuntimeException e) {
            Log.w(TAG, "not taken: " + e);
            return "failed";
        }
    }

    /** All of them as a JSON array, oldest first (no file is looked at) */
    static String list(Context c) {
        synchronized (LOCK) {
            read(c);
            return list();
        }
    }

    static void remove(Context c, String id) {
        if (id == null || !ID.matcher(id).matches()) {
            return;
        }
        synchronized (LOCK) {
            read(c);
            Item item = ITEMS.remove(id);
            if (item != null) {
                item.drop();
            }
            empty(id);
            LOCK.notifyAll();
            tell();
        }
    }

    /** The app is in front (on its thread): the unfinished go on, with the service where they had lost it, and this page
     * hears of every change. Not on that thread: the first time reads the list from the disk */
    static void open(Context c, Page to) {
        page = to;
        Context app = c.getApplicationContext();
        new Thread(() -> {
            synchronized (LOCK) {
                read(app);
                go(app);
            }
        }, "downloads-open").start();
    }

    /** A page that goes hears no more (another's, opened since, does) */
    static void close(Page from) {
        if (page == from) {
            page = null;
        }
    }

    /** The file of an address the page was told (null: it is none of them) */
    static File file(String address) {
        Matcher m = FILE.matcher(address);
        File in = root;
        return in != null && m.matches() ? new File(new File(in, m.group(1)), m.group(2)) : null;
    }

    // The list and its files (with LOCK held)

    /** The list read from the disk, once */
    private static void read(Context c) {
        if (root != null) {
            return;
        }
        File outside = c.getExternalFilesDir(null);
        File in = new File(outside != null ? outside : c.getFilesDir(), "downloads");
        in.mkdirs();
        root = in;
        List<Item> found = new ArrayList<>();
        File[] folders = in.listFiles();
        for (File folder : folders != null ? folders : new File[0]) {
            String id = folder.getName();
            if (!ID.matcher(id).matches()) {
                continue;
            }
            File about = new File(folder, ABOUT);
            if (!about.exists()) {
                // (a removal or a first start that was cut)
                empty(id);
                continue;
            }
            try {
                Item item = new Item(new JSONObject(new String(bytes(about), StandardCharsets.UTF_8)));
                if (item.id.equals(id)) {
                    item.look();
                    found.add(item);
                }
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w(TAG, id + " not read: " + e);
            }
        }
        Collections.sort(found, (a, b) -> Long.compare(a.at, b.at));
        for (Item item : found) {
            ITEMS.put(item.id, item);
        }
    }

    private static String list() {
        StringBuilder out = new StringBuilder("[");
        for (Item item : ITEMS.values()) {
            out.append(out.length() > 1 ? "," : "").append("{\"id\":\"").append(item.id).append("\",\"state\":\"").append(item.state)
                    .append("\",\"got\":").append(item.got()).append(",\"size\":").append(item.size())
                    .append(",\"picture\":").append(JSONObject.quote(item.picture)).append(',').append(item.rest);
        }
        return out.append(']').toString();
    }

    private static boolean same(Sent a, Sent b) {
        return a.itag == b.itag && a.lmt == b.lmt && a.length == b.length;
    }

    private static void delete(File file) throws IOException {
        if (!file.delete() && file.exists()) {
            throw new IOException("not deleted: " + file.getName());
        }
    }

    /** A video's folder gone, about.json first: what a stop leaves is taken away by the next read */
    private static void empty(String id) {
        File folder = new File(root, id);
        new File(folder, ABOUT).delete();
        File[] files = folder.listFiles();
        for (File file : files != null ? files : new File[0]) {
            file.delete();
        }
        folder.delete();
    }

    /** A small file written whole or not at all */
    private static void write(File file, byte[] bytes) throws IOException {
        File fresh = new File(file.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(fresh)) {
            out.write(bytes);
            out.getFD().sync();
        }
        if (!fresh.renameTo(file)) {
            throw new IOException("not renamed: " + file.getName());
        }
    }

    private static byte[] bytes(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return bytes(in);
        }
    }

    private static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int n;
        while ((n = in.read(buffer)) > 0) {
            out.write(buffer, 0, n);
            if (out.size() > PICTURE_MOST) {
                throw new IOException("too long");
            }
        }
        return out.toByteArray();
    }

    /** The page and the notice told how it stands: with LOCK held, so the last one told is the last one true */
    private static void tell() {
        synchronized (LOCK) {
            told = SystemClock.elapsedRealtime();
            Page to = page;
            if (to != null) {
                to.downloads(list());
            }
        }
        // (on the service's own thread: none is put up again after it has gone)
        MAIN.post(() -> {
            Downloads by = service;
            if (by != null && current != null) {
                ((NotificationManager) by.getSystemService(NOTIFICATION_SERVICE)).notify(NOTICE, by.notice());
            }
        });
    }

    // The loading

    /** The first one that waits (null: none) */
    private static Item next() {
        for (Item item : ITEMS.values()) {
            if (QUEUED.equals(item.state)) {
                return item;
            }
        }
        return null;
    }

    /** What waits is loaded: the thread for it, and the service (with LOCK held) */
    private static void go(Context c) {
        Context app = c.getApplicationContext();
        LOCK.notifyAll();
        if (worker == null) {
            if (next() == null) {
                return;
            }
            worker = new Thread(() -> work(app), "downloads");
            worker.start();
        }
        if (service == null) {
            try {
                // (an ordinary start, as PlayOn's: a foreground one ends the app where the service is late)
                app.startService(new Intent(app, Downloads.class));
            } catch (RuntimeException e) {
                Log.w(TAG, "without the service: " + e);
            }
        }
    }

    /** One after the other, until none waits */
    private static void work(Context app) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        boolean renewing = false;
        for (;;) {
            Item item;
            synchronized (LOCK) {
                item = next();
                if (item == null) {
                    current = null;
                    if (renewing) {
                        renewing = false;
                        pause(RENEW_MS);
                        continue;
                    }
                    worker = null;
                    // (none from here on: what is handed over next starts it anew)
                    service = null;
                    app.stopService(new Intent(app, Downloads.class));
                    return;
                }
                item.state = LOADING;
                current = item;
                tell();
            }
            String end;
            try {
                end = load(item);
            } catch (RuntimeException e) {
                Log.e(TAG, item.id + " failed", e);
                end = FAILED;
            }
            synchronized (LOCK) {
                if (!item.gone) {
                    item.state = end;
                    renewing = STALE.equals(end);
                    tell();
                }
            }
        }
    }

    /** Waits (with LOCK held), or until something is handed over or removed */
    private static void pause(long ms) {
        try {
            LOCK.wait(ms);
        } catch (InterruptedException e) {
            // (nothing interrupts it)
        }
    }

    /** Loads what is missing of one, however often the line drops: how it ended */
    private static String load(Item item) {
        int tries = 0;
        while (!item.gone) {
            if (item.until <= System.currentTimeMillis()) {
                return STALE;
            }
            long before = item.got();
            boolean answered = false;
            try {
                picture(item);
                fetch(item, item.video);
                fetch(item, item.audio);
                return DONE;
            } catch (Refused e) {
                if (e.status == 403 || e.status == 410) {
                    return STALE;
                }
                answered = true;
                Log.w(TAG, item.id + ": " + e);
            } catch (Disk e) {
                Log.w(TAG, item.id + ": " + e);
                return FAILED;
            } catch (Net.Moved e) {
                // (another of the video's networks, at once)
                continue;
            } catch (IOException e) {
                Log.w(TAG, item.id + ": " + e);
            }
            tries = item.got() > before ? 1 : tries + 1;
            if (answered && tries >= ANSWERS) {
                return FAILED;
            }
            synchronized (LOCK) {
                if (!item.gone) {
                    pause(Math.min(PAUSE_MOST_MS, PAUSE_MS << Math.min(tries - 1, 10)));
                }
            }
        }
        return QUEUED;
    }

    /** The rest of a format's file, a piece at a time */
    private static void fetch(Item item, Sent format) throws IOException {
        File file = item.file(format.video ? "video" : "audio");
        FileOutputStream opened;
        long at;
        // (opened under the lock: a file deleted after that takes what is still written with it, and one made anew is
        // not this item's)
        synchronized (LOCK) {
            if (item.gone) {
                throw new InterruptedIOException("let go");
            }
            if (file.length() > format.length) {
                delete(file);
            }
            at = file.length();
            if (at == format.length) {
                return;
            }
            try {
                opened = new FileOutputStream(file, true);
            } catch (IOException e) {
                throw new Disk(e);
            }
        }
        try (FileOutputStream out = opened) {
            byte[] buffer = new byte[65536];
            while (at < format.length) {
                at = piece(item, format, out, buffer, at);
            }
            try {
                out.getFD().sync();
            } catch (IOException e) {
                throw new Disk(e);
            }
        }
    }

    /** One request's worth from at on, written as it comes: where it ends */
    private static long piece(Item item, Sent format, FileOutputStream out, byte[] buffer, long at) throws IOException {
        if (item.until <= System.currentTimeMillis()) {
            throw new Refused(410);
        }
        long end = Math.min(format.length, at + format.piece());
        String url = Net.on(format.url);
        Net.Http http = Net.to(url + "&range=" + at + '-' + (end - 1), BuildConfig.USER_AGENT, false);
        try {
            begun(item, http);
            int status = http.status();
            if (status != 200 && status != 206 || http.length() >= 0 && http.length() != end - at) {
                throw new Refused(status);
            }
            InputStream in = http.body();
            while (at < end) {
                int n = in.read(buffer, 0, (int) Math.min(buffer.length, end - at));
                if (n < 0) {
                    throw new EOFException("answer " + (end - at) + " bytes short");
                }
                if (item.gone) {
                    throw new InterruptedIOException("let go");
                }
                try {
                    out.write(buffer, 0, n);
                } catch (IOException e) {
                    throw new Disk(e);
                }
                at += n;
                if (format.video) {
                    item.gotVideo = at;
                } else {
                    item.gotAudio = at;
                }
                if (SystemClock.elapsedRealtime() - told >= TELL_MS) {
                    tell();
                }
            }
            return at;
        } catch (Refused | Disk e) {
            throw e;
        } catch (IOException e) {
            // (one cut from this side is no network's failing)
            throw item.gone ? e : Net.failed(url, e, true);
        } finally {
            item.http = null;
            Net.end(http);
        }
    }

    /** A request that can be cut from now on (drop), or is not sent where the item has gone meanwhile */
    private static void begun(Item item, Net.Http http) throws IOException {
        item.http = http;
        if (item.gone) {
            throw new InterruptedIOException("let go");
        }
    }

    /** Its picture, where it has none yet: one that does not come fails nothing, and is asked for at the next try */
    private static void picture(Item item) {
        if (!item.picture.isEmpty() || !on(item.from, PICTURES)) {
            return;
        }
        Net.Http http = Net.to(item.from, BuildConfig.USER_AGENT, false);
        try {
            begun(item, http);
            if (http.status() != 200) {
                return;
            }
            byte[] bytes = bytes(http.body());
            synchronized (LOCK) {
                if (!item.gone) {
                    File file = item.file("picture");
                    write(file, bytes);
                    item.picture = Uri.fromFile(file).toString();
                }
            }
        } catch (IOException e) {
            Log.w(TAG, item.id + " without its picture: " + e);
        } finally {
            item.http = null;
            Net.end(http);
        }
    }

    /** An https address on one of these sites, or a host of theirs (read as the client that asks it reads it) */
    private static boolean on(String address, String... sites) {
        HttpUrl url = address != null ? HttpUrl.parse(address) : null;
        if (url == null || !url.isHttps()) {
            return false;
        }
        for (String site : sites) {
            if (url.host().equals(site) || url.host().endsWith("." + site)) {
                return true;
            }
        }
        return false;
    }

    /** When an address's time is up (ms; none told: never) */
    private static long expiry(String address) {
        HttpUrl url = HttpUrl.parse(address);
        try {
            return Long.parseLong(url != null ? url.queryParameter("expire") : null) * 1000;
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }

    // The service (on the app's thread)

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        try {
            startForeground(NOTICE, notice());
            service = this;
        } catch (RuntimeException e) {
            // (off the screen already: loaded while the process lives, and the service started as the app is back)
            Log.w(TAG, "without the service: " + e);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    /** Android 15 gives such a service six hours a day: over, it must end at once (the loading goes on as without it) */
    @Override
    public void onTimeout(int id, int type) {
        service = null;
        stopSelf();
    }

    @Override
    public void onDestroy() {
        service = null;
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    private Notification notice() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(
                    new NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this).setPriority(Notification.PRIORITY_LOW);
        }
        Item item = current;
        int percent = item != null ? (int) (item.got() * 100 / item.size()) : 0;
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int fixed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0;
        return b.setSmallIcon(R.drawable.icon).setContentTitle(item != null && !item.title.isEmpty() ? item.title : "Downloading")
                .setContentText(percent + "%").setProgress(100, percent, false).setOngoing(true).setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, fixed)).build();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
