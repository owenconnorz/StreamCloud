package com.newtube.mobile.ui.settings;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.slider.Slider;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.HomeEffect;
import com.newtube.mobile.ui.common.Motion;

import java.util.Locale;

/**
 * MEETUBE(customize): Customization's pickers drawn on the page instead of behind a sheet: a choice
 * becomes a strip of tiles, each a little picture of what it does (a phone in that theme, Home as a
 * feed or as rows, the app icon itself), and a tap picks it with a bounce. Interface size is a
 * slider with a live preview. The row keeps its choice's title and options, so search still finds
 * it and glows it.
 */
public final class Tiles {
    // What a tile's picture shows.
    static final int THEME_SYSTEM = 0;
    static final int THEME_LIGHT = 1;
    static final int THEME_DARK = 2;
    static final int FEED = 3;
    static final int SHELVES = 4;
    static final int LIST = 5;
    static final int GRID = 6;
    static final int THUMB_DEFAULT = 7;
    static final int THUMB_START = 8;
    static final int THUMB_MIDDLE = 9;
    static final int THUMB_END = 10;
    /** The option's own icon (the app icon picker). */
    static final int ICON = 11;
    /** The option's own loader, spinning on a dark stage (white loaders vanish on a light card). */
    static final int LOADER = 12;
    static final int WATCH_COMPACT = 13;
    static final int WATCH_CLASSIC = 14;
    /** Search's round button in that corner, the bar slid away. */
    static final int FAB_RIGHT = 15;
    static final int FAB_LEFT = 16;
    // The bottom bar with its lit tab's glow.
    static final int GLOW_WHITE = 17;
    static final int GLOW_TABS = 18;
    static final int GLOW_ACCENT = 19;
    static final int GLOW_OFF = 20;
    // A switch's picture (toggle): what it turns on.
    static final int FX_WATCHED = 21;
    static final int FX_REFRESH = 22;
    static final int FX_SHORTS = 23;
    static final int FX_GLASS = 24;
    static final int FX_FROST = 25;
    static final int FX_MOTION = 26;
    static final int FX_PROGRESS = 27;
    static final int FX_SEARCH = 28;
    static final int FX_TYPING = 29;
    static final int FX_LABELS = 30;
    static final int FX_TOP_BAR = 31;
    // The player's buttons over a video (FX_FROST: frosted discs).
    static final int BUTTONS_SEE_THROUGH = 32;
    static final int BUTTONS_MINIMAL = 33;
    /** The top bar's brand pill: the icon, then the app's name. */
    static final int FX_BRAND_NAME = 34;
    // MEETUBE(issue #188): the mini player types, and the chip styles.
    static final int MINI_DEFAULT = 35;
    static final int MINI_MINIMAL = 36;
    static final int MINI_MINIMAL2 = 37;
    static final int MINI_OFF = 38;
    static final int MINI_PILL = 77; // MEETUBE(issue #543)
    static final int CHIPS_SEGMENT = 39;
    static final int CHIPS_PILLS = 40;
    static final int FX_BADGES = 41;
    static final int FX_SEEK_PILL = 42;
    static final int FX_SEEK_LINE = 43;
    static final int SEEK_DOT = 44;
    public static final int SEEK_PICTURE = 45;
    static final int FX_HEATMAP = 46;
    // The You page's top: its corner light in the accent, or in shifting colours.
    static final int YOU_GLOW_ACCENT = 47;
    static final int YOU_GLOW_RGB = 48;
    // MEETUBE(youtube mode): a screen with a square-cornered video and the bar docked flat at its foot.
    static final int YOUTUBE_MODE = 49;
    /** MEETUBE(launch): the option's own launch animation on the app's background; plays on show and on a tap. */
    static final int SPLASH = 50;
    // StreamCloud Music customization switches use the same setting-row style.
    public static final int MT_MINI_LIKE = 51;
    public static final int MT_COVER_GLOW = 52;
    public static final int MT_BEST_PART = 53;
    public static final int MT_COMMENTS = 54;
    public static final int MT_SPEED_DIAL = 55;
    public static final int MT_HIGH_REFRESH = 56;
    public static final int MT_VOLUME = 57;
    public static final int MT_FORMAT = 58;
    /** The player's bottom row, button {@code MT_BUTTON_MODE + i} lit: mode, lyrics, cast, queue, comments. */
    public static final int MT_BUTTON_MODE = 59;
    public static final int MT_BUTTON_COMMENTS = 63;
    // Sheet style: a video with a sheet over its lower half - frosted, solid, or misty and grainy.
    static final int SHEET_GLASS = 64;
    static final int SHEET_AMOLED = 65;
    static final int SHEET_MIST = 66;
    /** The seek bar tapped ahead of the dot: a ripple where the finger lands and a buzz either side. */
    static final int FX_SEEK_TAP = 67;
    // MEETUBE(issue #409): a phone buzzing, one to three waves a side for Light, Medium, Strong.
    static final int HAPTIC_LIGHT = 68;
    static final int HAPTIC_MEDIUM = 69;
    static final int HAPTIC_STRONG = 70;
    /** MeeTune's "Lyrics available" pill, its X to close it. */
    public static final int MT_LYRICS_HINT = 71;
    /** MeeTune's sung line over the song bar (issue #590). */
    public static final int MT_LYRICS_LINE = 80;
    /** MEETUBE(issue #471): Home effect, Off then each effect in HomeEffect's order. */
    static final int FX_HOME_OFF = 73;
    static final int FX_HOME_SNOW = 74;
    static final int FX_HOME_SAKURA = 75;
    static final int FX_HOME_STARS = 76;
    /** The ring and number on a channel with new videos: the accent, or Google's colours. */
    static final int NEW_RING_ACCENT = 78;
    static final int NEW_RING_RAINBOW = 79;
    // MeeTube's own pictures MeeTune's same switches show.
    public static final int SEARCH_GLOW = FX_SEARCH;
    public static final int TYPING_GLOW = FX_TYPING;
    public static final int BRAND_NAME = FX_BRAND_NAME;

    private static final float OFF_ALPHA = 0.55f;

    private Tiles() {
    }

    /**
     * {@code toggle} (a switch row) with a picture of what it does in front, in colour when on
     * and greyed out when off. A tap flips it in place, without rebuilding the page.
     */
    static SettingsRow toggle(@NonNull SettingsRow toggle, int picture) {
        SettingsRow row = toggle.asCustom();
        row.custom = (parent, page) -> {
            Context context = parent.getContext();
            View view = android.view.LayoutInflater.from(context).inflate(R.layout.item_mobile_settings_row, parent, false);
            ImageView icon = view.findViewById(R.id.settings_row_icon);
            TextView title = view.findViewById(R.id.settings_row_title);
            TextView summary = view.findViewById(R.id.settings_row_summary);
            android.widget.CompoundButton toggleView = view.findViewById(R.id.settings_row_switch);

            Picture drawable = picture(icon, picture);

            title.setText(row.title);
            CharSequence text = row.summaryText();
            SettingsHint.bind(SettingsHint.attach(title), summary, text, row.hint, String.valueOf(row.title));
            view.setContentDescription(row.title + (text != null ? ", " + text : ""));
            view.setAccessibilityDelegate(SettingsAdapter.SwitchRole.INSTANCE);

            boolean on = row.checked != null && row.checked.getAsBoolean();
            toggleView.setVisibility(View.VISIBLE);
            toggleView.setChecked(on);
            drawable.setLit(on);
            icon.setAlpha(on ? 1f : OFF_ALPHA);
            pressScale(view, icon);
            view.setOnClickListener(v -> {
                if (row.checked == null || row.toggle == null) {
                    return;
                }
                boolean next = !row.checked.getAsBoolean();
                Haptics.click(v);
                toggleView.setChecked(next);
                flip(icon, next);
                row.toggle.set(next);
                if (row.restart && page instanceof SettingsPageFragment) {
                    ((SettingsPageFragment) page).offerRestart();
                }
            });
            return view;
        };
        return row;
    }

    /** {@code link} (a row opening a page) with a picture in front like the switches', lit while {@code lit}. */
    static SettingsRow link(@NonNull SettingsRow link, int picture, @NonNull java.util.function.BooleanSupplier lit) {
        SettingsRow row = link.asCustom();
        row.custom = (parent, page) -> {
            View view = android.view.LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_mobile_settings_row, parent, false);
            ImageView icon = view.findViewById(R.id.settings_row_icon);
            TextView title = view.findViewById(R.id.settings_row_title);
            TextView summary = view.findViewById(R.id.settings_row_summary);
            preview(icon, picture, lit.getAsBoolean());
            title.setText(row.title);
            CharSequence text = row.summaryText();
            summary.setText(text);
            summary.setVisibility(text != null ? View.VISIBLE : View.GONE);
            view.findViewById(R.id.settings_row_chevron).setVisibility(View.VISIBLE);
            view.setContentDescription(row.title + (text != null ? ", " + text : ""));
            pressScale(view, icon);
            view.setOnClickListener(v -> {
                Haptics.click(v);
                page.onRowClicked(link);
            });
            return view;
        };
        return row;
    }

    /** A settings row's icon as the picture {@code kind} in its little card, lit when {@code on}. */
    public static void preview(ImageView icon, int kind, boolean on) {
        picture(icon, kind).setLit(on);
        icon.setAlpha(on ? 1f : OFF_ALPHA);
    }

    /** The switch beside {@link #preview}'s picture flipped: it lights up with a bounce or greys out. */
    public static void flip(ImageView icon, boolean on) {
        if (!(icon.getDrawable() instanceof Picture)) return;
        ((Picture) icon.getDrawable()).animateLit(on, icon);
        if (on) {
            bounce(icon);
        } else {
            icon.animate().cancel();
            icon.setScaleX(0.92f);
            icon.setScaleY(0.92f);
            icon.animate().scaleX(1f).scaleY(1f).setDuration(180)
                    .setInterpolator(Motion.STANDARD_DECELERATE).start();
        }
    }

    private static Picture picture(ImageView icon, int kind) {
        Context context = icon.getContext();
        Picture drawable = new Picture(context, kind);
        icon.setImageDrawable(drawable);
        icon.setImageTintList(null);
        icon.setScaleType(ImageView.ScaleType.FIT_XY);
        int pad = dp(context, 5);
        icon.setPadding(pad, pad, pad, pad);
        GradientDrawable card = new GradientDrawable();
        card.setCornerRadius(dp(context, 12));
        card.setColor(ContextCompat.getColor(context, R.color.mobile_color_card));
        card.setStroke(dp(context, 1), ContextCompat.getColor(context, R.color.mobile_color_divider));
        icon.setBackground(card);
        ViewGroup.MarginLayoutParams iconParams = (ViewGroup.MarginLayoutParams) icon.getLayoutParams();
        iconParams.width = dp(context, 76);
        iconParams.height = dp(context, 52);
        icon.setLayoutParams(iconParams);
        icon.setVisibility(View.VISIBLE);
        return drawable;
    }

    /** MEETUBE(issue #471): Home effect, a tile each; MeeTune's Settings show the same row. */
    static SettingsRow homeEffect(Context context) {
        SettingsRow row = of(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_home_effect))
                .option(context.getString(R.string.mobile_menu_off),
                        context.getString(R.string.mobile_settings_home_effect_off_desc), HomeEffect.OFF)
                .option(context.getString(R.string.mobile_settings_home_effect_snow),
                        context.getString(R.string.mobile_settings_home_effect_snow_desc), HomeEffect.SNOW)
                .option(context.getString(R.string.mobile_settings_home_effect_sakura),
                        context.getString(R.string.mobile_settings_home_effect_sakura_desc), HomeEffect.SAKURA)
                .option(context.getString(R.string.mobile_settings_home_effect_stars),
                        context.getString(R.string.mobile_settings_home_effect_stars_desc), HomeEffect.STARS)
                .bind(() -> HomeEffect.get(context), effect -> HomeEffect.set(context, effect)),
                72, FX_HOME_OFF, FX_HOME_SNOW, FX_HOME_SAKURA, FX_HOME_STARS);
        SettingsRow.Custom tiles = row.custom;
        // A live sample under the tiles, over two pretend cards: it follows the pick as it changes.
        row.custom = (parent, page) -> {
            LinearLayout root = (LinearLayout) tiles.create(parent, page);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(parent.getContext(), 150));
            params.topMargin = dp(parent.getContext(), 14);
            root.addView(HomeEffect.preview(parent.getContext()), params);
            return root;
        };
        return row;
    }

    /** The Home effect row as a view, for MeeTune's own Settings screen. */
    public static View homeEffectPicker(ViewGroup parent) {
        return homeEffect(parent.getContext()).custom.create(parent, row -> { });
    }

    /** {@code choice} (a bound choice row) as tiles {@code heightDp} tall, a picture per option. */
    static SettingsRow of(@NonNull SettingsRow choice, int heightDp, int... pictures) {
        return ofFirst(choice, heightDp, 0, pictures);
    }

    /** Only the first {@code shown} tiles until More is tapped (all of them when the pick is further on). */
    static SettingsRow ofFirst(@NonNull SettingsRow choice, int heightDp, int shown, int... pictures) {
        SettingsRow row = choice.asCustom();
        row.custom = (parent, page) -> strip(parent, page, row, heightDp, shown, pictures);
        return row;
    }

    private static View strip(ViewGroup parent, SettingsAdapter.Listener page, SettingsRow row, int heightDp, int shown,
                              int[] pictures) {
        Context context = parent.getContext();
        LinearLayout root = column(context);
        TextView summary = heading(root, row.title);
        summary.setTag(SettingsHint.attach((TextView) root.getChildAt(root.indexOfChild(summary) - 1)));

        // Four tiles a row at most: the loader picker has eight.
        int count = row.options.size();
        int columns = Math.min(4, count);
        GridLayout strip = new GridLayout(context);
        strip.setColumnCount(columns);
        strip.setClipChildren(false);
        root.setClipChildren(false);
        LinearLayout.LayoutParams stripParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        stripParams.topMargin = dp(context, 12);
        root.addView(strip, stripParams);

        for (int i = 0; i < count; i++) {
            SettingsRow.Option option = row.options.get(i);
            LinearLayout tile = new LinearLayout(context);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setContentDescription(option.label);

            FrameLayout frame = new FrameLayout(context);
            ImageView picture = new ImageView(context);
            boolean own = pictures[i] == ICON || pictures[i] == LOADER || pictures[i] == SPLASH;
            int picturePad = dp(context, pictures[i] == SPLASH ? 0 : own ? 14 : pictures[i] >= GLOW_WHITE ? 6 : 8);
            picture.setPadding(picturePad, picturePad, picturePad, picturePad);
            picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
            Drawable drawable = own ? ContextCompat.getDrawable(context, option.icon) : new Picture(context, pictures[i]);
            picture.setImageDrawable(drawable);
            if (pictures[i] == LOADER) {
                GradientDrawable stage = new GradientDrawable();
                stage.setCornerRadius(dp(context, 12));
                stage.setColor(0xFF1C1C1E);
                picture.setBackground(new android.graphics.drawable.InsetDrawable(stage, dp(context, 6)));
                if (drawable instanceof android.graphics.drawable.Animatable) {
                    ((android.graphics.drawable.Animatable) drawable).start();
                }
            }
            if (pictures[i] == SPLASH) {
                GradientDrawable stage = new GradientDrawable();
                stage.setCornerRadius(dp(context, 12));
                stage.setColor(ContextCompat.getColor(context, R.color.mobile_color_background));
                picture.setBackground(new android.graphics.drawable.InsetDrawable(stage, dp(context, 4)));
                if (drawable instanceof android.graphics.drawable.Animatable) {
                    picture.post(((android.graphics.drawable.Animatable) drawable)::start);
                } else { // Off: a plain icon, in the theme's text colour
                    picture.setImageTintList(android.content.res.ColorStateList.valueOf(
                            ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary)));
                    int iconPad = dp(context, 30);
                    picture.setPadding(iconPad, iconPad, iconPad, iconPad);
                }
            }
            frame.addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            ImageView check = new ImageView(context);
            check.setImageResource(R.drawable.ic_mobile_check);
            check.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            int checkPad = dp(context, 3);
            check.setPadding(checkPad, checkPad, checkPad, checkPad);
            GradientDrawable badge = new GradientDrawable();
            badge.setShape(GradientDrawable.OVAL);
            badge.setColor(ContextCompat.getColor(context, R.color.mobile_color_primary));
            check.setBackground(badge);
            FrameLayout.LayoutParams checkParams = new FrameLayout.LayoutParams(dp(context, 20), dp(context, 20),
                    Gravity.TOP | Gravity.END);
            checkParams.setMargins(0, dp(context, 6), dp(context, 6), 0);
            frame.addView(check, checkParams);
            tile.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, heightDp)));

            TextView label = new TextView(context);
            label.setText(option.label);
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            label.setMaxLines(2);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            labelParams.topMargin = dp(context, 6);
            tile.addView(label, labelParams);

            int column = i % columns;
            GridLayout.LayoutParams tileParams = new GridLayout.LayoutParams(GridLayout.spec(i / columns),
                    GridLayout.spec(column, 1f));
            tileParams.width = 0;
            tileParams.setMarginStart(column == 0 ? 0 : dp(context, 5));
            tileParams.setMarginEnd(column == columns - 1 ? 0 : dp(context, 5));
            tileParams.topMargin = i < columns ? 0 : dp(context, 12);
            strip.addView(tile, tileParams);

            int which = i;
            pressScale(tile, tile);
            tile.setOnClickListener(v -> {
                bounce(frame);
                if (pictures[which] == SPLASH && drawable instanceof android.graphics.drawable.Animatable) {
                    ((android.graphics.drawable.Animatable) drawable).stop();
                    ((android.graphics.drawable.Animatable) drawable).start();
                }
                if (which == row.currentIndex()) {
                    Haptics.tick(v);
                    return;
                }
                Haptics.click(v);
                select(strip, which, row, summary, true);
                // After the bounce: a theme change redraws every screen.
                v.postDelayed(() -> {
                    row.pick.pick(option.value);
                    // A pick can add or remove rows (App icon: Icon background).
                    if (page instanceof SettingsPageFragment) {
                        ((SettingsPageFragment) page).rebuild();
                    }
                    if (row.restart && page instanceof SettingsPageFragment) {
                        ((SettingsPageFragment) page).offerRestart();
                    }
                }, 160);
            });
        }
        if (shown > 0 && shown < count && row.currentIndex() < shown) {
            for (int i = shown; i < count; i++) {
                strip.getChildAt(i).setVisibility(View.GONE);
            }
            TextView more = new TextView(context);
            more.setText(R.string.mobile_settings_more);
            more.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_primary));
            more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            more.setTypeface(com.newtube.mobile.ui.common.AppFont.medium(more.getContext()));
            more.setGravity(Gravity.CENTER);
            more.setMinHeight(dp(context, 44));
            more.setPadding(dp(context, 16), 0, dp(context, 16), 0);
            LinearLayout.LayoutParams moreParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            moreParams.gravity = Gravity.CENTER_HORIZONTAL;
            moreParams.topMargin = dp(context, 4);
            root.addView(more, moreParams);
            pressScale(more, more);
            more.setOnClickListener(v -> {
                Haptics.click(v);
                for (int i = shown; i < count; i++) {
                    strip.getChildAt(i).setVisibility(View.VISIBLE);
                }
                root.removeView(more);
            });
        }
        select(strip, row.currentIndex(), row, summary, false);
        return root;
    }

    /** Lights the picked tile: a red ring, a check that pops in, its name in red. */
    private static void select(ViewGroup strip, int index, SettingsRow row, TextView summary, boolean animate) {
        Context context = strip.getContext();
        for (int i = 0; i < strip.getChildCount(); i++) {
            ViewGroup tile = (ViewGroup) strip.getChildAt(i);
            FrameLayout frame = (FrameLayout) tile.getChildAt(0);
            TextView label = (TextView) tile.getChildAt(1);
            View check = frame.getChildAt(1);
            boolean on = i == index;
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(context, 16));
            background.setColor(ContextCompat.getColor(context, R.color.mobile_color_card));
            background.setStroke(dp(context, on ? 2 : 1), ContextCompat.getColor(context,
                    on ? R.color.mobile_color_primary : R.color.mobile_color_divider));
            frame.setBackground(background);
            label.setTextColor(ContextCompat.getColor(context,
                    on ? R.color.mobile_color_primary : R.color.mobile_color_on_surface_secondary));
            label.setTypeface(android.graphics.Typeface.create(com.newtube.mobile.ui.common.AppFont.medium(label.getContext()),
                    on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
            tile.setSelected(on);
            check.animate().cancel();
            if (on && animate) {
                check.setVisibility(View.VISIBLE);
                check.setScaleX(0f);
                check.setScaleY(0f);
                check.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(new OvershootInterpolator(3f)).start();
            } else {
                check.setScaleX(1f);
                check.setScaleY(1f);
                check.setVisibility(on ? View.VISIBLE : View.GONE);
            }
        }
        CharSequence description = index >= 0 ? row.options.get(index).description : null;
        SettingsHint.bind((ImageView) summary.getTag(), summary, description, true, String.valueOf(row.title));
    }

    /** MEETUBE(press): the row tracks touch for its picture; tiles scale around their own pop. */
    private static void pressScale(View target, View picture) {
        target.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    picture.animate().cancel();
                    picture.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90)
                            .setInterpolator(Motion.STANDARD).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    picture.animate().cancel();
                    picture.animate().scaleX(1f).scaleY(1f).setDuration(160)
                            .setInterpolator(Motion.STANDARD_DECELERATE).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private static void bounce(View view) {
        view.animate().cancel();
        view.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).setInterpolator(Motion.STANDARD).withEndAction(() ->
                view.animate().scaleX(1f).scaleY(1f).setDuration(340).setInterpolator(new OvershootInterpolator(3f)).start())
                .start();
    }

    /** Interface size as a slider: the preview below grows and shrinks as it moves; saved on release. */
    static SettingsRow slider(@NonNull SettingsRow choice, @NonNull MainUIData data) {
        SettingsRow row = choice.asCustom();
        row.custom = (parent, page) -> {
            Context context = parent.getContext();
            LinearLayout root = column(context);
            TextView value = heading(root, row.title);
            float stored = data.getUIScale();
            int start = Math.max(80, Math.min(130, Math.round(stored * 20) * 5));
            value.setText(percent(start));
            value.setVisibility(View.VISIBLE);

            // Sizes relative to now: this screen is already drawn at the stored scale.
            LinearLayout preview = new LinearLayout(context);
            preview.setOrientation(LinearLayout.HORIZONTAL);
            preview.setGravity(Gravity.CENTER_VERTICAL);
            int pad = dp(context, 12);
            preview.setPadding(pad, pad, pad, pad);
            GradientDrawable card = new GradientDrawable();
            card.setCornerRadius(dp(context, 16));
            card.setColor(ContextCompat.getColor(context, R.color.mobile_color_card));
            preview.setBackground(card);
            ImageView thumb = new ImageView(context);
            thumb.setImageDrawable(new Picture(context, THUMB_DEFAULT));
            preview.addView(thumb, new LinearLayout.LayoutParams(dp(context, 96), dp(context, 54)));
            LinearLayout lines = new LinearLayout(context);
            lines.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(context);
            title.setText(R.string.mobile_settings_interface_size_sample);
            title.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface));
            title.setMaxLines(2);
            TextView meta = new TextView(context);
            meta.setText(R.string.mobile_settings_interface_size_sample_meta);
            meta.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary));
            lines.addView(title);
            lines.addView(meta);
            LinearLayout.LayoutParams linesParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            linesParams.setMarginStart(dp(context, 12));
            preview.addView(lines, linesParams);
            LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            previewParams.topMargin = dp(context, 12);
            root.addView(preview, previewParams);

            Slider slider = new Slider(context);
            slider.setValueFrom(80);
            slider.setValueTo(130);
            slider.setStepSize(5);
            slider.setValue(start);
            slider.setLabelFormatter(v -> percent(Math.round(v)));
            slider.setContentDescription(row.title);
            root.addView(slider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            Runnable[] resize = new Runnable[1];
            resize[0] = () -> {
                float k = slider.getValue() / (stored * 100f);
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * k);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12 * k);
                thumb.getLayoutParams().width = Math.round(dp(context, 96) * k);
                thumb.getLayoutParams().height = Math.round(dp(context, 54) * k);
                thumb.requestLayout();
                value.setText(percent(Math.round(slider.getValue())));
            };
            resize[0].run();
            slider.addOnChangeListener((s, v, fromUser) -> {
                if (fromUser) {
                    Haptics.tick(s);
                    resize[0].run();
                }
            });
            slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
                @Override
                public void onStartTrackingTouch(@NonNull Slider s) {
                }

                @Override
                public void onStopTrackingTouch(@NonNull Slider s) {
                    float scale = s.getValue() / 100f;
                    if (Math.abs(scale - data.getUIScale()) > 0.001f) {
                        data.setUIScale(scale);
                        if (page instanceof SettingsPageFragment) {
                            ((SettingsPageFragment) page).offerRestart();
                        }
                    }
                }
            });
            return root;
        };
        return row;
    }

    private static String percent(int value) {
        return String.format(Locale.US, "%d%%", value);
    }

    static LinearLayout column(Context context) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int inset = context.getResources().getDimensionPixelSize(R.dimen.mobile_settings_row_inset);
        root.setPadding(inset, dp(context, 12), inset, dp(context, 12));
        return root;
    }

    /** The row's title like any row's; returns the summary line under it (hidden until set). */
    static TextView heading(LinearLayout root, CharSequence text) {
        Context context = root.getContext();
        TextView title = new TextView(context);
        title.setText(text);
        title.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface));
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, context.getResources().getDimension(R.dimen.mobile_settings_row_title_size));
        root.addView(title);
        TextView summary = new TextView(context);
        summary.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary));
        summary.setTextSize(TypedValue.COMPLEX_UNIT_PX, context.getResources().getDimension(R.dimen.mobile_settings_row_summary_size));
        summary.setVisibility(View.GONE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, 2);
        root.addView(summary, params);
        return summary;
    }

    private static int dp(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    /**
     * A tile's little picture, drawn from rounded blocks: a phone screen with Home's feed, its rows
     * or a list on it (in a given theme's colours), or a thumbnail with where its frame comes from.
     */
    private static final class Picture extends Drawable {
        private static final int ACCENT = 0xFFFF453A;
        private final int mKind;
        private final int mScreen;
        private final int mBlock;
        private final int mLine;
        /** Icons and glyphs: near-white on dark, near-black on light. */
        private final int mInk;
        private static final int[] SIRI = {0xFFFF6A88, 0xFFFFB86B, 0xFFB45CFF, 0xFF5E9BFF, 0xFF4FD8FF, 0xFFFF6A88};
        private static final int[] TAB_COLORS = {0xFF0A84FF, 0xFFFF375F, 0xFFFF9F0A, 0xFF30D158};
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final Path mPath = new Path();
        private final ColorMatrix mSaturation = new ColorMatrix();
        private float mLit = 1f;
        private ValueAnimator mLitAnimator;

        private final Context mContext;

        Picture(Context context, int kind) {
            mContext = context;
            mKind = kind;
            boolean dark = kind == THEME_DARK || kind == FX_SEEK_PILL || kind == FX_SEEK_LINE || kind == FX_HEATMAP || kind == FX_SEEK_TAP
                    || kind == YOU_GLOW_ACCENT || kind == YOU_GLOW_RGB
                    || kind != THEME_LIGHT && kind != THEME_SYSTEM
                    && (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            mScreen = dark ? 0xFF0F0F0F : 0xFFFFFFFF;
            mBlock = dark ? 0xFF2C2C30 : 0xFFE3E3E3;
            mLine = dark ? 0xFF404046 : 0xFFCFCFCF;
            mInk = dark ? 0xFFE8E8E8 : 0xFF303030;
        }

        /** A switch's picture: in colour when on, grey when off. */
        void setLit(boolean lit) {
            if (mLitAnimator != null) {
                mLitAnimator.cancel();
            }
            setLitFraction(lit ? 1f : 0f);
        }

        /** MEETUBE(toggle): saturation and opacity share a fade, independent of the scale pop. */
        void animateLit(boolean lit, View picture) {
            if (mLitAnimator != null) {
                mLitAnimator.cancel();
            }
            ValueAnimator animator = ValueAnimator.ofFloat(mLit, lit ? 1f : 0f);
            animator.setDuration(220);
            animator.setInterpolator(Motion.STANDARD);
            animator.addUpdateListener(a -> {
                setLitFraction((float) a.getAnimatedValue());
                picture.setAlpha(OFF_ALPHA + (1f - OFF_ALPHA) * mLit);
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (mLitAnimator == animation) {
                        mLitAnimator = null;
                    }
                }
            });
            mLitAnimator = animator;
            animator.start();
        }

        private void setLitFraction(float lit) {
            mLit = lit;
            mSaturation.setSaturation(lit);
            mPaint.setColorFilter(lit >= 1f ? null : new ColorMatrixColorFilter(mSaturation));
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) {
                return; // the loops below step by the height
            }
            if (mKind >= THUMB_DEFAULT && mKind <= THUMB_END || mKind == FX_WATCHED) {
                thumbnail(canvas, new RectF(b));
                return;
            }
            if (mKind >= GLOW_WHITE) {
                scene(canvas, new RectF(b));
                return;
            }
            float h = b.height();
            float w = Math.min(b.width(), h * 0.58f);
            RectF phone = new RectF(b.exactCenterX() - w / 2, b.top, b.exactCenterX() + w / 2, b.bottom);
            if (mKind == THEME_SYSTEM) {
                // Half light, half dark, cut on the diagonal.
                phone(canvas, phone, THEME_LIGHT, 0xFFFFFFFF, 0xFFE3E3E3, 0xFFCFCFCF);
                canvas.save();
                mPath.reset();
                mPath.moveTo(phone.right, phone.top);
                mPath.lineTo(phone.right, phone.bottom);
                mPath.lineTo(phone.left, phone.bottom);
                mPath.close();
                canvas.clipPath(mPath);
                phone(canvas, phone, THEME_DARK, 0xFF0F0F0F, 0xFF2C2C30, 0xFF404046);
                canvas.restore();
            } else {
                phone(canvas, phone, mKind, mScreen, mBlock, mLine);
            }
        }

        private void phone(Canvas canvas, RectF phone, int kind, int screen, int block, int line) {
            float w = phone.width();
            float h = phone.height();
            float corner = w * 0.16f;
            mPath.reset();
            mPath.addRoundRect(phone, corner, corner, Path.Direction.CW);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(screen);
            canvas.drawPath(mPath, mPaint);
            canvas.save();
            canvas.clipPath(mPath);

            float p = w * 0.1f;
            float l = phone.left + p;
            float r = phone.right - p;
            float y = phone.top + p;
            boolean watch = kind == WATCH_COMPACT || kind == WATCH_CLASSIC;
            if (!watch) {
                block(canvas, l, y, l + w * 0.3f, y + h * 0.04f, ACCENT); // the logo
                y += h * 0.09f;
            }
            switch (kind) {
                case WATCH_COMPACT:
                case WATCH_CLASSIC: {
                    // The video edge to edge, its title, then the channel.
                    float videoBottom = phone.top + w * 0.62f;
                    mPaint.setColor(0xFF1C1C1E);
                    canvas.drawRect(phone.left, phone.top, phone.right, videoBottom, mPaint);
                    mPaint.setColor(ACCENT);
                    canvas.drawRect(phone.left, videoBottom - h * 0.01f, phone.left + w * 0.4f, videoBottom, mPaint);
                    y = videoBottom + p;
                    block(canvas, l, y, r - w * 0.12f, y + h * 0.03f, line);
                    y += h * 0.045f;
                    block(canvas, l, y, l + (r - l) * 0.45f, y + h * 0.022f, line);
                    y += h * 0.05f;
                    float avatar = h * 0.028f;
                    mPaint.setColor(block);
                    canvas.drawCircle(l + avatar, y + avatar, avatar, mPaint);
                    block(canvas, l + avatar * 2.6f, y + avatar * 0.6f, l + w * 0.34f, y + avatar * 1.4f, line);
                    if (kind == WATCH_COMPACT) {
                        // Subscribe and the actions on the channel's line, sideways.
                        int ink = screen == 0xFFFFFFFF ? 0xFF303030 : 0xFFE8E8E8;
                        pill(canvas, l + w * 0.38f, y, l + w * 0.6f, y + avatar * 2, ink);
                        for (float x = l + w * 0.64f; x < phone.right; x += w * 0.26f) {
                            pill(canvas, x, y, x + w * 0.22f, y + avatar * 2, block);
                        }
                        y += avatar * 2 + h * 0.04f;
                        block(canvas, l, y, r, y + h * 0.09f, block); // the top comment
                        y += h * 0.12f;
                    } else {
                        // Subscribe at the end of the channel's row, then the labelled buttons.
                        pill(canvas, r - w * 0.26f, y, r, y + avatar * 2, ACCENT);
                        y += avatar * 2 + h * 0.04f;
                        float button = w * 0.07f;
                        for (int i = 0; i < 4; i++) {
                            float x = l + (r - l) * (i + 0.5f) / 4;
                            mPaint.setColor(block);
                            canvas.drawCircle(x, y + button, button, mPaint);
                            block(canvas, x - w * 0.06f, y + button * 2.4f, x + w * 0.06f, y + button * 2.4f + h * 0.018f, line);
                        }
                        y += button * 2.4f + h * 0.05f;
                    }
                    while (y < phone.bottom) { // what plays next
                        block(canvas, l, y, r, y + h * 0.13f, block);
                        y += h * 0.16f;
                    }
                    break;
                }
                case SHELVES:
                    while (y < phone.bottom) {
                        block(canvas, l, y, l + w * 0.4f, y + h * 0.03f, line);
                        y += h * 0.055f;
                        float cell = w * 0.42f;
                        for (float x = l; x < phone.right; x += cell + w * 0.06f) {
                            block(canvas, x, y, x + cell, y + h * 0.13f, block);
                        }
                        y += h * 0.18f;
                    }
                    break;
                case LIST:
                    while (y < phone.bottom) {
                        float thumbRight = l + (r - l) * 0.45f;
                        block(canvas, l, y, thumbRight, y + h * 0.09f, block);
                        block(canvas, thumbRight + w * 0.06f, y + h * 0.01f, r, y + h * 0.035f, line);
                        block(canvas, thumbRight + w * 0.06f, y + h * 0.05f, r - w * 0.15f, y + h * 0.075f, line);
                        y += h * 0.13f;
                    }
                    break;
                case GRID:
                    float cell = (r - l - w * 0.08f) / 2;
                    for (int i = 0; y < phone.bottom; i++) {
                        float x = i % 2 == 0 ? l : l + cell + w * 0.08f;
                        block(canvas, x + cell * 0.12f, y, x + cell * 0.88f, y + h * 0.02f, line); // the stack behind
                        block(canvas, x, y + h * 0.03f, x + cell, y + h * 0.16f, block);
                        block(canvas, x, y + h * 0.18f, x + cell * 0.7f, y + h * 0.205f, line);
                        if (i % 2 == 1) {
                            y += h * 0.26f;
                        }
                    }
                    break;
                default: // the feed, also what the theme tiles show
                    while (y < phone.bottom) {
                        block(canvas, l, y, r, y + h * 0.24f, block);
                        y += h * 0.27f;
                        block(canvas, l, y, r - w * 0.15f, y + h * 0.03f, line);
                        y += h * 0.05f;
                        block(canvas, l, y, l + (r - l) * 0.5f, y + h * 0.03f, line);
                        y += h * 0.08f;
                    }
                    break;
            }
            if (kind == FAB_RIGHT || kind == FAB_LEFT) {
                // The bar slid away; Search floats in its corner.
                float radius = w * 0.14f;
                float cx = kind == FAB_LEFT ? l + radius : r - radius;
                float cy = phone.bottom - p - radius;
                mPaint.setColor(screen);
                canvas.drawCircle(cx, cy, radius, mPaint);
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(Math.max(1f, w * 0.015f));
                mPaint.setColor(line);
                canvas.drawCircle(cx, cy, radius, mPaint);
                magnifier(canvas, cx, cy, radius * 0.5f, screen == 0xFFFFFFFF ? 0xFF303030 : 0xFFE8E8E8);
                canvas.restore();
                outline(canvas, w, line);
                return;
            }
            if (watch) {
                canvas.restore();
                outline(canvas, w, line);
                return;
            }
            // The floating bar, Home lit.
            float barTop = phone.bottom - p - h * 0.085f;
            mPaint.setColor(screen);
            mRect.set(l - p * 0.3f, barTop - p * 0.3f, r + p * 0.3f, phone.bottom - p * 0.7f);
            canvas.drawRoundRect(mRect, mRect.height() / 2, mRect.height() / 2, mPaint);
            block(canvas, l, barTop, r, phone.bottom - p, block);
            float dot = h * 0.022f;
            float cy = (barTop + phone.bottom - p) / 2;
            for (int i = 0; i < 4; i++) {
                mPaint.setColor(i == 0 ? ACCENT : line);
                canvas.drawCircle(l + (r - l) * (i + 0.5f) / 4, cy, dot, mPaint);
            }
            canvas.restore();
            outline(canvas, w, line);
        }

        /** The phone's edge, round {@link #mPath}. */
        private void outline(Canvas canvas, float w, int line) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(Math.max(1f, w * 0.015f));
            mPaint.setColor(line);
            canvas.drawPath(mPath, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }

        /** The landscape pictures: the bottom bar's glow, and what each switch turns on. */
        private void scene(Canvas canvas, RectF b) {
            float w = b.width();
            float h = b.height();
            float cx = b.centerX();
            float cy = b.centerY();
            if (mKind >= MT_BUTTON_MODE && mKind <= MT_BUTTON_COMMENTS) {
                // The bottom row's five discs, this switch's one lit.
                int[] icons = {R.drawable.ic_streamcloud_music_autoplay, R.drawable.ic_streamcloud_music_lyrics, R.drawable.ic_mobile_cast,
                        R.drawable.ic_player_queue, R.drawable.ic_watch_comment};
                float step = w / icons.length, r = Math.min(step * 0.42f, h * 0.3f);
                for (int i = 0; i < icons.length; i++) {
                    boolean lit = i == mKind - MT_BUTTON_MODE;
                    float x = b.left + step * (i + 0.5f);
                    mPaint.setColor(lit ? ACCENT : mBlock);
                    canvas.drawCircle(x, cy, lit ? r * 1.12f : r, mPaint);
                    Drawable icon = ContextCompat.getDrawable(mContext, icons[i]);
                    if (icon == null) continue;
                    icon = icon.mutate();
                    icon.setTint(lit ? 0xFFFFFFFF : mInk);
                    int half = Math.round(r * (lit ? 0.68f : 0.6f));
                    icon.setBounds(Math.round(x) - half, Math.round(cy) - half, Math.round(x) + half, Math.round(cy) + half);
                    icon.draw(canvas);
                }
                return;
            }
            switch (mKind) {
                case SHEET_GLASS:
                case SHEET_AMOLED:
                case SHEET_MIST: {
                    boolean dark = mScreen != 0xFFFFFFFF;
                    float corner = h * 0.14f;
                    float pw = Math.min(w, h * 1.5f);
                    RectF page = new RectF(cx - pw / 2, b.top, cx + pw / 2, b.bottom);
                    video(canvas, page, corner);
                    mPath.reset();
                    mPath.addRoundRect(page, corner, corner, Path.Direction.CW);
                    canvas.save();
                    canvas.clipPath(mPath);
                    if (mKind == SHEET_MIST) { // the page behind blurred: a soft veil over it
                        mPaint.setColor(dark ? 0x33000000 : 0x40FFFFFF);
                        canvas.drawRect(page, mPaint);
                    }
                    RectF sheet = new RectF(page.left, page.top + h * 0.42f, page.right, page.bottom + corner);
                    int fill = mKind == SHEET_AMOLED ? (dark ? 0xFF000000 : 0xFFFFFFFF)
                            : mKind == SHEET_MIST ? (dark ? 0xB84A4D52 : 0xC8F1F3F6)
                            : (dark ? 0xA6000000 : 0xC8FFFFFF);
                    mPaint.setColor(fill);
                    canvas.drawRoundRect(sheet, corner, corner, mPaint);
                    if (mKind == SHEET_MIST) { // grain
                        java.util.Random random = new java.util.Random(7);
                        float dot = Math.max(1f, h * 0.012f);
                        for (int i = 0; i < 260; i++) {
                            mPaint.setColor(random.nextBoolean() ? 0x30FFFFFF : 0x30000000);
                            float x = sheet.left + random.nextFloat() * sheet.width();
                            float y = sheet.top + random.nextFloat() * (page.bottom - sheet.top);
                            canvas.drawRect(x, y, x + dot, y + dot, mPaint);
                        }
                    }
                    if (mKind != SHEET_AMOLED) { // the glass's rim
                        mPaint.setStyle(Paint.Style.STROKE);
                        mPaint.setStrokeWidth(Math.max(1f, h * 0.015f));
                        mPaint.setColor(dark ? 0x3DFFFFFF : 0x1F000000);
                        canvas.drawRoundRect(sheet, corner, corner, mPaint);
                        mPaint.setStyle(Paint.Style.FILL);
                    }
                    float pad = h * 0.1f;
                    pill(canvas, cx - h * 0.1f, sheet.top + h * 0.05f, cx + h * 0.1f, sheet.top + h * 0.08f, mLine);
                    block(canvas, sheet.left + pad, sheet.top + h * 0.16f, sheet.right - pad, sheet.top + h * 0.24f, mLine);
                    block(canvas, sheet.left + pad, sheet.top + h * 0.32f, sheet.right - pad * 3, sheet.top + h * 0.40f, mLine);
                    canvas.restore();
                    break;
                }
                case FX_HOME_OFF:
                case FX_HOME_SNOW:
                case FX_HOME_SAKURA:
                case FX_HOME_STARS: {
                    // Home: its logo and two cards, the effect falling behind them (Off: the cards alone).
                    float corner = h * 0.14f;
                    float pw = Math.min(w, h * 1.5f);
                    RectF page = new RectF(cx - pw / 2, b.top, cx + pw / 2, b.bottom);
                    mPath.reset();
                    mPath.addRoundRect(page, corner, corner, Path.Direction.CW);
                    canvas.save();
                    canvas.clipPath(mPath);
                    mPaint.setStyle(Paint.Style.FILL);
                    mPaint.setColor(mScreen);
                    canvas.drawRect(page, mPaint);
                    if (mKind != FX_HOME_OFF) {
                        HomeEffect.drawStill(canvas, mPaint, mKind - FX_HOME_OFF, mScreen == 0xFFFFFFFF,
                                page.left, page.top, page.width(), page.height(), h * 0.02f);
                    }
                    float pad = pw * 0.1f;
                    float gap = pw * 0.06f;
                    float card = (pw - pad * 2 - gap) / 2;
                    block(canvas, page.left + pad, page.top + h * 0.1f, page.left + pad + pw * 0.22f, page.top + h * 0.15f, ACCENT);
                    for (int i = 0; i < 2; i++) {
                        float l = page.left + pad + i * (card + gap);
                        float top = page.top + h * 0.26f;
                        float bottom = top + card * 0.5625f;
                        block(canvas, l, top, l + card, bottom, mBlock);
                        block(canvas, l, bottom + h * 0.06f, l + card * 0.8f, bottom + h * 0.11f, mLine);
                    }
                    canvas.restore();
                    break;
                }
                case NEW_RING_ACCENT:
                case NEW_RING_RAINBOW: {
                    float r = h * 0.42f;
                    Drawable ring = com.newtube.mobile.ui.common.NewUploads.ring(mContext, mKind == NEW_RING_RAINBOW,
                            Math.round(h * 0.06f));
                    ring.setBounds(Math.round(cx - r), Math.round(cy - r), Math.round(cx + r), Math.round(cy + r));
                    ring.draw(canvas);
                    mPaint.setColor(mBlock);
                    canvas.drawCircle(cx, cy, r * 0.76f, mPaint);
                    mPaint.setColor(mLine); // a person: head and shoulders
                    canvas.drawCircle(cx, cy - r * 0.2f, r * 0.24f, mPaint);
                    canvas.drawArc(cx - r * 0.44f, cy + r * 0.14f, cx + r * 0.44f, cy + r * 0.94f, 180, 180, true, mPaint);
                    break;
                }
                case GLOW_WHITE:
                case GLOW_TABS:
                case GLOW_ACCENT:
                case GLOW_OFF: {
                    RectF bar = new RectF(b.left, cy - h * 0.22f, b.right, cy + h * 0.22f);
                    pill(canvas, bar.left, bar.top, bar.right, bar.bottom, mBlock);
                    int glow = mKind == GLOW_WHITE ? (mInk == 0xFF303030 ? 0xFF8E8E93 : mInk) : // grey on light, as NavBloom
                             mKind == GLOW_TABS ? TAB_COLORS[0] : ACCENT;
                    float first = bar.left + bar.width() / 8;
                    if (mKind != GLOW_OFF) {
                        glow(canvas, first, cy, bar.height() * 1.1f, glow);
                    }
                    for (int i = 0; i < 4; i++) {
                        mPaint.setColor(i == 0 ? (mKind == GLOW_OFF ? mInk : glow) : mKind == GLOW_TABS ? TAB_COLORS[i] : mLine);
                        canvas.drawCircle(bar.left + bar.width() * (i + 0.5f) / 4, cy, bar.height() * 0.2f, mPaint);
                    }
                    break;
                }
                case FX_LABELS: {
                    RectF bar = new RectF(b.left, cy - h * 0.3f, b.right, cy + h * 0.3f);
                    pill(canvas, bar.left, bar.top, bar.right, bar.bottom, mBlock);
                    float dot = bar.height() * 0.13f;
                    for (int i = 0; i < 4; i++) {
                        float x = bar.left + bar.width() * (i + 0.5f) / 4;
                        int color = i == 0 ? ACCENT : mLine;
                        mPaint.setColor(color);
                        canvas.drawCircle(x, cy - bar.height() * 0.12f, dot, mPaint);
                        block(canvas, x - dot * 1.8f, cy + bar.height() * 0.12f, x + dot * 1.8f, cy + bar.height() * 0.22f, color);
                    }
                    break;
                }
                case YOUTUBE_MODE: {
                    RectF screen = new RectF(b.left + h * 0.08f, b.top + h * 0.08f, b.right - h * 0.08f, b.bottom - h * 0.08f);
                    float round = h * 0.16f;
                    canvas.save();
                    mPath.reset();
                    mPath.addRoundRect(screen, round, round, Path.Direction.CW);
                    canvas.clipPath(mPath);
                    mPaint.setStyle(Paint.Style.FILL);
                    mPaint.setColor(mScreen);
                    canvas.drawRect(screen, mPaint);
                    // A video edge to edge, square corners, a play mark on it, its title under it.
                    float videoBottom = screen.top + screen.width() * 0.5625f * 0.62f;
                    mPaint.setColor(mBlock);
                    canvas.drawRect(screen.left, screen.top + h * 0.1f, screen.right, videoBottom, mPaint);
                    float pcx = screen.centerX();
                    float pcy = (screen.top + h * 0.1f + videoBottom) / 2;
                    float tri = h * 0.07f;
                    mPath.reset();
                    mPath.moveTo(pcx - tri * 0.7f, pcy - tri);
                    mPath.lineTo(pcx + tri, pcy);
                    mPath.lineTo(pcx - tri * 0.7f, pcy + tri);
                    mPath.close();
                    mPaint.setColor(ACCENT);
                    canvas.drawPath(mPath, mPaint);
                    float in = h * 0.1f;
                    block(canvas, screen.left + in, videoBottom + h * 0.07f, screen.right - in * 3, videoBottom + h * 0.15f, mLine);
                    // The bar: flat, full width, on the screen's bottom edge, one tab lit.
                    float barTop = screen.bottom - h * 0.2f;
                    mPaint.setColor(mBlock);
                    canvas.drawRect(screen.left, barTop, screen.right, screen.bottom, mPaint);
                    for (int i = 0; i < 4; i++) {
                        mPaint.setColor(i == 0 ? ACCENT : mLine);
                        canvas.drawCircle(screen.left + screen.width() * (i + 0.5f) / 4,
                                (barTop + screen.bottom) / 2, h * 0.035f, mPaint);
                    }
                    canvas.restore();
                    break;
                }
                case FX_TOP_BAR: {
                    // A feed under the top bar's two pills, kept on screen.
                    RectF screen = new RectF(b.left + h * 0.08f, b.top + h * 0.08f, b.right - h * 0.08f, b.bottom - h * 0.08f);
                    mPaint.setColor(mScreen);
                    canvas.drawRoundRect(screen, h * 0.16f, h * 0.16f, mPaint);
                    float in = h * 0.12f;
                    float top = screen.top + in;
                    float bottom = top + h * 0.2f;
                    pill(canvas, screen.left + in, top, cx, bottom, mBlock);
                    pill(canvas, screen.right - in - w * 0.22f, top, screen.right - in, bottom, mBlock);
                    mPaint.setColor(ACCENT);
                    canvas.drawCircle(screen.left + in + h * 0.1f, (top + bottom) / 2, h * 0.05f, mPaint);
                    for (int i = 0; i < 2; i++) { // the feed's cards
                        float y = bottom + h * 0.1f + i * h * 0.2f;
                        block(canvas, screen.left + in, y, screen.right - in, y + h * 0.12f, mLine);
                    }
                    break;
                }
                case MINI_PILL:
                case MINI_DEFAULT:
                case MINI_MINIMAL:
                case MINI_MINIMAL2:
                case MINI_OFF: {
                    // A page of the feed with the mini player over its bottom: a corner card, a black
                    // bar, a frosted pill, or nothing (a struck-out card).
                    float corner = h * 0.14f;
                    float pw = Math.min(w, h * 1.5f);
                    RectF page = new RectF(cx - pw / 2, b.top, cx + pw / 2, b.bottom);
                    mPaint.setColor(mScreen);
                    canvas.drawRoundRect(page, corner, corner, mPaint);
                    float pad = h * 0.1f;
                    block(canvas, page.left + pad, page.top + pad, page.right - pad, page.top + h * 0.42f, mBlock);
                    block(canvas, page.left + pad, page.top + h * 0.48f, page.right - pad * 3, page.top + h * 0.54f, mLine);
                    float bottom = page.bottom - pad * 0.7f;
                    if (mKind == MINI_DEFAULT || mKind == MINI_OFF) {
                        float cw = pw * 0.44f;
                        RectF card = new RectF(page.right - pad * 0.7f - cw, bottom - cw * 9f / 16f, page.right - pad * 0.7f, bottom);
                        if (mKind == MINI_OFF) {
                            mPaint.setStyle(Paint.Style.STROKE);
                            mPaint.setStrokeWidth(Math.max(1f, h * 0.025f));
                            mPaint.setColor(mLine);
                            canvas.drawRoundRect(card, h * 0.06f, h * 0.06f, mPaint);
                            mPaint.setColor(ACCENT);
                            canvas.drawLine(card.left, card.bottom, card.right, card.top, mPaint);
                            mPaint.setStyle(Paint.Style.FILL);
                        } else {
                            video(canvas, card, h * 0.06f);
                            mPaint.setColor(0x73000000);
                            canvas.drawCircle(card.right - card.height() * 0.2f, card.top + card.height() * 0.2f, card.height() * 0.12f, mPaint);
                        }
                        break;
                    }
                    if (mKind == MINI_PILL) { // between the nav bubbles, the video a square cover
                        float d = h * 0.24f;
                        float mid = bottom - d / 2;
                        mPaint.setColor(0x993A3A44);
                        canvas.drawCircle(page.left + pad * 0.5f + d / 2, mid, d / 2, mPaint);
                        canvas.drawCircle(page.right - pad * 0.5f - d / 2, mid, d / 2, mPaint);
                        float left = page.left + pad * 0.8f + d;
                        float right = page.right - pad * 0.8f - d;
                        pill(canvas, left, bottom - d, right, bottom, 0x993A3A44);
                        float side = d * 0.7f;
                        float art = left + d * 0.15f;
                        video(canvas, new RectF(art, mid - side / 2, art + side, mid + side / 2), side * 0.2f);
                        float tx = art + side + d * 0.15f;
                        float ring = right - d * 0.5f;
                        float end = ring - d * 0.45f;
                        block(canvas, tx, mid - d * 0.22f, end, mid - d * 0.04f, 0xFFE8E8E8);
                        block(canvas, tx, mid + d * 0.08f, tx + (end - tx) * 0.6f, mid + d * 0.24f, 0xFF8E8E93);
                        mPaint.setStyle(Paint.Style.STROKE);
                        mPaint.setStrokeWidth(Math.max(1f, h * 0.025f));
                        mPaint.setColor(ACCENT);
                        mRect.set(ring - d * 0.3f, mid - d * 0.3f, ring + d * 0.3f, mid + d * 0.3f);
                        canvas.drawArc(mRect, -90, 220, false, mPaint);
                        mPaint.setStyle(Paint.Style.FILL);
                        break;
                    }
                    float bh = h * 0.26f;
                    RectF bar = new RectF(page.left + pad * 0.5f, bottom - bh, page.right - pad * 0.5f, bottom);
                    boolean frost = mKind == MINI_MINIMAL2;
                    if (frost) {
                        mPaint.setColor(0x993A3A44);
                        canvas.drawRoundRect(bar, bh / 2, bh / 2, mPaint);
                        mPaint.setStyle(Paint.Style.STROKE);
                        mPaint.setStrokeWidth(Math.max(1f, h * 0.015f));
                        mPaint.setColor(0x59FFFFFF);
                        canvas.drawRoundRect(bar, bh / 2, bh / 2, mPaint);
                        mPaint.setStyle(Paint.Style.FILL);
                    } else {
                        mPaint.setColor(0xFF000000);
                        canvas.drawRoundRect(bar, bh * 0.3f, bh * 0.3f, mPaint);
                    }
                    float in = bh * 0.14f;
                    float vw = (bh - in * 2) * 16f / 9f;
                    float textLeft;
                    float textRight;
                    RectF pic;
                    if (frost) { // the picture first, then the title
                        pic = new RectF(bar.left + bh * 0.3f, bar.top + in, bar.left + bh * 0.3f + vw, bar.bottom - in);
                        textLeft = pic.right + in;
                        textRight = bar.right - bh * 1.5f;
                    } else { // MEETUBE(issue #226): the bar is the video, the title over it
                        pic = new RectF(bar);
                        textLeft = bar.left + in * 2;
                        textRight = bar.right - bh * 1.5f;
                    }
                    video(canvas, pic, frost ? in : bh * 0.3f);
                    if (!frost) {
                        mPaint.setColor(0x80000000); // the shade under the title and buttons
                        canvas.drawRoundRect(bar, bh * 0.3f, bh * 0.3f, mPaint);
                    }
                    block(canvas, textLeft, bar.top + bh * 0.3f, textRight, bar.top + bh * 0.44f, 0xFFE8E8E8);
                    block(canvas, textLeft, bar.top + bh * 0.56f, textLeft + (textRight - textLeft) * 0.6f, bar.top + bh * 0.68f, 0xFF8E8E93);
                    mPaint.setColor(0x40FFFFFF);
                    for (int i = 0; i < 2; i++) {
                        canvas.drawCircle(bar.right - bh * (0.45f + 0.62f * i), bar.centerY(), bh * 0.26f, mPaint);
                    }
                    break;
                }
                case CHIPS_SEGMENT:
                case CHIPS_PILLS: {
                    // Home's topic chips: one glass track with the lit pill in it, or separate pills.
                    float ph = h * 0.32f;
                    float top = cy - ph / 2;
                    float chip = w * 0.24f;
                    float gap = w * 0.03f;
                    float left = b.left + w * 0.04f;
                    if (mKind == CHIPS_SEGMENT) {
                        pill(canvas, left, top - ph * 0.15f, b.right - w * 0.04f, top + ph * 1.15f, mBlock);
                        gap = 0;
                    }
                    for (int i = 0; i < 4 && left + chip <= b.right; i++) {
                        boolean lit = i == 0;
                        if (lit || mKind == CHIPS_PILLS) {
                            pill(canvas, left, top, left + chip, top + ph, lit ? mInk : mBlock);
                        }
                        block(canvas, left + chip * 0.25f, cy - ph * 0.1f, left + chip * 0.75f, cy + ph * 0.1f,
                                lit ? mScreen : mLine);
                        left += chip + gap;
                    }
                    break;
                }
                case FX_BRAND_NAME: {
                    float ph = h * 0.44f;
                    RectF brand = new RectF(cx - ph * 1.8f, cy - ph / 2, cx + ph * 1.8f, cy + ph / 2);
                    pill(canvas, brand.left, brand.top, brand.right, brand.bottom, mBlock);
                    float icon = brand.left + ph * 0.5f;
                    mPaint.setColor(ACCENT);
                    canvas.drawCircle(icon, cy, ph * 0.24f, mPaint);
                    block(canvas, icon + ph * 0.45f, cy - ph * 0.09f, brand.right - ph * 0.4f, cy + ph * 0.09f, mInk);
                    break;
                }
                case FX_BADGES: {
                    RectF thumb = new RectF(b.left, b.top + h * 0.02f, b.right, b.top + h * 0.76f);
                    video(canvas, thumb, h * 0.1f);
                    float top = b.top + h * 0.43f;
                    float bottom = top + h * 0.25f;
                    float left = b.left + w * 0.04f;
                    pill(canvas, left, top, b.left + w * 0.47f, bottom, mBlock);
                    for (int i = 0; i < 3; i++) {
                        float x = left + w * (0.035f + i * 0.035f);
                        float wave = h * (i == 1 ? 0.15f : 0.09f);
                        block(canvas, x, (top + bottom - wave) / 2, x + w * 0.018f,
                                (top + bottom + wave) / 2, ACCENT);
                    }
                    mPaint.setColor(mInk);
                    mPaint.setTextSize(h * 0.18f);
                    mPaint.setTextAlign(Paint.Align.LEFT);
                    canvas.drawText("Mix", left + w * 0.16f, bottom - h * 0.06f, mPaint);

                    left = b.left + w * 0.53f;
                    pill(canvas, left, top, b.right - w * 0.04f, bottom, mBlock);
                    float noteX = left + w * 0.065f;
                    float noteY = bottom - h * 0.075f;
                    mPaint.setColor(ACCENT);
                    canvas.drawCircle(noteX, noteY, h * 0.035f, mPaint);
                    block(canvas, noteX + h * 0.02f, top + h * 0.055f, noteX + h * 0.045f, noteY, ACCENT);
                    block(canvas, noteX + h * 0.02f, top + h * 0.055f, noteX + h * 0.095f, top + h * 0.085f, ACCENT);
                    mPaint.setColor(mInk);
                    mPaint.setTextSize(h * 0.16f);
                    canvas.drawText("3:21", left + w * 0.15f, bottom - h * 0.065f, mPaint);
                    block(canvas, b.left + w * 0.04f, b.top + h * 0.84f, b.right - w * 0.2f, b.top + h * 0.91f, mLine);
                    break;
                }
                case YOU_GLOW_ACCENT:
                case YOU_GLOW_RGB: {
                    // A dark page, the light in its top left, then the avatar, a name and two pills
                    float corner = h * 0.14f;
                    mPath.reset();
                    mPath.addRoundRect(b, corner, corner, Path.Direction.CW);
                    canvas.save();
                    canvas.clipPath(mPath);
                    mPaint.setColor(mScreen);
                    canvas.drawRect(b, mPaint);
                    if (mKind == YOU_GLOW_RGB) {
                        glow(canvas, b.left + w * 0.08f, b.top, w * 0.55f, 0xFF5E9BFF);
                        glow(canvas, b.left + w * 0.5f, b.top - h * 0.1f, w * 0.4f, 0xFFFF6A88);
                    } else {
                        int i = com.newtube.mobile.ui.common.Accent.index(mContext);
                        glow(canvas, b.left + w * 0.08f, b.top, w * 0.55f, com.newtube.mobile.ui.common.Accent.START[i]);
                        glow(canvas, b.left + w * 0.5f, b.top - h * 0.1f, w * 0.4f, com.newtube.mobile.ui.common.Accent.END[i]);
                    }
                    float avatar = h * 0.13f;
                    mPaint.setColor(mInk);
                    canvas.drawCircle(b.left + w * 0.16f, b.top + h * 0.38f, avatar, mPaint);
                    block(canvas, b.left + w * 0.32f, b.top + h * 0.31f, b.left + w * 0.62f, b.top + h * 0.38f, mInk);
                    block(canvas, b.left + w * 0.32f, b.top + h * 0.43f, b.left + w * 0.52f, b.top + h * 0.48f, mLine);
                    pill(canvas, b.left + w * 0.06f, b.top + h * 0.64f, b.left + w * 0.48f, b.top + h * 0.8f, 0x33FFFFFF);
                    pill(canvas, b.left + w * 0.52f, b.top + h * 0.64f, b.right - w * 0.06f, b.top + h * 0.8f, 0x33FFFFFF);
                    canvas.restore();
                    break;
                }
                case FX_HEATMAP: {
                    // The video, the dragged bar near its bottom, and the wave rising over it
                    float corner = h * 0.14f;
                    video(canvas, b, corner);
                    float barY = b.bottom - h * 0.14f;
                    float l = b.left + w * 0.06f;
                    float r = b.right - w * 0.06f;
                    float played = l + (r - l) * 0.45f;
                    float[] wave = {0.5f, 0.3f, 0.2f, 0.35f, 0.9f, 1f, 0.6f, 0.3f, 0.25f, 0.4f, 0.3f, 0.15f};
                    mPath.reset();
                    mPath.moveTo(l, barY - h * 0.04f);
                    float step = (r - l) / (wave.length - 1);
                    for (int i = 0; i < wave.length; i++) {
                        float x = l + step * i;
                        float y = barY - h * 0.04f - wave[i] * h * 0.42f;
                        if (i == 0) {
                            mPath.lineTo(x, y);
                        } else {
                            float px = x - step;
                            float py = barY - h * 0.04f - wave[i - 1] * h * 0.42f;
                            mPath.cubicTo(px + step / 2, py, x - step / 2, y, x, y);
                        }
                    }
                    mPath.lineTo(r, barY - h * 0.04f);
                    mPath.close();
                    canvas.save();
                    canvas.clipRect(l, b.top, played, b.bottom);
                    mPaint.setColor(0x99FFFFFF);
                    canvas.drawPath(mPath, mPaint);
                    canvas.restore();
                    canvas.save();
                    canvas.clipRect(played, b.top, r, b.bottom);
                    mPaint.setColor(0x44FFFFFF);
                    canvas.drawPath(mPath, mPaint);
                    canvas.restore();
                    float t = h * 0.035f;
                    block(canvas, l, barY - t, r, barY + t, mLine);
                    block(canvas, l, barY - t, played, barY + t, ACCENT);
                    mPaint.setColor(ACCENT);
                    canvas.drawCircle(played, barY, h * 0.075f, mPaint);
                    break;
                }
                case FX_SEEK_TAP: {
                    float corner = h * 0.14f;
                    video(canvas, b, corner);
                    float barY = b.bottom - h * 0.16f;
                    float l = b.left + w * 0.06f;
                    float r = b.right - w * 0.06f;
                    float played = l + (r - l) * 0.3f;
                    float tap = l + (r - l) * 0.72f;
                    float t = h * 0.035f;
                    block(canvas, l, barY - t, r, barY + t, mLine);
                    block(canvas, l, barY - t, played, barY + t, ACCENT);
                    mPaint.setColor(ACCENT);
                    canvas.drawCircle(played, barY, h * 0.07f, mPaint);
                    // the tap: a soft disc and a ring where the finger lands
                    mPaint.setColor(0x55FFFFFF);
                    canvas.drawCircle(tap, barY, h * 0.13f, mPaint);
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(Math.max(1f, h * 0.022f));
                    mPaint.setStrokeCap(Paint.Cap.ROUND);
                    mPaint.setColor(0xCCFFFFFF);
                    canvas.drawCircle(tap, barY, h * 0.2f, mPaint);
                    // the buzz: short arcs either side of it
                    for (int side = -1; side <= 1; side += 2) {
                        for (int i = 0; i < 2; i++) {
                            float x = tap + side * (h * 0.3f + i * h * 0.08f);
                            canvas.drawLine(x, barY - h * (0.1f - i * 0.03f), x, barY + h * (0.1f - i * 0.03f), mPaint);
                        }
                    }
                    mPaint.setStyle(Paint.Style.FILL);
                    mPaint.setStrokeCap(Paint.Cap.BUTT);
                    break;
                }
                case FX_SEEK_PILL:
                case FX_SEEK_LINE: {
                    float corner = h * 0.14f;
                    video(canvas, b, corner);
                    if (mKind == FX_SEEK_LINE) {
                        canvas.save();
                        mPath.reset();
                        mPath.addRoundRect(b, corner, corner, Path.Direction.CW);
                        canvas.clipPath(mPath);
                        float top = b.bottom - h * 0.045f;
                        mPaint.setColor(mLine);
                        canvas.drawRect(b.left, top, b.right, b.bottom, mPaint);
                        mPaint.setColor(ACCENT);
                        canvas.drawRect(b.left, top, b.left + w * 0.62f, b.bottom, mPaint);
                        canvas.restore();
                        break;
                    }
                    RectF seek = new RectF(b.left + w * 0.68f, b.top + h * 0.24f,
                            b.right - w * 0.04f, b.bottom - h * 0.24f);
                    pill(canvas, seek.left, seek.top, seek.right, seek.bottom, mBlock);
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(Math.max(1f, h * 0.025f));
                    mPaint.setStrokeCap(Paint.Cap.ROUND);
                    mPaint.setColor(mInk);
                    for (int i = 0; i < 2; i++) {
                        float x = seek.centerX() + (i - 0.5f) * h * 0.11f;
                        mPath.reset();
                        mPath.moveTo(x - h * 0.035f, cy - h * 0.16f);
                        mPath.lineTo(x + h * 0.035f, cy - h * 0.09f);
                        mPath.lineTo(x - h * 0.035f, cy - h * 0.02f);
                        canvas.drawPath(mPath, mPaint);
                    }
                    mPaint.setStyle(Paint.Style.FILL);
                    mPaint.setStrokeCap(Paint.Cap.BUTT);
                    mPaint.setTextAlign(Paint.Align.CENTER);
                    mPaint.setTextSize(h * 0.17f);
                    canvas.drawText("+10", seek.centerX(), cy + h * 0.16f, mPaint);
                    mPaint.setTextSize(h * 0.14f);
                    canvas.drawText("1:24", cx, cy + h * 0.05f, mPaint);
                    break;
                }
                case SEEK_DOT:
                case SEEK_PICTURE: {
                    float left = b.left + w * 0.08f;
                    float right = b.right - w * 0.08f;
                    float head = left + (right - left) * 0.58f;
                    float thickness = h * 0.025f;
                    block(canvas, left, cy - thickness, right, cy + thickness, mLine);
                    block(canvas, left, cy - thickness, head, cy + thickness, ACCENT);
                    if (mKind == SEEK_DOT) {
                        mPaint.setColor(ACCENT);
                        canvas.drawCircle(head, cy, h * 0.12f, mPaint);
                    } else {
                        float half = h * 0.24f;
                        RectF thumb = new RectF(head - half, cy - half, head + half, cy + half);
                        video(canvas, thumb, h * 0.08f);
                        mPaint.setColor(ACCENT);
                        mPaint.setStyle(Paint.Style.STROKE);
                        mPaint.setStrokeWidth(Math.max(1f, h * 0.025f));
                        canvas.drawRoundRect(thumb, h * 0.08f, h * 0.08f, mPaint);
                        mPaint.setStyle(Paint.Style.FILL);
                    }
                    break;
                }
                case FX_MOTION: {
                    RectF bar = new RectF(b.left, cy - h * 0.22f, b.right, cy + h * 0.22f);
                    pill(canvas, bar.left, bar.top, bar.right, bar.bottom, mBlock);
                    for (int i = 0; i < 4; i++) {
                        mPaint.setColor(mLine);
                        canvas.drawCircle(bar.left + bar.width() * (i + 0.5f) / 4, cy, bar.height() * 0.2f, mPaint);
                    }
                    // The lens on its way from the first tab to the second, a trail behind it.
                    float lens = bar.height() * 0.44f;
                    float to = bar.left + bar.width() * 1.5f / 4;
                    for (int i = 3; i >= 1; i--) {
                        mPaint.setColor((mInk & 0x00FFFFFF) | (0x18 * (4 - i)) << 24);
                        canvas.drawCircle(to - lens * 0.7f * i, cy, lens, mPaint);
                    }
                    mPaint.setColor((mInk & 0x00FFFFFF) | 0x50000000);
                    canvas.drawCircle(to, cy, lens, mPaint);
                    mPaint.setColor(ACCENT);
                    canvas.drawCircle(to, cy, bar.height() * 0.2f, mPaint);
                    break;
                }
                case FX_GLASS: {
                    // Thumbnails scrolling under the bar; the lens magnifies them.
                    float barTop = cy + h * 0.02f;
                    RectF bar = new RectF(b.left, barTop, b.right, barTop + h * 0.4f);
                    stripes(canvas, b);
                    pill(canvas, bar.left, bar.top, bar.right, bar.bottom, (mScreen & 0x00FFFFFF) | 0x66000000);
                    float lx = bar.left + bar.width() * 0.3f;
                    float ly = bar.centerY();
                    float lr = bar.height() * 0.62f;
                    canvas.save();
                    mPath.reset();
                    mPath.addCircle(lx, ly, lr, Path.Direction.CW);
                    canvas.clipPath(mPath);
                    canvas.scale(1.4f, 1.4f, lx, ly);
                    stripes(canvas, b);
                    canvas.restore();
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(Math.max(1f, h * 0.035f));
                    mPaint.setColor(0xCCFFFFFF);
                    canvas.drawCircle(lx, ly, lr, mPaint);
                    mPaint.setStyle(Paint.Style.FILL);
                    break;
                }
                case BUTTONS_SEE_THROUGH:
                case BUTTONS_MINIMAL:
                case FX_FROST: {
                    // A dark video, its buttons over it: on tinted discs, frosted ones, or bare.
                    float corner = h * 0.14f;
                    mPath.reset();
                    mPath.addRoundRect(b, corner, corner, Path.Direction.CW);
                    canvas.save();
                    canvas.clipPath(mPath);
                    mPaint.setColor(0xFF23263A);
                    canvas.drawRect(b, mPaint);
                    mPaint.setColor(0xFFFFB300);
                    canvas.drawCircle(b.left + w * 0.78f, b.top + h * 0.28f, h * 0.14f, mPaint);
                    mPaint.setColor(0xFF3A4060);
                    Path hills = new Path();
                    hills.moveTo(b.left, b.bottom);
                    hills.lineTo(b.left + w * 0.3f, b.top + h * 0.45f);
                    hills.lineTo(b.left + w * 0.55f, b.top + h * 0.7f);
                    hills.lineTo(b.left + w * 0.8f, b.top + h * 0.4f);
                    hills.lineTo(b.right, b.bottom);
                    hills.close();
                    canvas.drawPath(hills, mPaint);
                    canvas.restore();
                    float gap = h * 0.5f;
                    for (int i = -1; i <= 1; i++) {
                        float r = i == 0 ? h * 0.22f : h * 0.16f;
                        float x = cx + gap * i;
                        int direction = i < 0 ? -1 : 1;
                        if (mKind == BUTTONS_MINIMAL) {
                            // the bare icon, a size up, on its soft shadow
                            triangle(canvas, x, cy + h * 0.015f, r * 0.68f, direction, 0x66000000);
                            triangle(canvas, x, cy, r * 0.6f, direction, 0xFFFFFFFF);
                            continue;
                        }
                        boolean frosted = mKind == FX_FROST;
                        mPaint.setColor(frosted ? 0x59FFFFFF : 0x73000000);
                        canvas.drawCircle(x, cy, r, mPaint);
                        mPaint.setStyle(Paint.Style.STROKE);
                        mPaint.setStrokeWidth(Math.max(1f, h * 0.025f));
                        mPaint.setColor(frosted ? 0x99FFFFFF : 0x40FFFFFF);
                        canvas.drawCircle(x, cy, r, mPaint);
                        mPaint.setStyle(Paint.Style.FILL);
                        triangle(canvas, x, cy, r * 0.45f, direction, 0xFFFFFFFF);
                    }
                    break;
                }
                case FX_PROGRESS: {
                    float l = b.left + w * 0.06f;
                    float r = b.right - w * 0.06f;
                    float head = l + (r - l) * 0.62f;
                    float t = h * 0.035f;
                    block(canvas, l, cy - t, r, cy + t, mLine);
                    block(canvas, l, cy - t, head, cy + t, ACCENT);
                    glow(canvas, head, cy, h * 0.36f, ACCENT);
                    mPaint.setColor(ACCENT);
                    canvas.drawCircle(head, cy, h * 0.1f, mPaint);
                    mPaint.setColor(0xFFFFFFFF);
                    canvas.drawCircle(head, cy, h * 0.045f, mPaint);
                    break;
                }
                case MT_MINI_LIKE: {
                    // The song bar: cover, name, the progress ring round pause, and the heart.
                    float top = cy - h * 0.24f, bottom = cy + h * 0.24f, bh = bottom - top;
                    pill(canvas, b.left, top, b.right, bottom, mBlock);
                    mPaint.setShader(new android.graphics.LinearGradient(0, top, 0, bottom, 0xFFB45CFF, 0xFFFF6A88,
                            android.graphics.Shader.TileMode.CLAMP));
                    float art = bh * 0.68f, ax = b.left + bh * 0.2f;
                    mRect.set(ax, cy - art / 2, ax + art, cy + art / 2);
                    canvas.drawRoundRect(mRect, art * 0.22f, art * 0.22f, mPaint);
                    mPaint.setShader(null);
                    float tx = ax + art + bh * 0.18f;
                    block(canvas, tx, cy - bh * 0.2f, tx + w * 0.26f, cy - bh * 0.06f, mInk);
                    block(canvas, tx, cy + bh * 0.04f, tx + w * 0.18f, cy + bh * 0.16f, mLine);
                    float heart = b.right - bh * 0.5f, ring = heart - bh * 0.85f, rr = bh * 0.3f;
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeCap(Paint.Cap.ROUND);
                    mPaint.setStrokeWidth(h * 0.035f);
                    mPaint.setColor(mLine);
                    canvas.drawCircle(ring, cy, rr, mPaint);
                    mPaint.setColor(0xFFB45CFF);
                    mRect.set(ring - rr, cy - rr, ring + rr, cy + rr);
                    canvas.drawArc(mRect, -90, 220, false, mPaint);
                    mPaint.setStrokeCap(Paint.Cap.BUTT);
                    mPaint.setStyle(Paint.Style.FILL);
                    block(canvas, ring - rr * 0.36f, cy - rr * 0.4f, ring - rr * 0.12f, cy + rr * 0.4f, mInk);
                    block(canvas, ring + rr * 0.12f, cy - rr * 0.4f, ring + rr * 0.36f, cy + rr * 0.4f, mInk);
                    heart(canvas, heart, cy, bh * 0.36f, ACCENT);
                    break;
                }
                case MT_COVER_GLOW: {
                    // A cover with its own colour glowing out round it.
                    float art = h * 0.62f;
                    glow(canvas, cx, cy, art * 1.05f, 0xFFB45CFF);
                    glow(canvas, cx + art * 0.25f, cy + art * 0.2f, art * 0.7f, 0xFFFF6A88);
                    mPaint.setShader(new android.graphics.LinearGradient(cx - art / 2, cy - art / 2, cx + art / 2,
                            cy + art / 2, 0xFFB45CFF, 0xFFFF6A88, android.graphics.Shader.TileMode.CLAMP));
                    mRect.set(cx - art / 2, cy - art / 2, cx + art / 2, cy + art / 2);
                    canvas.drawRoundRect(mRect, art * 0.14f, art * 0.14f, mPaint);
                    mPaint.setShader(null);
                    mPaint.setColor(0xCCFFFFFF);
                    canvas.drawCircle(cx, cy, art * 0.16f, mPaint);
                    break;
                }
                case MT_BEST_PART: {
                    // The song's bar, its most replayed stretch lit, and the pill that jumps there.
                    float line = b.top + h * 0.78f;
                    block(canvas, b.left + w * 0.04f, line - h * 0.025f, b.right - w * 0.04f, line + h * 0.025f, mLine);
                    float from = b.left + w * 0.56f, to = b.left + w * 0.78f;
                    block(canvas, from, line - h * 0.04f, to, line + h * 0.04f, ACCENT);
                    float top = b.top + h * 0.18f, bottom = b.top + h * 0.52f;
                    float left = cx - w * 0.36f, right = cx + w * 0.36f;
                    pill(canvas, left, top, right, bottom, mBlock);
                    float mid = (top + bottom) / 2;
                    star(canvas, left + (bottom - top) * 0.55f, mid, (bottom - top) * 0.24f, ACCENT);
                    mPaint.setColor(mInk);
                    mPaint.setTextSize(h * 0.17f);
                    mPaint.setTextAlign(Paint.Align.LEFT);
                    mPaint.setFakeBoldText(true);
                    canvas.drawText("Best part", left + (bottom - top) * 0.95f, mid + h * 0.06f, mPaint);
                    mPaint.setFakeBoldText(false);
                    mPath.reset(); // the pill points at the lit stretch
                    float tip = (from + to) / 2;
                    mPath.moveTo(tip - h * 0.05f, bottom);
                    mPath.lineTo(tip + h * 0.05f, bottom);
                    mPath.lineTo(tip, bottom + h * 0.07f);
                    mPath.close();
                    mPaint.setColor(mBlock);
                    canvas.drawPath(mPath, mPaint);
                    break;
                }
                case MT_LYRICS_LINE: {
                    // The sung line lit over the song's bar, the next one dim under it.
                    mPaint.setColor(mInk);
                    mPaint.setTextSize(h * 0.17f);
                    mPaint.setTextAlign(Paint.Align.CENTER);
                    mPaint.setFakeBoldText(true);
                    canvas.drawText("\u266A La la la", cx, b.top + h * 0.38f, mPaint);
                    mPaint.setFakeBoldText(false);
                    block(canvas, cx - w * 0.26f, b.top + h * 0.48f, cx + w * 0.26f, b.top + h * 0.54f, mLine);
                    float line = b.top + h * 0.76f;
                    block(canvas, b.left + w * 0.06f, line - h * 0.025f, b.right - w * 0.06f, line + h * 0.025f, mLine);
                    block(canvas, b.left + w * 0.06f, line - h * 0.025f, b.left + w * 0.42f, line + h * 0.025f, ACCENT);
                    break;
                }
                case MT_LYRICS_HINT: {
                    // The pill in the sung line's place, over the song's name.
                    float top = b.top + h * 0.2f, bottom = b.top + h * 0.5f;
                    float left = cx - w * 0.4f, right = cx + w * 0.4f;
                    pill(canvas, left, top, right, bottom, mBlock);
                    float mid = (top + bottom) / 2, r = (bottom - top) * 0.16f;
                    mPaint.setColor(mInk);
                    mPaint.setTextSize(h * 0.15f);
                    mPaint.setTextAlign(Paint.Align.LEFT);
                    mPaint.setFakeBoldText(true);
                    canvas.drawText("Lyrics", left + (bottom - top) * 0.45f, mid + h * 0.05f, mPaint);
                    mPaint.setFakeBoldText(false);
                    float x = right - (bottom - top) * 0.45f;
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(h * 0.025f);
                    mPaint.setStrokeCap(Paint.Cap.ROUND);
                    canvas.drawLine(x - r, mid - r, x + r, mid + r, mPaint);
                    canvas.drawLine(x - r, mid + r, x + r, mid - r, mPaint);
                    mPaint.setStyle(Paint.Style.FILL);
                    block(canvas, b.left + w * 0.1f, b.top + h * 0.64f, b.left + w * 0.7f, b.top + h * 0.74f, mInk);
                    block(canvas, b.left + w * 0.1f, b.top + h * 0.8f, b.left + w * 0.45f, b.top + h * 0.86f, mLine);
                    break;
                }
                case MT_COMMENTS: {
                    // The song's cover above, Comments sliding up over it.
                    float corner = h * 0.14f;
                    mPath.reset();
                    mPath.addRoundRect(b, corner, corner, Path.Direction.CW);
                    canvas.save();
                    canvas.clipPath(mPath);
                    mPaint.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.bottom, 0xFFB45CFF, 0xFFFF6A88,
                            android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawRect(b, mPaint);
                    mPaint.setShader(null);
                    float sheet = b.top + h * 0.36f;
                    mRect.set(b.left, sheet, b.right, b.bottom + corner);
                    mPaint.setColor(mScreen);
                    canvas.drawRoundRect(mRect, corner, corner, mPaint);
                    block(canvas, cx - w * 0.08f, sheet + h * 0.05f, cx + w * 0.08f, sheet + h * 0.08f, mLine);
                    for (int i = 0; i < 2; i++) {
                        float y = sheet + h * (0.2f + i * 0.22f);
                        mPaint.setColor(i == 0 ? 0xFF5E9BFF : 0xFFFFB86B);
                        canvas.drawCircle(b.left + w * 0.12f, y + h * 0.04f, h * 0.06f, mPaint);
                        block(canvas, b.left + w * 0.22f, y, b.left + w * (i == 0 ? 0.8f : 0.66f), y + h * 0.04f, mInk);
                        block(canvas, b.left + w * 0.22f, y + h * 0.07f, b.left + w * 0.5f, y + h * 0.1f, mLine);
                    }
                    canvas.restore();
                    break;
                }
                case MT_SPEED_DIAL: {
                    // Listen again as a grid of covers.
                    int[] colors = {0xFFB45CFF, 0xFFFF6A88, 0xFF5E9BFF, 0xFFFFB86B, 0xFF4FD8FF, 0xFF30D158};
                    float gap = h * 0.08f, cell = (h - gap * 3) / 2;
                    float left = cx - (cell * 3 + gap * 2) / 2;
                    for (int i = 0; i < 6; i++) {
                        float x = left + (i % 3) * (cell + gap), y = b.top + gap + (i / 3) * (cell + gap);
                        mPaint.setColor(colors[i]);
                        mRect.set(x, y, x + cell, y + cell);
                        canvas.drawRoundRect(mRect, cell * 0.2f, cell * 0.2f, mPaint);
                    }
                    break;
                }
                case MT_HIGH_REFRESH: {
                    // 120 racing by, speed lines behind it.
                    mPaint.setColor(mLine);
                    for (int i = 0; i < 3; i++) {
                        float y = cy + h * (i - 1) * 0.16f;
                        block(canvas, b.left + w * (0.04f + 0.06f * (i % 2)), y - h * 0.025f, b.left + w * 0.3f, y + h * 0.025f, mLine);
                    }
                    mPaint.setColor(ACCENT);
                    mPaint.setTextSize(h * 0.42f);
                    mPaint.setTextAlign(Paint.Align.LEFT);
                    mPaint.setFakeBoldText(true);
                    mPaint.setTextSkewX(-0.2f);
                    canvas.drawText("120", b.left + w * 0.34f, cy + h * 0.15f, mPaint);
                    mPaint.setTextSkewX(0f);
                    mPaint.setFakeBoldText(false);
                    mPaint.setColor(mInk);
                    mPaint.setTextSize(h * 0.18f);
                    canvas.drawText("Hz", b.left + w * 0.8f, cy + h * 0.15f, mPaint);
                    break;
                }
                case MT_VOLUME: {
                    // The volume bar, two thirds lit, a small speaker and a loud one at its ends.
                    float line = h * 0.035f, left = b.left + w * 0.2f, right = b.right - w * 0.2f;
                    block(canvas, left, cy - line, right, cy + line, mLine);
                    block(canvas, left, cy - line, left + (right - left) * 0.66f, cy + line, ACCENT);
                    float side = h * 0.09f;
                    for (int end = 0; end < 2; end++) {
                        float x = end == 0 ? b.left + w * 0.1f : b.right - w * 0.12f;
                        block(canvas, x - side * 0.6f, cy - side * 0.5f, x, cy + side * 0.5f, mInk);
                        mPath.reset(); // the cone
                        mPath.moveTo(x - side * 0.2f, cy - side * 0.5f);
                        mPath.lineTo(x + side * 0.6f, cy - side * 1.2f);
                        mPath.lineTo(x + side * 0.6f, cy + side * 1.2f);
                        mPath.lineTo(x - side * 0.2f, cy + side * 0.5f);
                        mPath.close();
                        mPaint.setColor(mInk);
                        canvas.drawPath(mPath, mPaint);
                        if (end == 1) { // the loud one's waves
                            block(canvas, x + side, cy - side * 0.7f, x + side * 1.35f, cy + side * 0.7f, mInk);
                        }
                    }
                    break;
                }
                case MT_FORMAT: {
                    // The song's pill: an OPUS badge in the cover's colour, then its kbps.
                    float top = cy - h * 0.17f, bottom = cy + h * 0.17f;
                    float left = cx - w * 0.38f, right = cx + w * 0.38f;
                    pill(canvas, left, top, right, bottom, mBlock);
                    float badge = left + (bottom - top) * 0.5f;
                    block(canvas, badge, cy - h * 0.09f, badge + w * 0.2f, cy + h * 0.09f, 0xFFB45CFF);
                    mPaint.setColor(0xFFFFFFFF); // on the badge's purple in either theme
                    mPaint.setTextSize(h * 0.11f);
                    mPaint.setTextAlign(Paint.Align.CENTER);
                    mPaint.setFakeBoldText(true);
                    canvas.drawText("OPUS", badge + w * 0.1f, cy + h * 0.04f, mPaint);
                    mPaint.setFakeBoldText(false);
                    mPaint.setColor(mInk);
                    mPaint.setTextSize(h * 0.14f);
                    mPaint.setTextAlign(Paint.Align.LEFT);
                    canvas.drawText("164 kbps", badge + w * 0.25f, cy + h * 0.05f, mPaint);
                    break;
                }
                case FX_SEARCH: {
                    // The screen's edge alight in Siri's colours, Search's bar at the top.
                    RectF screen = new RectF(b.left + h * 0.08f, b.top + h * 0.08f, b.right - h * 0.08f, b.bottom - h * 0.08f);
                    float corner = h * 0.16f;
                    mPaint.setColor(mScreen);
                    canvas.drawRoundRect(screen, corner, corner, mPaint);
                    mPaint.setShader(new android.graphics.SweepGradient(cx, cy, SIRI, null));
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(h * 0.1f);
                    mPaint.setAlpha(0x66);
                    canvas.drawRoundRect(screen, corner, corner, mPaint);
                    mPaint.setStrokeWidth(h * 0.04f);
                    mPaint.setAlpha(0xFF);
                    canvas.drawRoundRect(screen, corner, corner, mPaint);
                    mPaint.setShader(null);
                    mPaint.setStyle(Paint.Style.FILL);
                    pill(canvas, screen.left + h * 0.14f, screen.top + h * 0.14f, screen.right - h * 0.14f,
                            screen.top + h * 0.32f, mBlock);
                    break;
                }
                case FX_TYPING: {
                    float top = cy - h * 0.22f;
                    float bottom = cy + h * 0.22f;
                    pill(canvas, b.left, top, b.right, bottom, mBlock);
                    float glass = (bottom - top) * 0.28f;
                    magnifier(canvas, b.left + (bottom - top) * 0.55f, cy, glass, mInk);
                    float textLeft = b.left + (bottom - top) * 1.05f;
                    float textRight = b.right - w * 0.22f;
                    mPaint.setShader(new android.graphics.LinearGradient(textLeft, 0, textRight, 0, SIRI, null,
                            android.graphics.Shader.TileMode.CLAMP));
                    mRect.set(textLeft, cy - h * 0.06f, textRight, cy + h * 0.06f);
                    canvas.drawRoundRect(mRect, h * 0.06f, h * 0.06f, mPaint);
                    mPaint.setShader(null);
                    block(canvas, textRight + w * 0.03f, cy - h * 0.12f, textRight + w * 0.05f, cy + h * 0.12f, mInk); // the caret
                    break;
                }
                case HAPTIC_LIGHT:
                case HAPTIC_MEDIUM:
                case HAPTIC_STRONG: {
                    // A phone, and its buzz in waves either side: more of them, and bolder, the stronger.
                    int waves = mKind - HAPTIC_LIGHT + 1;
                    float pw = h * 0.34f;
                    float ph = h * 0.68f;
                    mRect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
                    mPaint.setColor(mBlock);
                    canvas.drawRoundRect(mRect, pw * 0.22f, pw * 0.22f, mPaint);
                    pill(canvas, cx - pw * 0.18f, cy - ph / 2 + h * 0.05f, cx + pw * 0.18f, cy - ph / 2 + h * 0.08f, mLine);
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeCap(Paint.Cap.ROUND);
                    mPaint.setStrokeWidth(h * (0.035f + 0.01f * waves));
                    mPaint.setColor(ACCENT);
                    for (int i = 0; i < waves; i++) {
                        mPaint.setAlpha(255 - i * 70);
                        float r = pw / 2 + h * (0.1f + 0.11f * i);
                        mRect.set(cx - r, cy - r, cx + r, cy + r);
                        canvas.drawArc(mRect, -32, 64, false, mPaint);
                        canvas.drawArc(mRect, 148, 64, false, mPaint);
                    }
                    mPaint.setAlpha(255);
                    mPaint.setStrokeCap(Paint.Cap.BUTT);
                    mPaint.setStyle(Paint.Style.FILL);
                    break;
                }
                case FX_REFRESH: {
                    // Pull to refresh's spinner, and the pop it makes.
                    float sx = cx - h * 0.3f;
                    mPaint.setColor(mBlock);
                    canvas.drawCircle(sx, cy, h * 0.32f, mPaint);
                    float ring = h * 0.17f;
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeCap(Paint.Cap.ROUND);
                    mPaint.setStrokeWidth(h * 0.06f);
                    mPaint.setColor(ACCENT);
                    mRect.set(sx - ring, cy - ring, sx + ring, cy + ring);
                    canvas.drawArc(mRect, -60, 280, false, mPaint);
                    mPaint.setColor(mInk);
                    mPaint.setStrokeWidth(h * 0.05f);
                    for (int i = 1; i <= 2; i++) {
                        float wave = h * (0.16f + 0.14f * i);
                        mRect.set(sx + h * 0.2f - wave, cy - wave, sx + h * 0.2f + wave, cy + wave);
                        canvas.drawArc(mRect, -35, 70, false, mPaint);
                    }
                    mPaint.setStrokeCap(Paint.Cap.BUTT);
                    mPaint.setStyle(Paint.Style.FILL);
                    break;
                }
                case FX_SHORTS: {
                    // A shelf of portrait tiles, off the edge.
                    canvas.save();
                    canvas.clipRect(b);
                    float l = b.left + w * 0.05f;
                    block(canvas, l, b.top + h * 0.06f, l + w * 0.32f, b.top + h * 0.15f, mLine);
                    float tileH = h * 0.7f;
                    float tileW = tileH * 0.5625f;
                    for (float x = l; x < b.right; x += tileW + h * 0.08f) {
                        block(canvas, x, b.top + h * 0.24f, x + tileW, b.top + h * 0.24f + tileH, mBlock);
                        block(canvas, x + tileW * 0.15f, b.top + h * 0.8f, x + tileW * 0.7f, b.top + h * 0.86f, mLine);
                    }
                    canvas.restore();
                    break;
                }
                default:
                    break;
            }
        }

        /** Three thumbnails side by side (Liquid glass's picture draws them twice: plain and magnified). */
        private void stripes(Canvas canvas, RectF b) {
            int[] colors = {0xFFFF453A, 0xFFFFB300, 0xFF0A84FF};
            float gap = b.width() * 0.04f;
            float cell = (b.width() - gap * 2) / 3;
            for (int i = 0; i < 3; i++) {
                float x = b.left + i * (cell + gap);
                block(canvas, x, b.top, x + cell, b.top + b.height() * 0.62f, colors[i]);
            }
        }

        private void glow(Canvas canvas, float cx, float cy, float radius, int color) {
            mPaint.setShader(new android.graphics.RadialGradient(cx, cy, radius,
                    new int[] {(color & 0x00FFFFFF) | 0xA0000000, color & 0x00FFFFFF}, null,
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, mPaint);
            mPaint.setShader(null);
        }

        private void magnifier(Canvas canvas, float cx, float cy, float size, int color) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeCap(Paint.Cap.ROUND);
            mPaint.setStrokeWidth(Math.max(1f, size * 0.28f));
            mPaint.setColor(color);
            float r = size * 0.62f;
            float ox = cx - size * 0.15f;
            float oy = cy - size * 0.15f;
            canvas.drawCircle(ox, oy, r, mPaint);
            canvas.drawLine(ox + r * 0.72f, oy + r * 0.72f, cx + size * 0.75f, cy + size * 0.75f, mPaint);
            mPaint.setStrokeCap(Paint.Cap.BUTT);
            mPaint.setStyle(Paint.Style.FILL);
        }

        /** A play-style triangle, pointing right ({@code direction} 1) or left (-1). */
        private void triangle(Canvas canvas, float cx, float cy, float size, int direction, int color) {
            mPaint.setColor(color);
            Path path = new Path();
            path.moveTo(cx - size * 0.7f * direction, cy - size);
            path.lineTo(cx + size * direction, cy);
            path.lineTo(cx - size * 0.7f * direction, cy + size);
            path.close();
            canvas.drawPath(path, mPaint);
        }

        /** A little dark video frame: a sun over hills. */
        private void video(Canvas canvas, RectF r, float corner) {
            mPath.reset();
            mPath.addRoundRect(r, corner, corner, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(mPath);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(0xFF23263A);
            canvas.drawRect(r, mPaint);
            mPaint.setColor(0xFFFFB300);
            canvas.drawCircle(r.left + r.width() * 0.75f, r.top + r.height() * 0.3f, r.height() * 0.14f, mPaint);
            mPaint.setColor(0xFF3A4060);
            Path hills = new Path();
            hills.moveTo(r.left, r.bottom);
            hills.lineTo(r.left + r.width() * 0.35f, r.top + r.height() * 0.45f);
            hills.lineTo(r.left + r.width() * 0.6f, r.top + r.height() * 0.7f);
            hills.lineTo(r.left + r.width() * 0.85f, r.top + r.height() * 0.4f);
            hills.lineTo(r.right, r.bottom);
            hills.close();
            canvas.drawPath(hills, mPaint);
            canvas.restore();
        }

        private void pill(Canvas canvas, float left, float top, float right, float bottom, int color) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(color);
            mRect.set(left, top, right, bottom);
            canvas.drawRoundRect(mRect, mRect.height() / 2, mRect.height() / 2, mPaint);
        }

        /** A landscape thumbnail: hills under a sun, and where along the video its frame is from. */
        private void thumbnail(Canvas canvas, RectF b) {
            float h = Math.min(b.height(), b.width() * 0.5625f);
            RectF t = new RectF(b.left, b.centerY() - h / 2, b.right, b.centerY() + h / 2);
            float corner = h * 0.14f;
            mPath.reset();
            mPath.addRoundRect(t, corner, corner, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(mPath);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mBlock);
            canvas.drawRect(t, mPaint);
            float position = mKind == THUMB_START ? 0.12f : mKind == THUMB_MIDDLE ? 0.5f : mKind == THUMB_END ? 0.88f : 0.7f;
            mPaint.setColor(0xFFFFB300);
            canvas.drawCircle(t.left + t.width() * position, t.top + h * 0.3f, h * 0.13f, mPaint);
            mPaint.setColor(mLine);
            Path hills = new Path();
            hills.moveTo(t.left, t.bottom);
            hills.lineTo(t.left + t.width() * 0.3f, t.top + h * 0.5f);
            hills.lineTo(t.left + t.width() * 0.5f, t.top + h * 0.7f);
            hills.lineTo(t.left + t.width() * 0.72f, t.top + h * 0.42f);
            hills.lineTo(t.right, t.bottom);
            hills.close();
            canvas.drawPath(hills, mPaint);
            if (mKind == THUMB_DEFAULT) {
                // The uploader's own: a title card's bold lettering.
                block(canvas, t.left + t.width() * 0.08f, t.top + h * 0.62f, t.left + t.width() * 0.6f, t.top + h * 0.8f, ACCENT);
            } else {
                float track = t.bottom - h * 0.06f;
                mPaint.setColor(0x66FFFFFF);
                canvas.drawRect(t.left, track, t.right, t.bottom, mPaint);
                mPaint.setColor(ACCENT);
                canvas.drawRect(t.left, track, t.left + t.width() * position, t.bottom, mPaint);
                if (mKind != FX_WATCHED) { // the watched line has no scrubber
                    canvas.drawCircle(t.left + t.width() * position, track, h * 0.08f, mPaint);
                }
            }
            canvas.restore();
        }

        private void heart(Canvas canvas, float cx, float cy, float size, int color) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(color);
            float r = size * 0.3f;
            canvas.drawCircle(cx - r * 0.95f, cy - r * 0.5f, r, mPaint);
            canvas.drawCircle(cx + r * 0.95f, cy - r * 0.5f, r, mPaint);
            mPath.reset();
            mPath.moveTo(cx - r * 1.9f, cy - r * 0.3f);
            mPath.lineTo(cx + r * 1.9f, cy - r * 0.3f);
            mPath.lineTo(cx, cy + size * 0.62f);
            mPath.close();
            canvas.drawPath(mPath, mPaint);
        }

        private void star(Canvas canvas, float cx, float cy, float r, int color) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(color);
            mPath.reset();
            for (int i = 0; i < 10; i++) {
                double a = Math.PI / 5 * i - Math.PI / 2;
                float rad = i % 2 == 0 ? r : r * 0.45f;
                float x = cx + (float) (rad * Math.cos(a)), y = cy + (float) (rad * Math.sin(a));
                if (i == 0) mPath.moveTo(x, y); else mPath.lineTo(x, y);
            }
            mPath.close();
            canvas.drawPath(mPath, mPaint);
        }

        private void block(Canvas canvas, float left, float top, float right, float bottom, int color) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(color);
            mRect.set(left, top, right, bottom);
            float radius = Math.min(mRect.height(), mRect.width()) * 0.3f;
            canvas.drawRoundRect(mRect, radius, radius, mPaint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
