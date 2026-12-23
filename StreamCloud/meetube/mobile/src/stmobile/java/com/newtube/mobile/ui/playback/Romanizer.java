package com.newtube.mobile.ui.playback;

import android.annotation.TargetApi;
import android.os.Build;

import androidx.annotation.NonNull;

import java.lang.Character.UnicodeScript;
import java.text.Normalizer;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MEETUBE(issue #587): lyric lines of another script in Latin letters, the way listeners write them
 * ("thamizh", "pyaar") rather than the way scholars do ("tamiḻ", "pyāra"). Android's own ICU (Android
 * 10 and up) turns the script into ISO 15919; the spelling rules here make that readable.
 */
final class Romanizer {
    static final boolean AVAILABLE = Build.VERSION.SDK_INT >= 29;

    /** A word of an Indian script: spelt by the rules below. The joiners only shape the glyphs. */
    private static final Pattern INDIC = Pattern.compile("[\\p{IsTamil}\\p{IsDevanagari}\\p{IsBengali}\\p{IsGujarati}"
            + "\\p{IsGurmukhi}\\p{IsTelugu}\\p{IsKannada}\\p{IsMalayalam}\\p{IsOriya}\\p{IsSinhala}&&\\p{L}\\p{M}\u0B83]+");
    private static final Pattern JOINERS = Pattern.compile("[\u200B-\u200D]");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    /** The unspoken "a" that ends a word in the northern scripts, after another vowel ("dila": dil). */
    private static final Pattern SCHWA = Pattern.compile("(?<=[aeiouāīūēō]\\P{M}{0,9}[^aeiouāīūēō])a$");
    private static final Pattern LONG_END = Pattern.compile("(?<=[aeiou].{0,30}[^aeiou])(aa|ee|oo)$");
    private static final String VOWELS = "aeiouāīūēō";
    private static final String STOPS = "kcṭtpṟ";

    private Romanizer() {
    }

    /** Each line in Latin letters, null for one that needs none (or, see {@link #readable}, gets none). */
    @NonNull
    static String[] lines(@NonNull List<String> lines) {
        String[] roman = new String[lines.size()];
        if (!AVAILABLE) {
            return roman;
        }
        boolean japanese = false;
        for (String line : lines) {
            japanese |= has(line, UnicodeScript.HIRAGANA) || has(line, UnicodeScript.KATAKANA);
        }
        for (int i = 0; i < roman.length; i++) {
            String line = lines.get(i);
            if (readable(line, japanese)) {
                String latin = line(line);
                roman[i] = latin.isEmpty() || latin.equals(line) ? null : latin;
            }
        }
        return roman;
    }

    /**
     * Whether ICU can spell {@code line} out. ponytail: not Arabic or Hebrew, which leave their vowels
     * out, nor Japanese lines with kanji, which it would read as Chinese; both need a dictionary.
     */
    private static boolean readable(String line, boolean japanese) {
        return line.codePoints().anyMatch(c -> {
            UnicodeScript script = UnicodeScript.of(c);
            return Character.isLetter(c) && script != UnicodeScript.LATIN && script != UnicodeScript.COMMON;
        }) && !has(line, UnicodeScript.ARABIC) && !has(line, UnicodeScript.HEBREW)
                && !(japanese && has(line, UnicodeScript.HAN));
    }

    private static boolean has(String line, UnicodeScript script) {
        return line.codePoints().anyMatch(c -> UnicodeScript.of(c) == script);
    }

    @TargetApi(29)
    private static String line(String line) {
        Matcher words = INDIC.matcher(JOINERS.matcher(line).replaceAll(""));
        StringBuffer out = new StringBuffer();
        while (words.find()) {
            String word = words.group();
            words.appendReplacement(out, Matcher.quoteReplacement(
                    spell(Icu.TO_ISO.transliterate(word), UnicodeScript.of(word.codePointAt(0)))));
        }
        words.appendTail(out);
        String latin = Icu.TO_ASCII.transliterate(out.toString()).trim();
        if (has(line, UnicodeScript.HANGUL)) {
            latin = latin.replaceAll("(?<=[aeiou])l(?=[aeiou])", "r"); // saranghae
        }
        return latin.replaceAll("\\bYA\\b", "Ya"); // a lone capital Я comes out as two
    }

    /** An ISO 15919 word as it is usually typed. */
    static String spell(String iso, UnicodeScript script) {
        String word = Normalizer.normalize(iso, Normalizer.Form.NFC).replace("'", ""); // am'mā
        boolean south = script != UnicodeScript.DEVANAGARI && script != UnicodeScript.BENGALI
                && script != UnicodeScript.GUJARATI && script != UnicodeScript.GURMUKHI;
        if (script == UnicodeScript.TAMIL) {
            word = tamil(word);
        } else {
            if (!south) {
                word = SCHWA.matcher(word).replaceFirst("");
            }
            word = word.replace("cc", "cC").replace("c", "ch").replace("C", "ch").replace("chch", "cch");
        }
        word = word.replace("ā", "aa").replace("ī", "ee").replace("ū", "oo")
                .replace("ś", "sh").replace("ṣ", "sh").replace("ḻ", "zh").replace("r\u0325", "ri")
                .replaceAll(south ? "[ṁṃ](?=[pb]|$)" : "[ṁṃ](?=[pb])", "m").replaceAll("[ṁṃ]|m\u0310", "n")
                .replace("ññ", "nny").replace("ñj", "nj").replace("ñ", "ny");
        word = MARKS.matcher(Normalizer.normalize(word, Normalizer.Form.NFD)).replaceAll("");
        Matcher end = LONG_END.matcher(word);
        return end.find() ? word.substring(0, end.start()) + (end.group().equals("aa") ? "a"
                : end.group().equals("ee") ? "i" : "u") : word;
    }

    /**
     * Tamil writes k and g, ch and s, t and d, p and b with one letter each and lets its place in the
     * word say which: hard when doubled, at the start or next to another hard one, soft before a vowel
     * anywhere else.
     */
    private static String tamil(String word) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            char before = i > 0 ? word.charAt(i - 1) : ' ';
            char after = i + 1 < word.length() ? word.charAt(i + 1) : ' ';
            int stop = STOPS.indexOf(c);
            if (stop >= 0 && after == c) {
                out.append(new String[] {"kk", "ch", "tt", "th", "pp", "tr"}[stop]);
                i++;
            } else if (c == 'ḥ') { // the aytham: f with a p
                out.append(after == 'p' ? "f" : "k");
                i += after == 'p' ? 1 : 0;
            } else if (stop >= 0) {
                boolean nasal = "ṅñṇnmṉ".indexOf(before) >= 0;
                boolean soft = i > 0 && STOPS.indexOf(before) < 0 && VOWELS.indexOf(after) >= 0;
                out.append(soft ? new String[] {"g", nasal ? "j" : "s", "d", "dh", "b", nasal ? "dr" : "r"}[stop]
                        : new String[] {"k", i > 0 ? "ch" : "s", "t", "th", "p", "r"}[stop]);
            } else if (c == 'ṅ' && after != 'k') {
                out.append("ng");
            } else {
                out.append(c == 'ñ' && after == 'c' ? 'n' : c);
            }
        }
        return out.toString();
    }

    /** Built on the first line that needs them, off the Latin-only songs' way. */
    @TargetApi(29)
    private static final class Icu {
        static final android.icu.text.Transliterator TO_ISO = android.icu.text.Transliterator.getInstance("Any-Latin");
        static final android.icu.text.Transliterator TO_ASCII = ascii();

        /** Russian letters by the English-looking table ("lyublyu", not "lublu"), where the phone has it. */
        private static android.icu.text.Transliterator ascii() {
            try {
                return android.icu.text.Transliterator.getInstance("Russian-Latin/BGN; Any-Latin; Latin-ASCII");
            } catch (IllegalArgumentException e) {
                return android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII");
            }
        }
    }
}
