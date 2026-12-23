package com.newtube.mobile.ui.playback;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * MEETUBE(issue #139): a comment in the app's language, from Google Translate's public endpoint
 * (the one its web widget uses; no key). Blocking: call it off the main thread.
 */
final class CommentTranslator {
    private CommentTranslator() {
    }

    /** The translation, or null when the comment is already in {@code target}. */
    static String translate(String text, String target) throws IOException {
        JSONArray reply = fetch(text, target, "");
        if (target.equalsIgnoreCase(reply.optString(2))) {
            return null;
        }
        return sentences(reply);
    }

    /**
     * MEETUBE(transcript words): a word's translation and its dictionary meanings ("noun: shark,
     * dogfish"), one part of speech a line; null when the word already is in {@code target}.
     */
    static String[] word(String word, String target) throws IOException {
        JSONArray reply = fetch(word, target, "&dt=bd");
        if (target.equalsIgnoreCase(reply.optString(2))) {
            return null;
        }
        // [1]: [["noun", ["shark", "dogfish"], ...], ["verb", [...], ...]] or null
        StringBuilder meanings = new StringBuilder();
        JSONArray dictionary = reply.optJSONArray(1);
        for (int i = 0; dictionary != null && i < dictionary.length() && i < 3; i++) {
            JSONArray entry = dictionary.optJSONArray(i);
            JSONArray terms = entry != null ? entry.optJSONArray(1) : null;
            if (terms == null || terms.length() == 0) {
                continue;
            }
            if (meanings.length() > 0) {
                meanings.append('\n');
            }
            meanings.append(entry.optString(0)).append(": ");
            for (int j = 0; j < terms.length() && j < 4; j++) {
                meanings.append(j > 0 ? ", " : "").append(terms.optString(j));
            }
        }
        return new String[]{sentences(reply), meanings.toString()};
    }

    private static String sentences(JSONArray reply) throws IOException {
        JSONArray sentences = reply.optJSONArray(0);
        if (sentences == null) {
            throw new IOException("translate: no sentences");
        }
        StringBuilder translation = new StringBuilder();
        for (int i = 0; i < sentences.length(); i++) {
            JSONArray sentence = sentences.optJSONArray(i);
            if (sentence != null) {
                translation.append(sentence.optString(0));
            }
        }
        return translation.toString().trim();
    }

    /** Until when the gtx endpoint is left alone after Google answered it with HTTP 429. */
    private static volatile long sBlockedUntil;

    /**
     * MEETUBE(transcript words): Google answers a burst with HTTP 429 for a while, comments included.
     * Then the Chrome dictionary extension's endpoint (no dictionary meanings) stands in, shaped as
     * gtx's reply: [[["translation", "original"]], null, "source language"].
     */
    private static JSONArray fetch(String text, String target, String extra) throws IOException {
        if (System.currentTimeMillis() >= sBlockedUntil) {
            try {
                return new JSONArray(post("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&dt=t"
                        + extra + "&tl=" + target, text));
            } catch (Blocked e) {
                android.util.Log.w("CommentTranslator", "gtx 429, the dictionary endpoint for 10 min");
                sBlockedUntil = System.currentTimeMillis() + 10 * 60_000;
            } catch (IOException | org.json.JSONException e) {
                android.util.Log.w("CommentTranslator", "gtx failed, the dictionary endpoint: " + e);
            }
        }
        try {
            // [["translation", "source language"]], or ["translation"] when sl is given
            JSONArray reply = new JSONArray(post("https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=auto&tl="
                    + target, text));
            JSONArray first = reply.optJSONArray(0);
            String translation = first != null ? first.optString(0) : reply.optString(0);
            String source = first != null ? first.optString(1) : "";
            return new JSONArray().put(new JSONArray().put(new JSONArray().put(translation).put(text)))
                    .put(JSONObject.NULL).put(source);
        } catch (org.json.JSONException e) {
            throw new IOException(e);
        }
    }

    private static final class Blocked extends IOException {
        Blocked() {
            super("translate: HTTP 429");
        }
    }

    private static String post(String url, String text) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(10_000);
            connection.setDoOutput(true); // POST: a long comment would not fit in the address
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
            // Android's own "Dalvik/..." agent is answered with a 302 to a captcha page, a browser's is not.
            connection.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36");
            try (OutputStream out = connection.getOutputStream()) {
                out.write(("q=" + URLEncoder.encode(text, "UTF-8")).getBytes(StandardCharsets.UTF_8));
            }
            if (connection.getResponseCode() == 429) {
                throw new Blocked();
            }
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("translate: HTTP " + connection.getResponseCode());
            }
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[8192];
                for (int read; (read = in.read(buffer)) != -1; ) {
                    body.write(buffer, 0, read);
                }
            }
            // gtx: [[["sentence", "original", ...], ...], null, "source language", ...]
            return body.toString("UTF-8");
        } finally {
            connection.disconnect();
        }
    }

    /**
     * MEETUBE(translate hand-off): when both endpoints failed, the text goes to the Google Translate
     * app (Android's "process text" hand-off, as its Translate entry in a text selection). False
     * without the app.
     */
    static boolean openApp(Context context, String text) {
        try {
            context.startActivity(new android.content.Intent(android.content.Intent.ACTION_PROCESS_TEXT)
                    .setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_PROCESS_TEXT, text)
                    .putExtra(android.content.Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                    .setPackage("com.google.android.apps.translate"));
            return true;
        } catch (android.content.ActivityNotFoundException e) {
            return false;
        }
    }

    /**
     * Whether the comment reads as another language than the app's, by Android's on-device detector
     * (nothing leaves the phone). Without one (below Android 10) every comment offers it. Blocking.
     */
    static boolean isForeign(Context context, String text) {
        // Emoji, numbers, "!!!": nothing to translate, though the detector still names a language.
        if (text.codePoints().noneMatch(Character::isLetter)) {
            return false;
        }
        if (android.os.Build.VERSION.SDK_INT < 29) {
            return true;
        }
        android.view.textclassifier.TextClassificationManager manager =
                context.getSystemService(android.view.textclassifier.TextClassificationManager.class);
        if (manager == null) {
            return true;
        }
        android.view.textclassifier.TextLanguage language = manager.getTextClassifier().detectLanguage(
                new android.view.textclassifier.TextLanguage.Request.Builder(text).build());
        if (language.getLocaleHypothesisCount() == 0) {
            return false;
        }
        android.icu.util.ULocale top = language.getLocale(0);
        // new Locale(...) folds the old and new codes together ("he"/"iw", "id"/"in")
        String app = context.getResources().getConfiguration().getLocales().get(0).getLanguage();
        return language.getConfidenceScore(top) >= 0.5f && !new Locale(top.getLanguage()).getLanguage().equals(new Locale(app).getLanguage());
    }

    /** "English": the language {@link #targetLanguage} translates to, in its own UI words. */
    static String targetName(Context context) {
        Locale app = context.getResources().getConfiguration().getLocales().get(0);
        return app.getDisplayLanguage(app);
    }

    /** The app's language as Google names it ("zh-TW", not "zh"; Java's old "in" is "id"). */
    static String targetLanguage(Context context) {
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        String language = locale.getLanguage();
        if ("in".equals(language)) {
            return "id";
        }
        if ("zh".equals(language)) {
            String country = locale.getCountry();
            return "TW".equals(country) || "HK".equals(country) || "Hant".equals(locale.getScript()) ? "zh-TW" : "zh-CN";
        }
        return language;
    }
}
