package com.newtube.mobile.ui.common;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.database.Cursor;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.graphics.text.PositionedGlyphs;
import android.graphics.text.TextRunShaper;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Log;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.res.ResourcesCompat;

import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.util.Map;

/**
 * MEETUBE(font): Settings > Customization > Font, for all of MeeTube and MeeTune. The pick is a
 * theme overlay (ThemeOverlay.MeeTube.Font.*) on every screen: text with no family of its own takes
 * its android:fontFamily, and styles and layouts that want medium or black text name
 * ?attr/appFontMedium / ?attr/appFontBlack. Text set or drawn in code asks {@link #regular},
 * {@link #medium} or {@link #bold}. Android 7 keeps the system font: its TextView can't read a font
 * resource from a theme.
 *
 * {@link #CUSTOM} is a TTF/OTF the user picks ({@link Picker}), copied to the files dir. A file
 * can't be a font resource, so it goes into Typeface's family map as {@value #FAMILY} and the
 * theme names that family as a string, the way the base theme names sans-serif.
 *
 * <p>Emoji (issue #486, Android 12+): an emoji font file the user picks, iPhone's for one. Each of
 * the text font's three families is rebuilt as that font, then the emoji file, then Android's own
 * fallbacks, registered as {@value #EMOJI_FAMILY}, and ThemeOverlay.MeeTube.Font.Emoji names them.
 * Text keeps its font because a family's first font wins every character it has.
 */
public final class AppFont {
    public static final String SYSTEM = "system";
    public static final String CUSTOM = "custom";

    /** The fonts that come with the app: each one's saved id, name and theme overlay. */
    public static final String[] IDS = {"google_sans", "minecraft", "vazirmatn", "atkinson", "fraunces",
            "geist_mono", "manrope", "nunito", "opendyslexic", "outfit", "plus_jakarta_sans", "urbanist"};
    public static final String[] NAMES = {"Google Sans", "Minecraft", "Vazirmatn", "Atkinson Hyperlegible", "Fraunces",
            "Geist Mono", "Manrope", "Nunito", "OpenDyslexic", "Outfit", "Plus Jakarta Sans", "Urbanist"};
    private static final int[] FONTS = {R.font.app_google_sans, R.font.app_minecraft, R.font.app_vazirmatn, R.font.app_atkinson,
            R.font.app_fraunces, R.font.app_geist_mono, R.font.app_manrope, R.font.app_nunito,
            R.font.app_opendyslexic, R.font.app_outfit, R.font.app_plus_jakarta_sans, R.font.app_urbanist};
    private static final int[] OVERLAYS = {R.style.ThemeOverlay_MeeTube_Font_GoogleSans,
            R.style.ThemeOverlay_MeeTube_Font_Minecraft, R.style.ThemeOverlay_MeeTube_Font_Vazirmatn,
            R.style.ThemeOverlay_MeeTube_Font_Atkinson,
            R.style.ThemeOverlay_MeeTube_Font_Fraunces,
            R.style.ThemeOverlay_MeeTube_Font_GeistMono,
            R.style.ThemeOverlay_MeeTube_Font_Manrope,
            R.style.ThemeOverlay_MeeTube_Font_Nunito,
            R.style.ThemeOverlay_MeeTube_Font_OpenDyslexic,
            R.style.ThemeOverlay_MeeTube_Font_Outfit,
            R.style.ThemeOverlay_MeeTube_Font_PlusJakartaSans,
            R.style.ThemeOverlay_MeeTube_Font_Urbanist};

    private static final String TAG = "AppFont";
    private static final String PREFS = "meetube_font";
    private static final String FAMILY = "meetube-custom";
    private static final long MAX_BYTES = 30L * 1024 * 1024; // CJK fonts run 15-20 MB
    /** iPhone emoji files made for Android run 20-50 MB. */
    private static final long MAX_EMOJI_BYTES = 80L * 1024 * 1024;
    public static final String EMOJI_FILE = "file";
    private static final String EMOJI_FAMILY = "meetube-emoji";
    private static final String EXTRA_EMOJI = "emoji";
    @Nullable private static Typeface sCustom;
    /** The names a Motorola lets through as they are ({@link #publish}); the Spare overlays name them. */
    private static final String[] SPARE = {"Inter-Thin", "NotoSansSC"};
    private static boolean sEmojiTried;
    private static int sEmojiPhoneFont;
    @Nullable private static Typeface[] sEmoji; // regular, medium, black
    private static boolean sAppRenamed;

    private AppFont() {
    }

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 26;
    }

    public static String current(Context context) {
        String font = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("font", SYSTEM);
        // A font no longer offered (SF Pro Display), or a font file that's gone, reads as System default.
        return java.util.Arrays.asList(IDS).contains(font) || CUSTOM.equals(font) && file(context).exists() ? font : SYSTEM;
    }

    /** {@link #CUSTOM} opens the file picker, which sets it once a file reads as a font. */
    public static void set(Context context, String font) {
        if (CUSTOM.equals(font)) {
            context.startActivity(new Intent(context, Picker.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString("font", font).apply();
    }

    /** {@code name} written in {@code font} itself, for the font pickers; loaded when first drawn. */
    public static CharSequence preview(Context context, String font, CharSequence name) {
        int bundled = java.util.Arrays.asList(IDS).indexOf(font);
        SpannableString text = new SpannableString(name);
        text.setSpan(new MetricAffectingSpan() {
            private Typeface mFont;

            @Override
            public void updateMeasureState(@NonNull TextPaint paint) {
                if (mFont == null) {
                    try {
                        mFont = bundled >= 0 ? ResourcesCompat.getFont(context, FONTS[bundled])
                                : CUSTOM.equals(font) && file(context).exists() ? load(file(context)) : null;
                    } catch (Resources.NotFoundException ignored) {
                        // the system's, below
                    }
                    if (mFont == null) {
                        mFont = Typeface.create("sans-serif", Typeface.NORMAL);
                    }
                }
                paint.setTypeface(mFont);
            }

            @Override
            public void updateDrawState(TextPaint paint) {
                updateMeasureState(paint);
            }
        }, 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /** The picked file's name, or null when there is none. */
    @Nullable
    public static String customName(Context context) {
        return file(context).exists() ? context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("custom_name", null) : null;
    }

    private static File file(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), "custom_font");
    }

    public static boolean isEmojiSupported() {
        return Build.VERSION.SDK_INT >= 31; // TextRunShaper, which finds the text font's own file
    }

    /** {@link #SYSTEM} or {@link #EMOJI_FILE}. */
    public static String currentEmoji(Context context) {
        String emoji = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("emoji", SYSTEM);
        return EMOJI_FILE.equals(emoji) && emojiFile(context).exists() ? EMOJI_FILE : SYSTEM;
    }

    /** {@link #EMOJI_FILE} opens the file picker, which sets it once the file draws an emoji. */
    public static void setEmoji(Context context, String emoji) {
        if (EMOJI_FILE.equals(emoji)) {
            context.startActivity(new Intent(context, Picker.class).putExtra(EXTRA_EMOJI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString("emoji", emoji).apply();
    }

    @Nullable
    public static String emojiName(Context context) {
        return emojiFile(context).exists() ? context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("emoji_name", null) : null;
    }

    private static File emojiFile(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), "custom_emoji");
    }

    /** True when {@code file} is a font that draws 😀 itself. */
    @RequiresApi(31)
    static boolean drawsEmoji(File file) {
        try {
            Typeface emoji = new Typeface.CustomFallbackBuilder(
                    new FontFamily.Builder(new Font.Builder(file).build()).build()).build();
            Font drawn = fontOf(emoji, "\uD83D\uDE00");
            return drawn != null && drawn.getFile() != null
                    && drawn.getFile().getAbsolutePath().equals(file.getAbsolutePath());
        } catch (Exception e) {
            return false;
        }
    }

    /** The font Android draws {@code text}'s first character with in {@code typeface}. */
    @Nullable
    @RequiresApi(31)
    private static Font fontOf(Typeface typeface, String text) {
        Paint paint = new Paint();
        paint.setTypeface(typeface);
        PositionedGlyphs glyphs = TextRunShaper.shapeTextRun(text, 0, text.length(), 0, text.length(),
                0f, 0f, false, paint);
        return glyphs.glyphCount() > 0 ? glyphs.getFont(0) : null;
    }

    /** {@code text}'s own font, then the emoji file, then Android's fallbacks. */
    @RequiresApi(31)
    private static Typeface withEmoji(Typeface text, FontFamily emoji) {
        Font upright = fontOf(text, "a");
        Font bold = fontOf(Typeface.create(text, Typeface.BOLD), "a");
        if (upright == null) {
            throw new IllegalStateException("no font for text");
        }
        FontFamily.Builder family = new FontFamily.Builder(upright);
        if (bold != null && bold.getStyle().getWeight() != upright.getStyle().getWeight()) {
            family.addFont(bold); // a font with a real bold keeps it; one without gets synthetic bold
        }
        return new Typeface.CustomFallbackBuilder(family.build()).addCustomFallback(emoji)
                .setSystemFallback("sans-serif").setStyle(upright.getStyle()).build();
    }

    /**
     * Builds the three families with the emoji file and returns the overlay that names them, 0 when that
     * can't be done. Once per process, and again when the phone's own font changed under it.
     */
    @RequiresApi(31)
    private static int emojiOverlay(Context context, Resources.Theme theme) {
        int phoneFont = Typeface.create("sans-serif", Typeface.NORMAL).hashCode();
        if (!sEmojiTried || phoneFont != sEmojiPhoneFont) {
            sEmojiTried = true;
            sEmojiPhoneFont = phoneFont;
            try {
                FontFamily emoji = new FontFamily.Builder(new Font.Builder(emojiFile(context)).build()).build();
                sEmoji = new Typeface[]{
                        withEmoji(resolve(context, theme, R.attr.appFontRegular, "sans-serif"), emoji),
                        withEmoji(resolve(context, theme, R.attr.appFontMedium, "sans-serif-medium"), emoji),
                        withEmoji(resolve(context, theme, R.attr.appFontBlack, "sans-serif-black"), emoji)};
            } catch (Exception e) {
                Log.w(TAG, "emoji font not built", e);
            }
        }
        // Two spare names for three fonts: medium is the one most text uses, so black does without.
        return sEmoji == null ? 0 : publish(EMOJI_FAMILY, sEmoji[0], sEmoji[1], sEmoji[2], sEmoji[1],
                R.style.ThemeOverlay_MeeTube_Font_Emoji, R.style.ThemeOverlay_MeeTube_Font_Emoji_Spare);
    }

    /**
     * Puts our fonts in Typeface's map and returns the overlay that names them, 0 when no name works:
     * the font picked in Settings then still shows. Issue #614: a Motorola with its own font (Rookery,
     * the default on new ones) gives that font for every family name an app asks for, from right after
     * Application.onCreate on, all but the {@link #SPARE} two. So there ours go under those.
     */
    private static int publish(String family, Typeface regular, Typeface medium, Typeface black, Typeface spare,
                               int overlay, int spareOverlay) {
        try {
            Map<String, Typeface> map = fontMap();
            map.put(family, regular);
            map.put(family + "-medium", medium);
            map.put(family + "-black", black);
            if (!isSwapped(family)) {
                return overlay;
            }
            map.put(SPARE[0], regular);
            map.put(SPARE[1], spare);
            if (!isSwapped(SPARE[0]) && !isSwapped(SPARE[1])) {
                return spareOverlay;
            }
            Log.w(TAG, family + ": this phone gives its own font for every name");
        } catch (Exception e) {
            Log.w(TAG, family + " not registered", e);
        }
        return 0;
    }

    /** True when asking for {@code family} gives what an unknown name gives. */
    private static boolean isSwapped(String family) {
        return Typeface.create(family, Typeface.NORMAL).equals(Typeface.create("meetube-none", Typeface.NORMAL));
    }

    /** Android's own {@code family} (serif, cursive), also on a Motorola that swaps it ({@link #publish}). */
    public static Typeface system(String family, int style) {
        if (isSwapped(family)) {
            try {
                // Motorola writes over these two in the map; their aliases keep the real font.
                Typeface font = fontMap().get("serif".equals(family) ? "georgia"
                        : "monospace".equals(family) ? "monaco" : family);
                if (font != null) {
                    return Typeface.create(font, style);
                }
            } catch (Exception ignored) {
                // what Android gives, below
            }
        }
        return Typeface.create(family, style);
    }

    /**
     * ponytail: hidden API (unsupported list, allowed today); if an Android release blocks it, themed
     * text keeps the system font and only text set in code takes the file.
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Typeface> fontMap() throws ReflectiveOperationException {
        Field field = Typeface.class.getDeclaredField("sSystemFontMap");
        field.setAccessible(true);
        return (Map<String, Typeface>) field.get(null);
    }

    /** The font in {@code file}, or null. #419: Typeface.Builder is Android 8+, createFromFile does it before. */
    @Nullable
    static Typeface load(File file) {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            return new Typeface.Builder(file).build();
        }
        try {
            return Typeface.createFromFile(file);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Loads the file once per process and returns the overlay that names it, 0 when that can't be done. */
    private static int customOverlay(Context context) {
        if (sCustom == null) {
            sCustom = load(file(context));
            if (sCustom == null) {
                return 0;
            }
        }
        Typeface black = Typeface.create(sCustom, Typeface.BOLD);
        return publish(FAMILY, sCustom, sCustom, black, black,
                R.style.ThemeOverlay_MeeTube_Font_Custom, R.style.ThemeOverlay_MeeTube_Font_Custom_Spare);
    }

    public static void applyTo(Context context, Resources.Theme theme) {
        if (!isSupported()) {
            return;
        }
        String font = current(context);
        int bundled = java.util.Arrays.asList(IDS).indexOf(font);
        int overlay = bundled >= 0 ? OVERLAYS[bundled] : CUSTOM.equals(font) ? customOverlay(context) : 0;
        if (overlay != 0) {
            theme.applyStyle(overlay, true);
        }
        if (isEmojiSupported() && EMOJI_FILE.equals(currentEmoji(context))) {
            int emoji = emojiOverlay(context, theme);
            if (emoji != 0) {
                theme.applyStyle(emoji, true);
                overlay = emoji;
            }
        }
        // The app's own theme was set before the phone swapped the names; views built on it need these too.
        if (!sAppRenamed && (overlay == R.style.ThemeOverlay_MeeTube_Font_Custom_Spare
                || overlay == R.style.ThemeOverlay_MeeTube_Font_Emoji_Spare)) {
            sAppRenamed = true;
            context.getApplicationContext().getTheme().applyStyle(overlay, true);
        }
    }

    public static Typeface regular(Context context) {
        return resolve(context, R.attr.appFontRegular, "sans-serif");
    }

    public static Typeface medium(Context context) {
        return resolve(context, R.attr.appFontMedium, "sans-serif-medium");
    }

    public static Typeface bold(Context context) {
        return Typeface.create(regular(context), Typeface.BOLD);
    }

    private static Typeface resolve(Context context, int attr, String system) {
        return resolve(context, context.getTheme(), attr, system);
    }

    private static Typeface resolve(Context context, Resources.Theme theme, int attr, String system) {
        TypedValue value = new TypedValue();
        // A font resource resolves to its file path with a resource id; a family name to a bare string.
        if (isSupported() && theme.resolveAttribute(attr, value, true)) {
            if (value.resourceId != 0) {
                try {
                    Typeface font = ResourcesCompat.getFont(context, value.resourceId);
                    if (font != null) {
                        return font;
                    }
                } catch (Resources.NotFoundException ignored) {
                    // fall through to the system family
                }
            } else if (value.string != null) {
                system = value.string.toString();
            }
        }
        return Typeface.create(system, Typeface.NORMAL);
    }

    /**
     * The invisible host for the system file picker (like SeekThumb): copies the pick, keeps it only
     * if Android reads it as a font, then offers the restart.
     */
    public static final class Picker extends LocalizedPickerActivity {
        private static final int REQUEST_FONT = 1;

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            if (savedInstanceState != null) {
                return; // the picker is already up
            }
            // Any type: file managers label fonts font/ttf, application/x-font-ttf or octet-stream.
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try {
                startActivityForResult(pick, REQUEST_FONT);
            } catch (ActivityNotFoundException e) {
                finish();
            }
        }

        @Override
        protected void onActivityResult(int requestCode, int resultCode, Intent data) {
            super.onActivityResult(requestCode, resultCode, data);
            Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
            boolean emoji = getIntent().getBooleanExtra(EXTRA_EMOJI, false);
            if (uri != null) {
                if (emoji ? copyEmoji(uri) : copy(uri)) {
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putString(emoji ? "emoji" : "font", emoji ? EMOJI_FILE : CUSTOM)
                            .putString(emoji ? "emoji_name" : "custom_name", name(uri)).apply();
                    Context app = getApplicationContext();
                    MobileSnackbar.show(this, getString(R.string.mobile_settings_restart_needed),
                            getString(R.string.mobile_settings_restart), () -> Utils.restartTheApp(app));
                } else {
                    MobileSnackbar.show(this, emoji ? R.string.mobile_settings_emoji_file_failed
                            : R.string.mobile_settings_font_file_failed);
                }
            }
            finish();
        }

        /** The pick replaces the current file only when it reads as a font; a bad pick keeps the old. */
        private boolean copy(Uri uri) {
            File tmp = new File(getFilesDir(), "custom_font.tmp");
            boolean ok = copyTo(uri, tmp, MAX_BYTES) && load(tmp) != null && tmp.renameTo(file(this));
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return ok;
        }

        /** The same for an emoji font: kept only when it draws an emoji itself. */
        private boolean copyEmoji(Uri uri) {
            File tmp = new File(getFilesDir(), "custom_emoji.tmp");
            boolean ok = isEmojiSupported() && copyTo(uri, tmp, MAX_EMOJI_BYTES) && drawsEmoji(tmp)
                    && tmp.renameTo(emojiFile(this));
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return ok;
        }

        private boolean copyTo(Uri uri, File tmp, long max) {
            long total = 0;
            try (InputStream in = getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while (in != null && (n = in.read(buf)) > 0 && (total += n) <= max) {
                    out.write(buf, 0, n);
                }
            } catch (Exception e) {
                total = -1;
            }
            return total > 0 && total <= max;
        }

        @Nullable
        private String name(Uri uri) {
            try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst() && c.getString(0) != null) {
                    return c.getString(0).replaceFirst("\\.[^.]+$", ""); // "Inter.ttf" -> "Inter"
                }
            } catch (Exception ignored) {
                // no name: the option keeps its own label
            }
            return null;
        }
    }
}
