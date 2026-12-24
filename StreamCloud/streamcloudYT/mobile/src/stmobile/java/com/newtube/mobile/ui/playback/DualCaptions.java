package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;

import com.liskovsoft.mediaserviceinterfaces.data.MediaSubtitle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import okhttp3.Request;

/**
 * MEETUBE(dual captions): a second caption line under the one showing, the captions in the
 * language picked in Settings > Captions, for learning a language. The selected track's original
 * captions are fetched as json3 and put through {@link CommentTranslator} a batch at a time, from
 * where the video is; the line said at the player's position goes under the original.
 * YouTube's own machine translation (the track link plus tlang) is not used: it answers 429 to
 * every request without a web PO token (measured 2026-11-29, phone and laptop alike).
 */
public final class DualCaptions implements Player.Listener {
    private static final String PREF = "dual_caption_language";
    /** A translated event is looked up a little ahead: a cue lands at its start, give or take. */
    private static final long LOOKAHEAD_MS = 250;
    /** Caption events per translation request (a few hundred words). */
    static final int BATCH = 40;

    private final Context mContext;
    private final Player mPlayer;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    @Nullable
    private List<MediaSubtitle> mTracks;
    @Nullable
    private Format mSelected;
    /** What the lines below are (being) loaded for: source link + language; null for no second line. */
    @Nullable
    private volatile String mKey;
    private long[] mStarts = new long[0];
    private long[] mEnds = new long[0];
    /** The translation of each event, filled in as the batches come back. */
    private String[] mTexts = new String[0];

    public DualCaptions(Context context, Player player) {
        mContext = context.getApplicationContext();
        mPlayer = player;
    }

    /** The language code of the second line, or "" when it is off. */
    public static String language(Context context) {
        return prefs(context).getString(PREF, "");
    }

    public static void setLanguage(Context context, String code) {
        prefs(context).edit().putString(PREF, code).apply();
    }

    @SuppressWarnings("deprecation")
    private static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }

    /** The open video's caption tracks (the player's list, with the machine translations). */
    public void setTracks(@Nullable List<MediaSubtitle> tracks) {
        mTracks = tracks;
        reload();
    }

    @Override
    public void onTracksChanged(@NonNull Tracks tracks) {
        Format selected = null;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_TEXT || !group.isSelected()) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSelected(i)) {
                    selected = group.getTrackFormat(i);
                }
            }
        }
        mSelected = selected;
        reload();
    }

    /** The translated line said now, or null. Picks up a language changed in Settings meanwhile. */
    @Nullable
    public CharSequence currentText() {
        String key = key();
        if (key == null || !key.equals(mKey)) {
            reload();
            return null;
        }
        long now = mPlayer.getCurrentPosition() + LOOKAHEAD_MS;
        int found = lastStartedBy(now);
        return found >= 0 && mEnds[found] > now - LOOKAHEAD_MS ? mTexts[found] : null;
    }

    /** The last event that started by {@code ms}, or -1. */
    private int lastStartedBy(long ms) {
        int lo = 0;
        int hi = mStarts.length - 1;
        int found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (mStarts[mid] <= ms) {
                found = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return found;
    }

    private void reload() {
        String key = key();
        if (key == null ? mKey == null : key.equals(mKey)) {
            return;
        }
        mKey = key;
        mStarts = new long[0];
        mEnds = new long[0];
        mTexts = new String[0];
        if (key == null) {
            return;
        }
        String language = targetLanguage();
        String url = sourceUrl(selectedTrack());
        long from = mPlayer.getCurrentPosition();
        Lyrics.POOL.execute(() -> {
            List<long[]> times = new ArrayList<>();
            List<String> lines = new ArrayList<>();
            try {
                parse(Lyrics.body(new Request.Builder().url(url).build()), times, lines);
            } catch (Exception e) {
                android.util.Log.w("DualCaptions", "fetch failed: " + e);
                return;
            }
            mMain.post(() -> {
                if (!key.equals(mKey)) {
                    return;
                }
                mStarts = new long[times.size()];
                mEnds = new long[times.size()];
                for (int i = 0; i < times.size(); i++) {
                    mStarts[i] = times.get(i)[0];
                    mEnds[i] = times.get(i)[1];
                }
                mTexts = new String[times.size()];
                int start = Math.max(0, lastStartedBy(from));
                Lyrics.POOL.execute(() -> translate(key, lines, start - start % BATCH, language));
            });
        });
    }

    /** Off the main thread: the batches from {@code first} to the end, then the ones before it. */
    private void translate(String key, List<String> lines, int first, String language) {
        List<Integer> order = new ArrayList<>();
        for (int from = first; from < lines.size(); from += BATCH) {
            order.add(from);
        }
        for (int from = 0; from < first; from += BATCH) {
            order.add(from);
        }
        for (int from : order) {
            if (!key.equals(mKey)) {
                return; // another track or language since (read off the main thread: at worst one batch more)
            }
            String[] out;
            try {
                out = translateBatch(lines.subList(from, Math.min(lines.size(), from + BATCH)), language);
            } catch (Exception e) {
                android.util.Log.w("DualCaptions", "translate failed: " + e);
                return;
            }
            if (out == null) {
                return; // the captions are already in that language
            }
            mMain.post(() -> {
                if (key.equals(mKey) && mTexts.length >= from + out.length) {
                    System.arraycopy(out, 0, mTexts, from, out.length);
                }
            });
        }
    }

    /**
     * One request for the batch, a line each; Google keeps the line breaks. When it doesn't (the
     * count comes back wrong), the lines go one by one. Null when the text already is {@code language}.
     */
    @Nullable
    static String[] translateBatch(List<String> lines, String language) throws Exception {
        // MEETUBE(transcript words): the captions and the Transcript ask for the same batches, and
        // every reopen asked again; Google answers a burst with HTTP 429 for a while (word taps too).
        String key = language + "\n" + android.text.TextUtils.join("\n", lines);
        synchronized (BATCHES) {
            if (BATCHES.containsKey(key)) {
                return BATCHES.get(key);
            }
        }
        String[] out = translateLines(lines, language);
        synchronized (BATCHES) {
            BATCHES.put(key, out);
        }
        return out;
    }

    /** Batches already translated, the newest kept (ponytail: count-capped, not size-capped). */
    private static final java.util.Map<String, String[]> BATCHES =
            new java.util.LinkedHashMap<String, String[]>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, String[]> eldest) {
                    return size() > 64;
                }
            };

    @Nullable
    private static String[] translateLines(List<String> lines, String language) throws Exception {
        String joined = CommentTranslator.translate(android.text.TextUtils.join("\n", lines), language);
        if (joined == null) {
            return null;
        }
        String[] out = joined.split("\n");
        if (out.length == lines.size()) {
            return out;
        }
        if (lines.size() == 1) {
            return new String[]{joined.replace('\n', ' ')};
        }
        // A merged or split line: halve until the counts match, a few requests rather than one a line.
        int half = lines.size() / 2;
        String[] head = translateLines(lines.subList(0, half), language);
        String[] tail = translateLines(lines.subList(half, lines.size()), language);
        out = new String[lines.size()];
        for (int i = 0; i < out.length; i++) {
            String[] part = i < half ? head : tail;
            int at = i < half ? i : i - half;
            out[i] = part != null ? part[at] : lines.get(i);
        }
        return out;
    }

    /** What to load for the current track and language, or null for no second line. */
    @Nullable
    private String key() {
        String language = targetLanguage();
        String url = sourceUrl(selectedTrack());
        return language.isEmpty() || url == null ? null : url + "|" + language;
    }

    /**
     * The second line's language: the one set in Settings, "" for none. MEETUBE(issue #445): a
     * machine translation picked in the captions menu ("English*") no longer adds one by itself -
     * the line only goes under cues that show, so it always repeated YouTube's own translation
     * above it, and it showed with Settings off. Nor does it when the picked one is already in that language.
     */
    private String targetLanguage() {
        String language = language(mContext);
        MediaSubtitle track = selectedTrack();
        String url = track != null ? track.getBaseUrl() : null;
        return url != null && url.contains("&tlang=") && language.equals(track.getLanguageCode()) ? "" : language;
    }

    /** The selected track's original captions (any machine translation stripped) as json3. */
    @Nullable
    private static String sourceUrl(@Nullable MediaSubtitle track) {
        if (track == null || track.getBaseUrl() == null) {
            return null;
        }
        String base = track.getBaseUrl().replaceAll("&tlang=[^&]*", "").replaceAll("([?&])fmt=[^&]*", "$1fmt=json3");
        return base.contains("fmt=json3") ? base : base + "&fmt=json3";
    }

    /**
     * The player's caption track the selected text format was built from. The DASH manifest's
     * formats carry the track's name ("English*") as their language and a running number as id,
     * so the name is matched first, then YouTube's id (the side-loaded formats).
     */
    @Nullable
    private MediaSubtitle selectedTrack() {
        Format format = mSelected;
        List<MediaSubtitle> tracks = mTracks;
        if (format == null || tracks == null) {
            return null;
        }
        for (MediaSubtitle track : tracks) {
            String name = track != null ? track.getName() : null;
            if (name != null && (name.equalsIgnoreCase(format.language) || name.equalsIgnoreCase(format.label))) {
                return track;
            }
        }
        for (MediaSubtitle track : tracks) {
            if (track != null && format.id != null && format.id.equals(track.getVssId())) {
                return track;
            }
        }
        return null;
    }

    /** json3: {"events":[{"tStartMs":..,"dDurationMs":..,"segs":[{"utf8":".."}]}]}. */
    private static void parse(String body, List<long[]> times, List<String> lines) throws Exception {
        JSONArray events = new JSONObject(body).optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            JSONArray segs = event != null ? event.optJSONArray("segs") : null;
            if (segs == null) {
                continue;
            }
            StringBuilder text = new StringBuilder();
            for (int j = 0; j < segs.length(); j++) {
                JSONObject seg = segs.optJSONObject(j);
                if (seg != null) {
                    text.append(seg.optString("utf8"));
                }
            }
            // ">>" marks a new speaker; translated, it is just noise.
            String words = text.toString().replace(">>", " ").replace('\n', ' ').replaceAll("\\s+", " ").trim();
            if (!words.isEmpty()) {
                long start = event.optLong("tStartMs");
                times.add(new long[] {start, start + event.optLong("dDurationMs")});
                lines.add(words);
            }
        }
    }
}
