package com.newtube.mobile.ui.playback;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.ImageSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;

import java.util.Date;

/**
 * MEETUBE(#572, #599): Fullscreen info - "-22:33 · 16% · 23:15" (time left, battery, clock) over the
 * fullscreen video, as Settings has it: what it shows, its look and its place, dragged there on the
 * settings page's {@link #preview}. The player and the preview draw the same pill.
 */
public final class InfoPill {
    public static final String ON = "fullscreen_info";
    public static final String TIME = "fullscreen_info_time";
    public static final String BATTERY = "fullscreen_info_battery";
    public static final String CLOCK = "fullscreen_info_clock";
    public static final String ICONS = "fullscreen_info_icons";
    public static final String BACKGROUND = "fullscreen_info_background";
    public static final String STACKED = "fullscreen_info_stacked";
    private static final String SIZE = "fullscreen_info_size";
    /** Its place as a share of the room around it: 0 left or top, 1 right or bottom. */
    private static final String X = "fullscreen_info_x";
    private static final String Y = "fullscreen_info_y";

    private InfoPill() {
    }

    @SuppressWarnings("deprecation")
    private static SharedPreferences prefs(Context context) {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }

    /** One of the switches above. Fullscreen info itself is off by default, as are icons and one under another. */
    public static boolean is(Context context, String key) {
        return prefs(context).getBoolean(key, !ON.equals(key) && !ICONS.equals(key) && !STACKED.equals(key));
    }

    public static void set(Context context, String key, boolean on) {
        prefs(context).edit().putBoolean(key, on).apply();
    }

    /** Percent. */
    public static int size(Context context) {
        return prefs(context).getInt(SIZE, 100);
    }

    public static void setSize(Context context, int percent) {
        prefs(context).edit().putInt(SIZE, percent).apply();
    }

    /**
     * Writes the pill; {@code timeLeft} is null when there is none (live). False when nothing is left
     * to show. Only a change touches the view: the player calls this every second.
     */
    static boolean show(@NonNull TextView pill, @Nullable String timeLeft, float scale) {
        Context context = pill.getContext();
        boolean icons = is(context, ICONS);
        boolean background = is(context, BACKGROUND);
        boolean stacked = is(context, STACKED);
        float sp = 14 * scale * size(context) / 100f;
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.getResources().getDisplayMetrics());
        String between = stacked ? "\n" : "  ·  ";

        SpannableStringBuilder text = new SpannableStringBuilder();
        if (timeLeft != null && is(context, TIME)) {
            add(context, text, between, icons ? R.drawable.ic_info_time : 0, timeLeft, px);
        }
        int battery = is(context, BATTERY) ? ((BatteryManager) context.getSystemService(Context.BATTERY_SERVICE))
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : 0;
        if (battery > 0) {
            add(context, text, between, icons ? R.drawable.ic_info_battery : 0, battery + "%", px);
        }
        if (is(context, CLOCK)) {
            add(context, text, between, icons ? R.drawable.ic_info_clock : 0, DateFormat.getTimeFormat(context).format(new Date()), px);
        }

        String state = text + "|" + icons + background + stacked + sp;
        if (!state.equals(pill.getTag())) {
            pill.setTag(state);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
            pill.setMaxLines(stacked ? 3 : 1);
            pill.setText(text);
            int side = Math.round(px * (stacked ? 0.8f : 1f));
            int edge = Math.round(px * 0.43f);
            pill.setPadding(side, edge, side, edge);
            GradientDrawable dark = new GradientDrawable();
            dark.setColor(0xB3000000);
            dark.setCornerRadius(px * 1.2f);
            pill.setBackground(background ? dark : null);
            pill.setShadowLayer(background ? 0 : px / 4, 0, px / 14, Color.BLACK); // readable on a bright picture
        }
        place(pill, x(context), y(context));
        return text.length() > 0;
    }

    private static void add(Context context, SpannableStringBuilder text, String between, @DrawableRes int icon,
                            String value, float px) {
        if (text.length() > 0) {
            text.append(between);
        }
        Drawable image = icon != 0 ? ContextCompat.getDrawable(context, icon) : null;
        if (image != null) {
            int side = Math.round(px * 1.05f);
            image.setBounds(0, 0, side, side);
            text.append(" ", new ImageSpan(image, Build.VERSION.SDK_INT >= 29 ? ImageSpan.ALIGN_CENTER : ImageSpan.ALIGN_BASELINE),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.append(' ');
        }
        text.append(value);
    }

    private static float x(Context context) {
        return prefs(context).getFloat(X, 0.5f);
    }

    private static float y(Context context) {
        return prefs(context).getFloat(Y, 0f);
    }

    /** Keeps the pill in its place as its text, or the room inside its margins, changes size. */
    static void follow(@NonNull TextView pill) {
        pill.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> place(v, x(v.getContext()), y(v.getContext())));
    }

    private static void place(View pill, float x, float y) {
        View parent = (View) pill.getParent();
        if (parent != null && pill.getWidth() > 0) {
            pill.setTranslationX(x * roomX(pill, parent));
            pill.setTranslationY(y * roomY(pill, parent));
        }
    }

    private static int roomX(View pill, View parent) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) pill.getLayoutParams();
        return Math.max(0, parent.getWidth() - lp.leftMargin - lp.rightMargin - pill.getWidth());
    }

    private static int roomY(View pill, View parent) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) pill.getLayoutParams();
        return Math.max(0, parent.getHeight() - lp.topMargin - lp.bottomMargin - pill.getHeight());
    }

    /** A small fullscreen video with the pill on it, dragged to its place; it catches in the middle. */
    @SuppressLint({"ClickableViewAccessibility", "RtlHardcoded"})
    public static View preview(@NonNull Context context) {
        float dp = context.getResources().getDisplayMetrics().density;
        FrameLayout video = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int height = MeasureSpec.getSize(widthSpec) * 9 / 16;
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            }
        };
        // the stand-in picture of the Player buttons preview, as dark in either theme as a video
        video.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xFF4A5566, 0xFF15181E}));
        video.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 16 * dp);
            }
        });
        video.setClipToOutline(true);
        FrameLayout.LayoutParams card = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT); // as wide as the settings cards around it
        card.setMargins(Math.round(14 * dp), Math.round(12 * dp), Math.round(14 * dp), Math.round(4 * dp));
        video.setLayoutParams(card);

        TextView hint = new TextView(context);
        hint.setText(R.string.mobile_settings_info_place);
        hint.setTextColor(0x99FFFFFF);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(Math.round(24 * dp), 0, Math.round(24 * dp), 0);
        video.addView(hint, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView pill = new TextView(context);
        pill.setTextColor(Color.WHITE);
        pill.setFontFeatureSettings("tnum");
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT);
        int margin = Math.round(8 * dp);
        lp.setMargins(margin, margin, margin, margin);
        video.addView(pill, lp);
        follow(pill);
        pill.setVisibility(show(pill, "-22:33", 0.75f) ? View.VISIBLE : View.INVISIBLE);

        float[] grab = new float[2];
        float[] at = {x(context), y(context)};
        pill.setOnTouchListener((v, event) -> {
            if (!is(context, ON)) {
                return false;
            }
            int roomX = roomX(v, video);
            int roomY = roomY(v, video);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    video.requestDisallowInterceptTouchEvent(true); // the page stays put under the drag
                    grab[0] = event.getRawX() - v.getTranslationX();
                    grab[1] = event.getRawY() - v.getTranslationY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    boolean middle = at[0] == 0.5f;
                    at[0] = share(event.getRawX() - grab[0], roomX, true);
                    at[1] = share(event.getRawY() - grab[1], roomY, false);
                    if (at[0] == 0.5f && !middle) {
                        Haptics.click(v);
                    }
                    place(v, at[0], at[1]);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    prefs(context).edit().putFloat(X, at[0]).putFloat(Y, at[1]).apply();
                    return true;
                default:
                    return false;
            }
        });
        return video;
    }

    /** {@code px} of {@code room} as a share of it, caught by the middle when {@code catches}. */
    static float share(float px, int room, boolean catches) {
        float share = room <= 0 ? 0.5f : Math.max(0f, Math.min(1f, px / room));
        return catches && Math.abs(share - 0.5f) < 0.04f ? 0.5f : share;
    }
}
