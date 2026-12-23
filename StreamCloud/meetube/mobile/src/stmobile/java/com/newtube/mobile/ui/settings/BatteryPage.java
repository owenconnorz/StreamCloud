package com.newtube.mobile.ui.settings;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.color.MaterialColors;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.browse.HomePreview;
import com.newtube.mobile.ui.common.AppFont;
import com.newtube.mobile.ui.common.BatterySaver;
import com.newtube.mobile.ui.common.Glass;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.HighRefresh;
import com.newtube.mobile.ui.common.HomeEffect;
import com.newtube.mobile.ui.common.RgbGlow;
import com.newtube.mobile.ui.common.UsageStats;
import com.newtube.mobile.ui.playback.AmbientGlow;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * MEETUBE(battery): Settings > Battery Saver. A stats card (battery per hour on a ring, the week's watch
 * time, today's numbers and seven daily bars), a Save battery card with the heavy settings that are on
 * now, each one tap away, and what the phone's Battery Saver does to the effects (issue #93).
 */
final class BatteryPage {
    /** Battery per hour at a full ring; a phone playing video rarely drains faster. */
    private static final int RING_FULL_PERCENT = 20;

    private BatteryPage() {
    }

    static SettingsPages.Page page(Context context) {
        String title = context.getString(R.string.mobile_settings_battery);
        List<SettingsRow> rows = new ArrayList<>();
        UsageStats.flush();
        SettingsRow stats = SettingsRow.custom(title, (parent, page) -> statsCard(parent.getContext()));
        stats.carded = true;
        rows.add(stats);

        rows.add(SettingsRow.header(context.getString(R.string.mobile_battery_save_header)));
        List<Tip> tips = tips(context); // read once: a tip turned off stays listed, to turn back on
        SettingsRow save = SettingsRow.custom(title, (parent, page) -> saveCard(parent.getContext(), tips, page));
        save.carded = true;
        rows.add(save);

        rows.add(SettingsRow.header(context.getString(R.string.mobile_battery_effects_header)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_battery_manual),
                context.getString(R.string.mobile_settings_battery_manual_summary),
                () -> BatterySaver.isManual(context), on -> BatterySaver.setManual(context, on)));
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_battery_when))
                .option(context.getString(R.string.mobile_settings_battery_light),
                        context.getString(R.string.mobile_settings_battery_light_desc), BatterySaver.LIGHT)
                .option(context.getString(R.string.mobile_settings_battery_keep),
                        context.getString(R.string.mobile_settings_battery_keep_desc), BatterySaver.KEEP)
                .bind(() -> BatterySaver.mode(context), mode -> BatterySaver.setMode(context, mode)));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_battery_note)));
        return new SettingsPages.Page(title, rows);
    }

    // ---- Stats card ----

    private static View statsCard(Context context) {
        int accent = accent(context);
        LinearLayout root = column(context, 18, 20);

        long weekMs = 0;
        long weekPercent = 0;
        long weekUnplugged = 0;
        long[] dayMs = new long[7];
        for (int day = 0; day < 7; day++) {
            dayMs[day] = playedMs(day);
            weekMs += dayMs[day];
            weekPercent += UsageStats.batteryPercent(day);
            weekUnplugged += UsageStats.unpluggedMs(day);
        }
        // Under 15 minutes on battery, one whole percent more or less swings the rate too far to show.
        int rate = weekUnplugged < 15 * 60_000 ? -1 : (int) Math.round(weekPercent * 3_600_000d / weekUnplugged);

        // Ring | the week in big type
        LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Ring ring = new Ring(context, accent, rate);
        top.addView(ring, new LinearLayout.LayoutParams(dp(context, 116), dp(context, 116)));
        LinearLayout week = new LinearLayout(context);
        week.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams weekParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        weekParams.setMarginStart(dp(context, 18));
        top.addView(week, weekParams);
        TextView big = text(context, UsageStats.duration(weekMs), 30, onSurface(context), true);
        week.addView(big);
        week.addView(text(context, context.getString(R.string.mobile_battery_week_label), 13, secondary(context), false));
        TextView used = text(context, context.getString(R.string.mobile_battery_week_used, weekPercent), 14, onSurface(context), true);
        used.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_settings_battery, 0, 0, 0);
        used.setCompoundDrawableTintList(ColorStateList.valueOf(accent));
        used.setCompoundDrawablePadding(dp(context, 6));
        used.setGravity(Gravity.CENTER_VERTICAL);
        week.addView(used, margins(context, 0, 10));
        TextView verdict = text(context, context.getString(rate < 0 ? R.string.mobile_battery_rate_measuring
                : rate < 8 ? R.string.mobile_battery_rate_light : rate < 15 ? R.string.mobile_battery_rate_average
                : R.string.mobile_battery_rate_heavy), 12, rate < 0 ? secondary(context) : accent, rate >= 0);
        verdict.setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4));
        verdict.setBackground(pill(context, rate < 0 ? ContextCompat.getColor(context, R.color.mobile_color_pill)
                : withAlpha(accent, 0.16f)));
        LinearLayout.LayoutParams verdictParams = margins(context, 0, 8);
        verdictParams.width = ViewGroup.LayoutParams.WRAP_CONTENT;
        week.addView(verdict, verdictParams);
        root.addView(top);

        // Today | battery today | daily average
        LinearLayout tiles = new LinearLayout(context);
        tile(tiles, UsageStats.duration(dayMs[0]), context.getString(R.string.mobile_battery_tile_today));
        tile(tiles, context.getString(R.string.mobile_battery_percent, UsageStats.batteryPercent(0)),
                context.getString(R.string.mobile_battery_tile_battery));
        tile(tiles, UsageStats.duration(weekMs / 7), context.getString(R.string.mobile_stats_avg));
        root.addView(tiles, margins(context, 0, 18));

        // Seven bars, oldest first; tap one for its day
        long max = 1;
        for (long ms : dayMs) max = Math.max(max, ms);
        LinearLayout bars = new LinearLayout(context);
        bars.setGravity(Gravity.BOTTOM);
        LinearLayout labels = new LinearLayout(context);
        TextView footer = text(context, context.getString(R.string.mobile_stats_tap), 12, secondary(context), false);
        footer.setGravity(Gravity.CENTER);
        for (int i = 6; i >= 0; i--) {
            int daysAgo = i;
            LinearLayout column = new LinearLayout(context);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            long percent = UsageStats.batteryPercent(i);
            TextView cap = text(context, percent > 0 ? context.getString(R.string.mobile_battery_percent, percent) : "",
                    10, secondary(context), false);
            column.addView(cap);
            View bar = new View(context);
            GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[] {withAlpha(accent, 0.55f), accent});
            shape.setCornerRadius(dp(context, 7));
            bar.setBackground(shape);
            bar.setAlpha(i == 0 ? 1f : 0.45f);
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(dp(context, 22),
                    Math.max(dp(context, 5), (int) (dp(context, 76) * dayMs[i] / max)));
            barParams.topMargin = dp(context, 3);
            column.addView(bar, barParams);
            bars.addView(column, new LinearLayout.LayoutParams(0, dp(context, 96), 1f));

            TextView label = text(context, UsageStats.weekday(i), 11, i == 0 ? onSurface(context) : secondary(context), i == 0);
            label.setGravity(Gravity.CENTER);
            labels.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            column.setOnClickListener(v -> {
                Haptics.tick(v);
                for (int k = 0; k < bars.getChildCount(); k++) {
                    boolean lit = 6 - k == daysAgo;
                    ((ViewGroup) bars.getChildAt(k)).getChildAt(1).animate().alpha(lit ? 1f : 0.45f).setDuration(150).start();
                    TextView l = (TextView) labels.getChildAt(k);
                    l.setTextColor(lit ? onSurface(context) : secondary(context));
                    l.setTypeface(lit ? AppFont.bold(context) : AppFont.medium(context));
                }
                footer.setText(context.getString(R.string.mobile_battery_day, dayName(context, daysAgo),
                        UsageStats.duration(dayMs[daysAgo]), UsageStats.batteryPercent(daysAgo)));
            });
        }
        root.addView(bars, margins(context, 0, 20));
        root.addView(labels, margins(context, 0, 6));
        root.addView(footer, margins(context, 0, 10));

        TextView note = text(context, context.getString(R.string.mobile_battery_stats_note), 11, secondary(context), false);
        note.setGravity(Gravity.CENTER);
        note.setAlpha(0.8f);
        root.addView(note, margins(context, 0, 14));
        return root;
    }

    private static void tile(LinearLayout row, String value, String label) {
        Context context = row.getContext();
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(context, 6), dp(context, 12), dp(context, 6), dp(context, 12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(context, 16));
        bg.setColor(ContextCompat.getColor(context, R.color.mobile_color_pill));
        tile.setBackground(bg);
        TextView v = text(context, value, 18, onSurface(context), true);
        v.setGravity(Gravity.CENTER);
        tile.addView(v);
        TextView l = text(context, label, 11, secondary(context), false);
        l.setGravity(Gravity.CENTER);
        l.setMaxLines(1);
        tile.addView(l);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (row.getChildCount() > 0) params.setMarginStart(dp(context, 8));
        row.addView(tile, params);
    }

    private static String dayName(Context context, int daysAgo) {
        if (daysAgo == 0) return context.getString(R.string.mobile_stats_today);
        Calendar day = Calendar.getInstance();
        day.add(Calendar.DAY_OF_YEAR, -daysAgo);
        return new java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(day.getTime());
    }

    private static long playedMs(int daysAgo) {
        return UsageStats.watchMs(daysAgo) + UsageStats.listenMs(daysAgo);
    }

    /** Battery per hour on a round gauge: the share of {@link #RING_FULL_PERCENT}, the number in the middle. */
    private static final class Ring extends View {
        private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mArc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mBig = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mSmall = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mBox = new RectF();
        private final int mRate;
        private final String mLabel;
        private float mShown;

        Ring(Context context, int accent, int rate) {
            super(context);
            mRate = rate;
            float stroke = dp(context, 11);
            mTrack.setStyle(Paint.Style.STROKE);
            mTrack.setStrokeWidth(stroke);
            mTrack.setColor(ContextCompat.getColor(context, R.color.mobile_color_track));
            mArc.setStyle(Paint.Style.STROKE);
            mArc.setStrokeWidth(stroke);
            mArc.setStrokeCap(Paint.Cap.ROUND);
            mArc.setColor(accent);
            mBig.setTypeface(AppFont.bold(context));
            mBig.setColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface));
            mBig.setTextAlign(Paint.Align.CENTER);
            mBig.setTextSize(sp(context, rate < 0 ? 22 : 28));
            mSmall.setTypeface(AppFont.medium(context));
            mSmall.setColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary));
            mSmall.setTextAlign(Paint.Align.CENTER);
            mSmall.setTextSize(sp(context, 11));
            mLabel = context.getString(rate < 0 ? R.string.mobile_battery_measuring : R.string.mobile_battery_per_hour);
            float target = rate < 0 ? 0f : Math.min(1f, Math.max(0.03f, rate / (float) RING_FULL_PERCENT));
            if (BatterySaver.animationsEnabled(context)) {
                android.animation.ValueAnimator grow = android.animation.ValueAnimator.ofFloat(0f, target);
                grow.setDuration(900);
                grow.setInterpolator(new android.view.animation.DecelerateInterpolator(2f));
                grow.addUpdateListener(a -> {
                    mShown = (float) a.getAnimatedValue();
                    invalidate();
                });
                grow.setStartDelay(150);
                grow.start();
            } else {
                mShown = target;
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float half = mTrack.getStrokeWidth() / 2f;
            mBox.set(half, half, getWidth() - half, getHeight() - half);
            canvas.drawArc(mBox, 0, 360, false, mTrack);
            if (mShown > 0) canvas.drawArc(mBox, -90, 360 * mShown, false, mArc);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            String big = mRate < 0 ? "…" : getContext().getString(R.string.mobile_battery_percent, mRate);
            canvas.drawText(big, cx, cy + mBig.getTextSize() * 0.25f, mBig);
            canvas.drawText(mLabel, cx, cy + mBig.getTextSize() * 0.25f + mSmall.getTextSize() * 1.6f, mSmall);
        }
    }

    // ---- Save battery card ----

    /** One battery-heavy setting: what it is, why it costs, and how to switch it. */
    private static final class Tip {
        final int icon;
        final String title;
        final String reason;
        final boolean saveslot;
        final BooleanSupplier on;
        final SettingsRow.Toggle set;
        boolean restart;

        Tip(int icon, String title, String reason, boolean savesLot, BooleanSupplier on, SettingsRow.Toggle set) {
            this.icon = icon;
            this.title = title;
            this.reason = reason;
            this.saveslot = savesLot;
            this.on = on;
            this.set = set;
        }
    }

    /**
     * The battery-heavy settings that are on when the page opens. Turned back on, a setting with several
     * values gets the one it had. ponytail: video quality is left out, its presets need the Quality page's
     * own rules; add it if 4K on a phone screen shows up in reports.
     */
    private static List<Tip> tips(Context context) {
        List<Tip> tips = new ArrayList<>();
        if (HighRefresh.isEnabled(context)) {
            tips.add(new Tip(R.drawable.ic_player_speed, context.getString(R.string.mobile_settings_high_refresh),
                    context.getString(R.string.mobile_battery_suggest_refresh, HighRefresh.topRate(context)), true,
                    () -> HighRefresh.isEnabled(context), on -> HighRefresh.setEnabled(context, on)));
        }
        int homeAutoplay = HomePreview.mode(context);
        if (homeAutoplay != HomePreview.OFF) {
            tips.add(new Tip(R.drawable.ic_nav_home_outline, context.getString(R.string.mobile_settings_home_autoplay),
                    context.getString(R.string.mobile_battery_suggest_autoplay), true,
                    () -> HomePreview.mode(context) != HomePreview.OFF,
                    on -> HomePreview.setMode(context, on ? homeAutoplay : HomePreview.OFF)));
        }
        int feedAutoplay = HomePreview.feedMode(context);
        if (feedAutoplay != HomePreview.OFF) {
            tips.add(new Tip(R.drawable.ic_settings_feeds, context.getString(R.string.mobile_settings_feed_autoplay),
                    context.getString(R.string.mobile_battery_suggest_autoplay), true,
                    () -> HomePreview.feedMode(context) != HomePreview.OFF,
                    on -> HomePreview.setFeedMode(context, on ? feedAutoplay : HomePreview.OFF)));
        }
        boolean ambient = AmbientGlow.isOn(context);
        boolean ambientShorts = AmbientGlow.isOnShorts(context);
        if (ambient || ambientShorts) {
            tips.add(new Tip(R.drawable.ic_meetune_ambient, context.getString(R.string.mobile_settings_ambient),
                    context.getString(R.string.mobile_battery_suggest_ambient), false,
                    () -> AmbientGlow.isOn(context) || AmbientGlow.isOnShorts(context), on -> {
                        AmbientGlow.setOn(context, on && ambient);
                        AmbientGlow.setOnShorts(context, on && ambientShorts);
                    }));
        }
        int effect = HomeEffect.get(context);
        if (effect != HomeEffect.OFF) {
            tips.add(new Tip(R.drawable.ic_effects_sparkle, context.getString(R.string.mobile_settings_home_effect),
                    context.getString(R.string.mobile_battery_suggest_effect), false,
                    () -> HomeEffect.get(context) != HomeEffect.OFF,
                    on -> HomeEffect.set(context, on ? effect : HomeEffect.OFF)));
        }
        if (Glass.isLiquid(context)) {
            Tip glass = new Tip(R.drawable.ic_settings_customize, context.getString(R.string.mobile_settings_liquid_glass),
                    context.getString(R.string.mobile_battery_suggest_glass), false,
                    () -> Glass.isLiquid(context), on -> Glass.setLiquid(context, on));
            glass.restart = true;
            tips.add(glass);
        }
        if (RgbGlow.isRgb(context)) {
            tips.add(new Tip(R.drawable.ic_settings_customize, context.getString(R.string.mobile_battery_rgb),
                    context.getString(R.string.mobile_battery_suggest_rgb), false,
                    () -> RgbGlow.isRgb(context), on -> RgbGlow.setRgb(context, on)));
        }
        return tips;
    }

    private static View saveCard(Context context, List<Tip> tips, SettingsAdapter.Listener page) {
        int accent = accent(context);
        LinearLayout root = column(context, 18, 18);

        LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = new ImageView(context);
        int badgePad = dp(context, 10);
        badge.setPadding(badgePad, badgePad, badgePad, badgePad);
        badge.setBackground(circle(withAlpha(accent, 0.16f)));
        badge.setImageTintList(ColorStateList.valueOf(accent));
        head.addView(badge, new LinearLayout.LayoutParams(dp(context, 46), dp(context, 46)));
        LinearLayout headText = new LinearLayout(context);
        headText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams headTextParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        headTextParams.setMarginStart(dp(context, 14));
        head.addView(headText, headTextParams);
        TextView headTitle = text(context, "", 18, onSurface(context), true);
        TextView headSub = text(context, "", 13, secondary(context), false);
        headText.addView(headTitle);
        headText.addView(headSub);
        root.addView(head);

        TextView all = text(context, context.getString(R.string.mobile_battery_suggest_all), 15,
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimary, Color.WHITE), true);
        all.setGravity(Gravity.CENTER);
        all.setPadding(0, dp(context, 14), 0, dp(context, 14));
        all.setBackground(pill(context, accent));
        all.setForeground(ContextCompat.getDrawable(context, R.drawable.glass_press_pill));
        root.addView(all, margins(context, 0, 16));

        List<Runnable> refreshers = new ArrayList<>();
        Runnable refreshHead = () -> {
            int on = 0;
            for (Tip tip : tips) if (tip.on.getAsBoolean()) on++;
            boolean done = on == 0;
            badge.setImageResource(done ? R.drawable.ic_mobile_check : R.drawable.ic_settings_battery);
            headTitle.setText(done ? context.getString(R.string.mobile_battery_save_done_title)
                    : context.getResources().getQuantityString(R.plurals.mobile_battery_save_count, on, on));
            headSub.setText(done ? R.string.mobile_battery_save_done : R.string.mobile_battery_save_why);
            all.setVisibility(done ? View.GONE : View.VISIBLE);
        };

        for (Tip tip : tips) {
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout iconBox = new FrameLayout(context);
            GradientDrawable iconBg = new GradientDrawable();
            iconBg.setCornerRadius(dp(context, 14));
            iconBox.setBackground(iconBg);
            ImageView icon = new ImageView(context);
            icon.setImageResource(tip.icon);
            iconBox.addView(icon, new FrameLayout.LayoutParams(dp(context, 22), dp(context, 22), Gravity.CENTER));
            row.addView(iconBox, new LinearLayout.LayoutParams(dp(context, 44), dp(context, 44)));

            LinearLayout words = new LinearLayout(context);
            words.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams wordsParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            wordsParams.setMarginStart(dp(context, 14));
            wordsParams.setMarginEnd(dp(context, 10));
            row.addView(words, wordsParams);
            words.addView(text(context, tip.title, 15, onSurface(context), true));
            words.addView(text(context, tip.reason, 12, secondary(context), false), margins(context, 0, 2));
            TextView saves = text(context, "", 11, accent, true);
            words.addView(saves, margins(context, 0, 4));

            TextView button = text(context, "", 13, accent, true);
            button.setGravity(Gravity.CENTER);
            button.setMinWidth(dp(context, 84));
            button.setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8));
            button.setForeground(ContextCompat.getDrawable(context, R.drawable.glass_press_pill));
            row.addView(button);

            Runnable refresh = () -> {
                boolean on = tip.on.getAsBoolean();
                iconBg.setColor(on ? withAlpha(accent, 0.16f) : ContextCompat.getColor(context, R.color.mobile_color_pill));
                icon.setImageTintList(ColorStateList.valueOf(on ? accent : secondary(context)));
                saves.setText(on ? context.getString(tip.saveslot ? R.string.mobile_battery_saves_lot
                        : R.string.mobile_battery_saves_some) : context.getString(R.string.mobile_battery_saving));
                saves.setTextColor(on ? accent : secondary(context));
                button.setText(on ? R.string.mobile_battery_turn_off : R.string.mobile_battery_turn_on);
                button.setTextColor(on ? accent : secondary(context));
                GradientDrawable bg = pill(context, on ? Color.TRANSPARENT : ContextCompat.getColor(context, R.color.mobile_color_pill));
                if (on) bg.setStroke(dp(context, 1.5f), accent);
                button.setBackground(bg);
            };
            refresh.run();
            refreshers.add(refresh);
            button.setOnClickListener(v -> {
                Haptics.tick(v);
                tip.set.set(!tip.on.getAsBoolean());
                refresh.run();
                refreshHead.run();
                if (tip.restart && page instanceof SettingsPageFragment) {
                    ((SettingsPageFragment) page).offerRestart();
                }
            });
            root.addView(row, margins(context, 0, 18));
        }

        all.setOnClickListener(v -> {
            Haptics.tick(v);
            boolean restart = false;
            for (Tip tip : tips) {
                if (tip.on.getAsBoolean()) {
                    tip.set.set(false);
                    restart |= tip.restart;
                }
            }
            for (Runnable r : refreshers) r.run();
            refreshHead.run();
            if (restart && page instanceof SettingsPageFragment) {
                ((SettingsPageFragment) page).offerRestart();
            }
        });
        refreshHead.run();
        return root;
    }

    // ---- Small view helpers ----

    private static LinearLayout column(Context context, int vertical, int horizontal) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, horizontal), dp(context, vertical), dp(context, horizontal), dp(context, vertical));
        return root;
    }

    private static TextView text(Context context, CharSequence value, int sp, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setTypeface(bold ? AppFont.bold(context) : AppFont.medium(context));
        return view;
    }

    private static LinearLayout.LayoutParams margins(Context context, int startDp, int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dp(context, startDp));
        params.topMargin = dp(context, topDp);
        return params;
    }

    private static GradientDrawable pill(Context context, int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(context, 100));
        shape.setColor(color);
        return shape;
    }

    private static GradientDrawable circle(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        return shape;
    }

    private static int accent(Context context) {
        return MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary,
                ContextCompat.getColor(context, R.color.mobile_color_primary));
    }

    private static int onSurface(Context context) {
        return ContextCompat.getColor(context, R.color.mobile_color_on_surface);
    }

    private static int secondary(Context context) {
        return ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary);
    }

    private static int withAlpha(int color, float alpha) {
        return (Math.round(alpha * 255) << 24) | (color & 0x00FFFFFF);
    }

    private static int dp(Context context, float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    private static float sp(Context context, float sp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.getResources().getDisplayMetrics());
    }
}
