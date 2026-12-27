package com.newtube.mobile.ui.streamcloudmusic;

import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.Util;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.source.CompositeMediaSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaPeriod;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.upstream.Allocator;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.player.AudioPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * MEETUNE(add-ons): songs from add-on servers the listener adds by link, in the protocol BitChord's
 * add-ons (and Mochy Music's link modules) speak: {@code /manifest.json} says what it is, {@code /search} finds a song, {@code /stream/id}
 * gives its sound; it may also have {@code /lyrics}, {@code /metadata}, {@code /album} and {@code /artist}. Plain JSON over HTTP, nothing of an add-on ever runs on the phone. A song played in
 * MeeTune is looked up in the add-ons that are on; one none of them has plays from YouTube Music as ever.
 * A song only an add-on has gets the id {@code addon:<add-on>:<track>} and goes about as a song on the
 * phone does (StreamCloudMusicLocal). The app brings no add-on of its own, and copy protected sound is refused.
 */
@UnstableApi
class StreamCloudMusicAddonsBase {
    private static final String TAG = "StreamCloudMusicAddons";
    private static final String PREFIX = "addon:";
    private static final String LIST = "addon_sources";
    /** A song starts from YouTube Music when no add-on has answered by then. */
    private static final long ANSWER_MS = 5_000;
    private static final long KEEP_MS = 30 * 60_000;
    /** The same recording, give or take its silence at the ends. */
    private static final int SAME_LENGTH_S = 3;
    private static final int MAX_BODY = 4 * 1024 * 1024;

    /** Its own client: none of the app's Google cookies or headers may reach an add-on. */
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build();
    private static final OkHttpClient MEDIA = CLIENT.newBuilder().callTimeout(0, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS).build();
    private static final ExecutorService POOL = Executors.newCachedThreadPool();

    static final class Addon {
        String url;
        String key;
        String name;
        boolean on = true;
        /** The listener's pick from the qualities it lists; null: its first. */
        @Nullable String quality;
        /** The options it says it has, and the listener's picks from them by key. */
        JSONArray settings = new JSONArray();
        JSONObject picked = new JSONObject();
        /** What it says it answers ("search", "lyrics"...); empty: songs. */
        JSONArray resources = new JSONArray();
        boolean downloads = true;

        boolean has(String resource) {
            for (int i = 0; i < resources.length(); i++) if (resource.equals(resources.optString(i))) return true;
            return false;
        }

        /** It has songs; some have only lyrics or song info. */
        boolean plays() {
            return resources.length() == 0 || has("search");
        }

        /** What the settings show: never the link, whose path can hold the listener's own key. */
        String host() {
            HttpUrl parsed = HttpUrl.parse(url);
            return parsed != null ? parsed.host() : name;
        }
    }

    /** Where a song's sound is; {@code mime} set for an HLS or DASH playlist only. */
    static final class Stream {
        String url;
        @Nullable String mime;
        /** The kind of sound it says it is ("flac", "audio/mp4"), for a download's name. */
        String says = "";
    }

    /** An add-on that can't be used, with what to tell the listener. */
    static final class Refused extends IOException {
        final int message;

        Refused(int message) {
            super("refused");
            this.message = message;
        }
    }

    protected StreamCloudMusicAddonsBase() {
    }

    // ------------------------------------------------------------------------------ the list

    @Nullable private static volatile List<Addon> sList;

    /** Dolby Atmos may be asked for: this phone can decode it, and MeeTube's Dolby switch is on. Read with the list. */
    private static volatile boolean sAtmos;

    static List<Addon> list(Context context) {
        List<Addon> list = sList;
        if (list != null) {
            sAtmos = !list.isEmpty() && AudioPreferences.isDolbyEnabled(context) && AudioPreferences.decodesDolby();
            return list;
        }
        list = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(StreamCloudMusic.prefs(context).getString(LIST, "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject o = saved.getJSONObject(i);
                Addon a = new Addon();
                a.url = o.getString("u");
                a.key = key(a.url);
                a.name = o.getString("n");
                a.on = o.optBoolean("on", true);
                a.quality = o.has("q") ? o.getString("q") : null;
                if (o.optJSONArray("s") != null) a.settings = o.getJSONArray("s");
                if (o.optJSONObject("v") != null) a.picked = o.getJSONObject("v");
                if (o.optJSONArray("r") != null) a.resources = o.getJSONArray("r");
                a.downloads = o.optBoolean("d", true);
                list.add(a);
            }
        } catch (JSONException e) {
            Log.w(TAG, "list unreadable");
        }
        sList = list;
        return list(context);
    }

    /** Keeps {@code list} (first: asked first); every song is looked up anew. */
    static void save(Context context, List<Addon> list) {
        JSONArray saved = new JSONArray();
        try {
            for (Addon a : list) {
                saved.put(new JSONObject().put("u", a.url).put("n", a.name).put("on", a.on).put("q", a.quality)
                        .put("s", a.settings).put("v", a.picked).put("r", a.resources).put("d", a.downloads));
            }
        } catch (JSONException e) {
            return;
        }
        StreamCloudMusic.prefs(context).edit().putString(LIST, saved.toString()).apply();
        sList = new ArrayList<>(list);
        forget();
    }

    /** What was found so far no longer holds (another quality, another add-on). */
    static void forget() {
        FOUND.clear();
    }

    /** The same link is the same add-on: its songs in a playlist still play after it is removed and added again. */
    private static String key(String url) {
        return Integer.toHexString(url.hashCode());
    }

    /** True with an add-on to ask for songs. */
    static boolean on(Context context) {
        for (Addon a : list(context)) if (a.on && a.plays()) return true;
        return false;
    }

    private static boolean answers(Context context, String resource) {
        for (Addon a : list(context)) if (a.on && a.has(resource)) return true;
        return false;
    }

    /** The qualities an add-on lets the listener pick: value, label; empty with nothing to pick. */
    static Map<String, String> qualities(Addon a) {
        for (int i = 0; i < a.settings.length(); i++) {
            JSONObject setting = a.settings.optJSONObject(i);
            if (setting != null && "quality".equals(setting.optString("key"))) return options(setting, "label");
        }
        return new LinkedHashMap<>();
    }

    /** A setting's options: value, and its {@code field} (the value itself with none). */
    static Map<String, String> options(JSONObject setting, String field) {
        Map<String, String> out = new LinkedHashMap<>();
        JSONArray options = setting.optJSONArray("options");
        for (int i = 0; options != null && i < options.length(); i++) {
            JSONObject option = options.optJSONObject(i); // some list bare values
            String value = option != null ? option.optString("value") : options.optString(i);
            if (!value.isEmpty()) out.put(value, option != null ? option.optString(field, value) : value);
        }
        return out;
    }

    static final int SELECT = 0, TOGGLE = 1, NUMBER = 2, TEXT = 3;

    static int type(JSONObject setting) {
        String type = setting.optString("type").toLowerCase(Locale.ROOT);
        if (setting.optJSONArray("options") != null && !type.matches("toggle|switch|bool(ean)?")) return SELECT;
        if (type.matches("toggle|switch|bool(ean)?") || type.isEmpty() && setting.opt("default") instanceof Boolean) return TOGGLE;
        return type.matches("slider|range|number") ? NUMBER : TEXT;
    }

    /** The add-on's own settings, its sound quality aside; its Atmos one only where Atmos can play. */
    static List<JSONObject> settings(Addon a) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < a.settings.length(); i++) {
            JSONObject setting = a.settings.optJSONObject(i);
            String key = setting != null ? setting.optString("key") : "";
            if (!key.isEmpty() && !"quality".equals(key) && (sAtmos || !"atmos".equals(key))) out.add(setting);
        }
        return out;
    }

    /** What {@code setting} stands at: the listener's pick, else its default; empty with neither. */
    static String value(Addon a, JSONObject setting) {
        String picked = a.picked.optString(setting.optString("key"));
        if (!picked.isEmpty() && (type(setting) != SELECT || options(setting, "label").containsKey(picked))) return picked;
        Object value = setting.opt("default");
        return value instanceof String || value instanceof Number || value instanceof Boolean ? value.toString() : "";
    }

    static void pick(Addon a, JSONObject setting, String value) {
        try {
            if (type(setting) == NUMBER) { // kept within what it takes
                double number = Double.parseDouble(value.replace(',', '.'));
                number = Math.max(setting.optDouble("min", number), Math.min(setting.optDouble("max", number), number));
                value = number == Math.rint(number) ? Long.toString((long) number) : Double.toString(number);
            }
            a.picked.put(setting.optString("key"), value);
        } catch (JSONException | NumberFormatException e) {
            // not a number: it stays as it was
        }
    }

    // ------------------------------------------------------------------------------ adding one

    /**
     * The address in what was pasted: a plain link, one to its manifest.json, {@code {"url":"..."}}, that
     * in base64 (BitChord's share code), or a bitchord-addon:// link around it. Null: no address in it.
     */
    @Nullable
    static String address(String pasted) {
        String text = pasted.trim();
        if (text.regionMatches(true, 0, "bitchord", 0, 8) && text.contains("://")) {
            text = text.substring(text.indexOf("://") + 3);
            text = text.substring(text.lastIndexOf('#') + 1);
            if (text.contains("?")) text = text.substring(text.indexOf('=') + 1);
        }
        if (!text.startsWith("{") && !text.contains("://") && !text.contains(".")) {
            try {
                text = new String(Base64.decode(text.replace('+', '-').replace('/', '_'), Base64.URL_SAFE), "UTF-8").trim();
            } catch (IllegalArgumentException | IOException e) {
                return null;
            }
        }
        if (text.startsWith("{")) {
            try {
                JSONObject o = new JSONObject(text);
                text = o.optString("url", o.optString("baseUrl")).trim();
            } catch (JSONException e) {
                return null;
            }
        }
        if (text.isEmpty()) return null;
        // A server at home seldom has https, so a bare address there means http.
        if (!text.contains("://")) text = (text.matches("(?i)(localhost|127\\.|10\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.).*")
                ? "http://" : "https://") + text;
        if (text.toLowerCase(Locale.ROOT).endsWith(".json")) text = text.substring(0, text.lastIndexOf('/'));
        while (text.endsWith("/")) text = text.substring(0, text.length() - 1);
        return HttpUrl.parse(text) != null ? text : null;
    }

    /** The add-on behind a pasted link: its manifest, or with none its search answering. Blocking. */
    static Addon identify(String pasted) throws IOException {
        Addon a = new Addon();
        a.url = address(pasted);
        if (a.url == null) throw new Refused(R.string.streamcloud_music_source_bad_link);
        a.key = key(a.url);
        a.name = a.host();
        JSONObject manifest = null;
        try {
            manifest = get(endpoint(a, new LinkedHashMap<>(), "manifest.json"));
        } catch (Refused e) {
            if (e.message == R.string.streamcloud_music_source_locked) throw e;
        } catch (IOException ignored) {
            // it may have no manifest: its search says the rest
        }
        // A website's own manifest.json (its home screen icon) may have an id too, but says where it starts.
        if (manifest == null || !manifest.has("resources") && (!manifest.has("id") || manifest.has("start_url"))) {
            if (manifest != null && manifest.toString().startsWith("{\"category:")) { // BitChord's old script modules
                throw new Refused(R.string.streamcloud_music_source_scripts);
            }
            Map<String, String> probe = new LinkedHashMap<>();
            probe.put("q", "music");
            if (get(endpoint(a, probe, "search")).optJSONArray("tracks") == null) {
                throw new Refused(R.string.streamcloud_music_source_not_addon);
            }
            return a;
        }
        if (flag(manifest, "bitchordAuth")) throw new Refused(R.string.streamcloud_music_source_locked);
        JSONArray resources = manifest.optJSONArray("resources");
        for (int i = 0; resources != null && i < resources.length(); i++) {
            JSONObject named = resources.optJSONObject(i); // some write {"name":"search"}
            a.resources.put((named != null ? named.optString("name") : resources.optString(i)).toLowerCase(Locale.ROOT));
        }
        if (!a.plays() && !a.has("lyrics") && !a.has("metadata")) throw new Refused(R.string.streamcloud_music_source_not_addon);
        a.downloads = manifest.isNull("allowDownloads") || flag(manifest, "allowDownloads");
        if (!manifest.optString("name").trim().isEmpty()) a.name = manifest.optString("name").trim();
        if (manifest.optJSONArray("settings") != null) a.settings = manifest.optJSONArray("settings");
        return a;
    }

    private static boolean flag(JSONObject o, String name) {
        String value = o.isNull(name) ? "" : o.optString(name);
        return !value.isEmpty() && !"false".equalsIgnoreCase(value) && !"0".equals(value);
    }

    // ------------------------------------------------------------------------------ asking one

    private static HttpUrl endpoint(Addon a, Map<String, String> params, String... path) throws IOException {
        HttpUrl base = HttpUrl.parse(a.url);
        if (base == null) throw new Refused(R.string.streamcloud_music_source_bad_link);
        HttpUrl.Builder url = base.newBuilder();
        for (String part : path) url.addPathSegment(part); // one segment each: a track id may hold a "/"
        for (Map.Entry<String, String> param : params.entrySet()) url.setQueryParameter(param.getKey(), param.getValue());
        return url.build();
    }

    /** One GET; a busy add-on (429) is waited for a moment. Its address never goes in a log or an error. */
    private static String body(HttpUrl url) throws IOException {
        for (int tries = 0; ; tries++) {
            long wait;
            try (Response response = CLIENT.newCall(new Request.Builder().url(url).header("Accept", "application/json")
                    .header("User-Agent", "StreamCloudMusic").build()).execute()) {
                if (response.code() == 429 && tries < 2) {
                    String after = response.header("Retry-After");
                    wait = Math.min(3_000, after != null && after.matches("\\d{1,4}") ? Long.parseLong(after) * 1000 : 500L << tries);
                } else {
                    String asks = response.code() == 401 ? response.header("WWW-Authenticate", "") : "";
                    if (asks.trim().regionMatches(true, 0, "BitChord", 0, 8)) throw new Refused(R.string.streamcloud_music_source_locked);
                    if (response.code() == 404) throw new FileNotFoundException("HTTP 404");
                    if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
                    return response.peekBody(MAX_BODY).string();
                }
            }
            SystemClock.sleep(wait);
        }
    }

    private static JSONObject get(HttpUrl url) throws IOException {
        JSONObject json = json(body(url));
        if (json == null) throw new Refused(R.string.streamcloud_music_source_not_addon);
        return json;
    }

    @Nullable
    private static JSONObject json(String body) {
        try {
            Object json = new JSONTokener(body).nextValue();
            return json instanceof JSONObject ? (JSONObject) json : null;
        } catch (JSONException e) {
            return null;
        }
    }

    /** What goes with every question: the add-on's own settings, the quality in its own words, and Atmos where it can play. */
    static Map<String, String> params(Addon a, int streamQuality) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < a.settings.length(); i++) {
            JSONObject setting = a.settings.optJSONObject(i);
            String key = setting != null ? setting.optString("key") : "";
            if (key.isEmpty()) continue;
            String value = value(a, setting);
            if ("atmos".equals(key) && !sAtmos) { // never sound this phone can't play
                value = "0";
                for (String option : options(setting, "label").keySet()) {
                    if (option.toLowerCase(Locale.ROOT).matches("off|0|false|no|none|never|stereo")) value = option;
                }
            }
            if (!value.isEmpty()) out.put(key, value);
        }
        if (sAtmos && !out.containsKey("atmos")) out.put("atmos", "auto");
        out.put("quality", quality(new ArrayList<>(qualities(a).keySet()), a.quality, streamQuality));
        return out;
    }

    /** High: the listener's pick or the add-on's first; Normal and Low (Streaming quality): its option that says so. */
    private static String quality(List<String> options, @Nullable String picked, int streamQuality) {
        if (streamQuality == StreamCloudMusic.STREAM_HIGH) {
            return options.contains(picked) ? picked : options.isEmpty() ? "LOSSLESS" : options.get(0);
        }
        boolean low = streamQuality == StreamCloudMusic.STREAM_LOW;
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).matches(low ? ".*(low|96|128|min).*" : ".*(high|320|normal|standard).*")) return option;
        }
        return options.isEmpty() ? (low ? "LOW" : "HIGH") : options.get(0);
    }

    /** {@code id}'s sound (its own link when the search gave one), or null when the add-on has none. */
    @Nullable
    private static Stream stream(Addon a, String id, @Nullable JSONObject track, int streamQuality) throws IOException {
        HttpUrl base = HttpUrl.parse(a.url);
        Stream own = track != null ? parse(track, "streamURL", base) : null;
        if (own != null) return own;
        try {
            return parse(get(endpoint(a, params(a, streamQuality), "stream", id)), "url", base);
        } catch (FileNotFoundException e) {
            return null; // how the protocol says it hasn't got it
        }
    }

    @Nullable
    static Stream parse(JSONObject o, String field, @Nullable HttpUrl base) throws IOException {
        String url = o.isNull(field) ? "" : o.optString(field).trim();
        if (url.isEmpty()) return null;
        String locked = o.isNull("encrypted") ? "" : o.optString("encrypted").toLowerCase(Locale.ROOT);
        if (!locked.isEmpty() && !"false".equals(locked) && !"none".equals(locked)) throw new IOException("copy protected");
        Stream stream = new Stream();
        String says = stream.says = (o.optString("manifest") + ' ' + o.optString("mediaType") + ' ' + o.optString("mimeType") + ' '
                + o.optString("format") + ' ' + o.optString("container")).toLowerCase(Locale.ROOT);
        String file = url.toLowerCase(Locale.ROOT).replaceFirst("[?#].*$", "");
        if (says.contains("dash") || file.endsWith(".mpd") || file.startsWith("data:application/dash")) {
            stream.mime = MimeTypes.APPLICATION_MPD;
        } else if (says.contains("hls") || says.contains("mpegurl") || file.endsWith(".m3u8")) {
            stream.mime = MimeTypes.APPLICATION_M3U8;
        }
        if (file.startsWith("data:")) { // a playlist sent whole
            if (stream.mime == null) return null;
            stream.url = url;
            return stream;
        }
        HttpUrl web = base != null ? base.resolve(url) : HttpUrl.parse(url);
        if (web == null) return null; // never a file or anything else of the phone's
        stream.url = web.toString();
        return stream;
    }

    // ------------------------------------------------------------------------------ a song of YouTube Music's in an add-on

    /** The add-on's recording of the song: the first of its answers that is the same song. Blocking. */
    @Nullable
    static Stream find(Addon a, String title, String artist, int seconds, int streamQuality) throws IOException {
        Map<String, String> params = params(a, streamQuality);
        // The plain name and the first artist: "(feat. ...)" or a second artist finds nothing on some of them.
        String name = plain(title, artist);
        String first = artist.split("(?i), | & | feat\\.? | ft\\.? ")[0].trim();
        params.put("q", name + ' ' + first);
        params.put("title", name);
        params.put("artist", first);
        JSONArray tracks = get(endpoint(a, params, "search")).optJSONArray("tracks");
        int tries = 0;
        for (int i = 0; tracks != null && i < tracks.length() && tries < 3; i++) {
            JSONObject track = tracks.optJSONObject(i);
            if (track == null || !sAtmos && atmos(track) || !same(title, artist, seconds, track)) continue;
            tries++;
            Stream stream = stream(a, track.optString("id"), track, streamQuality);
            if (stream != null) return stream;
        }
        return null;
    }

    /** Title, artist, version (live, remix...) and length all as they should be: a wrong song is worse than YouTube's. */
    static boolean same(String title, String artist, int seconds, JSONObject track) {
        String got = track.optString("title"), by = track.optString("artist");
        if (!version(title).equals(version(got))) return false;
        String want = StreamCloudMusicCanvas.normal(name(title, artist)), has = StreamCloudMusicCanvas.normal(name(got, by));
        if (want.isEmpty()) return false;
        if (!want.equals(has)) {
            String edition = "\\b((19|20)\\d\\d|remaster(ed)?|version|original|mix|single|album|audio)\\b|\\s+";
            want = want.replaceAll(edition, "");
            if (want.isEmpty() || !want.equals(has.replaceAll(edition, ""))) return false;
        }
        boolean artistOk = false;
        String all = StreamCloudMusicCanvas.normal(artist);
        for (String one : by.split("(?i),|&|;|/| x | and | feat\\.? | ft\\.? ")) {
            String each = StreamCloudMusicCanvas.normal(one);
            artistOk |= !each.isEmpty() && !all.isEmpty() && (StreamCloudMusicCanvas.words(all, each) || StreamCloudMusicCanvas.words(each, all));
        }
        if (!artistOk) return false;
        double length = length(track);
        if (seconds > 0 && length > 0) return Math.abs(length - seconds) <= SAME_LENGTH_S;
        return StreamCloudMusicCanvas.normal(title).equals(StreamCloudMusicCanvas.normal(got));
    }

    /** In seconds; some send milliseconds. */
    private static double length(JSONObject track) {
        double length = track.optDouble("duration", 0);
        return length > 10_000 ? length / 1000 : length;
    }

    /** "Adele - Hello" and "Hello - Remastered 2020" -> "Hello". */
    private static String name(String title, String artist) {
        int dash = title.indexOf(" - ");
        if (dash <= 0) return title;
        String before = StreamCloudMusicCanvas.normal(title.substring(0, dash)), by = StreamCloudMusicCanvas.normal(artist);
        boolean artistFirst = !before.isEmpty() && !by.isEmpty()
                && (StreamCloudMusicCanvas.words(by, before) || StreamCloudMusicCanvas.words(before, by));
        return artistFirst ? title.substring(dash + 3) : title.substring(0, dash);
    }

    /** The song's name alone: no "(feat. ...)", no "(Official Video)". */
    private static String plain(String title, String artist) {
        return name(title, artist).replaceAll("(?i)\\s*[(\\[](feat|ft|with|official|from)\\b[^)\\]]*[)\\]]", "").trim();
    }

    /** The song's Dolby Atmos mix, where an add-on lists it as a song of its own. */
    private static boolean atmos(JSONObject track) {
        StringBuilder says = new StringBuilder();
        for (String key : new String[]{"audioMode", "audioModes", "audioQuality", "quality", "streamQuality", "codec", "format"}) {
            says.append(track.optString(key)).append(' ');
        }
        return track.optBoolean("atmos") || says.toString().toLowerCase(Locale.ROOT).matches(".*(atmos|joc|e-?a?c-?3).*");
    }

    private static final Pattern VERSION = Pattern.compile(
            "\\b(live|remix|acoustic|instrumental|karaoke|cover|demo|sped|slowed|reverb|nightcore|8d)\\b");

    private static TreeSet<String> version(String title) {
        TreeSet<String> out = new TreeSet<>();
        Matcher m = VERSION.matcher(title.toLowerCase(Locale.ROOT));
        while (m.find()) out.add(m.group());
        return out;
    }

    private static final class Found {
        final long at = SystemClock.elapsedRealtime();
        volatile Future<Stream> stream;

        @Nullable
        Stream get() {
            try {
                return stream.get();
            } catch (Exception e) {
                return null;
            }
        }
    }

    /** What the add-ons said of each song lately, so all that plays one song (its crossfade too) plays the same sound. */
    private static final Map<String, Found> FOUND = new ConcurrentHashMap<>();

    /** Asks every add-on at once; the first on the list that has the song wins. */
    private static synchronized Found ask(Context context, String videoId, MusicApi.Item item, int seconds) {
        long now = SystemClock.elapsedRealtime();
        FOUND.values().removeIf(f -> now - f.at > KEEP_MS);
        Found known = FOUND.get(videoId);
        if (known != null) return known;
        String title = item.title != null ? item.title : "";
        String by = item.artist != null ? item.artist : StreamCloudMusic.artist(item.subtitle);
        String artist = by != null ? by : "";
        int quality = StreamCloudMusic.streamQuality(context);
        List<Future<Stream>> answers = new ArrayList<>();
        for (Addon a : list(context)) {
            if (a.on && a.plays() && !title.isEmpty() && !artist.isEmpty()) {
                answers.add(POOL.submit(() -> find(a, title, artist, seconds, quality)));
            }
        }
        Found found = new Found();
        found.stream = POOL.submit(() -> {
            Stream stream = first(answers, now + ANSWER_MS);
            Log.d(TAG, videoId + (stream != null ? " from an add-on" : " from YouTube Music"));
            return stream;
        });
        FOUND.put(videoId, found);
        return found;
    }

    /** The answer of the first on the list that has one by {@code until}. */
    // ponytail: one time limit for all of them, so a slow server's songs play from YouTube Music;
    // a limit per add-on if that turns out common.
    @Nullable
    private static <T> T first(List<Future<T>> answers, long until) {
        for (Future<T> answer : answers) {
            try {
                T got = answer.get(Math.max(1, until - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS);
                if (got != null) return got;
            } catch (Exception e) {
                Throwable why = e.getCause() != null ? e.getCause() : e;
                Log.d(TAG, "an add-on did not answer: " + why.getClass().getSimpleName());
            }
        }
        return null;
    }

    private static int seconds(MusicApi.Item item) {
        return (int) (StreamCloudMusicCanvas.durationMs(item.duration != null ? item.duration : MusicApi.lastTime(item.subtitle)) / 1000);
    }

    /** The lookup starts with the tap, beside YouTube's own answer. */
    static void warm(Context context, MusicApi.Item item) {
        if (on(context) && !StreamCloudMusicLocal.is(item.videoId) && seconds(item) > 0) ask(context, item.videoId, item, seconds(item));
    }

    /** True when an add-on has the song (asked now if it wasn't): then YouTube's needn't be fetched ahead. Blocking. */
    static boolean has(Context context, String videoId) {
        MusicApi.Item item = StreamCloudMusic.known(videoId);
        if (item == null || !on(context) || seconds(item) == 0) return false;
        return ask(context, videoId, item, seconds(item)).get() != null;
    }

    // ------------------------------------------------------------------------------ playing

    /** {@code video}'s add-on sound if an add-on has it, else {@code youtube}. Anything but a MeeTune song is {@code youtube} itself. */
    public static MediaSource over(Context context, @Nullable Video video, MediaSource youtube) {
        if (video == null || video.videoId == null || video.isLive || video.isLocal() || !StreamCloudMusic.isMusic(video)
                || StreamCloudMusic.isVideoSong(video) || !on(context)) return youtube;
        MusicApi.Item item = StreamCloudMusic.item(video);
        int seconds = seconds(item);
        ask(context, video.videoId, item, seconds > 0 ? seconds : (int) (Math.max(0, video.getDurationMs()) / 1000));
        return same(context, video.videoId, youtube);
    }

    /** The sound {@code videoId} plays with, for its crossfade: the add-on's if that is what is playing. */
    @Nullable
    public static MediaSource same(Context context, String videoId, @Nullable MediaSource youtube) {
        if (youtube == null || !FOUND.containsKey(videoId)) return youtube;
        return new Source(context, () -> {
            Found found = FOUND.get(videoId);
            return found != null ? found.get() : null;
        }, youtube, youtube.getMediaItem());
    }

    /** The player gave up on {@code videoId}: true when it was playing an add-on's sound, which is then not used again. */
    public static boolean failed(@Nullable String videoId) {
        Found found = videoId != null ? FOUND.get(videoId) : null;
        if (found == null || !found.stream.isDone() || found.get() == null) return false;
        Log.w(TAG, videoId + " failed from its add-on: YouTube Music instead");
        found.stream = CompletableFuture.completedFuture(null);
        return true;
    }

    /** True for the id, and the {@code Video.localUri}, of a song only an add-on has. */
    public static boolean is(@Nullable String videoId) {
        return videoId != null && videoId.startsWith(PREFIX);
    }

    /** What plays the add-on song {@code id}; its link is asked for when it is about to play. */
    public static MediaSource source(Context context, String id) {
        Context app = context.getApplicationContext();
        return new Source(app, () -> open(app, id), null, MediaItem.fromUri(id));
    }

    /** The add-on songs a search listed, for the link some carry with them. */
    private static final Map<String, JSONObject> ROWS = new ConcurrentHashMap<>();

    @Nullable
    private static Stream open(Context context, String id) throws IOException {
        String[] parts = id.split(":", 3);
        for (Addon a : list(context)) {
            if (parts.length == 3 && a.key.equals(parts[1])) {
                return stream(a, URLDecoder.decode(parts[2], "UTF-8"), ROWS.get(id), StreamCloudMusic.streamQuality(context));
            }
        }
        return null; // the add-on was removed
    }

    /** Waits for an add-on's answer off the player's threads, then is that sound, or YouTube's when there is none. */
    private static final class Source extends CompositeMediaSource<Void> {
        private final Context mContext;
        private final Callable<Stream> mFind;
        @Nullable private final MediaSource mYouTube;
        private final MediaItem mItem;
        @Nullable private MediaSource mChild;
        @Nullable private IOException mError;
        private int mGeneration;

        Source(Context context, Callable<Stream> find, @Nullable MediaSource youtube, MediaItem item) {
            mContext = context.getApplicationContext();
            mFind = find;
            mYouTube = youtube;
            mItem = item;
        }

        @NonNull
        @Override
        public MediaItem getMediaItem() {
            return mItem;
        }

        @Override
        protected void prepareSourceInternal(@Nullable TransferListener listener) {
            super.prepareSourceInternal(listener);
            Handler playback = Util.createHandlerForCurrentLooper();
            int generation = ++mGeneration;
            POOL.execute(() -> {
                MediaSource source = mYouTube;
                IOException error = new IOException("add-on: no such song");
                try {
                    Stream stream = mFind.call();
                    if (stream != null) {
                        source = new DefaultMediaSourceFactory(new DefaultDataSource.Factory(mContext,
                                new OkHttpDataSource.Factory(MEDIA).setUserAgent("StreamCloudMusic")))
                                .createMediaSource(new MediaItem.Builder().setUri(stream.url).setMimeType(stream.mime).build());
                    }
                } catch (Exception e) {
                    error = e instanceof IOException ? (IOException) e : new IOException(e);
                }
                MediaSource child = source;
                IOException why = error;
                playback.post(() -> {
                    if (generation != mGeneration) return; // released meanwhile
                    if (child == null) {
                        mError = why;
                        return;
                    }
                    mChild = child;
                    prepareChildSource(null, child);
                });
            });
        }

        @Override
        public void maybeThrowSourceInfoRefreshError() throws IOException {
            if (mError != null) throw mError;
            super.maybeThrowSourceInfoRefreshError();
        }

        @Override
        protected void onChildSourceInfoRefreshed(Void id, MediaSource source, Timeline timeline) {
            refreshSourceInfo(timeline);
        }

        @NonNull
        @Override
        public MediaPeriod createPeriod(@NonNull MediaPeriodId id, @NonNull Allocator allocator, long startPositionUs) {
            return mChild.createPeriod(id, allocator, startPositionUs);
        }

        @Override
        public void releasePeriod(@NonNull MediaPeriod period) {
            if (mChild != null) mChild.releasePeriod(period);
        }

        @Override
        protected void releaseSourceInternal() {
            mGeneration++;
            mChild = null;
            mError = null;
            super.releaseSourceInternal();
        }
    }

    // ------------------------------------------------------------------------------ search

    /** What each add-on has for {@code query}, a shelf each. Blocking; throws only when none of them answered. */
    static List<MusicApi.Shelf> search(Context context, String query) throws Exception {
        Map<Addon, Future<JSONObject>> asked = new LinkedHashMap<>();
        for (Addon a : list(context)) {
            if (!a.on || !a.plays()) continue;
            Map<String, String> params = params(a, StreamCloudMusic.streamQuality(context));
            params.put("q", query);
            asked.put(a, POOL.submit(() -> get(endpoint(a, params, "search"))));
        }
        List<MusicApi.Shelf> shelves = new ArrayList<>();
        Exception error = null;
        boolean answered = false;
        for (Map.Entry<Addon, Future<JSONObject>> entry : asked.entrySet()) {
            try {
                MusicApi.Shelf shelf = shelf(entry.getKey(), entry.getValue().get());
                answered = true;
                if (!shelf.items.isEmpty()) shelves.add(shelf);
            } catch (Exception e) {
                error = e;
            }
        }
        if (!answered && error != null) throw error;
        return shelves;
    }

    static MusicApi.Shelf shelf(Addon a, JSONObject answer) throws IOException {
        MusicApi.Shelf shelf = new MusicApi.Shelf();
        shelf.title = a.name;
        JSONArray tracks = answer.optJSONArray("tracks");
        for (int i = 0; tracks != null && i < tracks.length(); i++) {
            JSONObject track = tracks.optJSONObject(i);
            if (track == null || track.optString("id").isEmpty() || track.optString("title").isEmpty()) continue;
            MusicApi.Item item = new MusicApi.Item();
            item.kind = MusicApi.SONG;
            item.videoId = PREFIX + a.key + ':' + URLEncoder.encode(track.optString("id"), "UTF-8");
            item.title = track.optString("title");
            item.artist = track.isNull("artist") ? null : track.optString("artist");
            item.subtitle = item.artist;
            item.album = track.isNull("album") ? null : track.optString("album");
            item.explicit = flag(track, "explicit");
            item.albumId = pageId(a, "album", track.optString("albumId"));
            item.artistId = pageId(a, "artist", track.optString("artistId"));
            for (String key : new String[]{"artworkURL", "albumArtworkURL", "artwork", "coverUrl", "cover"}) {
                if (item.art == null && track.optString(key).startsWith("http")) item.art = track.optString(key);
            }
            long seconds = Math.round(length(track));
            item.duration = seconds > 0 ? String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60) : null;
            if (ROWS.size() > 500) ROWS.clear();
            ROWS.put(item.videoId, track);
            shelf.items.add(item);
        }
        return shelf;
    }

    // ------------------------------------------------------------------------------ album and artist pages

    private static final String PAGE = "streamcloud:addon:";

    /** The page id of an album or artist of the add-on's, for Open album and Open artist; null when it has no such pages. */
    @Nullable
    private static String pageId(Addon a, String kind, String id) throws IOException {
        return id.isEmpty() || "null".equals(id) || !a.has(kind) ? null
                : PAGE + a.key + ':' + kind + ':' + URLEncoder.encode(id, "UTF-8");
    }

    static boolean isPage(@Nullable String browseId) {
        return browseId != null && browseId.startsWith(PAGE);
    }

    /** An add-on's album or artist: its songs under its name. Blocking. */
    static List<MusicApi.Shelf> page(Context context, String browseId) throws IOException {
        String[] parts = browseId.split(":", 5);
        for (Addon a : list(context)) {
            if (parts.length < 5 || !a.key.equals(parts[2])) continue;
            MusicApi.Shelf shelf = page(a, parts[3], URLDecoder.decode(parts[4], "UTF-8"), StreamCloudMusic.streamQuality(context));
            return new ArrayList<>(Collections.singletonList(shelf));
        }
        throw new FileNotFoundException("the add-on was removed");
    }

    static MusicApi.Shelf page(Addon a, String kind, String id, int streamQuality) throws IOException {
        Map<String, String> params = params(a, streamQuality);
        params.put("id", id);
        MusicApi.Shelf shelf = shelf(a, get(endpoint(a, params, kind)));
        if (!shelf.items.isEmpty()) {
            MusicApi.Item song = shelf.items.get(0);
            String name = "album".equals(kind) ? song.album : song.artist;
            if (name != null && !name.isEmpty()) shelf.title = name;
        }
        return shelf;
    }

    // ------------------------------------------------------------------------------ lyrics and song info

    /** True with an add-on to ask for lyrics. */
    public static boolean hasLyrics(Context context) {
        return answers(context, "lyrics");
    }

    static boolean hasInfo(Context context) {
        return answers(context, "metadata");
    }

    /** The song's lyrics as an add-on sends them (LRC, or plain lines), then the add-on's name; null: none. Blocking. */
    @Nullable
    public static String[] lyrics(Context context, String videoId, String title, String artist) {
        MusicApi.Item item = known(videoId, title, artist);
        int quality = StreamCloudMusic.streamQuality(context);
        List<Future<String[]>> answers = new ArrayList<>();
        for (Addon a : list(context)) {
            if (a.on && a.has("lyrics")) answers.add(POOL.submit(() -> {
                String text = lyrics(a, item, quality);
                return text != null ? new String[]{text, a.name} : null;
            }));
        }
        return first(answers, SystemClock.elapsedRealtime() + ANSWER_MS);
    }

    @Nullable
    static String lyrics(Addon a, MusicApi.Item item, int streamQuality) throws IOException {
        String body;
        try {
            body = body(endpoint(a, about(a, item, streamQuality), "lyrics")).trim();
        } catch (FileNotFoundException e) {
            return null;
        }
        if (!body.startsWith("{")) return body.isEmpty() || body.startsWith("<") ? null : body; // the lyrics themselves
        JSONObject answer = json(body);
        for (String key : new String[]{"syncedLyrics", "lrc", "lyrics", "plainLyrics"}) {
            Object text = answer != null ? answer.opt(key) : null;
            if (text instanceof String && !((String) text).trim().isEmpty()) return (String) text;
        }
        return null;
    }

    /** What the add-ons know of the song: a label's string id, its text. Empty: nothing. Blocking. */
    static Map<Integer, String> info(Context context, MusicApi.Item song) {
        int quality = StreamCloudMusic.streamQuality(context);
        List<Future<Map<Integer, String>>> answers = new ArrayList<>();
        for (Addon a : list(context)) {
            if (a.on && a.has("metadata")) answers.add(POOL.submit(() -> info(a, song, quality)));
        }
        Map<Integer, String> found = first(answers, SystemClock.elapsedRealtime() + ANSWER_MS);
        return found != null ? found : new LinkedHashMap<>();
    }

    @Nullable
    static Map<Integer, String> info(Addon a, MusicApi.Item song, int streamQuality) throws IOException {
        JSONObject answer;
        try {
            answer = get(endpoint(a, about(a, song, streamQuality), "metadata"));
        } catch (FileNotFoundException e) {
            return null;
        }
        Map<Integer, String> out = new LinkedHashMap<>();
        if (song.album == null || song.album.isEmpty()) line(out, R.string.streamcloud_music_info_album, answer, "album");
        line(out, R.string.streamcloud_music_info_released, answer, "releaseDate", "released", "year");
        line(out, R.string.streamcloud_music_info_genre, answer, "genres", "genre");
        line(out, R.string.streamcloud_music_info_writers, answer, "writers");
        line(out, R.string.streamcloud_music_info_producers, answer, "producers");
        line(out, R.string.streamcloud_music_info_label, answer, "label");
        line(out, R.string.streamcloud_music_info_about, answer, "about", "description");
        return out.isEmpty() ? null : out;
    }

    /** The first of {@code keys} that says something; a list as "one, two". */
    private static void line(Map<Integer, String> out, int label, JSONObject answer, String... keys) {
        for (String key : keys) {
            Object value = answer.isNull(key) ? null : answer.opt(key);
            StringBuilder text = new StringBuilder();
            if (value instanceof JSONArray) {
                for (int i = 0; i < ((JSONArray) value).length(); i++) {
                    Object one = ((JSONArray) value).opt(i);
                    if (one instanceof String) text.append(text.length() > 0 ? ", " : "").append(one);
                }
            } else if (value instanceof String || value instanceof Number) {
                text.append(value);
            }
            if (text.toString().trim().isEmpty()) continue;
            out.put(label, text.toString().trim());
            return;
        }
    }

    private static MusicApi.Item known(String videoId, String title, String artist) {
        MusicApi.Item item = StreamCloudMusic.known(videoId);
        if (item != null && item.title != null) return item;
        item = new MusicApi.Item();
        item.videoId = videoId;
        item.title = title;
        item.artist = artist;
        return item;
    }

    /** Which song a question is about. */
    private static Map<String, String> about(Addon a, MusicApi.Item song, int streamQuality) {
        Map<String, String> params = params(a, streamQuality);
        String by = song.artist != null ? song.artist : StreamCloudMusic.artist(song.subtitle);
        String artist = by != null ? by.replaceFirst(" - Topic$", "") : "";
        params.put("title", plain(song.title != null ? song.title : "", artist));
        params.put("artist", artist);
        if (song.album != null) params.put("album", song.album);
        if (seconds(song) > 0) params.put("duration", Integer.toString(seconds(song)));
        JSONObject row = song.videoId != null ? ROWS.get(song.videoId) : null;
        if (row != null && !row.isNull("isrc")) params.put("isrc", row.optString("isrc"));
        return params;
    }

    // ------------------------------------------------------------------------------ downloads

    /** True when the add-on {@code id} is from lets its songs be kept. */
    static boolean keeps(Context context, String id) {
        String[] parts = id.split(":", 3);
        for (Addon a : list(context)) if (parts.length == 3 && a.key.equals(parts[1])) return a.downloads;
        return false;
    }

    /**
     * Keeps an add-on's song in the phone's Music folder through Android's own downloads, where Phone
     * music lists it. Blocking; throws {@link Refused} for one that is no plain file.
     */
    static void download(Context context, MusicApi.Item song) throws IOException {
        Stream stream = keeps(context, song.videoId) ? open(context, song.videoId) : null;
        if (stream == null || stream.mime != null) throw new Refused(R.string.streamcloud_music_source_no_download);
        Matcher file = Pattern.compile("\\.([A-Za-z0-9]{2,4})$").matcher(stream.url.replaceFirst("[?#].*$", ""));
        String type = file.find() ? extension(file.group(1)) : null;
        if (type == null) type = extension(stream.says);
        if (type == null) { // neither its link nor its answer says what it is: the file does
            try (Response response = MEDIA.newCall(new Request.Builder().url(stream.url).header("Range", "bytes=0-0")
                    .header("User-Agent", "StreamCloudMusic").build()).execute()) {
                type = extension(response.header("Content-Type", ""));
            }
        }
        if (type == null) throw new Refused(R.string.streamcloud_music_source_no_download);
        String name = (song.artist != null && !song.artist.isEmpty() ? song.artist + " - " : "") + song.title;
        name = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (name.length() > 100) name = name.substring(0, 100).trim();
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(stream.url))
                .setTitle(song.title)
                .setMimeType("m4a".equals(type) ? "audio/mp4" : "mp3".equals(type) ? "audio/mpeg" : "audio/" + type)
                .addRequestHeader("User-Agent", "StreamCloudMusic")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, "StreamCloud Music/" + name + '.' + type);
        request.allowScanningByMediaScanner(); // Android 9 and older; newer ones list it by themselves
        ((DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(request);
    }

    @Nullable
    static String extension(String says) {
        String text = says.toLowerCase(Locale.ROOT);
        if (text.contains("flac")) return "flac";
        if (text.matches(".*(m4a|mp4|aac|alac|e-?a?c-?3).*")) return "m4a";
        if (text.matches(".*(mp3|mpeg).*")) return "mp3";
        if (text.matches(".*(ogg|opus|vorbis).*")) return "ogg";
        return text.contains("wav") ? "wav" : null;
    }
}
