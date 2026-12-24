package com.newtube.mobile.ui.playback;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.BulletSpan;
import android.text.style.ClickableSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.mediaserviceinterfaces.data.MediaSubtitle;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.LongConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * MEETUBE(ask): Ask about this video, like YouTube's sparkle button: suggested prompts, then a chat
 * about the video. YouTube's own Ask is not open to this app, so Gemini answers with the person's own
 * API key (Settings, Advanced). It reads the transcript, each line with its time, and cites those
 * times; a cited time seeks the video. A video without captions is sent as its YouTube link instead,
 * which Gemini watches itself (low resolution, to stay inside the free limits).
 */
public final class AskSheet {
    private static final String PREF_KEY = "gemini_api_key";
    /**
     * The models a question can go to, ordered by route(): Gemini's overload (503) and free per-model
     * limits (429) hit one model at a time, so another usually answers (2026-11-30: flash-latest 503
     * while 2.5-flash said 200).
     */
    private static final String[] MODELS = {"gemini-flash-latest", "gemini-2.5-flash", "gemini-flash-lite-latest"};
    private static final String MODEL_URL = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent";
    private static final String KEY_PAGE = "https://aistudio.google.com/apikey";
    /** About an hour and a half of talk; a longer transcript is cut to this much around the playhead. */
    private static final int MAX_TRANSCRIPT = 100_000;
    /**
     * #588: what a watched video may cost. Gemini's free tier takes about 250k tokens a minute, and at low
     * resolution a second of video is 32 tokens of sound plus 66 a frame, so a long video is sampled with
     * fewer frames: an hour fits whole; past about 86 minutes (one frame each 10 s) Gemini sees that much
     * around the playhead.
     */
    private static final int WATCH_TOKENS = 200_000;
    private static final double MIN_FPS = 0.1;

    /** Frames a second for a watched span of this many seconds: 1 when it fits, MIN_FPS at the least. */
    static double watchFps(long seconds) {
        return Math.max(MIN_FPS, Math.min(1, (WATCH_TOKENS / (double) Math.max(1, seconds) - 32) / 66));
    }

    /** The longest span Gemini can watch, at MIN_FPS. */
    static final long WATCH_MS = (long) (WATCH_TOKENS / (32 + 66 * MIN_FPS)) * 1000;
    private static final String RULES = "You answer questions about one YouTube video. You are given its title, "
            + "description and transcript, where each line starts with its time, or the video itself. Be concise: "
            + "short paragraphs, '- ' bullets for lists, **bold** for the key terms. After each claim cite where "
            + "in the video it comes from as times in parentheses, like (1:23) or (1:23 - 2:05), using the "
            + "transcript's times. If the video does not cover the question, say so in one line. Answer in the "
            + "language of the question unless asked for another.";
    private static final Pattern TIME = Pattern.compile("(?<![\\d:])(?:\\d{1,2}:)?\\d{1,2}:\\d{2}(?![\\d:])");
    private static OkHttpClient sClient;

    private AskSheet() {
    }

    public static String key(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext()).getString(PREF_KEY, "");
    }

    public static void setKey(Context context, String key) {
        PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext()).edit()
                .putString(PREF_KEY, key.trim()).apply();
    }

    /**
     * One video's chat: kept while the video stays open (forget() on the next one), so closing and
     * opening the sheet again shows it; on disk once saved (Save), so it comes back with the video.
     */
    private static final class Session {
        final String videoId;
        /** The video as Gemini reads it, loaded once; null until then. */
        @Nullable
        JSONObject video;
        boolean watched; // sent as the link: Gemini watches it, at low resolution
        boolean refused; // Gemini would not open the link: title and description from then on
        /** The part of a long video it was given, or -1: another part is sent once the playhead leaves it. */
        long fromMs = -1;
        long toMs = -1;
        /** The questions and answers so far, Gemini's "contents" after the video itself. */
        final JSONArray turns = new JSONArray();
        /** What each question's bubble says (a card's label, not its prompt). */
        final JSONArray shown = new JSONArray();
        /** The video's own suggested questions, asked for once. */
        @Nullable
        JSONArray questions;
        boolean saved;

        Session(String videoId) {
            this.videoId = videoId;
        }
    }

    @Nullable
    private static Session sSession;

    /** MEETUBE(ask): another video opened; the last one's unsaved chat goes. */
    static void forget() {
        sSession = null;
    }

    /** What the sheet talks about and what it drives. */
    private static final class Chat {
        final Activity activity;
        final Session s;
        final String title;
        final String description;
        @Nullable
        final MediaSubtitle track;
        final TranscriptSheet.Playback playback;
        final Handler main = new Handler(Looper.getMainLooper());
        boolean busy;
        boolean open = true;
        /** Read on the main thread when asking: the player is not to be touched from the worker. */
        long positionMs;
        long durationMs;
        LinearLayout list;
        NestedScrollView scroll;
        TextView input;
        ImageView save;

        Chat(Activity activity, Session s, String title, String description, @Nullable MediaSubtitle track,
             TranscriptSheet.Playback playback) {
            this.activity = activity;
            this.s = s;
            this.title = title;
            this.description = description;
            this.track = track;
            this.playback = playback;
        }
    }

    static BottomSheetDialog create(@NonNull Activity activity, @NonNull String videoId, CharSequence title,
                                    CharSequence description, @Nullable MediaSubtitle track, @Nullable View videoArea,
                                    @NonNull TranscriptSheet.Playback playback) {
        BottomSheetDialog dialog = Haptics.watch(new BottomSheetDialog(activity));
        View content = LayoutInflater.from(activity).inflate(R.layout.sheet_mobile_ask, null);
        if (videoArea == null) {
            // Sideways it is the side card beside the video (placeSideCard, full height): fill it. A
            // short's plain sheet gets most of the screen, room for an answer.
            dialog.setContentView(content, new android.view.ViewGroup.LayoutParams(-1, -1));
            content.setMinimumHeight(activity.getResources().getDisplayMetrics().heightPixels * 3 / 5);
        } else {
            dialog.setContentView(content);
        }
        Window window = dialog.getWindow();
        if (window != null) {
            window.setDimAmount(0f); // the video above plays on, never dimmed
            // The composer is its own window above the keyboard: this sheet stays put under it.
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        }
        if (videoArea != null) {
            DescriptionSheet.fillUnder(dialog, content, videoArea);
            if (window != null) {
                LyricsSheet.leaveVideoFree(window, videoArea);
            }
        } else {
            dialog.setCanceledOnTouchOutside(false);
        }
        // Open all the way: half open, the first drag on the chat lifted the sheet instead of scrolling it.
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        Chat chat = bind(activity, content, dialog::dismiss, videoId, title, description, track, playback);
        dialog.setOnDismissListener(d -> chat.open = false);
        return dialog;
    }

    /** MEETUBE(ask-panel): Ask in the panel under the video, as the transcript; the runnable lets it go. */
    static Runnable bindPanel(@NonNull Activity activity, @NonNull CommentsPanelLayout panel, @NonNull String videoId,
                              CharSequence title, CharSequence description, @Nullable MediaSubtitle track,
                              @NonNull TranscriptSheet.Playback playback) {
        Chat chat = bind(activity, panel.getSheet(), panel::close, videoId, title, description, track, playback);
        return () -> chat.open = false;
    }

    private static Chat bind(Activity activity, View content, Runnable dismiss, String videoId, CharSequence title,
                             CharSequence description, @Nullable MediaSubtitle track,
                             TranscriptSheet.Playback playback) {
        Session session = sSession != null && videoId.equals(sSession.videoId) ? sSession : load(activity, videoId);
        sSession = session;
        Chat chat = new Chat(activity, session, title != null ? title.toString() : "",
                description != null ? description.toString() : "", track, playback);
        chat.list = content.findViewById(R.id.ask_sheet_list);
        chat.scroll = content.findViewById(R.id.ask_sheet_scroll);
        chat.input = content.findViewById(R.id.ask_sheet_input);
        chat.save = content.findViewById(R.id.ask_sheet_save);
        chat.save.setOnClickListener(v -> toggleSave(chat));
        paintSave(chat);
        chat.input.setText(null); // the panel's views outlive a chat
        chat.input.setHint(R.string.mobile_ask_hint);
        content.findViewById(R.id.ask_sheet_close).setOnClickListener(v -> dismiss.run());
        chat.input.setOnClickListener(v -> compose(chat));
        if (TextUtils.isEmpty(key(activity))) {
            showSetup(chat);
        } else if (session.shown.length() > 0) {
            showHistory(chat);
        } else {
            showStart(chat);
        }
        return chat;
    }

    /** The comments' composer, docked above the keyboard; what it sends is asked, what it keeps waits in the pill. */
    private static void compose(Chat chat) {
        // The pill gives way to the composer rising over the keyboard, and comes back when it closes.
        View pill = (View) chat.input.getParent();
        pill.animate().alpha(0f).scaleX(0.96f).setDuration(120).start();
        new CommentComposer(chat.activity, chat.input.getHint(), chat.input.getText(), null, null,
                new CommentComposer.Callback() {
                    @Override
                    public void onSend(CommentComposer composer, String text) {
                        chat.input.setText(text);
                        composer.finish();
                        send(chat);
                    }

                    @Override
                    public void onClosed(CommentComposer composer, @Nullable String draft) {
                        if (draft != null) chat.input.setText(draft.trim().isEmpty() ? null : draft);
                        pill.animate().alpha(1f).scaleX(1f).setDuration(180).start();
                    }
                }).withoutAvatar()
                .alignTo(chat.input.getRootView().findViewById(com.google.android.material.R.id.design_bottom_sheet))
                .show();
    }

    private static void send(Chat chat) {
        String text = chat.input.getText().toString().trim();
        if (text.isEmpty() || chat.busy) {
            return;
        }
        chat.input.setText(null);
        if (TextUtils.isEmpty(key(chat.activity))) { // the field took the key
            setKey(chat.activity, text);
            chat.input.setHint(R.string.mobile_ask_hint);
            hideKeyboard(chat.input);
            showStart(chat);
            return;
        }
        hideKeyboard(chat.input);
        ask(chat, text, text);
    }

    /** No key yet: what it is for, where to get one, and the field takes it. */
    private static void showSetup(Chat chat) {
        Context c = chat.activity;
        chat.list.removeAllViews();
        TextView note = text(c, c.getString(R.string.mobile_ask_setup), 15);
        chat.list.addView(note);
        TextView get = text(c, c.getString(R.string.mobile_ask_get_key), 15);
        get.setTextColor(ContextCompat.getColor(c, R.color.mobile_color_link));
        get.setTypeface(Typeface.DEFAULT_BOLD);
        get.setPadding(0, dp(c, 12), 0, dp(c, 12));
        get.setOnClickListener(v -> {
            try {
                c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(KEY_PAGE)));
            } catch (Exception ignored) {
                // no browser
            }
        });
        chat.list.addView(get);
        chat.input.setHint(R.string.mobile_ask_key_hint);
    }

    /** The prompts to start from; the video's own questions join them once Gemini has read it. */
    private static void showStart(Chat chat) {
        Context c = chat.activity;
        chat.list.removeAllViews();
        card(chat, R.drawable.ic_ask_summary, c.getString(R.string.mobile_ask_summarize),
                c.getString(R.string.mobile_ask_summarize_prompt));
        card(chat, R.drawable.ic_ask_points, c.getString(R.string.mobile_ask_points),
                c.getString(R.string.mobile_ask_points));
        String language = language(c);
        if (language != null) {
            card(chat, R.drawable.ic_ask_translate, c.getString(R.string.mobile_ask_summarize_in, language),
                    c.getString(R.string.mobile_ask_summarize_in_prompt, language));
        }
        if (chat.s.questions != null) {
            questionCards(chat, chat.s.questions);
            return;
        }
        where(chat);
        Lyrics.POOL.execute(() -> {
            JSONArray questions = null;
            try {
                JSONArray contents = contents(chat);
                contents.put(turn("user", "Write 3 short questions (at most 8 words each) a viewer might ask "
                        + "about this video, in " + Locale.getDefault().getDisplayLanguage(Locale.ENGLISH)
                        + ". Reply with only a JSON array of strings."));
                questions = new JSONArray(call(chat, contents, true).trim());
            } catch (Exception e) {
                android.util.Log.w("AskSheet", "questions failed: " + e);
            }
            JSONArray answer = questions;
            chat.main.post(() -> {
                if (answer == null) {
                    return;
                }
                chat.s.questions = answer;
                if (chat.open && chat.s.shown.length() == 0) { // asking already: the prompts are gone
                    questionCards(chat, answer);
                }
            });
        });
    }

    private static void questionCards(Chat chat, JSONArray questions) {
        for (int i = 0; i < Math.min(3, questions.length()); i++) {
            String q = questions.optString(i).trim();
            if (!q.isEmpty()) {
                card(chat, R.drawable.ic_ask_question, q, q);
            }
        }
    }

    /** The chat so far, from this visit or saved: each question and its answer, the last one in view. */
    private static void showHistory(Chat chat) {
        chat.list.removeAllViews();
        View last = null;
        for (int i = 0; i < chat.s.shown.length(); i++) {
            View[] views = exchange(chat, chat.s.shown.optString(i));
            JSONObject model = chat.s.turns.optJSONObject(i * 2 + 1);
            JSONArray parts = model != null ? model.optJSONArray("parts") : null;
            JSONObject part = parts != null ? parts.optJSONObject(0) : null;
            showAnswer(chat, (TextView) views[1], part != null ? part.optString("text") : "");
            last = views[0];
        }
        View target = last;
        chat.scroll.post(() -> chat.scroll.scrollTo(0, target.getTop() - dp(chat.activity, 8)));
    }

    /** The second captions language, else the phone's own when it is not English; null for neither. */
    @Nullable
    private static String language(Context c) {
        String code = DualCaptions.language(c);
        Locale locale = !code.isEmpty() ? Locale.forLanguageTag(code) : Locale.getDefault();
        if (code.isEmpty() && "en".equals(locale.getLanguage())) {
            return null;
        }
        String name = locale.getDisplayLanguage(Locale.ENGLISH);
        return name.isEmpty() ? null : name;
    }

    private static void card(Chat chat, int icon, String label, String prompt) {
        Context c = chat.activity;
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.bg_ask_card);
        card.setPadding(dp(c, 18), dp(c, 16), dp(c, 18), dp(c, 16));
        ImageView image = new ImageView(c);
        image.setImageResource(icon);
        card.addView(image, new LinearLayout.LayoutParams(dp(c, 22), dp(c, 22)));
        TextView text = text(c, label, 15);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, -2, 1f);
        textLp.setMarginStart(dp(c, 16));
        card.addView(text, textLp);
        card.setOnClickListener(v -> {
            if (!chat.busy) {
                ask(chat, label, prompt);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(c, 10);
        chat.list.addView(card, lp);
    }

    /** {@code shown}: what the bubble says; {@code prompt}: what Gemini is asked. */
    private static void ask(Chat chat, String shown, String prompt) {
        Context c = chat.activity;
        if (chat.s.shown.length() == 0) {
            chat.list.removeAllViews(); // the prompts give way to the chat
        }
        chat.busy = true;
        View[] views = exchange(chat, shown);
        View bubble = views[0];
        TextView answer = (TextView) views[1];
        Animator thinking = think(views[2]);
        chat.scroll.post(() -> chat.scroll.smoothScrollTo(0, bubble.getTop() - dp(c, 8)));

        where(chat);
        Lyrics.POOL.execute(() -> {
            String reply = null;
            String error = null;
            try {
                JSONArray contents = contents(chat);
                contents.put(turn("user", prompt));
                reply = call(chat, contents, false);
            } catch (GeminiException e) {
                // Gemini's own words: a bad key, a project without the free tier, a region it refuses.
                error = e.code == 429 || e.code == 504 ? c.getString(R.string.mobile_ask_busy)
                        : !TextUtils.isEmpty(e.reason) ? "Gemini: " + e.reason
                        : c.getString(R.string.mobile_ask_bad_key);
                android.util.Log.w("AskSheet", "ask failed: " + e.getMessage());
            } catch (Exception e) {
                error = c.getString(R.string.mobile_ask_failed);
                android.util.Log.w("AskSheet", "ask failed: " + e);
            }
            String text = reply;
            String failed = error;
            chat.main.post(() -> {
                chat.busy = false;
                thinking.cancel();
                if (text != null) { // kept even when the sheet closed meanwhile
                    synchronized (chat.s.turns) {
                        chat.s.turns.put(turn("user", prompt));
                        chat.s.turns.put(turn("model", text));
                    }
                    chat.s.shown.put(shown);
                    if (chat.s.saved) {
                        write(c, chat.s);
                    }
                }
                if (!chat.open) {
                    return;
                }
                if (text == null) {
                    answer.setText(failed);
                    return;
                }
                showAnswer(chat, answer, text);
                paintSave(chat);
            });
        });
    }

    /** The sparkle turns and breathes while Gemini thinks; cancel() settles it back. */
    private static Animator think(View sparkle) {
        ObjectAnimator turn = ObjectAnimator.ofFloat(sparkle, View.ROTATION, 0f, 360f);
        turn.setDuration(1600);
        turn.setRepeatCount(ValueAnimator.INFINITE);
        turn.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        ObjectAnimator breathe = ObjectAnimator.ofPropertyValuesHolder(sparkle,
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 0.6f),
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 0.6f),
                android.animation.PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.55f));
        breathe.setDuration(800);
        breathe.setRepeatCount(ValueAnimator.INFINITE);
        breathe.setRepeatMode(ValueAnimator.REVERSE);
        AnimatorSet set = new AnimatorSet();
        set.playTogether(turn, breathe);
        set.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(Animator animation) {
                sparkle.animate().rotation(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(200).start();
            }
        });
        set.start();
        return set;
    }

    /** A question's bubble on the right, the sparkle, and the answer's place under it: {bubble, answer, sparkle}. */
    private static View[] exchange(Chat chat, String shown) {
        Context c = chat.activity;
        TextView bubble = text(c, shown, 15);
        bubble.setBackgroundResource(R.drawable.bg_ask_bubble);
        bubble.setTextIsSelectable(true);
        bubble.setHighlightColor(selection(c));
        bubble.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        bubble.setMaxWidth(c.getResources().getDisplayMetrics().widthPixels * 4 / 5);
        LinearLayout.LayoutParams bubbleLp = new LinearLayout.LayoutParams(-2, -2);
        bubbleLp.gravity = Gravity.END;
        bubbleLp.topMargin = dp(c, chat.list.getChildCount() > 0 ? 24 : 4);
        bubbleLp.bottomMargin = dp(c, 16);
        chat.list.addView(bubble, bubbleLp);

        ImageView sparkle = new ImageView(c);
        sparkle.setImageResource(R.drawable.ic_watch_ask);
        chat.list.addView(sparkle, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
        TextView answer = text(c, c.getString(R.string.mobile_ask_thinking), 15);
        answer.setTextColor(ContextCompat.getColor(c, R.color.mobile_color_on_surface_secondary));
        answer.setLineSpacing(0, 1.25f);
        // Selectable before it is attached: made so later, its selection drew no highlight or handles.
        // As the Description, an autolink mask lets a selectable TextView open a tapped link (the times)
        // itself; LinkMovementMethod would turn selecting off.
        answer.setAutoLinkMask(android.text.util.Linkify.WEB_URLS);
        answer.setTextIsSelectable(true);
        answer.setHighlightColor(selection(c));
        LinearLayout.LayoutParams answerLp = new LinearLayout.LayoutParams(-1, -2);
        answerLp.topMargin = dp(c, 10);
        chat.list.addView(answer, answerLp);
        return new View[] {bubble, answer, sparkle};
    }

    private static void showAnswer(Chat chat, TextView answer, String text) {
        Context c = chat.activity;
        answer.setTextColor(ContextCompat.getColor(c, R.color.mobile_color_on_surface));
        answer.setText(render(text, ContextCompat.getColor(c, R.color.mobile_color_link),
                ContextCompat.getColor(c, R.color.mobile_color_on_surface), dp(c, 10), chat.playback::seek));
    }

    /** A soft wash of the accent behind selected words, readable in dark and light. */
    private static int selection(Context c) {
        return (ContextCompat.getColor(c, R.color.mobile_color_link) & 0x00FFFFFF) | 0x4D000000;
    }

    // ---------------------------------------------------------------------------------------------
    // Save: the chat on disk with the video, files/ask/<video id>.json
    // ---------------------------------------------------------------------------------------------

    private static File file(Context context, String videoId) {
        return new File(new File(context.getFilesDir(), "ask"), videoId.replaceAll("[^A-Za-z0-9_-]", "_") + ".json");
    }

    private static Session load(Context context, String videoId) {
        Session session = new Session(videoId);
        File file = file(context, videoId);
        if (file.isFile()) {
            try {
                byte[] bytes = new byte[(int) file.length()]; // #419: java.nio.file is Android 8+
                try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(file))) {
                    in.readFully(bytes);
                }
                JSONObject saved = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                JSONArray turns = saved.getJSONArray("turns");
                JSONArray shown = saved.getJSONArray("shown");
                for (int i = 0; i < turns.length(); i++) {
                    session.turns.put(turns.get(i));
                }
                for (int i = 0; i < shown.length(); i++) {
                    session.shown.put(shown.get(i));
                }
                session.saved = true;
            } catch (Exception e) {
                android.util.Log.w("AskSheet", "saved chat unreadable: " + e);
            }
        }
        return session;
    }

    private static void write(Context context, Session session) {
        try {
            File file = file(context, session.videoId);
            //noinspection ResultOfMethodCallIgnored
            file.getParentFile().mkdirs();
            JSONObject saved = new JSONObject().put("turns", session.turns).put("shown", session.shown);
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
                out.write(saved.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            android.util.Log.w("AskSheet", "save failed: " + e);
        }
    }

    private static void toggleSave(Chat chat) {
        Context c = chat.activity;
        chat.s.saved = !chat.s.saved;
        if (chat.s.saved) {
            write(c, chat.s);
        } else {
            //noinspection ResultOfMethodCallIgnored
            file(c, chat.s.videoId).delete();
        }
        paintSave(chat);
        com.newtube.mobile.ui.common.MobileSnackbar.show(c, chat.s.saved ? R.string.mobile_ask_saved : R.string.mobile_ask_unsaved);
    }

    /** Save shows once there is something to keep; filled while kept. */
    private static void paintSave(Chat chat) {
        chat.save.setVisibility(chat.s.shown.length() > 0 ? View.VISIBLE : View.GONE);
        chat.save.setImageResource(chat.s.saved ? R.drawable.ic_mobile_bookmark_filled : R.drawable.ic_mobile_bookmark);
        chat.save.setContentDescription(chat.activity.getString(chat.s.saved ? R.string.mobile_ask_unsave : R.string.mobile_ask_save));
    }

    /** The video, as Gemini reads it, then the chat so far. Off the main thread. */
    private static JSONArray contents(Chat chat) throws Exception {
        synchronized (chat.s) {
            long at = Math.max(chat.positionMs, 0);
            if (chat.s.video != null && chat.s.fromMs >= 0 && (at < chat.s.fromMs || at > chat.s.toMs)) {
                chat.s.video = null; // the playhead left the part Gemini has: give it this one
            }
            if (chat.s.video == null) {
                chat.s.fromMs = chat.s.toMs = -1;
                String transcript = null;
                if (chat.track != null) {
                    try {
                        transcript = TranscriptSheet.timedText(chat.track);
                    } catch (Exception e) {
                        android.util.Log.w("AskSheet", "transcript failed: " + e);
                    }
                }
                String about = "Title: " + chat.title + "\n\nDescription:\n" + chat.description;
                JSONArray parts = new JSONArray();
                if (!TextUtils.isEmpty(transcript)) {
                    String note = "";
                    if (transcript.length() > MAX_TRANSCRIPT) {
                        // ponytail: cut by share of the length, not by the lines' times; close enough for speech
                        int length = transcript.length();
                        int center = chat.durationMs > 0 ? (int) (length * Math.min(1.0, (double) at / chat.durationMs)) : 0;
                        int from = Math.max(0, Math.min(center - MAX_TRANSCRIPT / 2, length - MAX_TRANSCRIPT));
                        int to = from + MAX_TRANSCRIPT;
                        int start = from == 0 ? 0 : transcript.indexOf('\n', from) + 1;
                        int end = to >= length ? length : Math.max(start, transcript.lastIndexOf('\n', to));
                        transcript = transcript.substring(start, end);
                        if (chat.durationMs > 0) {
                            chat.s.fromMs = chat.durationMs * start / length;
                            chat.s.toMs = chat.durationMs * end / length;
                        }
                        note = "\n\nThe video is long: this is only the part of its transcript around where the "
                                + "viewer is now (" + clock(at) + "). If a question needs another part, say so.";
                    }
                    parts.put(new JSONObject().put("text", about + note + "\n\nTranscript:\n" + transcript));
                } else if (!chat.s.refused) {
                    chat.s.watched = true;
                    JSONObject file = new JSONObject().put("fileData", new JSONObject()
                            .put("fileUri", "https://www.youtube.com/watch?v=" + chat.s.videoId));
                    String note = "";
                    double fps = watchFps(Math.min(chat.durationMs, WATCH_MS) / 1000);
                    if (fps < 1) {
                        file.put("videoMetadata", new JSONObject().put("fps", fps));
                    }
                    if (chat.durationMs > WATCH_MS) {
                        // Too long to watch whole inside the free limits: the part around the playhead.
                        long from = Math.max(0, Math.min(at - WATCH_MS / 2, chat.durationMs - WATCH_MS));
                        chat.s.fromMs = from;
                        chat.s.toMs = from + WATCH_MS;
                        file.getJSONObject("videoMetadata")
                                .put("startOffset", from / 1000 + "s").put("endOffset", chat.s.toMs / 1000 + "s");
                        note = "\n\nThe video is " + clock(chat.durationMs) + " long: you see only " + clock(from)
                                + " to " + clock(chat.s.toMs) + ", around where the viewer is now (" + clock(at)
                                + "). Cite times of the whole video. If a question needs another part, say so.";
                    }
                    parts.put(file);
                    parts.put(new JSONObject().put("text", about + note));
                } else {
                    parts.put(new JSONObject().put("text", about));
                }
                chat.s.video = new JSONObject().put("role", "user").put("parts", parts);
            }
        }
        JSONArray contents = new JSONArray();
        contents.put(chat.s.video);
        contents.put(turn("model", "I have the video. Ask away."));
        synchronized (chat.s.turns) {
            for (int i = 0; i < chat.s.turns.length(); i++) {
                contents.put(chat.s.turns.get(i));
            }
        }
        return contents;
    }

    /** The playhead and length, read on the main thread before a request. */
    private static void where(Chat chat) {
        chat.positionMs = chat.playback.positionMs();
        chat.durationMs = chat.playback.durationMs();
    }

    private static String clock(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private static JSONObject turn(String role, String text) {
        try {
            return new JSONObject().put("role", role)
                    .put("parts", new JSONArray().put(new JSONObject().put("text", text)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class GeminiException extends IOException {
        final int code;
        /** error.message of Gemini's answer, or null. */
        @Nullable
        final String reason;

        GeminiException(int code, String body) {
            super("HTTP " + code + " " + (body.length() > 300 ? body.substring(0, 300) : body));
            this.code = code;
            String message = null;
            try {
                message = new JSONObject(body).getJSONObject("error").optString("message", null);
            } catch (Exception ignored) {
                // not json
            }
            reason = message;
        }
    }

    private static String call(Chat chat, JSONArray contents, boolean json) throws Exception {
        try {
            return callModels(chat, contents, json);
        } catch (GeminiException e) {
            if (e.code != 400 || !chat.s.watched) {
                throw e;
            }
            // Gemini can't open some videos' links ("invalid argument": some premieres, long streams,
            // restricted videos): it answers from the title and description instead.
            android.util.Log.w("AskSheet", "video link refused, asking from the title and description");
            synchronized (chat.s) {
                JSONArray parts = chat.s.video.getJSONArray("parts");
                JSONArray text = new JSONArray();
                for (int i = 0; i < parts.length(); i++) {
                    if (parts.getJSONObject(i).has("text")) text.put(parts.getJSONObject(i));
                }
                chat.s.video.put("parts", text);
                chat.s.watched = false;
                chat.s.refused = true;
                chat.s.fromMs = chat.s.toMs = -1;
            }
            contents.put(0, chat.s.video);
            return callModels(chat, contents, json);
        }
    }

    private static String callModels(Chat chat, JSONArray contents, boolean json) throws Exception {
        JSONObject config = new JSONObject().put("temperature", 0.4);
        if (json) {
            config.put("responseMimeType", "application/json");
        }
        if (chat.s.watched) {
            config.put("mediaResolution", "MEDIA_RESOLUTION_LOW");
        }
        JSONObject body = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", RULES))))
                .put("contents", contents)
                .put("generationConfig", config);
        GeminiException last = null;
        for (String model : route()) {
            long start = android.os.SystemClock.elapsedRealtime();
            try {
                String text = call(chat, String.format(Locale.US, MODEL_URL, model), body);
                timed(model, android.os.SystemClock.elapsedRealtime() - start);
                return text;
            } catch (GeminiException e) {
                last = e;
                if (e.code != 429 && e.code != 404 && e.code < 500) {
                    throw e; // the key or the request: another model would say the same
                }
                busy(model);
                android.util.Log.w("AskSheet", model + " busy: " + e.code);
            } catch (java.io.InterruptedIOException e) {
                // Overloaded, a model sometimes takes the request and never answers: the next one gets a turn.
                last = new GeminiException(504, "timeout");
                busy(model);
                android.util.Log.w("AskSheet", model + " timed out");
            }
        }
        throw last;
    }

    // MEETUBE(ask routing): the fastest model first. Each one's answer time is remembered (a moving
    // average); one never timed goes first once, to be measured; one that just refused (overload, free
    // limit) waits a minute at the back. Kept for the app's life only.
    private static final java.util.Map<String, Long> sAverageMs = new java.util.HashMap<>();
    private static final java.util.Map<String, Long> sBusyUntil = new java.util.HashMap<>();
    private static final long BUSY_MS = 60_000;

    private static synchronized java.util.List<String> route() {
        long now = android.os.SystemClock.elapsedRealtime();
        java.util.List<String> order = new java.util.ArrayList<>(java.util.Arrays.asList(MODELS));
        java.util.Collections.sort(order, (a, b) -> Long.compare(score(a, now), score(b, now))); // stable: ties keep MODELS order
        return order;
    }

    private static long score(String model, long now) {
        Long busy = sBusyUntil.get(model);
        if (busy != null && busy > now) {
            return Long.MAX_VALUE / 2 + busy; // last, the soonest free first
        }
        Long average = sAverageMs.get(model);
        return average != null ? average : 0;
    }

    private static synchronized void timed(String model, long ms) {
        Long average = sAverageMs.get(model);
        sAverageMs.put(model, average == null ? ms : (average * 2 + ms) / 3);
        sBusyUntil.remove(model);
    }

    private static synchronized void busy(String model) {
        sBusyUntil.put(model, android.os.SystemClock.elapsedRealtime() + BUSY_MS);
    }

    private static String call(Chat chat, String url, JSONObject body) throws Exception {
        Request request = new Request.Builder().url(url)
                .header("x-goog-api-key", key(chat.activity))
                .post(RequestBody.create(body.toString(), MusicLink.JSON))
                .build();
        // Each model gets its own deadline, so one that hangs leaves time for the others (a whole video takes longer).
        int seconds = chat.s.watched ? 120 : 30;
        try (Response response = client().newBuilder().callTimeout(seconds, TimeUnit.SECONDS)
                .readTimeout(seconds, TimeUnit.SECONDS).build().newCall(request).execute()) {
            String text = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful()) {
                throw new GeminiException(response.code(), text);
            }
            JSONArray parts = new JSONObject(text).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts");
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.getJSONObject(i);
                if (!part.optBoolean("thought")) {
                    out.append(part.optString("text"));
                }
            }
            return out.toString();
        }
    }

    private static synchronized OkHttpClient client() {
        if (sClient == null) {
            sClient = MusicLink.client().newBuilder().callTimeout(90, TimeUnit.SECONDS)
                    .readTimeout(90, TimeUnit.SECONDS).build();
        }
        return sClient;
    }

    /** Gemini's markdown, the little of it answers use: headings, bullets, bold; times seek the video. */
    static CharSequence render(String md, int linkColor, int textColor, int gap, LongConsumer seek) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        // Bullets are spanned once all the text is in: a paragraph span set while writing took in the
        // lines appended after it, so each bullet carried every indent above it (a staircase).
        java.util.List<int[]> bullets = new java.util.ArrayList<>();
        for (String raw : md.trim().split("\n")) {
            String line = raw.replaceAll("\\s+$", "");
            String t = line.trim();
            int indent = line.length() - line.replaceAll("^\\s+", "").length();
            boolean heading = t.matches("^#{1,6}\\s.*");
            boolean bullet = !heading && (t.startsWith("* ") || t.startsWith("- "));
            if (heading) {
                t = t.replaceFirst("^#+\\s*", "");
            } else if (bullet) {
                t = t.substring(2);
            }
            int start = out.length();
            String[] pieces = t.split("\\*\\*", -1);
            for (int i = 0; i < pieces.length; i++) {
                int at = out.length();
                out.append(pieces[i]);
                if (i % 2 == 1 || heading) {
                    out.setSpan(new StyleSpan(Typeface.BOLD), at, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            out.append('\n');
            if (bullet) {
                bullets.add(new int[] {start, out.length(), indent});
            }
        }
        while (out.length() > 0 && out.charAt(out.length() - 1) == '\n') {
            out.delete(out.length() - 1, out.length());
        }
        for (int[] b : bullets) {
            int end = Math.min(b[1], out.length());
            if (b[2] >= 2) {
                out.setSpan(new LeadingMarginSpan.Standard(gap * 2), b[0], end, Spanned.SPAN_PARAGRAPH);
            }
            out.setSpan(new BulletSpan(gap, textColor), b[0], end, Spanned.SPAN_PARAGRAPH);
        }
        Matcher m = TIME.matcher(out);
        while (m.find()) {
            long ms = 0;
            for (String part : m.group().split(":")) {
                ms = ms * 60 + Long.parseLong(part);
            }
            long to = ms * 1000;
            out.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    seek.accept(to);
                }

                @Override
                public void updateDrawState(@NonNull TextPaint ds) {
                    ds.setColor(linkColor);
                    ds.setUnderlineText(false);
                }
            }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }

    private static TextView text(Context c, String text, int sp) {
        TextView view = new TextView(c);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(ContextCompat.getColor(c, R.color.mobile_color_on_surface));
        return view;
    }

    private static void hideKeyboard(View field) {
        field.clearFocus();
        InputMethodManager ime = (InputMethodManager) field.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (ime != null) {
            ime.hideSoftInputFromWindow(field.getWindowToken(), 0);
        }
    }

    private static int dp(Context c, int dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }
}
