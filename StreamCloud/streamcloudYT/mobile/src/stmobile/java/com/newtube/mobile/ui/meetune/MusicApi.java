package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;

import androidx.annotation.Nullable;

import com.liskovsoft.googlecommon.common.locale.LocaleManager;
import com.liskovsoft.youtubeapi.web.CookieStore;
import com.liskovsoft.youtubeapi.web.WebSession;
import com.newtube.mobile.ui.signin.WebSignInState;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * MEETUNE: YouTube Music's own InnerTube (client WEB_REMIX at music.youtube.com). Signed out it
 * answers as a visitor; with MeeTube's web sign-in it sends the same .youtube.com cookies with the
 * music origin's SAPISIDHASH, so Home, Library and the mixes are the account's. Blocking: call from
 * a worker ({@link MeeTune#run}).
 */
final class MusicApi {
    static final String ORIGIN = "https://music.youtube.com";
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    // Its own client: the shared one's interceptors add the TV account to youtube.com calls.
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .callTimeout(20, TimeUnit.SECONDS).build();

    static final int SONG = 0;
    static final int CARD = 1;
    static final int MOOD = 2;

    /** Search's filters, as YouTube Music's chips: All, Songs, Videos, Albums, Artists, Playlists. */
    static final String[] FILTERS = {null, "EgWKAQIIAWoMEA4QChADEAQQCRAF", "EgWKAQIQAWoMEA4QChADEAQQCRAF",
            "EgWKAQIYAWoMEA4QChADEAQQCRAF", "EgWKAQIgAWoMEA4QChADEAQQCRAF", "EgWKAQIoAWoMEA4QChADEAQQCRAF"};

    static final class Item {
        String title;
        /** YouTube Music's kind of track: MUSIC_VIDEO_TYPE_ATV a song, _OMV its official video, _UGC an upload. */
        String videoType;
        /** Marked explicit (the E before its name). */
        boolean explicit;
        String subtitle;
        String art;
        String videoId;
        String playlistId;
        String browseId;
        String params;
        int kind;
        int color;
        boolean round;
        /** A drawable drawn on its own cover when it has no art (MeeTune's Downloads); 0 for none. */
        int icon;
        /** A song's length ("2:28"); an album track's number (0: none). */
        String duration;
        int number;
        /** A page head's artist line, its "Album • 2026 • 17 songs • 37 minutes", and what saves it. */
        String artist;
        String meta;
        String saveId;
        boolean saved;
        /** Signed out, an album or playlist head whose Add saves the page on the phone (#331). */
        boolean phoneSave;
        /** The album and the first artist its line links to: the song menu's Open album and Open artist. */
        String album;
        String albumId;
        String albumArtist;
        String artistId;
        /** A download still coming (MeeTune's Downloads): how far, 0..100, and how fast; -1 for none. */
        int downloadPercent = -1;
        String downloadSpeed;

        boolean playable() {
            return videoId != null;
        }
    }

    static final class Shelf {
        String title;
        final List<Item> items = new ArrayList<>();
        String moreBrowseId;
        String moreParams;
        /** Album/playlist/artist header: one big item over the tracks. */
        boolean header;
        /** Search's top result: its first item big, with Play and Playlist. */
        boolean top;
        /** A small line over the title (Because you played), or null. */
        String strapline;
        /** Home's "Listen again" (its header carries the listener's name above the title). */
        boolean dial;

        boolean allSongs() {
            for (Item item : items) {
                if (item.kind != SONG) return false;
            }
            return !items.isEmpty();
        }

        boolean allMoods() {
            for (Item item : items) {
                if (item.kind != MOOD) return false;
            }
            return !items.isEmpty();
        }
    }

    private MusicApi() {
    }

    /** Pages fetched in the last few minutes (albums, artists, playlists, Explore), opened again at once. */
    private static final java.util.Map<String, Object[]> PAGES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long PAGE_TTL_MS = 10 * 60_000;

    /** The account's own pages change with every like or save: never from memory. */
    private static boolean keep(String browseId) {
        return !browseId.startsWith("FEmusic_library") && !browseId.startsWith("FEmusic_liked")
                && !browseId.startsWith("FEmusic_history") && !"VLLM".equals(browseId) && !"FEmusic_home".equals(browseId);
    }

    static List<Shelf> browse(Context context, String browseId, @Nullable String params) throws Exception {
        String account = StreamCloudMusicPages.accountKey(context);
        boolean keepOnPhone = StreamCloudMusicPages.keeps(browseId);
        if (keepOnPhone && com.newtube.mobile.ui.common.OfflineWatch.offline(context)) {
            List<Shelf> saved = StreamCloudMusicPages.read(context, browseId, params);
            if (saved != null) return saved;
        }
        JSONObject body = new JSONObject().put("browseId", browseId);
        if (params != null) body.put("params", params);
        String key = browseId + "|" + params + "|" + account;
        Object[] kept = keep(browseId) ? PAGES.get(key) : null;
        JSONObject response;
        boolean whole = true;
        if (kept != null && System.currentTimeMillis() - (Long) kept[0] < PAGE_TTL_MS) {
            response = (JSONObject) kept[1];
        } else {
            try {
                response = post(context, "browse", body);
                if (browseId.startsWith("VL")) restOfPlaylist(context, response);
                if (browseId.startsWith("FEmusic_library") || browseId.startsWith("FEmusic_liked")) {
                    try {
                        restOfLibrary(context, response);
                    } catch (Exception e) { // what came on the first page still shows
                        whole = false;
                        android.util.Log.w("StreamCloudMusic", "library: rest not loaded: " + e);
                    }
                }
            } catch (HttpError e) {
                throw e; // a deleted or refused YouTube page must not be hidden by an old copy
            } catch (IOException e) {
                List<Shelf> saved = keepOnPhone ? StreamCloudMusicPages.read(context, browseId, params) : null;
                if (saved == null) throw e;
                return saved;
            }
            if (account.equals(StreamCloudMusicPages.accountKey(context))) {
                if (keep(browseId)) {
                    long now = System.currentTimeMillis();
                    PAGES.values().removeIf(page -> now - (Long) page[0] >= PAGE_TTL_MS);
                    PAGES.put(key, new Object[] {now, response});
                }
            }
        }
        List<Shelf> shelves = new ArrayList<>();
        Shelf header = header(response);
        if (header != null) {
            Item head = header.items.get(0);
            if (head.saveId == null && browseId.startsWith("VL") && !"VLLM".equals(browseId)) {
                head.saveId = browseId.substring(2);
            }
            shelves.add(header);
        }
        walk(response.opt("contents"), shelves);
        if (header != null && browseId.startsWith("MPRE")) {
            albumSongs(header.items.get(0), browseId, shelves);
        }
        if (keepOnPhone && whole && account.equals(StreamCloudMusicPages.accountKey(context))) {
            StreamCloudMusicPages.save(context, browseId, params, shelves);
        }
        return shelves;
    }

    /** Album rows omit their album, artist and track number; inherit those details from the page head. */
    private static void albumSongs(Item head, String browseId, List<Shelf> shelves) {
        int number = 0;
        for (Shelf shelf : shelves) {
            for (Item song : shelf.items) {
                if (shelf.header || song.kind != SONG || song.art != null) continue;
                song.number = ++number;
                song.album = head.title;
                song.albumId = browseId;
                song.albumArtist = head.artist;
                if (song.artist == null) song.artist = head.artist;
            }
        }
    }

    /**
     * A playlist comes 100 tracks at a time, the last row a continuation (issue #308): fetches the rest into the
     * first page's shelf, so the list, its search and Play all see every track.
     */
    private static void restOfPlaylist(Context context, JSONObject response) throws Exception {
        JSONObject shelf = find(response.opt("contents"), "musicPlaylistShelfRenderer");
        JSONArray tracks = shelf != null ? shelf.optJSONArray("contents") : null;
        for (int page = 0; tracks != null && page < 50; page++) { // ponytail: 5000-track cap, page lazily if that bites
            JSONObject last = tracks.length() > 0 ? tracks.optJSONObject(tracks.length() - 1) : null;
            JSONObject command = obj(last, "continuationItemRenderer", "continuationEndpoint", "continuationCommand");
            String token = command != null ? command.optString("token", null) : null;
            if (token == null) return;
            tracks.remove(tracks.length() - 1);
            JSONObject more = find(post(context, "browse", new JSONObject().put("continuation", token))
                    .opt("onResponseReceivedActions"), "appendContinuationItemsAction");
            JSONArray items = more != null ? more.optJSONArray("continuationItems") : null;
            for (int i = 0; items != null && i < items.length(); i++) tracks.put(items.opt(i));
            if (items == null) return;
        }
    }

    /**
     * The library sends its playlists, albums and artists a page at a time (issue #424): fetches the rest into
     * the first page's grid or list, by whichever kind of continuation it carries (a last row, or old style).
     */
    private static void restOfLibrary(Context context, JSONObject response) throws Exception {
        JSONObject list = find(response.opt("contents"), "gridRenderer", "musicShelfRenderer");
        if (list == null) return;
        String key = list.has("items") ? "items" : "contents";
        JSONArray items = list.optJSONArray(key);
        JSONArray next = list.optJSONArray("continuations");
        for (int page = 0; items != null && page < 40; page++) { // ponytail: ~1000-item cap, page lazily if that bites
            JSONObject last = items.length() > 0 ? items.optJSONObject(items.length() - 1) : null;
            JSONObject command = obj(last, "continuationItemRenderer", "continuationEndpoint", "continuationCommand");
            JSONArray more;
            if (command != null) {
                items.remove(items.length() - 1);
                JSONObject action = find(post(context, "browse", new JSONObject().put("continuation", command.optString("token")))
                        .opt("onResponseReceivedActions"), "appendContinuationItemsAction");
                more = action != null ? action.optJSONArray("continuationItems") : null;
            } else {
                JSONObject data = obj(next != null ? next.optJSONObject(0) : null, "nextContinuationData");
                String token = data != null ? data.optString("continuation", null) : null;
                if (token == null) return;
                String t = java.net.URLEncoder.encode(token, "UTF-8");
                JSONObject rest = find(post(context, "browse?ctoken=" + t + "&continuation=" + t + "&type=next", new JSONObject())
                        .opt("continuationContents"), "gridContinuation", "musicShelfContinuation");
                more = rest != null ? rest.optJSONArray(key) : null;
                next = rest != null ? rest.optJSONArray("continuations") : null;
            }
            if (more == null) return;
            for (int i = 0; i < more.length(); i++) items.put(more.opt(i));
        }
    }

    /** One page of YouTube Music's Home: it sends a few shelves at a time, then more on scroll (issue #304). */
    static final class HomePage {
        final List<Shelf> shelves = new ArrayList<>();
        /** The top chips (Podcasts, Relax, Feel good...): a title and the Home {@code params} it filters by. */
        final List<Item> chips = new ArrayList<>();
        @Nullable
        String next;
    }

    /** Home's first page ({@code token} null; {@code params}: a chip's filter), or the page after {@code token}. */
    static HomePage home(Context context, @Nullable String params, @Nullable String token) throws Exception {
        JSONObject response;
        if (token == null) {
            JSONObject body = new JSONObject().put("browseId", "FEmusic_home");
            if (params != null) body.put("params", params);
            response = post(context, "browse", body);
        } else {
            String t = java.net.URLEncoder.encode(token, "UTF-8");
            response = post(context, "browse?ctoken=" + t + "&continuation=" + t + "&type=next", new JSONObject());
        }
        HomePage page = new HomePage();
        walk(response.opt(token == null ? "contents" : "continuationContents"), page.shelves);
        JSONObject list = find(response, "sectionListRenderer", "sectionListContinuation");
        JSONArray more = list != null ? list.optJSONArray("continuations") : null;
        JSONObject next = obj(more != null ? more.optJSONObject(0) : null, "nextContinuationData");
        page.next = next != null ? next.optString("continuation", null) : null;
        JSONObject cloud = token == null ? find(response.optJSONObject("contents"), "chipCloudRenderer") : null;
        JSONArray chips = cloud != null ? cloud.optJSONArray("chips") : null;
        for (int i = 0; chips != null && i < chips.length(); i++) {
            JSONObject chip = obj(chips.optJSONObject(i), "chipCloudChipRenderer");
            JSONObject browse = obj(chip, "navigationEndpoint", "browseEndpoint");
            Item item = new Item();
            item.title = text(chip != null ? chip.opt("text") : null);
            item.params = browse != null ? browse.optString("params", null) : null;
            if (item.title != null && item.params != null) page.chips.add(item);
        }
        return page;
    }

    /** The first object under {@code node} held by one of {@code keys}, at any depth. */
    @Nullable
    private static JSONObject find(@Nullable Object node, String... keys) {
        if (node instanceof JSONArray) {
            for (int i = 0; i < ((JSONArray) node).length(); i++) {
                JSONObject hit = find(((JSONArray) node).opt(i), keys);
                if (hit != null) return hit;
            }
        } else if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            for (String key : keys) {
                if (o.optJSONObject(key) != null) return o.optJSONObject(key);
            }
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                JSONObject hit = find(o.opt(it.next()), keys);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    static List<Shelf> search(Context context, String query, @Nullable String filter) throws Exception {
        List<Shelf> shelves = new ArrayList<>();
        JSONObject body = new JSONObject().put("query", query);
        if (filter != null) body.put("params", filter);
        walk(post(context, "search", body).opt("contents"), shelves);
        if (filter == null) songFirst(shelves);
        return shelves;
    }

    /**
     * YouTube Music now tops some songs' search with their music video: the song (the same title, by the same
     * artist) goes back on top, the video just under it.
     */
    static void songFirst(List<Shelf> shelves) {
        Shelf top = null;
        for (Shelf shelf : shelves) if (shelf.top && !shelf.items.isEmpty()) { top = shelf; break; }
        if (top == null || !"MUSIC_VIDEO_TYPE_OMV".equals(top.items.get(0).videoType)) return;
        Item video = top.items.get(0);
        String want = StreamCloudMusicCanvas.normal(video.title);
        String artist = StreamCloudMusicCanvas.normal(video.artist);
        for (Shelf shelf : shelves) {
            for (int i = 0; i < shelf.items.size(); i++) {
                Item song = shelf.items.get(i);
                if (!"MUSIC_VIDEO_TYPE_ATV".equals(song.videoType)
                        || !StreamCloudMusicCanvas.sameTitle(want, StreamCloudMusicCanvas.normal(song.title))) continue;
                String by = StreamCloudMusicCanvas.normal(song.artist != null ? song.artist : song.subtitle);
                if (!artist.isEmpty() && !StreamCloudMusicCanvas.words(by, artist)) continue;
                shelf.items.remove(i);
                top.items.add(0, song);
                return;
            }
        }
    }

    @Nullable
    private static String videoType(@Nullable JSONObject node) {
        JSONObject config = find(node, "watchEndpointMusicConfig");
        return config != null ? config.optString("musicVideoType", null) : null;
    }

    /** What music.youtube.com suggests as {@code input} is typed: words to search, then songs, albums and artists. */
    static final class Suggestions {
        final List<String> words = new ArrayList<>();
        final Shelf songs = new Shelf();
    }

    /** With nothing typed, a signed-in account's recent searches. */
    static Suggestions suggestions(Context context, String input) throws Exception {
        Suggestions out = new Suggestions();
        JSONArray sections = post(context, "music/get_search_suggestions", new JSONObject().put("input", input))
                .optJSONArray("contents");
        for (int i = 0; sections != null && i < sections.length(); i++) {
            Object rows = path(sections.optJSONObject(i), "searchSuggestionsSectionRenderer", "contents");
            for (int j = 0; rows instanceof JSONArray && j < ((JSONArray) rows).length(); j++) {
                JSONObject wrapper = ((JSONArray) rows).optJSONObject(j);
                JSONObject row = first(wrapper, "searchSuggestionRenderer", "historySuggestionRenderer");
                String text = row != null ? text(row.opt("suggestion")) : null;
                if (text != null && !text.isEmpty()) out.words.add(text);
                Item item = row == null ? item(wrapper) : null;
                if (item != null) out.songs.items.add(item);
            }
        }
        return out;
    }

    static boolean signedIn(Context context) {
        return StreamCloudMusic.signedIn(context) && WebSession.getCookieStore() != null;
    }

    /** Saves a playlist or album to the library (a like), or takes it out. */
    static boolean save(Context context, String playlistId, boolean save) throws Exception {
        post(context, save ? "like/like" : "like/removelike",
                new JSONObject().put("target", new JSONObject().put("playlistId", playlistId)));
        forgetLibrary(context);
        return save;
    }

    /** Deletes a playlist the account made. Someone else's playlist is refused (an HTTP error throws). */
    static void deletePlaylist(Context context, String playlistId) throws Exception {
        post(context, "playlist/delete", new JSONObject().put("playlistId", playlistId));
        PAGES.keySet().removeIf(key -> key.startsWith("VL" + playlistId + "|"));
        StreamCloudMusicPages.forget(context, "VL" + playlistId);
        forgetLibrary(context);
    }

    /** Renames a playlist the account made; throws when YouTube Music refuses it. */
    static void renamePlaylist(Context context, String playlistId, String name) throws Exception {
        JSONObject result = post(context, "browse/edit_playlist", new JSONObject().put("playlistId", playlistId)
                .put("actions", new JSONArray().put(new JSONObject()
                        .put("action", "ACTION_SET_PLAYLIST_NAME").put("playlistName", name))));
        String status = result.optString("status", "STATUS_SUCCEEDED");
        if (!"STATUS_SUCCEEDED".equals(status)) throw new IOException("YouTube Music: " + status);
        PAGES.keySet().removeIf(key -> key.startsWith("VL" + playlistId + "|"));
        StreamCloudMusicPages.forget(context, "VL" + playlistId);
        forgetLibrary(context);
    }

    private static void forgetLibrary(Context context) {
        PAGES.keySet().removeIf(key -> key.startsWith("FEmusic_library"));
        StreamCloudMusicPages.forget(context, StreamCloudMusicPages.LIBRARY);
    }

    /**
     * The queue YouTube Music builds around a song, the song first: each with its square art, title,
     * artist and album links. {@code playlistId} (a radio's RDAMVM..., an album's) gives that queue.
     */
    static List<Item> radio(Context context, String videoId, @Nullable String playlistId) throws Exception {
        JSONObject body = new JSONObject().put("videoId", videoId).put("isAudioOnly", true);
        if (playlistId != null) body.put("playlistId", playlistId);
        List<JSONObject> panels = new java.util.ArrayList<>();
        panels(post(context, "next", body), panels, 0);
        List<Item> out = new java.util.ArrayList<>();
        for (JSONObject renderer : panels) {
            Item item = new Item();
            item.videoId = renderer.optString("videoId", null);
            item.title = text(renderer.opt("title"));
            item.subtitle = text(renderer.opt("longBylineText"));
            item.art = thumb(renderer);
            item.playlistId = playlistId;
            links(item, renderer.opt("longBylineText"));
            if (item.artistId != null) item.artist = artists(renderer.opt("longBylineText"));
            if (item.videoId != null && item.title != null) out.add(item);
        }
        return out;
    }

    /** Whether the signed-in account likes the song: its like button in YouTube Music's player page. */
    static boolean liked(Context context, String videoId) throws Exception {
        String raw = post(context, "next", new JSONObject().put("videoId", videoId).put("isAudioOnly", true)).toString();
        String key = "\"likeButtonRenderer\"";
        for (int at = raw.indexOf(key); at >= 0; at = raw.indexOf(key, at + 1)) {
            String near = raw.substring(at, Math.min(raw.length(), at + 800));
            if (near.contains("\"videoId\":\"" + videoId + "\"")) return near.contains("\"likeStatus\":\"LIKE\"");
        }
        return false;
    }

    /**
     * The song's official music video (itself when it is one), from its twins in YouTube Music's player
     * page; null when it has none. Only what YouTube Music calls official (MUSIC_VIDEO_TYPE_OMV): a
     * user upload or a live stage take paired with the song is no canvas.
     */
    @Nullable
    static String musicVideo(Context context, String videoId) throws Exception {
        JSONObject next = post(context, "next", new JSONObject().put("videoId", videoId).put("isAudioOnly", true));
        List<JSONObject> both = twins(next, videoId);
        if (!both.isEmpty()) {
            for (JSONObject r : both) if (official(r)) return r.optString("videoId", null);
            return null;
        }
        List<JSONObject> found = new ArrayList<>();
        collect(next, "playlistPanelVideoRenderer", found, 0); // no twin: the song itself may be the video
        for (JSONObject r : found) if (videoId.equals(r.optString("videoId")) && official(r)) return videoId;
        return null;
    }

    /**
     * The song a music video is the video of (issue #417's Open in MeeTune): its audio-only twin's id and length
     * ("3:45", or null); null when YouTube Music pairs it with none.
     */
    @Nullable
    static String[] songOf(Context context, String videoId) throws Exception {
        JSONObject next = post(context, "next", new JSONObject().put("videoId", videoId).put("isAudioOnly", true));
        for (JSONObject r : twins(next, videoId)) {
            String id = r.optString("videoId", null);
            if (id != null && !id.equals(videoId) && !official(r)) return new String[] {id, text(r.opt("lengthText"))};
        }
        return null;
    }

    /** {@code videoId} and its twins (the song and its video) in a player page's queue; empty when it has none. */
    private static List<JSONObject> twins(JSONObject next, String videoId) {
        List<JSONObject> found = new ArrayList<>();
        collect(next, "playlistPanelVideoWrapperRenderer", found, 0);
        for (JSONObject twins : found) {
            List<JSONObject> both = new ArrayList<>();
            JSONObject song = obj(twins, "primaryRenderer", "playlistPanelVideoRenderer");
            if (song != null) both.add(song);
            JSONArray counterparts = twins.optJSONArray("counterpart");
            for (int i = 0; counterparts != null && i < counterparts.length(); i++) {
                JSONObject twin = obj(counterparts.optJSONObject(i), "counterpartRenderer", "playlistPanelVideoRenderer");
                if (twin != null) both.add(twin);
            }
            for (JSONObject r : both) if (videoId.equals(r.optString("videoId"))) return both;
        }
        return new ArrayList<>();
    }

    /**
     * The YouTube Music song that is this track (an import's): the same title, one of its artists, and
     * within 5 s of its length when both are known; null when no result is sure. Spotify's "Song - Remastered
     * 2011" is matched as "Song".
     */
    @Nullable
    static Item findSong(Context context, String title, List<String> artists, long durationMs) throws Exception {
        String plain = title.replaceFirst("\\s+-\\s+.*$", "");
        String wantTitle = StreamCloudMusicCanvas.normal(plain);
        for (Shelf shelf : search(context, plain + " " + (artists.isEmpty() ? "" : artists.get(0)), FILTERS[1])) {
            for (Item item : shelf.items) {
                if (item.kind != SONG || item.videoId == null) continue;
                if (!StreamCloudMusicCanvas.sameTitle(wantTitle, StreamCloudMusicCanvas.normal(item.title))) continue;
                String by = StreamCloudMusicCanvas.normal(item.artist != null ? item.artist : item.subtitle);
                boolean artistOk = artists.isEmpty();
                for (String a : artists) {
                    String name = StreamCloudMusicCanvas.normal(a);
                    artistOk |= !name.isEmpty() && StreamCloudMusicCanvas.words(by, name);
                }
                if (!artistOk) continue;
                long ms = StreamCloudMusicCanvas.durationMs(item.duration != null ? item.duration : lastTime(item.subtitle));
                if (durationMs > 0 && ms > 0 && Math.abs(ms - durationMs) > 5000) continue;
                return item;
            }
        }
        return null;
    }

    /** "Artist • Album • 3:45" -> "3:45". */
    @Nullable
    static String lastTime(@Nullable String subtitle) {
        if (subtitle == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+(:\\d{2}){1,2})\\s*$").matcher(subtitle);
        return m.find() ? m.group(1) : null;
    }

    private static boolean official(JSONObject renderer) {
        return "MUSIC_VIDEO_TYPE_OMV".equals(path(renderer, "navigationEndpoint", "watchEndpoint",
                "watchEndpointMusicSupportedConfigs", "watchEndpointMusicConfig", "musicVideoType"));
    }

    private static void collect(@Nullable Object node, String key, List<JSONObject> out, int depth) {
        if (depth > 40) return;
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject hit = o.optJSONObject(key);
            if (hit != null) {
                out.add(hit);
                return;
            }
            for (java.util.Iterator<String> keys = o.keys(); keys.hasNext(); ) collect(o.opt(keys.next()), key, out, depth + 1);
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) collect(a.opt(i), key, out, depth + 1);
        }
    }

    /**
     * Every song in a queue panel, in order. A song with a music video comes as twins (the song and its
     * video, two ids); the video's twin is added as a copy of the song under the video's id, so it
     * shows the song's square art whichever of the two plays.
     */
    private static void panels(@Nullable Object node, List<JSONObject> out, int depth) {
        if (depth > 40) return;
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject panel = o.optJSONObject("playlistPanelVideoRenderer");
            if (panel != null) {
                out.add(panel);
                return;
            }
            JSONObject twins = o.optJSONObject("playlistPanelVideoWrapperRenderer");
            if (twins != null) {
                JSONObject song = obj(twins, "primaryRenderer", "playlistPanelVideoRenderer");
                if (song == null) return;
                out.add(song);
                JSONArray counterparts = twins.optJSONArray("counterpart");
                for (int i = 0; counterparts != null && i < counterparts.length(); i++) {
                    JSONObject twin = obj(counterparts.optJSONObject(i), "counterpartRenderer", "playlistPanelVideoRenderer");
                    String id = twin != null ? twin.optString("videoId", null) : null;
                    if (id == null) continue;
                    try {
                        out.add(new JSONObject(song.toString()).put("videoId", id));
                    } catch (org.json.JSONException ignored) {
                    }
                }
                return;
            }
            for (java.util.Iterator<String> keys = o.keys(); keys.hasNext(); ) {
                panels(o.opt(keys.next()), out, depth + 1);
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                panels(a.opt(i), out, depth + 1);
            }
        }
    }

    /** A song's thumbs: {@code like/like}, {@code like/dislike} or {@code like/removelike}. */
    static boolean rate(Context context, String videoId, String action) throws Exception {
        post(context, "like/" + action, new JSONObject().put("target", new JSONObject().put("videoId", videoId)));
        return true;
    }

    private static JSONObject post(Context context, String endpoint, JSONObject body) throws Exception {
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.US);
        day.setTimeZone(TimeZone.getTimeZone("UTC"));
        String version = "1." + day.format(new Date()) + ".01.00"; // as music.youtube.com sends today
        LocaleManager locale = LocaleManager.instance();
        JSONObject client = new JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", version)
                .put("hl", locale.getLanguage());
        // YouTube Music answers HTTP 400 to a gl it does not serve: no country (plain "Arabic"), a test
        // locale (XA, XB), or a country without YouTube Music (issue #335: CN; also IR, KP, CU, SY, MO).
        // youtube.com takes them, so only MeeTune failed. Refused, it asks as the US: left out, the IP
        // decided, and an IP in one of those countries was refused too.
        String country = locale.getCountry();
        if (country != null && country.matches("[A-Z]{2}") && !country.equals(sRejectedGl)) {
            client.put("gl", country);
        } else if (sRejectedGl != null) {
            client.put("gl", "US");
        }
        // Signed out, the visitor id YouTube Music gave the first answer, so every page is asked as
        // one visitor, as the real site does, not as a new stranger each time.
        String visitor = signedIn(context) ? null : visitor(context);
        if (visitor != null) client.put("visitorData", visitor);
        body.put("context", new JSONObject().put("client", client));
        // A 400 changes one thing and asks again: first a kept visitor id YouTube no longer takes
        // (forgotten; the answer brings a new one), then the country.
        while (true) {
            try {
                return keepVisitor(context, visitor, signed(context, request(endpoint, body, version, visitor)));
            } catch (HttpError e) {
                if (e.code != 400) throw e;
                if (visitor != null) {
                    visitor = sVisitor = null;
                    StreamCloudMusic.prefs(context).edit().remove("visitor").apply();
                    client.remove("visitorData");
                } else if (!"US".equals(client.optString("gl"))) {
                    sRejectedGl = client.optString("gl", ""); // ponytail: one remembered country; a locale switch mid-session costs one 400
                    client.put("gl", "US");
                } else {
                    throw e;
                }
            }
        }
    }

    /** The signed-out visitor id, kept in the legacy Music preferences store across launches. */
    @Nullable
    private static String visitor(Context context) {
        if (sVisitor == null) sVisitor = StreamCloudMusic.prefs(context).getString("visitor", null);
        return sVisitor;
    }

    /** {@code answer}, after keeping the visitor id it carries when the request went without one. */
    private static JSONObject keepVisitor(Context context, @Nullable String sent, JSONObject answer) {
        if (sent == null && !signedIn(context)) {
            JSONObject response = answer.optJSONObject("responseContext");
            String fresh = response != null ? response.optString("visitorData", "") : "";
            if (!fresh.isEmpty()) {
                sVisitor = fresh;
                StreamCloudMusic.prefs(context).edit().putString("visitor", fresh).apply();
            }
        }
        return answer;
    }

    private static volatile String sVisitor;

    private static Request.Builder request(String endpoint, JSONObject body, String version, @Nullable String visitor) {
        Request.Builder request = new Request.Builder()
                .url(ORIGIN + "/youtubei/v1/" + endpoint + (endpoint.contains("?") ? "&" : "?") + "prettyPrint=false")
                .post(RequestBody.create(body.toString(), JSON))
                .header("Origin", ORIGIN).header("X-Origin", ORIGIN).header("Referer", ORIGIN + "/")
                .header("User-Agent", UA).header("X-Youtube-Client-Name", "67")
                .header("X-Youtube-Client-Version", version);
        if (visitor != null) request.header("X-Goog-Visitor-Id", visitor);
        return request;
    }

    /** The country YouTube Music refused this session, so later calls skip it without a 400 first. */
    private static volatile String sRejectedGl;

    static final class HttpError extends IOException {
        final int code;

        HttpError(int code) {
            super("YouTube Music returned HTTP " + code);
            this.code = code;
        }
    }

    /**
     * Issue #305: puts a song in the account's YouTube Music History, as music.youtube.com does when
     * a song starts: its /player answer's playback stats URL, pinged as the account.
     */
    static void addToHistory(Context context, String videoId) throws Exception {
        // Without the player script's timestamp YouTube answers as for a bot: no playback stats URL.
        JSONObject body = new JSONObject().put("videoId", videoId).put("racyCheckOk", true).put("contentCheckOk", true);
        String sts = com.liskovsoft.youtubeapi.app.AppService.instance().getSignatureTimestamp();
        if (sts != null) {
            body.put("playbackContext", new JSONObject().put("contentPlaybackContext",
                    new JSONObject().put("signatureTimestamp", Long.parseLong(sts))));
        }
        JSONObject player = post(context, "player", body);
        Object url = path(player, "playbackTracking", "videostatsPlaybackUrl", "baseUrl");
        if (!(url instanceof String)) {
            JSONObject status = player.optJSONObject("playabilityStatus");
            throw new IOException("No playback stats URL (sts=" + sts + ", "
                    + (status != null ? status.optString("status") + ": " + status.optString("reason") : "no status") + ")");
        }
        String cpnChars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_";
        StringBuilder cpn = new StringBuilder();
        java.util.Random random = new java.util.Random();
        for (int i = 0; i < 16; i++) cpn.append(cpnChars.charAt(random.nextInt(64)));
        ping(context, url + "&ver=2&c=WEB_REMIX&cpn=" + cpn);
        Object watchtime = path(player, "playbackTracking", "videostatsWatchtimeUrl", "baseUrl");
        if (watchtime instanceof String) StreamCloudMusicWatchtime.track(videoId, (String) watchtime, cpn.toString());
    }

    /** A stats link (playback, watchtime) called as the signed-in account. Blocking. */
    static void ping(Context context, String url) throws IOException {
        signed(context, new Request.Builder().url(url)
                .header("Origin", ORIGIN).header("Referer", ORIGIN + "/").header("User-Agent", UA)); // a 204: nothing to read
    }

    /** {@code request} sent as the signed-in account (its cookies and SAPISIDHASH), or as no one. */
    private static JSONObject signed(Context context, Request.Builder request) throws IOException {
        CookieStore store = signedIn(context) ? WebSession.getCookieStore() : null;
        if (store == null) {
            return execute(request.build(), null, null);
        }
        String cookies;
        String auth;
        // WebSession's lock for the read only. Held for the whole call, it put every signed MeeTune
        // request in one line (Home waited behind its side rows and the play pings, seconds each).
        synchronized (store) {
            cookies = store.get(ORIGIN + "/");
            auth = WebSession.authorization(cookies, System.currentTimeMillis() / 1000, ORIGIN);
        }
        if (auth != null) {
            request.header("Cookie", cookies).header("Authorization", auth)
                    .header("X-Goog-AuthUser", String.valueOf(StreamCloudMusic.slot(context)));
        }
        return execute(request.build(), auth != null ? store : null, auth != null ? sapisid(cookies) : null);
    }

    /**
     * {@code store}: where the answer's rotated cookies go, only while the account that sent it is
     * still the one signed in ({@code sentAs}, its SAPISID), so a sign-out during the call holds.
     */
    private static JSONObject execute(Request request, @Nullable CookieStore store, @Nullable String sentAs)
            throws IOException {
        try (Response response = CLIENT.newCall(request).execute()) {
            List<String> rotated = store != null ? response.headers("Set-Cookie") : java.util.Collections.emptyList();
            if (!rotated.isEmpty() && sentAs != null) {
                synchronized (store) {
                    if (sentAs.equals(sapisid(store.get(ORIGIN + "/")))) {
                        for (String cookie : rotated) store.put(ORIGIN + "/", cookie);
                    }
                }
            }
            if (!response.isSuccessful()) {
                throw new HttpError(response.code());
            }
            try {
                String text = response.body() != null ? response.body().string() : "";
                return new JSONObject(text.isEmpty() ? "{}" : text);
            } catch (org.json.JSONException e) {
                throw new IOException("Unreadable YouTube Music response");
            }
        }
    }

    /** The SAPISID value in a Cookie header: which account it signs as. */
    @Nullable
    static String sapisid(@Nullable String cookies) {
        if (cookies == null) return null;
        for (String pair : cookies.split(";")) {
            String trimmed = pair.trim();
            if (trimmed.startsWith("SAPISID=")) {
                String value = trimmed.substring("SAPISID=".length());
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }

    // ----------------------------------------------------------------------------- parsing
    // A walk, not fixed paths: YouTube moves the wrappers around (tabs, twoColumn, sectionList)
    // far more often than it renames the shelves and items themselves.

    private static void walk(@Nullable Object node, List<Shelf> out) {
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) walk(array.opt(i), out);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject o = (JSONObject) node;
        JSONObject carousel = first(o, "musicCarouselShelfRenderer", "musicImmersiveCarouselShelfRenderer");
        if (carousel != null) {
            JSONObject header = first(carousel.optJSONObject("header"),
                    "musicCarouselShelfBasicHeaderRenderer", "musicImmersiveCarouselShelfBasicHeaderRenderer");
            Shelf shelf = new Shelf();
            if (header != null) {
                shelf.title = text(header.opt("title"));
                shelf.dial = header.has("strapline") && header.has("thumbnail")
                        || isSpeedDialShelfTitle(shelf.title);
                JSONObject more = obj(header, "moreContentButton", "buttonRenderer", "navigationEndpoint", "browseEndpoint");
                if (more != null) {
                    shelf.moreBrowseId = more.optString("browseId", null);
                    shelf.moreParams = more.optString("params", null);
                }
            }
            items(carousel.optJSONArray("contents"), shelf);
            add(out, shelf);
            return;
        }
        JSONObject list = first(o, "musicShelfRenderer", "musicPlaylistShelfRenderer");
        if (list != null) {
            Shelf shelf = new Shelf();
            shelf.title = text(list.opt("title"));
            // an artist's Top songs: 5 of them, the rest behind its Show all (or its title's link)
            JSONObject more = obj(list, "bottomEndpoint", "browseEndpoint");
            if (more == null) more = obj(firstRunEndpoint(list.opt("title")), "browseEndpoint");
            if (more != null) {
                shelf.moreBrowseId = more.optString("browseId", null);
                shelf.moreParams = more.optString("params", null);
            }
            items(list.optJSONArray("contents"), shelf);
            add(out, shelf);
            return;
        }
        // Search now sends each result in its own untitled section: a run of them is one list.
        JSONObject section = o.optJSONObject("itemSectionRenderer");
        JSONArray sectionItems = section != null ? section.optJSONArray("contents") : null;
        if (sectionItems != null && item(sectionItems.optJSONObject(0)) != null) {
            Shelf last = out.isEmpty() ? null : out.get(out.size() - 1);
            Shelf shelf = last != null && last.title == null && !last.top ? last : new Shelf();
            items(sectionItems, shelf);
            if (shelf != last) add(out, shelf);
            return;
        }
        JSONObject grid = o.optJSONObject("gridRenderer");
        if (grid != null) {
            Shelf shelf = new Shelf();
            shelf.title = text(path(grid, "header", "gridHeaderRenderer", "title"));
            items(grid.optJSONArray("items"), shelf);
            add(out, shelf);
            return;
        }
        JSONObject card = o.optJSONObject("musicCardShelfRenderer"); // search's top result
        if (card != null) {
            Item item = new Item();
            item.title = text(card.opt("title"));
            item.subtitle = text(card.opt("subtitle"));
            item.art = thumb(obj(card, "thumbnail", "musicThumbnailRenderer"));
            endpoint(item, card.optJSONObject("onTap"));
            item.videoType = videoType(card.optJSONObject("onTap"));
            endpoint(item, firstRunEndpoint(card.opt("title")));
            item.kind = item.videoId != null ? SONG : CARD;
            item.artist = artists(card.opt("subtitle"));
            links(item, card.opt("subtitle"));
            item.explicit = explicit(card.optJSONArray("subtitleBadges"));
            Shelf shelf = new Shelf();
            shelf.top = true;
            shelf.title = text(path(card, "header", "musicCardShelfHeaderBasicRenderer", "title"));
            if (item.title != null && (item.videoId != null || item.browseId != null)) shelf.items.add(item);
            items(card.optJSONArray("contents"), shelf);
            add(out, shelf);
            return;
        }
        Iterator<String> keys = o.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!key.endsWith("HeaderRenderer") && !"header".equals(key)) walk(o.opt(key), out);
        }
    }

    private static void add(List<Shelf> out, Shelf shelf) {
        // YouTube has also returned "Listen again" as a musicShelfRenderer. Classify by title here
        // as well as in the carousel branch so Speed dial works across both response shapes.
        if (!shelf.dial && isSpeedDialShelfTitle(shelf.title)) shelf.dial = true;
        if (!shelf.items.isEmpty()) out.add(shelf);
    }

    private static boolean isSpeedDialShelfTitle(@Nullable String title) {
        if (title == null) return false;
        String normalized = title.trim().toLowerCase(java.util.Locale.ROOT);
        return normalized.contains("listen again") || normalized.contains("speed dial")
                || normalized.equals("слушать снова")
                || normalized.equals("tekrar dinle")
                || normalized.equals("nghe lại")
                || normalized.equals("posłuchaj ponownie")
                || normalized.equals("再听一遍");
    }

    private static void items(@Nullable JSONArray contents, Shelf shelf) {
        if (contents == null) return;
        for (int i = 0; i < contents.length(); i++) {
            Item item = item(contents.optJSONObject(i));
            if (item == null) continue;
            item.videoType = videoType(contents.optJSONObject(i));
            shelf.items.add(item);
        }
    }

    @Nullable
    private static Item item(@Nullable JSONObject wrapper) {
        if (wrapper == null) return null;
        Item item = new Item();
        JSONObject r;
        if ((r = wrapper.optJSONObject("musicTwoRowItemRenderer")) != null) {
            item.kind = CARD;
            item.title = text(r.opt("title"));
            item.subtitle = text(r.opt("subtitle"));
            item.art = thumb(obj(r, "thumbnailRenderer", "musicThumbnailRenderer"));
            links(item, r.opt("subtitle"));
            endpoint(item, r.optJSONObject("navigationEndpoint"));
        } else if ((r = wrapper.optJSONObject("musicResponsiveListItemRenderer")) != null) {
            JSONArray columns = r.optJSONArray("flexColumns");
            StringBuilder subtitle = new StringBuilder();
            for (int c = 0; columns != null && c < columns.length(); c++) {
                Object text = path(columns.optJSONObject(c), "musicResponsiveListItemFlexColumnRenderer", "text");
                String value = text(text);
                if (c == 0) {
                    item.title = value;
                    endpoint(item, firstRunEndpoint(text));
                } else if (value != null && !value.isEmpty()) {
                    links(item, text);
                    if (item.artist == null) item.artist = artists(text);
                    if (subtitle.length() > 0) subtitle.append(" • ");
                    subtitle.append(value);
                }
            }
            item.subtitle = subtitle.toString();
            JSONArray fixed = r.optJSONArray("fixedColumns");
            if (fixed != null && fixed.length() > 0) {
                item.duration = text(path(fixed.optJSONObject(0), "musicResponsiveListItemFixedColumnRenderer", "text"));
            }
            item.art = thumb(obj(r, "thumbnail", "musicThumbnailRenderer"));
            item.explicit = explicit(r.optJSONArray("badges"));
            JSONObject data = r.optJSONObject("playlistItemData");
            if (data != null && item.videoId == null) item.videoId = data.optString("videoId", null);
            endpoint(item, obj(r, "overlay", "musicItemThumbnailOverlayRenderer", "content",
                    "musicPlayButtonRenderer", "playNavigationEndpoint"));
            endpoint(item, r.optJSONObject("navigationEndpoint"));
            item.kind = item.videoId != null ? SONG : CARD;
        } else if ((r = wrapper.optJSONObject("musicNavigationButtonRenderer")) != null) {
            item.kind = MOOD;
            item.title = text(r.opt("buttonText"));
            JSONObject solid = r.optJSONObject("solid");
            item.color = solid != null ? (int) solid.optLong("leftStripeColor") : 0;
            endpoint(item, r.optJSONObject("clickCommand"));
        } else if ((r = wrapper.optJSONObject("musicMultiRowListItemRenderer")) != null) {
            item.kind = SONG;
            item.title = text(r.opt("title"));
            item.subtitle = text(r.opt("subtitle"));
            item.art = thumb(obj(r, "thumbnail", "musicThumbnailRenderer"));
            endpoint(item, r.optJSONObject("onTap"));
            if (item.videoId == null) item.kind = CARD;
        } else {
            return null;
        }
        return item.title != null && (item.videoId != null || item.browseId != null) ? item : null;
    }

    /** The artists in a "Song • A, B • 3:30" line, from their links on: in any language. */
    @Nullable
    private static void links(Item item, @Nullable Object text) {
        JSONArray runs = text instanceof JSONObject ? ((JSONObject) text).optJSONArray("runs") : null;
        for (int i = 0; runs != null && i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            JSONObject browse = obj(run, "navigationEndpoint", "browseEndpoint");
            if (browse == null) continue;
            String page = String.valueOf(path(browse, "browseEndpointContextSupportedConfigs",
                    "browseEndpointContextMusicConfig", "pageType"));
            String id = browse.optString("browseId", null);
            if (page.contains("ALBUM") && item.albumId == null) {
                item.albumId = id;
                item.album = run.optString("text");
            } else if ((page.contains("ARTIST") || page.contains("USER_CHANNEL")) && item.artistId == null) {
                item.artistId = id;
            }
        }
    }

    private static String artists(@Nullable Object text) {
        if (!(text instanceof JSONObject)) return null;
        JSONArray runs = ((JSONObject) text).optJSONArray("runs");
        StringBuilder out = new StringBuilder();
        boolean in = false;
        for (int i = 0; runs != null && i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run == null) continue;
            String page = String.valueOf(path(run, "navigationEndpoint", "browseEndpoint",
                    "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType"));
            if (page.contains("ARTIST") || page.contains("USER_CHANNEL")) in = true;
            if (!in) continue;
            String part = run.optString("text");
            if (part.contains("•")) break;
            out.append(part);
        }
        return out.length() > 0 ? out.toString().trim() : null;
    }

    private static boolean explicit(@Nullable JSONArray badges) {
        for (int i = 0; badges != null && i < badges.length(); i++) {
            Object icon = path(badges.optJSONObject(i), "musicInlineBadgeRenderer", "icon", "iconType");
            if ("MUSIC_EXPLICIT_BADGE".equals(icon)) return true;
        }
        return false;
    }

    /** First endpoint wins: an item's own link is read before its play overlay's. */
    private static void endpoint(Item item, @Nullable JSONObject endpoint) {
        if (endpoint == null) return;
        JSONObject watch = endpoint.optJSONObject("watchEndpoint");
        if (watch != null && item.videoId == null && item.browseId == null) {
            item.videoId = watch.optString("videoId", null);
            item.playlistId = watch.optString("playlistId", null);
            return;
        }
        JSONObject browse = endpoint.optJSONObject("browseEndpoint");
        if (browse != null && item.browseId == null && item.videoId == null) {
            item.browseId = browse.optString("browseId", null);
            item.params = browse.optString("params", null);
            String page = String.valueOf(path(browse, "browseEndpointContextSupportedConfigs",
                    "browseEndpointContextMusicConfig", "pageType"));
            item.round = page.contains("ARTIST") || page.contains("USER_CHANNEL");
        }
    }

    @Nullable
    private static JSONObject firstRunEndpoint(@Nullable Object text) {
        if (!(text instanceof JSONObject)) return null;
        JSONArray runs = ((JSONObject) text).optJSONArray("runs");
        JSONObject run = runs != null ? runs.optJSONObject(0) : null;
        return run != null ? run.optJSONObject("navigationEndpoint") : null;
    }

    /** An album, playlist, artist or mood page's head: title, subtitle and big art. */
    @Nullable
    private static Shelf header(JSONObject response) {
        JSONObject found = findHeader(response, 0);
        if (found == null) return null;
        Item item = new Item();
        item.kind = CARD;
        item.title = text(found.opt("title"));
        String sub = text(found.opt("straplineTextOne"));
        String sub2 = text(found.opt("subtitle"));
        item.subtitle = sub != null && sub2 != null ? sub + " • " + sub2 : sub != null ? sub : sub2;
        item.artist = sub;
        String sub3 = text(found.opt("secondSubtitle"));
        item.meta = sub2 != null && sub3 != null ? sub2 + " • " + sub3 : sub2 != null ? sub2 : sub3;
        // Its save (like) button: what it saves and whether it already is.
        // Found in the tree: the whole response as one string (a long playlist with all its pages)
        // was 150 MB and ran MeeTune out of memory while the page spun.
        JSONObject like = findKey(response, "likeButtonRenderer", 0);
        if (like != null) {
            Object id = path(like, "target", "playlistId");
            if (id instanceof String) item.saveId = (String) id;
            item.saved = "LIKE".equals(like.optString("likeStatus"));
        }
        Object thumbnail = path(found, "thumbnail", "musicThumbnailRenderer");
        if (thumbnail == null) thumbnail = path(found, "thumbnail", "croppedSquareThumbnailRenderer");
        item.art = thumbnail instanceof JSONObject ? thumb((JSONObject) thumbnail) : null;
        if (item.title == null) return null;
        Shelf shelf = new Shelf();
        shelf.header = true;
        shelf.items.add(item);
        return shelf;
    }

    /** The first object under {@code key}, depth first in the response's own order. */
    @Nullable
    private static JSONObject findKey(Object node, String key, int depth) {
        if (depth > 30) return null;
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                JSONObject found = findKey(array.opt(i), key, depth + 1);
                if (found != null) return found;
            }
        } else if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject hit = object.optJSONObject(key);
            if (hit != null) return hit;
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                JSONObject found = findKey(object.opt(keys.next()), key, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Nullable
    private static JSONObject findHeader(Object node, int depth) {
        if (depth > 12) return null;
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                JSONObject found = findHeader(array.opt(i), depth + 1);
                if (found != null) return found;
            }
        } else if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = o.opt(key);
                if (key.endsWith("HeaderRenderer") && key.startsWith("music") && value instanceof JSONObject
                        && ((JSONObject) value).has("title")) {
                    return (JSONObject) value;
                }
                if (!key.endsWith("ShelfRenderer")) {
                    JSONObject found = findHeader(value, depth + 1);
                    if (found != null) return found;
                }
            }
        }
        return null;
    }

    @Nullable
    private static String thumb(@Nullable JSONObject renderer) {
        Object nested = path(renderer, "thumbnail", "thumbnails");
        JSONArray thumbs = nested instanceof JSONArray ? (JSONArray) nested : null;
        if (thumbs == null && renderer != null) thumbs = renderer.optJSONArray("thumbnails");
        if (thumbs == null || thumbs.length() == 0) return null;
        String url = thumbs.optJSONObject(thumbs.length() - 1).optString("url", null);
        return url != null ? sized(url, 544) : null;
    }

    /** googleusercontent art is any size asked for: =w120-h120 becomes =w544-h544. */
    static String sized(String url, int px) {
        return url.replaceFirst("=w\\d+-h\\d+", "=w" + px + "-h" + px);
    }

    @Nullable
    private static String text(@Nullable Object value) {
        if (!(value instanceof JSONObject)) return null;
        JSONObject o = (JSONObject) value;
        if (o.has("simpleText")) return o.optString("simpleText");
        JSONArray runs = o.optJSONArray("runs");
        if (runs == null) return null;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) text.append(runs.optJSONObject(i).optString("text"));
        return text.toString();
    }

    @Nullable
    private static JSONObject first(@Nullable JSONObject o, String... keys) {
        if (o == null) return null;
        for (String key : keys) {
            JSONObject value = o.optJSONObject(key);
            if (value != null) return value;
        }
        return null;
    }

    @Nullable
    private static JSONObject obj(@Nullable JSONObject o, String... keys) {
        Object node = path(o, keys);
        return node instanceof JSONObject ? (JSONObject) node : null;
    }

    @Nullable
    private static Object path(@Nullable JSONObject o, String... keys) {
        Object node = o;
        for (String key : keys) {
            if (!(node instanceof JSONObject)) return null;
            node = ((JSONObject) node).opt(key);
        }
        return node;
    }
}
