package com.newtube.mobile.ui.playback;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.mediaserviceinterfaces.data.MediaSubtitle;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

import okhttp3.Request;

/**
 * MEETUBE(transcript): the video's transcript under it, like YouTube's panel. YouTube's own
 * get_transcript refuses this app (LyricsSources), but its panel is the caption track, and the
 * player already holds those links: one is fetched as json3 (an event per caption) here. The
 * uploader's captions win over the automatic ones, and the language line under the title picks
 * another track. The line being said lights up and stays in view until the person scrolls, then
 * Re-sync brings it back; a tap plays from a line; the search field keeps the matching lines.
 */
final class TranscriptSheet {
    /** MEETUBE(issue #495): the track picked in the language menu ("ja", "en/asr"), for this app run. */
    @Nullable
    private static String sChosen;
    /** Fast enough for the word being said to light on time. */
    private static final long TICK_MS = 100;
    private static final long REPLAY_TICK_MS = 40;

    private TranscriptSheet() {
    }

    /** The player, as the transcript drives it. */
    interface Playback {
        long positionMs();

        void seek(long positionMs);

        boolean playing();

        void play(boolean play);

        /** The video's length, or 0 when unknown (Ask sends a long one's part around the playhead). */
        default long durationMs() {
            return 0;
        }
    }

    /** One caption: when it starts and what is said. */
    private static final class Line {
        final long startMs;
        /** Where it stops: the next line's start, or its own duration's end if that comes first. */
        long endMs;
        final String text;
        final String time;
        /** MEETUBE(transcript words): where each timed word starts in {@link #text}, and when it is said. */
        final int[] wordAt;
        final long[] wordMs;
        /** In the second captions language, once its batch is back; null until then or when off. */
        @Nullable
        String translation;

        Line(long startMs, long endMs, String text, int[] wordAt, long[] wordMs) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.text = text;
            this.time = time(startMs);
            this.wordAt = wordAt;
            this.wordMs = wordMs;
        }
    }

    /** The captions a transcript is made from, or null when the video has none. */
    @Nullable
    static MediaSubtitle pick(@Nullable List<MediaSubtitle> tracks) {
        if (tracks == null) {
            return null;
        }
        List<MediaSubtitle> choices = choices(tracks);
        for (MediaSubtitle track : choices) {
            if (key(track).equals(sChosen)) {
                return track; // the language picked in the menu, while the video has it
            }
        }
        // The phone's language first, then English: a dubbed video lists the uploader's tracks A to Z,
        // so the first one was often Arabic.
        String own = java.util.Locale.getDefault().getLanguage();
        MediaSubtitle auto = null;
        MediaSubtitle mine = null;
        MediaSubtitle english = null;
        MediaSubtitle first = null;
        for (MediaSubtitle track : choices) {
            String code = track.getLanguageCode() != null ? track.getLanguageCode() : "";
            boolean asr = "asr".equals(track.getType());
            if (code.startsWith(own) && (mine == null || (!asr && "asr".equals(mine.getType())))) {
                mine = track; // the uploader's over the machine's
            }
            if (!asr && english == null && code.startsWith("en")) {
                english = track;
            }
            if (!asr && first == null) {
                first = track; // the uploader's own
            }
            if (asr && auto == null) {
                auto = track;
            }
        }
        return mine != null ? mine : english != null ? english : first != null ? first : auto;
    }

    /** The tracks a transcript can be made from, in the player's order. */
    private static List<MediaSubtitle> choices(@Nullable List<MediaSubtitle> tracks) {
        List<MediaSubtitle> choices = new ArrayList<>();
        if (tracks != null) {
            for (MediaSubtitle track : tracks) {
                String url = track != null ? track.getBaseUrl() : null;
                // ~150 machine translations ride along (tlang); the dub's timing variant is a copy.
                if (url != null && !url.contains("tlang=") && !url.contains("variant=timing-optimized")) {
                    choices.add(track);
                }
            }
        }
        return choices;
    }

    private static String key(MediaSubtitle track) {
        return track.getLanguageCode() + ("asr".equals(track.getType()) ? "/asr" : "");
    }

    /** The track's name without the auto marker (TranslatedCaptionTrack.TRANSLATE_MARKER). */
    private static String name(MediaSubtitle track) {
        return TextUtils.isEmpty(track.getName()) ? String.valueOf(track.getLanguageCode())
                : track.getName().replace("*", "").trim();
    }

    /** MEETUBE(ask): the whole transcript as "[m:ss] words" lines, for AskSheet. Off the main thread. */
    static String timedText(@NonNull MediaSubtitle track) throws Exception {
        String url = track.getBaseUrl().replaceAll("([?&])fmt=[^&]*", "$1fmt=json3");
        StringBuilder out = new StringBuilder();
        for (Line line : parse(Lyrics.body(new Request.Builder().url(url.contains("fmt=json3") ? url : url + "&fmt=json3").build()))) {
            out.append('[').append(line.time).append("] ").append(line.text).append('\n');
        }
        return out.toString();
    }

    /** {@code noLyrics}: opened by the Lyrics panel in its place, so the header says the song has none. */
    static BottomSheetDialog create(@NonNull Activity activity, @NonNull MediaSubtitle track,
                                    @Nullable List<MediaSubtitle> tracks, @Nullable View video,
                                    @NonNull Playback playback, boolean noLyrics) {
        BottomSheetDialog dialog = Haptics.watch(new BottomSheetDialog(activity));
        View content = LayoutInflater.from(activity).inflate(R.layout.sheet_mobile_transcript, null);
        dialog.setContentView(content);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setDimAmount(0f); // the playing video above stays as it is, never dimmed
        }
        if (video != null) {
            DescriptionSheet.fillUnder(dialog, content, video);
            if (window != null) {
                LyricsSheet.leaveVideoFree(window, video);
            }
        } else {
            dialog.setCanceledOnTouchOutside(false); // fullscreen: a tap on the video keeps it too
        }
        bind(content, dialog::dismiss, dialog::isShowing, track, tracks, playback, noLyrics);
        return dialog;
    }

    // MEETUBE(transcript-panel): a fresh body resets the search, list and their listeners.
    static Runnable bindPanel(@NonNull CommentsPanelLayout panel, @NonNull MediaSubtitle track,
                              @Nullable List<MediaSubtitle> tracks, @NonNull Playback playback, boolean noLyrics) {
        ViewGroup sheet = (ViewGroup) panel.getSheet();
        View body = sheet.findViewById(R.id.transcript_sheet_body);
        int index = sheet.indexOfChild(body);
        ViewGroup.LayoutParams params = body.getLayoutParams();
        sheet.removeView(body);
        View fresh = LayoutInflater.from(panel.getContext()).inflate(R.layout.mobile_transcript_body, sheet, false);
        sheet.addView(fresh, index, params);
        return bind(panel, panel::close, panel::isOpen, track, tracks, playback, noLyrics);
    }

    private static Runnable bind(View content, Runnable dismiss, BooleanSupplier showing, MediaSubtitle track,
                                 @Nullable List<MediaSubtitle> tracks, Playback playback, boolean noLyrics) {
        boolean[] bound = {true};
        BooleanSupplier active = () -> bound[0] && showing.getAsBoolean();
        Runnable[] stopFollowing = {null};
        PopupWindow[] menu = {null};
        View close = content.findViewById(R.id.transcript_sheet_close);
        EditText search = content.findViewById(R.id.transcript_sheet_search);
        TextView language = content.findViewById(R.id.transcript_sheet_language);
        close.setOnClickListener(v -> dismiss.run());
        Runnable release = LyricsSheet.releaseOnDetach(content.findViewById(R.id.transcript_sheet_body), () -> {
            if (!bound[0]) {
                return;
            }
            bound[0] = false;
            if (stopFollowing[0] != null) {
                stopFollowing[0].run();
            }
            close.setOnClickListener(null);
            language.setOnClickListener(null);
            if (menu[0] != null) {
                menu[0].dismiss();
            }
            if (search.hasFocus()) {
                search.clearFocus();
                android.view.inputmethod.InputMethodManager ime = (android.view.inputmethod.InputMethodManager)
                        content.getContext().getSystemService(Activity.INPUT_METHOD_SERVICE);
                if (ime != null) {
                    ime.hideSoftInputFromWindow(search.getWindowToken(), 0);
                }
            }
        });
        List<MediaSubtitle> choices = choices(tracks);
        boolean pickable = choices.size() > 1;
        MediaSubtitle[] shown = {track};
        int[] loads = {0};
        Handler main = new Handler(Looper.getMainLooper());
        Runnable load = () -> {
            int ticket = ++loads[0];
            label(language, shown[0], noLyrics, pickable);
            String url = shown[0].getBaseUrl().replaceAll("([?&])fmt=[^&]*", "$1fmt=json3");
            String json3 = url.contains("fmt=json3") ? url : url + "&fmt=json3";
            Lyrics.POOL.execute(() -> {
                List<Line> lines = null;
                try {
                    lines = parse(Lyrics.body(new Request.Builder().url(json3).build()));
                } catch (Exception e) {
                    android.util.Log.w("Transcript", "fetch failed: " + e);
                }
                List<Line> answer = lines;
                main.post(() -> {
                    // MEETUBE(transcript-panel): ignore the previous binding's answer, and the previous track's
                    if (bound[0] && ticket == loads[0]) {
                        stopFollowing[0] = show(content, answer, playback, active);
                    }
                });
            });
        };
        // MEETUBE(issue #495): the language line opens the video's other tracks; one picked reloads the list.
        language.setOnClickListener(!pickable ? null : v -> {
            if (menu[0] != null) {
                return;
            }
            menu[0] = trackMenu(language, choices, shown[0], picked -> {
                if (picked == shown[0] || !bound[0]) {
                    return;
                }
                shown[0] = picked;
                sChosen = key(picked);
                if (stopFollowing[0] != null) {
                    stopFollowing[0].run();
                    stopFollowing[0] = null;
                }
                search.setText(null);
                content.findViewById(R.id.transcript_sheet_list).setVisibility(View.GONE);
                content.findViewById(R.id.transcript_sheet_empty).setVisibility(View.GONE);
                content.findViewById(R.id.transcript_sheet_copy).setVisibility(View.GONE);
                content.findViewById(R.id.transcript_sheet_loading).setVisibility(View.VISIBLE);
                load.run();
            });
            menu[0].setOnDismissListener(() -> menu[0] = null);
        });
        language.setClickable(pickable);
        load.run();
        return release;
    }

    /** Which captions these are ("English (auto-generated)"), with a chevron when there are others. */
    private static void label(TextView language, MediaSubtitle track, boolean noLyrics, boolean pickable) {
        android.content.Context context = language.getContext();
        String name = TextUtils.isEmpty(track.getName()) && !pickable ? "" : name(track);
        language.setMaxLines(noLyrics ? 2 : 1);
        if (noLyrics) {
            String none = context.getString(R.string.mobile_lyrics_none);
            name = name.isEmpty() ? none : none + " \u00b7 " + name;
        }
        String second = DualCaptions.language(context);
        if (!name.isEmpty() && !second.isEmpty() && !String.valueOf(track.getLanguageCode()).startsWith(second)) {
            name = name + " \u2192 " + new Locale(second).getDisplayLanguage(); // "English -> Arabic"
        }
        language.setText(name);
        language.setVisibility(name.isEmpty() ? View.GONE : View.VISIBLE);
        android.graphics.drawable.Drawable more = null;
        if (pickable) {
            more = ContextCompat.getDrawable(context, R.drawable.ic_watch_expand).mutate();
            int size = Math.round(language.getTextSize() * 1.4f);
            more.setBounds(0, 0, size, size);
            more.setTint(language.getCurrentTextColor());
        }
        language.setCompoundDrawablesRelative(null, null, more, null);
        language.setContentDescription(pickable ? context.getString(R.string.mobile_transcript_language) + ": " + name : null);
    }

    /** MEETUBE(issue #495): the video's caption tracks under the language line, the shown one checked. */
    private static PopupWindow trackMenu(TextView anchor, List<MediaSubtitle> choices, MediaSubtitle shown,
                                         java.util.function.Consumer<MediaSubtitle> picked) {
        android.content.Context context = anchor.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(0, Math.round(6 * density), 0, Math.round(6 * density));
        ScrollView scroll = new ScrollView(context);
        scroll.setBackground(com.newtube.mobile.ui.common.SheetGlass.menuSurface(context));
        scroll.setClipToOutline(true); // the rows' ripples inside the rounded corners
        scroll.addView(rows);
        int width = Math.round(240 * density);
        PopupWindow menu = new PopupWindow(scroll, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        for (MediaSubtitle track : choices) {
            View row = LayoutInflater.from(context).inflate(R.layout.mobile_transcript_track_row, rows, false);
            row.findViewById(R.id.transcript_track_check).setVisibility(track == shown ? View.VISIBLE : View.INVISIBLE);
            ((TextView) row.findViewById(R.id.transcript_track_name)).setText(name(track));
            row.setOnClickListener(v -> {
                menu.dismiss();
                picked.accept(track);
            });
            rows.addView(row);
        }
        scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.UNSPECIFIED);
        menu.setHeight(Math.min(scroll.getMeasuredHeight(), context.getResources().getDisplayMetrics().heightPixels / 2));
        menu.setOutsideTouchable(true);
        menu.setElevation(8 * density);
        Haptics.watch(menu);
        menu.showAsDropDown(anchor);
        return menu;
    }

    private static Runnable show(View content, @Nullable List<Line> lines,
                                 Playback playback, BooleanSupplier showing) {
        content.findViewById(R.id.transcript_sheet_loading).setVisibility(View.GONE);
        if (lines == null || lines.isEmpty()) {
            TextView empty = content.findViewById(R.id.transcript_sheet_empty);
            empty.setText(lines == null ? R.string.mobile_transcript_failed : R.string.mobile_transcript_none);
            empty.setVisibility(View.VISIBLE);
            return () -> {};
        }
        RecyclerView list = content.findViewById(R.id.transcript_sheet_list);
        LinearLayoutManager layout = new LinearLayoutManager(list.getContext());
        list.setLayoutManager(layout);
        String language = DualCaptions.language(content.getContext());
        // MEETUBE(transcript words): Play this line, once. The end is acted on only after the player
        // was seen inside the line: right after the seek it can still report the old position.
        long[] replay = {-1, -1}; // start, end; -1 when off
        boolean[] armed = {false};
        Runnable replayWatch = new Runnable() {
            @Override
            public void run() {
                if (replay[1] < 0 || !list.isAttachedToWindow()) {
                    return;
                }
                long at = playback.positionMs();
                if (!armed[0]) {
                    armed[0] = at >= replay[0] - 500 && at < replay[1];
                } else if (!playback.playing()) {
                    replay[1] = -1; // paused by hand: the replay is over
                    return;
                } else if (at >= replay[1] - 60) {
                    playback.play(false);
                    replay[1] = -1;
                    return;
                }
                list.postDelayed(this, REPLAY_TICK_MS);
            }
        };
        Runnable stopReplay = () -> {
            replay[1] = -1;
            list.removeCallbacks(replayWatch);
        };
        // MEETUBE(issue #495): a drag leaves the list where the reader put it, until Re-sync or a line's tap.
        boolean[] following = {true};
        TextView resync = content.findViewById(R.id.transcript_sheet_resync);
        Runnable followAgain = () -> {
            following[0] = true;
            resync.setVisibility(View.GONE);
        };
        Adapter adapter = new Adapter(lines, !language.isEmpty(), line -> {
            stopReplay.run();
            followAgain.run();
            playback.seek(line.startMs);
        }, line -> {
            stopReplay.run();
            followAgain.run();
            replay[0] = line.startMs;
            replay[1] = line.endMs;
            armed[0] = false;
            playback.seek(line.startMs);
            playback.play(true);
            list.postDelayed(replayWatch, REPLAY_TICK_MS);
        }, (text, line, word, x, y) -> {
            stopReplay.run();
            wordCard(text, line, word, x, y, language, playback);
        });
        list.setAdapter(adapter);
        list.setVisibility(View.VISIBLE);
        boolean[] alive = {true};
        translate(lines, adapter, playback.positionMs(), language, alive);

        View copy = content.findViewById(R.id.transcript_sheet_copy);
        copy.setVisibility(View.VISIBLE);
        copy.setOnClickListener(v -> {
            StringBuilder all = new StringBuilder();
            for (Line line : lines) {
                all.append(line.time).append("  ").append(line.text).append('\n');
                if (line.translation != null) {
                    all.append(line.translation).append('\n');
                }
            }
            copy(v.getContext(), all.toString().trim(), R.string.mobile_transcript_copied);
        });

        EditText search = content.findViewById(R.id.transcript_sheet_search);
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                adapter.filter(s.toString());
                list.scrollToPosition(0);
            }
        };
        search.addTextChangedListener(watcher);

        RecyclerView.OnScrollListener hands = new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView view, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) {
                    following[0] = false;
                    resync.setVisibility(View.VISIBLE);
                }
            }
        };
        list.addOnScrollListener(hands);
        Runnable follow = new Runnable() {
            @Override
            public void run() {
                if (!showing.getAsBoolean() || !list.isAttachedToWindow()) {
                    return; // MEETUBE(transcript-panel): the panel stays attached while closed
                }
                long at = playback.positionMs();
                int said = adapter.said(at);
                if (adapter.word(at) && said >= 0) { // the word being said, lit in its row in place
                    RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(said);
                    if (holder instanceof Adapter.Holder) {
                        adapter.paint((Adapter.Holder) holder);
                    }
                }
                if (said >= 0 && following[0] && TextUtils.isEmpty(search.getText())) {
                    LinearSmoothScroller scroller = new LinearSmoothScroller(list.getContext()) {
                        @Override
                        protected int getVerticalSnapPreference() {
                            return SNAP_TO_START;
                        }

                        @Override
                        public int calculateDtToFit(int viewStart, int viewEnd, int boxStart, int boxEnd,
                                                    int snapPreference) {
                            return boxStart + (boxEnd - boxStart) / 4 - viewStart; // a quarter down
                        }
                    };
                    // MEETUBE(issue #311): opened mid-video, the smooth scroll ran from line 0 through
                    // every row to the one said, restarted on each tick until it got there: a stutter.
                    // Off screen it jumps; a scroll already running is left to finish.
                    View row = layout.findViewByPosition(said);
                    int off = row != null ? row.getTop() - list.getHeight() / 4 : 0;
                    if (layout.isSmoothScrolling()) {
                        // let it land
                    } else if (row != null && !list.canScrollVertically(off > 0 ? 1 : -1)) {
                        // a line near the start or end can't reach a quarter down: trying again on
                        // every tick bounced the list off its edge (the overscroll stretch)
                    } else if (row == null) {
                        layout.scrollToPositionWithOffset(said, list.getHeight() / 4);
                    } else if (Math.abs(row.getTop() - list.getHeight() / 4) > row.getHeight()) {
                        scroller.setTargetPosition(said);
                        layout.startSmoothScroll(scroller);
                    }
                }
                list.postDelayed(this, TICK_MS);
            }
        };
        list.post(follow);
        resync.setOnClickListener(v -> {
            followAgain.run();
            list.removeCallbacks(follow);
            list.post(follow); // to the line being said now, not on the next tick
        });
        return () -> {
            alive[0] = false;
            stopReplay.run();
            copy.setOnClickListener(null);
            list.removeCallbacks(follow);
            list.stopScroll();
            list.removeOnScrollListener(hands);
            resync.setOnClickListener(null);
            resync.setVisibility(View.GONE);
            search.removeTextChangedListener(watcher);
        };
    }

    /**
     * MEETUBE(dual captions): every line in the second captions language too, as the player's second
     * caption line (DualCaptions): batches from the line being said to the end, then the start.
     */
    private static void translate(List<Line> lines, Adapter adapter, long positionMs, String language,
                                  boolean[] alive) {
        if (language.isEmpty()) {
            return;
        }
        int said = 0;
        while (said + 1 < lines.size() && lines.get(said + 1).startMs <= positionMs) {
            said++;
        }
        int first = said - said % DualCaptions.BATCH;
        Handler main = new Handler(Looper.getMainLooper());
        Lyrics.POOL.execute(() -> {
            List<Integer> order = new ArrayList<>();
            for (int from = first; from < lines.size(); from += DualCaptions.BATCH) {
                order.add(from);
            }
            for (int from = 0; from < first; from += DualCaptions.BATCH) {
                order.add(from);
            }
            for (int from : order) {
                if (!alive[0]) {
                    return;
                }
                List<String> texts = new ArrayList<>();
                for (Line line : lines.subList(from, Math.min(lines.size(), from + DualCaptions.BATCH))) {
                    texts.add(line.text);
                }
                String[] out;
                try {
                    out = DualCaptions.translateBatch(texts, language);
                } catch (Exception e) {
                    android.util.Log.w("Transcript", "translate failed: " + e);
                    return;
                }
                if (out == null) {
                    return; // the transcript already is in that language
                }
                main.post(() -> {
                    if (alive[0]) {
                        adapter.setTranslations(from, out);
                    }
                });
            }
        });
    }

    private static void copy(android.content.Context context, String text, int confirm) {
        android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                context.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(context.getString(R.string.mobile_transcript), text));
        // Android 13+ confirms a copy itself; earlier versions get ours.
        if (android.os.Build.VERSION.SDK_INT < 33) {
            com.newtube.mobile.ui.common.MobileSnackbar.show(context, confirm);
        }
    }

    /** json3: {"events":[{"tStartMs":..,"segs":[{"utf8":".."}]}]}; a line-break event carries no words. */
    @NonNull
    private static List<Line> parse(String body) throws Exception {
        JSONArray events = new JSONObject(body).optJSONArray("events");
        List<Line> lines = new ArrayList<>();
        if (events == null) {
            return lines;
        }
        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            JSONArray segs = event != null ? event.optJSONArray("segs") : null;
            if (segs == null) {
                continue;
            }
            long start = event.optLong("tStartMs");
            long duration = event.optLong("dDurationMs");
            // Automatic captions come a word a seg, each with its offset from the line's start.
            StringBuilder text = new StringBuilder();
            List<Integer> at = new ArrayList<>();
            List<Long> ms = new ArrayList<>();
            for (int j = 0; j < segs.length(); j++) {
                JSONObject seg = segs.optJSONObject(j);
                String words = seg != null ? seg.optString("utf8").replace('\n', ' ').replaceAll("\\s+", " ").trim() : "";
                if (words.isEmpty()) {
                    continue;
                }
                if (text.length() > 0) {
                    text.append(' ');
                }
                at.add(text.length());
                ms.add(start + seg.optLong("tOffsetMs"));
                text.append(words);
            }
            if (text.length() > 0) {
                int[] wordAt = new int[at.size()];
                long[] wordMs = new long[ms.size()];
                for (int k = 0; k < wordAt.length; k++) {
                    wordAt[k] = at.get(k);
                    wordMs[k] = ms.get(k);
                }
                lines.add(new Line(start, duration > 0 ? start + duration : Long.MAX_VALUE,
                        text.toString(), wordAt, wordMs));
            }
        }
        for (int i = 0; i + 1 < lines.size(); i++) {
            lines.get(i).endMs = Math.min(lines.get(i).endMs, lines.get(i + 1).startMs);
        }
        if (!lines.isEmpty() && lines.get(lines.size() - 1).endMs == Long.MAX_VALUE) {
            lines.get(lines.size() - 1).endMs = lines.get(lines.size() - 1).startMs + 5_000;
        }
        return lines;
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** A tapped word: the row's words, the line it is in, the word, where it was tapped (in the words). */
    private interface OnWord {
        void tapped(TextView text, Line line, String word, float x, float y);
    }

    /**
     * MEETUBE(transcript words): the word's card over the row: the word, its Google translation and
     * dictionary meanings, and the line's. The video waits while it is open and goes on after it if
     * it was playing.
     */
    private static void wordCard(TextView text, Line line, String word, float x, float y, String language,
                                 Playback playback) {
        android.content.Context context = text.getContext();
        boolean wasPlaying = playback.playing();
        playback.play(false);
        float dp = context.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * dp);
        android.widget.LinearLayout card = new android.widget.LinearLayout(context);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setPadding(pad, Math.round(12 * dp), pad, Math.round(14 * dp));
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setColor(ContextCompat.getColor(context, R.color.mobile_color_menu_surface));
        surface.setCornerRadius(16 * dp);
        surface.setStroke(Math.max(1, Math.round(dp)), ContextCompat.getColor(context, R.color.mobile_color_divider));
        card.setBackground(surface);
        int primary = ContextCompat.getColor(context, R.color.mobile_color_on_surface);
        int secondary = ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary);
        TextView title = cardText(card, word, 20, primary, 0);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        TextView meaning = cardText(card, "…", 17, ContextCompat.getColor(context, R.color.mobile_color_link), 2);
        TextView meanings = cardText(card, null, 13, secondary, 6);
        meanings.setVisibility(View.GONE);
        TextView whole = cardText(card, line.translation != null ? line.text + "\n" + line.translation : line.text,
                13, secondary, 10);
        whole.setLineSpacing(0, 1.1f);

        int screen = context.getResources().getDisplayMetrics().widthPixels;
        int width = Math.min(Math.round(300 * dp), screen - 2 * pad);
        android.widget.PopupWindow popup = new android.widget.PopupWindow(card, width,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setOutsideTouchable(true);
        popup.setElevation(8 * dp);
        popup.setOnDismissListener(() -> {
            if (wasPlaying) {
                playback.play(true);
            }
        });
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int[] on = new int[2];
        text.getLocationOnScreen(on);
        int left = Math.max(pad / 2, Math.min(screen - width - pad / 2, on[0] + Math.round(x) - width / 2));
        int wordTop = on[1] + Math.round(y) - Math.round(14 * dp);
        // Above the word when it fits, else under it, so the line itself stays readable.
        int top = wordTop - card.getMeasuredHeight() - Math.round(8 * dp);
        if (top < Math.round(48 * dp)) {
            top = wordTop + Math.round(36 * dp);
        }
        popup.showAtLocation(text, android.view.Gravity.TOP | android.view.Gravity.START, left, top);

        Handler main = new Handler(Looper.getMainLooper());
        Lyrics.POOL.execute(() -> {
            String[] answer;
            try {
                answer = CommentTranslator.word(word, language);
            } catch (Exception e) {
                android.util.Log.w("Transcript", "word translate failed: " + e);
                main.post(() -> { // both endpoints failed: the Translate app, the card when there is none
                    if (popup.isShowing() && CommentTranslator.openApp(context, word)) {
                        popup.dismiss();
                    }
                });
                answer = new String[]{context.getString(R.string.mobile_transcript_word_failed), ""};
            }
            String[] result = answer;
            main.post(() -> {
                if (!popup.isShowing()) {
                    return;
                }
                if (result == null) { // already in the second captions language
                    meaning.setVisibility(View.GONE);
                    return;
                }
                meaning.setText(result[0]);
                if (!result[1].isEmpty()) {
                    meanings.setText(result[1]);
                    meanings.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private static TextView cardText(ViewGroup card, @Nullable CharSequence value, int sp, int color, int topDp) {
        TextView view = new TextView(card.getContext());
        view.setText(value);
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        android.widget.LinearLayout.LayoutParams params = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = Math.round(topDp * card.getResources().getDisplayMetrics().density);
        card.addView(view, params);
        return view;
    }

    /** The word at {@code (x, y)} in the view's text, or null for a tap beside the words. */
    @Nullable
    private static String wordAt(TextView text, float x, float y) {
        android.text.Layout layout = text.getLayout();
        if (layout == null) {
            return null;
        }
        int row = layout.getLineForVertical(Math.round(y) - text.getTotalPaddingTop());
        float across = x - text.getTotalPaddingLeft();
        if (across < layout.getLineLeft(row) || across > layout.getLineRight(row)) {
            return null;
        }
        CharSequence all = text.getText();
        int at = Math.min(layout.getOffsetForHorizontal(row, across), all.length());
        int start = at;
        int end = at;
        while (start > 0 && isWordChar(all.charAt(start - 1))) {
            start--;
        }
        while (end < all.length() && isWordChar(all.charAt(end))) {
            end++;
        }
        return end > start ? all.subSequence(start, end).toString() : null;
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '\'' || c == '’' || c == '-';
    }

    private static final class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        private final List<Line> mAll;
        private List<Line> mShown;
        /** Dual captions on: words open their card and each row has Play this line. */
        private final boolean mLearning;
        private final java.util.function.Consumer<Line> mOnTap;
        private final java.util.function.Consumer<Line> mOnReplay;
        private final OnWord mOnWord;
        @Nullable
        private Line mSaid;
        /** The word being said in {@link #mSaid}, or -1. */
        private int mWord = -1;

        Adapter(List<Line> lines, boolean learning, java.util.function.Consumer<Line> onTap,
                java.util.function.Consumer<Line> onReplay, OnWord onWord) {
            mAll = lines;
            mShown = lines;
            mLearning = learning;
            mOnTap = onTap;
            mOnReplay = onReplay;
            mOnWord = onWord;
        }

        void filter(String query) {
            String q = query.trim().toLowerCase(Locale.ROOT);
            if (q.isEmpty()) {
                mShown = mAll;
            } else {
                mShown = new ArrayList<>();
                for (Line line : mAll) {
                    if (line.text.toLowerCase(Locale.ROOT).contains(q) || (line.translation != null
                            && line.translation.toLowerCase(Locale.ROOT).contains(q))) {
                        mShown.add(line);
                    }
                }
            }
            notifyDataSetChanged();
        }

        /** The batch from {@code from} came back translated: its rows get their second line. */
        void setTranslations(int from, String[] out) {
            for (int i = 0; i < out.length && from + i < mAll.size(); i++) {
                mAll.get(from + i).translation = out[i];
            }
            if (mShown == mAll) {
                notifyItemRangeChanged(from, Math.min(out.length, mAll.size() - from));
            } else {
                notifyDataSetChanged();
            }
        }

        /** Lights the line said at {@code positionMs}; its place in the shown list, or -1. */
        int said(long positionMs) {
            Line said = null;
            for (Line line : mAll) { // ponytail: linear scan per tick, a binary search if transcripts grow huge
                if (line.startMs > positionMs) {
                    break;
                }
                said = line;
            }
            if (said != mSaid) {
                int before = mShown.indexOf(mSaid);
                mSaid = said;
                mWord = -1;
                if (before >= 0) {
                    notifyItemChanged(before);
                }
                int now = mShown.indexOf(said);
                if (now >= 0) {
                    notifyItemChanged(now);
                }
            }
            return said != null ? mShown.indexOf(said) : -1;
        }

        /** Moves the lit word to the one said at {@code positionMs}; true when it changed. */
        boolean word(long positionMs) {
            int word = -1;
            if (mSaid != null && mSaid.wordMs.length > 1 && positionMs < mSaid.endMs) {
                for (int i = 0; i < mSaid.wordMs.length && mSaid.wordMs[i] <= positionMs; i++) {
                    word = i;
                }
            }
            boolean changed = word != mWord;
            mWord = word;
            return changed;
        }

        /** The row's words, the one being said in the link colour and underlined. */
        void paint(Holder holder) {
            Line line = holder.line;
            if (line == null || line != mSaid || mWord < 0) {
                holder.text.setText(line != null ? line.text : null);
                return;
            }
            int start = line.wordAt[mWord];
            int end = mWord + 1 < line.wordAt.length ? line.wordAt[mWord + 1] - 1 : line.text.length();
            android.text.SpannableString lit = new android.text.SpannableString(line.text);
            lit.setSpan(new android.text.style.ForegroundColorSpan(ContextCompat.getColor(
                    holder.itemView.getContext(), R.color.mobile_color_link)), start, end, 0);
            lit.setSpan(new android.text.style.UnderlineSpan(), start, end, 0);
            holder.text.setText(lit);
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_mobile_transcript_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Line line = mShown.get(position);
            boolean said = line == mSaid;
            holder.line = line;
            holder.time.setText(line.time);
            paint(holder);
            holder.text.setTextColor(ContextCompat.getColor(holder.itemView.getContext(),
                    said ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary));
            holder.itemView.setSelected(said);
            holder.translation.setText(line.translation);
            holder.translation.setVisibility(line.translation != null ? View.VISIBLE : View.GONE);
            holder.translation.setTextColor(holder.text.getCurrentTextColor());
            holder.itemView.setOnClickListener(v -> mOnTap.accept(line));
            View.OnLongClickListener copyLine = v -> {
                copy(v.getContext(), line.translation != null ? line.text + "\n" + line.translation : line.text,
                        R.string.mobile_transcript_line_copied);
                return true;
            };
            holder.itemView.setOnLongClickListener(copyLine);
            holder.replay.setVisibility(mLearning ? View.VISIBLE : View.GONE);
            holder.replay.setOnClickListener(mLearning ? v -> mOnReplay.accept(line) : null);
            if (mLearning) {
                float[] down = new float[2];
                holder.text.setOnTouchListener((v, event) -> {
                    down[0] = event.getX();
                    down[1] = event.getY();
                    return false;
                });
                holder.text.setOnClickListener(v -> {
                    String word = wordAt(holder.text, down[0], down[1]);
                    if (word != null) {
                        mOnWord.tapped(holder.text, line, word, down[0], down[1]);
                    } else {
                        mOnTap.accept(line);
                    }
                });
                holder.text.setOnLongClickListener(copyLine);
            } else {
                holder.text.setOnTouchListener(null);
                holder.text.setOnClickListener(null);
                holder.text.setOnLongClickListener(null);
                holder.text.setClickable(false);
                holder.text.setLongClickable(false);
            }
        }

        @Override
        public int getItemCount() {
            return mShown.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ComposeTranscriptTimeView time;
            final TextView text;
            final ComposeTranscriptTranslationView translation;
            final View replay;
            @Nullable
            Line line;

            Holder(View view) {
                super(view);
                time = view.findViewById(R.id.transcript_row_time);
                text = view.findViewById(R.id.transcript_row_text);
                translation = view.findViewById(R.id.transcript_row_translation);
                replay = view.findViewById(R.id.transcript_row_replay);
            }
        }
    }
}
