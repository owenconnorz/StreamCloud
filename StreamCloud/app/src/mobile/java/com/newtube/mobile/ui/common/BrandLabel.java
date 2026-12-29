package com.newtube.mobile.ui.common;

import android.content.Context;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.function.Consumer;

/**
 * MEETUBE(app label): the name in the top-left brand pill, MeeTube's or MeeTune's, picked by the
 * user (Customization). Up to {@link #MAX} characters; saved empty, the app's own name comes back.
 */
public final class BrandLabel {
    public static final int MAX = 15;

    private BrandLabel() {
    }

    /** The saved label, or {@code fallback} when none is set. */
    public static String or(String saved, String fallback) {
        return saved == null || saved.trim().isEmpty() ? fallback : saved.trim();
    }

    /** Shows the rename dialog (returned so a settings page can track it); {@code onSet} gets the trimmed text, empty to restore {@code fallback}. */
    public static AlertDialog ask(@NonNull Context context, String current, String fallback, @NonNull Consumer<String> onSet) {
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(MAX)});
        input.setHint(fallback);
        input.setText(current);
        input.setSelection(input.getText().length());
        FrameLayout frame = new FrameLayout(context);
        int pad = Math.round(24 * context.getResources().getDisplayMetrics().density);
        frame.setPadding(pad, pad / 3, pad, 0);
        frame.addView(input);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_settings_brand_label)
                .setMessage(context.getString(R.string.mobile_settings_brand_label_body, MAX))
                .setView(frame)
                .setPositiveButton(android.R.string.ok, (d, w) -> onSet.accept(input.getText().toString().trim()))
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.mobile_settings_brand_label_reset, (d, w) -> onSet.accept(""))
                .create();
        dialog.setOnShowListener(d -> {
            input.requestFocus();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            }
        });
        dialog.show();
        return dialog;
    }

    /**
     * Puts {@code text} in the brand pill at 15sp, smaller the longer it runs past 10 characters
     * (12sp at {@link #MAX}), so a long name fits the pill instead of being cut.
     */
    public static void fit(android.widget.TextView view, CharSequence text) {
        fit(view, text, null);
    }

    /** {@link #fit}, in the font style picked for {@code app} ("meetube" or "meetune"; null: as laid out). */
    public static void fit(android.widget.TextView view, CharSequence text, @androidx.annotation.Nullable String app) {
        if (view.getTag(R.id.mobile_title_bar) == null) {
            view.setTag(R.id.mobile_title_bar, view.getTypeface() != null ? view.getTypeface() : android.graphics.Typeface.DEFAULT);
        }
        if (view.getTag(R.id.streamcloud_music_brand_name) == null) {
            view.setTag(R.id.streamcloud_music_brand_name, view.getTextColors());
        }
        android.content.res.ColorStateList ink = (android.content.res.ColorStateList) view.getTag(R.id.streamcloud_music_brand_name);
        int opacity = app != null ? OPACITY[opacity(view.getContext(), app)] : 100;
        view.setTextColor(opacity == 100 ? ink : ink.withAlpha(Math.round(255 * opacity / 100f)));
        int font = app != null ? font(view.getContext(), app) : 0;
        view.setTypeface(font == 0 ? (android.graphics.Typeface) view.getTag(R.id.mobile_title_bar)
                : AppFont.system(FAMILIES[font], STYLES[font]));
        view.setText(text);
        int over = Math.max(0, Math.min(MAX, text.length()) - 10);
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f - over * 0.6f);
    }

    // The name's font styles: the app's own font first, then the phone's built-in families.
    private static final String[] FAMILIES = {null, "sans-serif", "sans-serif-black", "sans-serif-thin",
            "sans-serif-condensed", "serif", "serif", "monospace", "cursive", "casual", "sans-serif-smallcaps"};
    private static final int[] STYLES = {0, android.graphics.Typeface.BOLD, 0, 0, android.graphics.Typeface.BOLD, 0,
            android.graphics.Typeface.ITALIC, 0, 0, 0, 0};
    private static final int[] NAMES = {R.string.mobile_settings_brand_font_default, R.string.mobile_settings_brand_font_bold,
            R.string.mobile_settings_brand_font_heavy, R.string.mobile_settings_brand_font_thin,
            R.string.mobile_settings_brand_font_condensed, R.string.mobile_settings_brand_font_serif,
            R.string.mobile_settings_brand_font_italic, R.string.mobile_settings_brand_font_mono,
            R.string.mobile_settings_brand_font_script, R.string.mobile_settings_brand_font_casual,
            R.string.mobile_settings_brand_font_caps};

    private static android.content.SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("meetube_ui", Context.MODE_PRIVATE);
    }

    public static int font(Context context, String app) {
        android.content.SharedPreferences prefs = prefs(context);
        migrateMusicStyle(prefs, "brand_font_", app);
        int font = prefs.getInt("brand_font_" + app, 0);
        return font >= 0 && font < FAMILIES.length ? font : 0;
    }

    private static void migrateMusicStyle(android.content.SharedPreferences prefs, String keyPrefix, String app) {
        if (!"streamcloud_music".equals(app)) return;
        String current = keyPrefix + app;
        String legacy = keyPrefix + "meetune";
        if (!prefs.contains(current) && prefs.contains(legacy)) {
            prefs.edit().putInt(current, prefs.getInt(legacy, 0)).apply();
        }
    }

    /** The picked style's name, for the row's summary. */
    public static String fontName(Context context, String app) {
        return context.getString(NAMES[font(context, app)]);
    }

    /** The style picker: each choice written in its own font. {@code onSet} runs after a pick is saved. */
    public static AlertDialog askFont(@NonNull Context context, String app, @NonNull Runnable onSet) {
        CharSequence[] items = new CharSequence[FAMILIES.length];
        for (int i = 0; i < items.length; i++) {
            android.text.SpannableString item = new android.text.SpannableString(context.getString(NAMES[i]));
            if (FAMILIES[i] != null) {
                item.setSpan(android.os.Build.VERSION.SDK_INT >= 28
                        ? new android.text.style.TypefaceSpan(AppFont.system(FAMILIES[i], 0))
                        : new android.text.style.TypefaceSpan(FAMILIES[i]), 0, item.length(), 0);
            }
            if (STYLES[i] != 0) {
                item.setSpan(new android.text.style.StyleSpan(STYLES[i]), 0, item.length(), 0);
            }
            items[i] = item;
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(context, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_settings_brand_font)
                .setSingleChoiceItems(items, font(context, app), (d, which) -> {
                    prefs(context).edit().putInt("brand_font_" + app, which).apply();
                    d.dismiss();
                    onSet.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.show();
        return dialog;
    }

    // The name's opacity, in percent: solid, then thinner, down to a glassy hint.
    private static final int[] OPACITY = {100, 85, 70, 55, 40};

    public static int opacity(Context context, String app) {
        android.content.SharedPreferences prefs = prefs(context);
        migrateMusicStyle(prefs, "brand_opacity_", app);
        int at = prefs.getInt("brand_opacity_" + app, 0);
        return at >= 0 && at < OPACITY.length ? at : 0;
    }

    public static String opacityName(Context context, String app) {
        return OPACITY[opacity(context, app)] + "%";
    }

    /** The opacity picker. {@code onSet} runs after a pick is saved. */
    public static AlertDialog askOpacity(@NonNull Context context, String app, @NonNull Runnable onSet) {
        CharSequence[] items = new CharSequence[OPACITY.length];
        for (int i = 0; i < items.length; i++) {
            items[i] = OPACITY[i] + "%";
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(context, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_settings_brand_opacity)
                .setSingleChoiceItems(items, opacity(context, app), (d, which) -> {
                    prefs(context).edit().putInt("brand_opacity_" + app, which).apply();
                    d.dismiss();
                    onSet.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.show();
        return dialog;
    }

    /**
     * Settings' live look at the top-left pill: {@code icon} and {@code name} in the picked style,
     * size and opacity, centred on its own row. The page rebuilds on a change, so it's always current.
     */
    public static android.view.View preview(Context context, String app, String name, int icon) {
        float dp = context.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout pill = new android.widget.LinearLayout(context);
        pill.setGravity(android.view.Gravity.CENTER_VERTICAL);
        pill.setPadding(Math.round(14 * dp), 0, Math.round(16 * dp), 0);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(22 * dp);
        bg.setColor(androidx.core.content.ContextCompat.getColor(context, R.color.mobile_color_card));
        bg.setStroke(Math.round(dp), androidx.core.content.ContextCompat.getColor(context, R.color.mobile_color_divider));
        pill.setBackground(bg);
        android.widget.ImageView mark = new android.widget.ImageView(context);
        mark.setImageResource(icon);
        android.widget.LinearLayout.LayoutParams markLp = new android.widget.LinearLayout.LayoutParams(
                Math.round(24 * dp), Math.round(24 * dp));
        markLp.setMarginEnd(Math.round(8 * dp));
        pill.addView(mark, markLp);
        android.widget.TextView text = new android.widget.TextView(context);
        text.setMaxLines(1);
        text.setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.mobile_color_on_surface));
        android.util.TypedValue font = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(R.attr.appFontMedium, font, true) && font.resourceId != 0) {
            try {
                text.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(context, font.resourceId));
            } catch (RuntimeException ignored) {
                // a font that won't load: the system's
            }
        }
        fit(text, name, app);
        pill.addView(text);
        android.widget.FrameLayout row = new android.widget.FrameLayout(context);
        row.setPadding(0, Math.round(12 * dp), 0, Math.round(12 * dp));
        row.addView(pill, new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                Math.round(44 * dp), android.view.Gravity.CENTER));
        row.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return row;
    }

    /** The row's summary: the label now, and that a tap renames it. */
    public static String summary(Context context, String label) {
        return context.getString(R.string.mobile_settings_brand_label_summary, label, MAX);
    }
}
