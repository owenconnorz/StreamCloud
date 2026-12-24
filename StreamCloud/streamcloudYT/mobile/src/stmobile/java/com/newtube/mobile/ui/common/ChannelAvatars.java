package com.newtube.mobile.ui.common;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * MEETUBE(card avatars, issue #6): channel avatar URLs for the feed cards. The feeds come from the
 * TV client, whose tiles carry no avatar, so cards look avatars up here: filled from the
 * subscribed-channels list, the watch page and channel search results, and kept across launches.
 * Keyed by channel id and by channel name (TV tiles often have no id until opened).
 * ponytail: one prefs entry per channel, never pruned; a few hundred short strings at most.
 */
public final class ChannelAvatars {
    private static final String PREFS = "meetube_channel_avatars";
    private static SharedPreferences sPrefs;

    public interface Callback {
        void onAvatar(String url);
    }

    /** Still on screen? Read on a worker thread: a stale answer only costs or saves one lookup. */
    public interface Wanted {
        boolean wanted();
    }

    /**
     * Unknown avatars are looked up off the critical path, newest first: a card asks once it is
     * bound and has stayed {@link #FETCH_DELAY_MS} (a fling's cards don't ask), the queue is LIFO so
     * the cards on screen go before ones scrolled past, a lookup nobody wants any more is dropped,
     * and cards of the same channel share one lookup. Found avatars are kept for good; a channel
     * with no match isn't asked again this run. The lookup is an anonymous MWEB channel search for
     * the id or the name (~12 KB; a channel page is ~70 KB), on a plain client: the shared one adds
     * the TV sign-in, which WEB endpoints refuse.
     */
    private static final long FETCH_DELAY_MS = 150;
    private static final ExecutorService sFetcher = new java.util.concurrent.ThreadPoolExecutor(6, 6,
            30, TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingDeque<Runnable>() {
                @Override
                public boolean offer(Runnable runnable) {
                    return offerFirst(runnable); // LIFO: the latest cards are the ones on screen
                }
            }, r -> {
                Thread thread = new Thread(() -> {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                    r.run();
                }, "ChannelAvatars");
                thread.setDaemon(true);
                return thread;
            });
    /** Main thread only. */
    private static final java.util.Map<String, java.util.List<Object[]>> sPending = new java.util.HashMap<>();
    private static final Set<String> sMissing = new HashSet<>();
    private static final android.os.Handler sMain = new android.os.Handler(android.os.Looper.getMainLooper());
    private static OkHttpClient sHttp;

    /**
     * Main thread. {@code callback} runs on the main thread, only when an avatar was found.
     * {@code urgent}: no settle delay (the Shorts player shows one short at a time).
     * {@code videoId}: a video of this channel (only when {@code name} is its uploader), the way
     * in when the name search finds nothing (issue #480).
     */
    public static void fetch(Context context, @Nullable String channelId, @Nullable String name,
                             @Nullable String videoId, Wanted wanted, Callback callback, boolean urgent) {
        String id = channelId != null && channelId.startsWith("UC") ? channelId : null;
        String query = id != null ? id : (name != null ? name.trim() : "");
        if (query.isEmpty() || sMissing.contains(query)) {
            return;
        }
        java.util.List<Object[]> waiting = sPending.get(query);
        if (waiting != null) {
            waiting.add(new Object[] {wanted, callback}); // same channel: one lookup answers both
            return;
        }
        java.util.List<Object[]> list = new java.util.ArrayList<>();
        list.add(new Object[] {wanted, callback});
        sPending.put(query, list);
        Context app = context.getApplicationContext();
        sMain.postDelayed(() -> sFetcher.execute(() -> {
            boolean anyone = false;
            for (Object[] entry : new java.util.ArrayList<>(list)) {
                anyone |= ((Wanted) entry[0]).wanted();
            }
            String found = anyone ? lookup(query, id, name, null) : null;
            String url = "".equals(found) && id == null && videoId != null ? byVideo(videoId) : found;
            android.util.Log.d("ChannelAvatars", "lookup " + query + ": " + (!anyone ? "not wanted"
                    : url == null ? "no answer" : url.isEmpty() ? "no match" : "found " + url));
            sMain.post(() -> {
                sPending.remove(query);
                if (url == null) {
                    return; // not asked, or the network failed: the next bind asks again
                }
                if (!url.isEmpty()) {
                    put(app, channelId, name, url);
                    for (Object[] entry : list) {
                        try {
                            ((Callback) entry[1]).onAvatar(url);
                        } catch (IllegalArgumentException e) { // its screen closed meanwhile: Glide refuses a destroyed activity
                            android.util.Log.d("ChannelAvatars", "screen gone: " + e.getMessage());
                        }
                    }
                } else {
                    sMissing.add(query); // YouTube answered and has no such channel: not again this run
                }
            });
        }), urgent ? 0 : FETCH_DELAY_MS);
    }

    /**
     * The avatar of the channel search result whose id is {@code channelId} or, with no id (the
     * signed-in TV feeds give none), whose name is exactly {@code name}. Worker thread. Empty: YouTube
     * answered with no match; null: no answer (slow or no network), worth asking again later.
     */
    /**
     * Issue #480: a channel the name search can't find (names YouTube's index spells differently,
     * like Arabic with tatweel, or several channels sharing one name) is found from one of its
     * videos: oEmbed names the uploader's channel URL, and the channel search for that @handle has a
     * result with the same URL. Same empty/null contract as {@link #lookup}. Worker thread.
     */
    @Nullable
    private static String byVideo(String videoId) {
        try (Response response = sHttp.newCall(new Request.Builder()
                .url("https://www.youtube.com/oembed?format=json&url=https://www.youtube.com/watch?v=" + videoId)
                .build()).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                return response.code() >= 500 ? null : ""; // 401/404: private or gone, nothing to find
            }
            String path = android.net.Uri.parse(new org.json.JSONObject(response.body().string())
                    .optString("author_url")).getPath(); // decoded: /@handle or /channel/UC...
            if (path == null) {
                return "";
            }
            if (path.startsWith("/channel/UC")) {
                String id = path.substring("/channel/".length());
                return lookup(id, id, null, null);
            }
            return path.startsWith("/@") ? lookup(path.substring(1), null, null, path) : "";
        } catch (Exception e) {
            android.util.Log.w("ChannelAvatars", "video " + videoId + ": " + e);
            return null;
        }
    }

    /**
     * Issue #508: a two-channel collab's avatars, from its watch page: the Collaborators sheet under
     * the channel bar lists both channels with their avatars (later sheets are related videos').
     * One lookup for both, kept by each channel's id and name; {@code callback} gets the avatar at
     * each byline position. A name search often misses one of them. Main thread, like {@link #fetch}.
     */
    public static void fetchCollab(Context context, String videoId, String[] names, Wanted wanted,
                                   java.util.function.BiConsumer<Integer, String> callback) {
        String key = "\u0001" + videoId; // never a channel name or id
        if (sMissing.contains(key)) {
            return;
        }
        java.util.List<Object[]> waiting = sPending.get(key);
        if (waiting != null) {
            waiting.add(new Object[] {wanted, callback});
            return;
        }
        java.util.List<Object[]> list = new java.util.ArrayList<>();
        list.add(new Object[] {wanted, callback});
        sPending.put(key, list);
        Context app = context.getApplicationContext();
        sMain.postDelayed(() -> sFetcher.execute(() -> {
            boolean anyone = false;
            for (Object[] entry : new java.util.ArrayList<>(list)) {
                anyone |= ((Wanted) entry[0]).wanted();
            }
            java.util.List<String[]> found = anyone ? collaborators(videoId) : null;
            android.util.Log.d("ChannelAvatars", "collab " + videoId + ": " + (found == null ? "no answer" : found.size() + " found"));
            sMain.post(() -> {
                sPending.remove(key);
                if (found == null) {
                    return;
                }
                if (found.isEmpty()) {
                    sMissing.add(key);
                    return;
                }
                for (int i = 0; i < names.length; i++) {
                    String[] channel = null;
                    for (String[] candidate : found) {
                        if (candidate[0].trim().equalsIgnoreCase(names[i].trim())) {
                            channel = candidate;
                        }
                    }
                    if (channel == null && found.size() == names.length) {
                        channel = found.get(i); // the sheet lists them in byline order
                    }
                    if (channel == null) {
                        continue;
                    }
                    put(app, channel[2], channel[0], channel[1]);
                    put(app, null, names[i], channel[1]);
                    for (Object[] entry : list) {
                        try {
                            ((java.util.function.BiConsumer<Integer, String>) entry[1]).accept(i, channel[1]);
                        } catch (IllegalArgumentException e) {
                            android.util.Log.d("ChannelAvatars", "screen gone: " + e.getMessage());
                        }
                    }
                }
            });
        }), FETCH_DELAY_MS);
    }

    /** {name, avatar url, channel id} of each collaborator; empty: none listed; null: no answer. Worker thread. */
    @Nullable
    private static java.util.List<String[]> collaborators(String videoId) {
        try {
            if (sHttp == null) {
                sHttp = new OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build();
            }
            org.json.JSONObject body = new org.json.JSONObject()
                    .put("context", new org.json.JSONObject().put("client", new org.json.JSONObject()
                            .put("clientName", "MWEB").put("clientVersion", "2.20251015.01.00").put("hl", "en")))
                    .put("videoId", videoId);
            Request request = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/next?prettyPrint=false")
                    .post(RequestBody.create(body.toString(), MediaType.get("application/json")))
                    .build();
            try (Response response = sHttp.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    return response.code() >= 500 ? null : new java.util.ArrayList<>();
                }
                java.util.List<String[]> out = new java.util.ArrayList<>();
                findCollaborators(new org.json.JSONObject(response.body().string()), false, out);
                return out;
            }
        } catch (Exception e) {
            android.util.Log.w("ChannelAvatars", "collab " + videoId + ": " + e);
            return null;
        }
    }

    /** True once the channel bar's list was read into {@code out}. */
    private static boolean findCollaborators(Object node, boolean inBar, java.util.List<String[]> out) {
        if (node instanceof org.json.JSONObject) {
            org.json.JSONObject object = (org.json.JSONObject) node;
            org.json.JSONObject listView = inBar ? object.optJSONObject("listViewModel") : null;
            org.json.JSONArray items = listView != null ? listView.optJSONArray("listItems") : null;
            for (int i = 0; items != null && i < items.length(); i++) {
                org.json.JSONObject item = items.optJSONObject(i);
                item = item != null ? item.optJSONObject("listItemViewModel") : null;
                org.json.JSONObject avatar = item != null ? item.optJSONObject("leadingAccessory") : null;
                avatar = avatar != null ? avatar.optJSONObject("avatarViewModel") : null;
                org.json.JSONArray sources = avatar != null && avatar.optJSONObject("image") != null
                        ? avatar.optJSONObject("image").optJSONArray("sources") : null;
                String url = sources != null && sources.length() > 0 ? sources.optJSONObject(0).optString("url", "") : "";
                String name = item.optJSONObject("title") != null ? item.optJSONObject("title").optString("content", "") : "";
                if (!url.startsWith("http") || name.isEmpty()) {
                    continue;
                }
                String id = find(item, "browseId");
                // The sheet's avatars are 68-88 px: ask for the card's size and more.
                out.add(new String[] {name, url.replaceFirst("=s\\d+-", "=s176-"), id});
            }
            if (!out.isEmpty()) {
                return true;
            }
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (findCollaborators(object.opt(key), inBar || key.endsWith("hannelBar") || key.endsWith("hannelBarViewModel"), out)) {
                    return true;
                }
            }
        } else if (node instanceof org.json.JSONArray) {
            org.json.JSONArray array = (org.json.JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                if (findCollaborators(array.opt(i), inBar, out)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The first string value of {@code key} anywhere under {@code node}, or null. */
    @Nullable
    private static String find(Object node, String key) {
        if (node instanceof org.json.JSONObject) {
            org.json.JSONObject object = (org.json.JSONObject) node;
            if (object.opt(key) instanceof String) {
                return object.optString(key);
            }
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String found = find(object.opt(keys.next()), key);
                if (found != null) {
                    return found;
                }
            }
        } else if (node instanceof org.json.JSONArray) {
            for (int i = 0; i < ((org.json.JSONArray) node).length(); i++) {
                String found = find(((org.json.JSONArray) node).opt(i), key);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Nullable
    private static String lookup(String query, @Nullable String channelId, @Nullable String name, @Nullable String path) {
        try {
            if (sHttp == null) {
                sHttp = new OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build();
            }
            org.json.JSONObject body = new org.json.JSONObject()
                    .put("context", new org.json.JSONObject().put("client", new org.json.JSONObject()
                            .put("clientName", "MWEB").put("clientVersion", "2.20251015.01.00").put("hl", "en")))
                    .put("query", query)
                    .put("params", "EgIQAg=="); // channels only
            Request request = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                    .post(RequestBody.create(body.toString(), MediaType.get("application/json")))
                    .build();
            try (Response response = sHttp.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    android.util.Log.w("ChannelAvatars", "lookup " + query + ": HTTP " + response.code());
                    return null;
                }
                String url = find(new org.json.JSONObject(response.body().string()), channelId, name, path);
                return url != null ? url : "";
            }
        } catch (Exception e) {
            android.util.Log.w("ChannelAvatars", "lookup " + query + ": " + e);
            return null;
        }
    }

    @Nullable
    private static String find(Object node, @Nullable String channelId, @Nullable String name, @Nullable String path) {
        if (node instanceof org.json.JSONObject) {
            org.json.JSONObject object = (org.json.JSONObject) node;
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = object.opt(key);
                if (key.endsWith("hannelRenderer") && value instanceof org.json.JSONObject) {
                    String url = avatarIfMatch((org.json.JSONObject) value, channelId, name, path);
                    if (url != null) {
                        return url;
                    }
                } else {
                    String url = find(value, channelId, name, path);
                    if (url != null) {
                        return url;
                    }
                }
            }
        } else if (node instanceof org.json.JSONArray) {
            org.json.JSONArray array = (org.json.JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String url = find(array.opt(i), channelId, name, path);
                if (url != null) {
                    return url;
                }
            }
        }
        return null;
    }

    @Nullable
    private static String avatarIfMatch(org.json.JSONObject channel, @Nullable String channelId,
                                        @Nullable String name, @Nullable String path) {
        boolean match;
        if (path != null) {
            org.json.JSONObject endpoint = channel.optJSONObject("navigationEndpoint");
            endpoint = endpoint != null ? endpoint.optJSONObject("browseEndpoint") : null;
            match = endpoint != null && path.equalsIgnoreCase(android.net.Uri.decode(endpoint.optString("canonicalBaseUrl")));
        } else if (channelId != null) {
            match = channelId.equals(channel.optString("channelId"));
        } else {
            org.json.JSONObject title = channel.optJSONObject("title");
            String text = title == null ? "" : title.optString("simpleText", "");
            org.json.JSONArray runs = title != null ? title.optJSONArray("runs") : null;
            for (int i = 0; runs != null && i < runs.length(); i++) {
                text += runs.optJSONObject(i) != null ? runs.optJSONObject(i).optString("text") : "";
            }
            match = name != null && text.trim().equalsIgnoreCase(name.trim());
        }
        org.json.JSONObject thumbnail = channel.optJSONObject("thumbnail");
        org.json.JSONArray thumbnails = thumbnail != null ? thumbnail.optJSONArray("thumbnails") : null;
        if (!match || thumbnails == null || thumbnails.length() == 0) {
            return null;
        }
        String url = thumbnails.optJSONObject(thumbnails.length() - 1).optString("url", "");
        return url.startsWith("//") ? "https:" + url : (url.startsWith("http") ? url : null);
    }

    private ChannelAvatars() {
    }

    private static SharedPreferences prefs(Context context) {
        if (sPrefs == null) {
            sPrefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }
        return sPrefs;
    }

    public static void put(Context context, @Nullable String channelId, @Nullable String name, @Nullable String url) {
        if (context == null || TextUtils.isEmpty(url) || !url.startsWith("http")) {
            return;
        }
        SharedPreferences.Editor editor = null;
        for (String key : new String[] {idKey(channelId), nameKey(name)}) {
            if (key != null && !url.equals(prefs(context).getString(key, null))) {
                if (editor == null) {
                    editor = prefs(context).edit();
                }
                editor.putString(key, url);
            }
        }
        if (editor != null) {
            editor.apply();
        }
    }

    /**
     * MEETUBE(issue #531): the kept avatar, or one looked up now (blocking) and kept; null when none
     * was found. For background work (the new-upload notifications), never the main thread.
     */
    @Nullable
    public static String getOrFind(Context context, @Nullable String channelId, @Nullable String name,
                                   @Nullable String videoId) {
        String url = get(context, channelId, name);
        if (url != null) {
            return url;
        }
        String id = channelId != null && channelId.startsWith("UC") ? channelId : null;
        String query = id != null ? id : (name != null ? name.trim() : "");
        if (query.isEmpty()) {
            return null;
        }
        String found = lookup(query, id, name, null);
        if ("".equals(found) && id == null && videoId != null) {
            found = byVideo(videoId);
        }
        if (TextUtils.isEmpty(found)) {
            return null;
        }
        put(context, channelId, name, found);
        return found;
    }

    @Nullable
    public static String get(Context context, @Nullable String channelId, @Nullable String name) {
        String key = idKey(channelId);
        String url = key != null ? prefs(context).getString(key, null) : null;
        if (url == null && (key = nameKey(name)) != null) {
            url = prefs(context).getString(key, null);
        }
        return url;
    }

    @Nullable
    private static String idKey(@Nullable String channelId) {
        return TextUtils.isEmpty(channelId) ? null : "id:" + channelId;
    }

    @Nullable
    private static String nameKey(@Nullable String name) {
        return TextUtils.isEmpty(name) ? null : "name:" + name.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Placeholder while an avatar loads: a frosted glass orb - a soft blur of a colour drawn from the
     * channel's name under a glass highlight and rim - breathing gently for its first seconds, so a
     * loading avatar reads as "coming", not as a letter badge.
     */
    public static Drawable placeholder(@Nullable String name) {
        return new OrbDrawable(name);
    }

    /** An avatar fades in over its placeholder orb instead of popping. */
    public static final com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions FADE =
            com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(
                    new com.bumptech.glide.request.transition.DrawableCrossFadeFactory.Builder(280)
                            .setCrossFadeEnabled(true).build());

    private static final class OrbDrawable extends Drawable {
        /** Breathes this long, then rests (a channel that never resolves shouldn't redraw forever). */
        private static final long PULSE_MS = 6_000;
        private static final long PERIOD_MS = 1_400;
        private final Paint mBlur = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mShine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float mHue;
        private final long mStart = android.os.SystemClock.uptimeMillis();
        private int mAlpha = 255;
        private final android.graphics.Path mClip = new android.graphics.Path();

        OrbDrawable(@Nullable String name) {
            mHue = Math.abs((name != null ? name.trim() : "").hashCode() % 360);
            mRim.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float r = Math.min(b.width(), b.height()) / 2f;
            // Two soft colour blobs, like a blurred photo behind frosted glass.
            int core = android.graphics.Color.HSVToColor(230, new float[] {mHue, 0.6f, 1f});
            int edge = android.graphics.Color.HSVToColor(120, new float[] {(mHue + 50) % 360, 0.55f, 0.6f});
            mBlur.setShader(new android.graphics.RadialGradient(cx - r * 0.3f, cy + r * 0.25f, r * 1.2f,
                    core, edge, android.graphics.Shader.TileMode.CLAMP));
            mGlow.setShader(new android.graphics.RadialGradient(cx + r * 0.4f, cy - r * 0.2f, r * 0.8f,
                    android.graphics.Color.HSVToColor(170, new float[] {(mHue + 70) % 360, 0.5f, 1f}),
                    0x00000000, android.graphics.Shader.TileMode.CLAMP));
            mShine.setShader(new android.graphics.RadialGradient(cx - r * 0.35f, cy - r * 0.45f, r * 0.7f,
                    0x80FFFFFF, 0x00FFFFFF, android.graphics.Shader.TileMode.CLAMP));
            mRim.setStrokeWidth(Math.max(1f, r * 0.06f));
            mRim.setColor(0x40FFFFFF);
            mClip.reset();
            mClip.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            float r = Math.min(b.width(), b.height()) / 2f;
            long age = android.os.SystemClock.uptimeMillis() - mStart;
            float breath = age < PULSE_MS
                    ? 0.75f + 0.25f * (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * age / PERIOD_MS)) : 1f;
            int alpha = Math.round(mAlpha * breath);
            mBlur.setAlpha(alpha);
            mGlow.setAlpha(alpha);
            mShine.setAlpha(alpha);
            mRim.setAlpha(Math.round(0x40 * breath * mAlpha / 255f));
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, mBlur);
            canvas.save();
            canvas.clipPath(mClip); // built once per size: this draws every frame while it breathes
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, mGlow);
            canvas.restore();
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, mShine);
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r - mRim.getStrokeWidth() / 2, mRim);
            if (age < PULSE_MS && getCallback() != null) {
                invalidateSelf(); // next frame of the breath
            }
        }

        @Override
        public void setAlpha(int alpha) {
            mAlpha = alpha;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            mBlur.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
