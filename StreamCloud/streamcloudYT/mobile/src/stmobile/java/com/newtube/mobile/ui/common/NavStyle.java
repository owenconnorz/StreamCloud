package com.newtube.mobile.ui.common;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.browse.NavBloom;

/**
 * MEETUBE(nav style): Settings > Customization > Nav bar style, for MeeTube's bar and MeeTune's
 * alike. MeeTube is the bar as it always was; Glassy glass is a clearer pill whose lit tab is a
 * glass capsule and whose lens swells big over the bar; Minimal jelly is a solid dark pill with a
 * soft spotlight under the lit tab that slides and squishes, the bar wobbling (no lens). Size scales
 * the bar's height and icons, Spacing is its gap from the screen's sides. OG Mode's docked bar
 * ignores all three.
 */
public final class NavStyle {
    public static final int MEETUBE = 0;
    public static final int GLASSY = 1;
    public static final int JELLY = 2;
    public static final int SIZE_MIN = 80;
    public static final int SIZE_MAX = 125;
    public static final int SPACING_MAX = 40;
    private static final int SIZE_DEFAULT = 100;
    private static final int SPACING_DEFAULT = 16;
    private static final String PREFS = "meetube_app";
    private static final String KEY_STYLE = "nav_style";
    private static final String KEY_SIZE = "nav_size";
    private static final String KEY_SPACING = "nav_spacing";
    private static final String KEY_CLEAR = "nav_clear";
    private static final String KEY_BLUR = "nav_blur";
    private static final String KEY_LENS_SIZE = "nav_lens_size";
    private static final String KEY_LENS_ZOOM = "nav_lens_zoom";
    private static final String KEY_LENS_REFRACTION = "nav_lens_refraction";
    private static final String KEY_LENS_FROST = "nav_lens_frost";
    private static final String KEY_LENS_CLEAR = "nav_lens_clear";
    public static final int CLEAR_MAX = 100;
    public static final int BLUR_MAX = 24;
    public static final int LENS_SIZE_MIN = 90;
    public static final int LENS_SIZE_MAX = 115;
    public static final int LENS_ZOOM_MIN = 100;
    public static final int LENS_ZOOM_MAX = 122;
    public static final int LENS_REFRACTION_MAX = 24;
    public static final int LENS_FROST_MAX = 16;
    private static final int BLUR_DEFAULT = 8;
    /** Glassy glass: barely frosted, the page sharp and bent through its edges. */
    private static final int GLASSY_BLUR = 3;
    /** Material's bar height and icon, which Size scales. */
    private static final float NAV_DP = 56f;
    private static final float ICON_DP = 24f;
    private static final float PAD_DP = 6f;

    private NavStyle() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** MeeTube under OG Mode whatever was picked: its bar is YouTube's. */
    public static int style(Context context) {
        return YouTubeMode.isOn(context) ? MEETUBE : prefs(context).getInt(KEY_STYLE, MEETUBE);
    }

    public static int pickedStyle(Context context) {
        return prefs(context).getInt(KEY_STYLE, MEETUBE);
    }

    /**
     * MEETUBE(nav reset): the bottom bar as MeeTube ships it - the MeeTube style at its usual size,
     * spacing, glass and lens, the tab switch motion, the tab glow, tab names, hiding on a scroll
     * and the Search bubble's corner. The tabs' order has its own reset (Tabs page).
     */
    public static void reset(Context context) {
        android.content.SharedPreferences.Editor edit = prefs(context).edit().remove(KEY_STYLE).remove(KEY_SIZE)
                .remove(KEY_SPACING).remove(KEY_CLEAR).remove(KEY_BLUR)
                .remove("tab_switch_motion"); // NavLens's key, same file
        for (int style : new int[] {MEETUBE, GLASSY, JELLY}) { // the lens is kept per style
            edit.remove(KEY_LENS_SIZE + "_" + style).remove(KEY_LENS_REFRACTION + "_" + style)
                    .remove(KEY_LENS_FROST + "_" + style).remove(KEY_LENS_CLEAR + "_" + style)
                    .putInt(KEY_LENS_ZOOM + "_" + style, LENS_ZOOM_MIN); // 100%: no zoom in the lens
        }
        edit.apply();
        com.newtube.mobile.ui.browse.NavBloom.resetMode(context);
        com.newtube.mobile.ui.browse.NavTabs.resetNavLook(context);
        NavHider.setFixed(context, false, false);
    }

    public static void setStyle(Context context, int style) {
        prefs(context).edit().putInt(KEY_STYLE, style).apply();
    }

    /** The bar's size in percent of the usual. */
    public static int size(Context context) {
        return Math.max(SIZE_MIN, Math.min(SIZE_MAX, prefs(context).getInt(KEY_SIZE, SIZE_DEFAULT)));
    }

    public static void setSize(Context context, int percent) {
        prefs(context).edit().putInt(KEY_SIZE, percent).apply();
    }

    /** The bar's gap from each side of the screen, in dp. */
    public static int spacing(Context context) {
        return Math.max(0, Math.min(SPACING_MAX, prefs(context).getInt(KEY_SPACING, SPACING_DEFAULT)));
    }

    public static void setSpacing(Context context, int dp) {
        prefs(context).edit().putInt(KEY_SPACING, dp).apply();
    }

    /**
     * How see-through the bar is, 0 (solid) to 100 (blur only); unset, the style's own design. Each
     * style keeps its own (shared, they made every style the same bar).
     */
    public static int clear(Context context) {
        return clear(context, style(context));
    }

    private static int clear(Context context, int style) {
        String key = KEY_CLEAR + "_" + style;
        if (!prefs(context).contains(key)) {
            int design = styleTint(context, style, ContextCompat.getColor(context, R.color.meetube_glass_tint)) >>> 24;
            return CLEAR_MAX - Math.round(design * CLEAR_MAX / 255f);
        }
        return Math.max(0, Math.min(CLEAR_MAX, prefs(context).getInt(key, 0)));
    }

    public static void setClear(Context context, int percent) {
        prefs(context).edit().putInt(KEY_CLEAR + "_" + style(context), percent).apply();
    }

    /** The bar's frost blur in dp, the style's own: Glassy glass is clear glass, the others frost. */
    public static int blur(Context context) {
        int style = style(context);
        int fallback = style == GLASSY ? GLASSY_BLUR : BLUR_DEFAULT;
        return Math.max(0, Math.min(BLUR_MAX, prefs(context).getInt(KEY_BLUR + "_" + style, fallback)));
    }

    public static void setBlur(Context context, int dp) {
        prefs(context).edit().putInt(KEY_BLUR + "_" + style(context), dp).apply();
    }

    private static int lensValue(Context context, String key, int min, int max, int fallback) {
        int value = prefs(context).getInt(key + "_" + pickedStyle(context), fallback);
        return Math.max(min, Math.min(max, value));
    }

    private static void setLensValue(Context context, String key, int value) {
        prefs(context).edit().putInt(key + "_" + pickedStyle(context), value).apply();
    }

    public static int lensSize(Context context) {
        return lensValue(context, KEY_LENS_SIZE, LENS_SIZE_MIN, LENS_SIZE_MAX, 100);
    }

    public static void setLensSize(Context context, int percent) {
        setLensValue(context, KEY_LENS_SIZE, percent);
    }

    public static int lensZoom(Context context) {
        return lensValue(context, KEY_LENS_ZOOM, LENS_ZOOM_MIN, LENS_ZOOM_MAX, 112);
    }

    public static void setLensZoom(Context context, int percent) {
        setLensValue(context, KEY_LENS_ZOOM, percent);
    }

    public static int lensRefraction(Context context) {
        return lensValue(context, KEY_LENS_REFRACTION, 0, LENS_REFRACTION_MAX, 16);
    }

    public static void setLensRefraction(Context context, int dp) {
        setLensValue(context, KEY_LENS_REFRACTION, dp);
    }

    public static int lensFrost(Context context) {
        return lensValue(context, KEY_LENS_FROST, 0, LENS_FROST_MAX, 6);
    }

    public static void setLensFrost(Context context, int percent) {
        setLensValue(context, KEY_LENS_FROST, percent);
    }

    /** How see-through the bar's own frost is inside the lens: 0 as the bar, 100 the page alone. */
    public static int lensClear(Context context) {
        return lensValue(context, KEY_LENS_CLEAR, 0, CLEAR_MAX, 0);
    }

    public static void setLensClear(Context context, int percent) {
        setLensValue(context, KEY_LENS_CLEAR, percent);
    }

    /** The bar's frost colour for a style, over the layout's own ({@code base}), with that style's transparency. */
    static int tint(Context context, int style, int base) {
        int tint = styleTint(context, style, base);
        if (!prefs(context).contains(KEY_CLEAR + "_" + style)) return tint;
        int alpha = Math.round(255f * (CLEAR_MAX - clear(context, style)) / CLEAR_MAX);
        return (tint & 0x00FFFFFF) | (alpha << 24);
    }

    private static int styleTint(Context context, int style, int base) {
        switch (style) {
            case GLASSY: // YTXTube's liquid bar: near-black (or near-white) at 40%, the page through it
                return ThemeMode.isLight(context) ? 0x66FAFAFA : 0x66121212;
            case JELLY: // milky: mostly the pill's own colour, the page frosted faintly through
                return ThemeMode.isLight(context) ? 0xB8F4F4F6 : 0xB81C1C1E;
            default:
                return base;
        }
    }

    /** What the layout gave the bar, kept before the first style changes it. */
    private static final class Base {
        int tint;
        @Nullable Drawable pill;
        @Nullable android.content.res.ColorStateList icons;
        @Nullable android.content.res.ColorStateList text;
        int left;
        /** The Search bubble's own width and height. */
        int side;
        int right;
    }

    /**
     * Puts the picked style, size and spacing on {@code bar} and its {@code nav}; call it again
     * (onResume) after Settings changed them. The lit-tab pill a lens hides and puts back must be
     * re-read from the nav after this.
     */
    public static void apply(GlassView bar, BottomNavigationView nav) {
        Context context = bar.getContext();
        if (YouTubeMode.isOn(context)) {
            return; // the docked bar is OG Mode's own
        }
        Object tag = bar.getTag(R.id.mobile_nav_style_base);
        Base base;
        if (tag instanceof Base) {
            base = (Base) tag;
        } else {
            base = new Base();
            base.tint = bar.getTint();
            base.pill = nav.getItemBackground();
            base.icons = nav.getItemIconTintList();
            base.text = nav.getItemTextColor();
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
            base.left = lp.leftMargin;
            base.right = lp.rightMargin;
            bar.setTag(R.id.mobile_nav_style_base, base);
        }
        int style = style(context);
        float dp = context.getResources().getDisplayMetrics().density;
        int size = size(context);
        float scale = size / 100f;

        bar.setTint(tint(context, style, base.tint));
        bar.setBlur(Math.max(0.5f, blur(context))); // a zero blur radius is refused
        bar.setShape(style == MEETUBE ? Float.NaN : 999 * dp, style != JELLY);
        bar.setRim(style != GLASSY);
        nav.setItemBackground(style == JELLY ? null : style == GLASSY ? glassPill(context, dp) : base.pill);
        // Glassy glass (YTXTube's bar): plain white (black in light) icons; the pill alone marks the tab.
        android.content.res.ColorStateList plain = style == GLASSY
                ? android.content.res.ColorStateList.valueOf(ThemeMode.isLight(context) ? 0xFF000000 : 0xFFFFFFFF) : null;
        nav.setItemIconTintList(plain != null ? plain : base.icons);
        nav.setItemTextColor(plain != null ? plain : base.text);
        // The glow may spill past the tabs' row into the bar's padding; the pill's own rounded
        // outline trims it, not the row's square edges.
        bar.setClipChildren(style == MEETUBE);

        int pad = Math.round(PAD_DP * dp * scale);
        bar.setPadding(pad, pad, pad, pad);
        nav.setItemIconSize(Math.round(ICON_DP * dp * scale));
        ViewGroup.LayoutParams navLp = nav.getLayoutParams();
        int height = size == SIZE_DEFAULT ? ViewGroup.LayoutParams.WRAP_CONTENT : Math.round(NAV_DP * dp * scale);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
        int side = Math.round(spacing(context) * dp);
        // Material keeps its 56dp minimum under a fixed height: the tabs then outgrow the row and
        // the row cuts the lit capsule flat. A set size is the size, and the tabs fill all of it
        // (with no minimum they wrap their icon and the lit pill comes out a short stub).
        int min = Math.round(NAV_DP * dp * scale);
        nav.setMinimumHeight(min);
        View menu = nav.getChildAt(0);
        if (menu != null) menu.setMinimumHeight(min);
        if (navLp.height != height || lp.leftMargin != side || lp.rightMargin != side) {
            navLp.height = height;
            nav.setLayoutParams(navLp);
            lp.leftMargin = side;
            lp.rightMargin = side;
            bar.setLayoutParams(lp);
        }
    }

    /**
     * Glassy glass's lit tab: a flat capsule the tab's full width, a few dp in from
     * top and bottom so it reads wide, never as a rounded square on a small bar.
     */
    private static Drawable glassPill(Context context, float dp) {
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setCornerRadius(999 * dp);
        boolean light = ThemeMode.isLight(context);
        pill.setColor(light ? 0x1F000000 : 0x1FFFFFFF); // YTXTube's resting pill: 12%
        // The lit tab is the one outlined glass on the bar (the bar itself has no rim on this style).
        // A plain stroke, not GlassView.rim: Material clones the item background, and a drawable
        // without a ConstantState comes back as no pill at all.
        pill.setStroke(Math.max(1, Math.round(dp)), light ? 0x33000000 : 0x59FFFFFF);

        int inset = Math.round(4 * dp);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[] {android.R.attr.state_checked}, new android.graphics.drawable.InsetDrawable(pill, 0, inset, 0, inset));
        states.addState(new int[0], new android.graphics.drawable.ColorDrawable(0));
        return states;
    }

    /**
     * The bar's tint, blur and glass on a piece of glass that goes with it (MeeTune's mini player and
     * the tab and Search circles its bar folds into on a scroll), its own shape and size kept.
     */
    public static void applyGlass(GlassView glass) {
        styleGlass(glass);
    }

    private static Base styleGlass(GlassView glass) {
        Context context = glass.getContext();
        Object tag = glass.getTag(R.id.mobile_nav_style_base);
        Base base;
        if (tag instanceof Base) {
            base = (Base) tag;
        } else {
            base = new Base();
            base.tint = glass.getTint();
            base.side = glass.getLayoutParams().width;
            glass.setTag(R.id.mobile_nav_style_base, base);
        }
        int style = style(context);
        glass.setTint(tint(context, style, base.tint));
        glass.setBlur(Math.max(0.5f, blur(context)));
        glass.setShape(Float.NaN, style != JELLY);
        glass.setRim(style != GLASSY);
        return base;
    }

    /** MEETUBE(issue #543): the mini pill's glass, the bubbles' own, a capsule. */
    public static void applyPill(GlassView pill) {
        styleGlass(pill);
        pill.setShape(999 * pill.getResources().getDisplayMetrics().density, style(pill.getContext()) != JELLY);
    }

    /**
     * The Search bubble a scroll shrinks the bar into: the bar's tint, glass and size, so the morph
     * between them is one piece of glass.
     */
    public static void applyBubble(GlassView bubble) {
        Context context = bubble.getContext();
        Base base = styleGlass(bubble);
        int side = Math.round(base.side * (YouTubeMode.isOn(context) ? 1f : size(context) / 100f));
        ViewGroup.LayoutParams lp = bubble.getLayoutParams();
        if (lp.width != side) {
            lp.width = side;
            lp.height = side;
            bubble.setLayoutParams(lp);
        }
    }

    /**
     * The Settings preview: the bar as it will look over a page, at its real size and spacing.
     * A tap on a tab plays the style's switch.
     */
    public static final class Preview extends View {
        private static final int[] ICONS = {R.drawable.ic_nav_home, R.drawable.ic_nav_shorts,
                R.drawable.ic_nav_subscriptions, R.drawable.ic_nav_you};
        private static final int[] LABELS = {R.string.streamcloud_music_home, R.string.mobile_settings_buttons_tab_shorts,
                R.string.mobile_settings_video_layout_subscriptions, R.string.mobile_nav_you};
        private final float mDp;
        private final boolean mLight;
        private final Drawable[] mIcons = new Drawable[ICONS.length];
        private final String[] mLabels = new String[LABELS.length];
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private int mStyle;
        private int mSize;
        private int mSpacing;
        private float mLensSize;
        private int mLensFrost;
        private int mLit;
        /** The lit marker's position in tabs (fractional mid-switch), and the switch's progress 0..1. */
        private float mAt;
        private float mMotion;
        private float mJellyWobble;
        private int mDirection;
        @Nullable private ValueAnimator mAnimator;

        public Preview(Context context) {
            super(context);
            mDp = context.getResources().getDisplayMetrics().density;
            mLight = ThemeMode.isLight(context);
            for (int i = 0; i < ICONS.length; i++) {
                mIcons[i] = ContextCompat.getDrawable(context, ICONS[i]).mutate();
                mLabels[i] = context.getString(LABELS[i]);
            }
            mText.setTextAlign(Paint.Align.CENTER);
            sync();
        }

        /** Re-reads the settings and redraws. */
        public void sync() {
            Context context = getContext();
            int style = pickedStyle(context);
            if (style != mStyle && (style == JELLY || mStyle == JELLY) && mAnimator != null) {
                mAnimator.end();
            }
            mStyle = style;
            mSize = size(context);
            mSpacing = spacing(context);
            mLensSize = lensSize(context) / 100f;
            mLensFrost = lensFrost(context);
            invalidate();
        }

        private final Runnable mHideLens = () -> {
            ValueAnimator fade = ValueAnimator.ofFloat(mMotion, 0f);
            fade.setDuration(250);
            fade.addUpdateListener(a -> {
                mMotion = (float) a.getAnimatedValue();
                invalidate();
            });
            mAnimator = fade;
            fade.start();
        };

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(mHideLens);
            if (mAnimator != null) {
                mAnimator.cancel();
            }
            super.onDetachedFromWindow();
        }

        /** Re-reads the settings and holds the lens swollen over the lit tab, still, so a lens change shows; it fades after a pause. */
        public void showLens() {
            sync();
            if (mStyle == JELLY) {
                return;
            }
            if (mAnimator != null) {
                mAnimator.cancel();
            }
            mAt = mLit;
            mMotion = 1f;
            removeCallbacks(mHideLens);
            postDelayed(mHideLens, 1200);
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), Math.round(150 * mDp));
        }

        /** The bar's rectangle in this view, at its real size and gap. */
        private void bar(RectF out) {
            float scale = mSize / 100f;
            float h = (NAV_DP + 2 * PAD_DP) * scale * mDp;
            float side = mSpacing * mDp;
            float bottom = getHeight() - 14 * mDp;
            out.set(side, bottom - h, getWidth() - side, bottom);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                bar(mRect);
                return mRect.contains(event.getX(), event.getY());
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                bar(mRect);
                float pad = PAD_DP * mSize / 100f * mDp;
                int tab = (int) ((event.getX() - mRect.left - pad) / ((mRect.width() - 2 * pad) / ICONS.length));
                tab = Math.max(0, Math.min(ICONS.length - 1, tab));
                if (tab != mLit) {
                    switchTo(tab);
                }
                performClick();
                return true;
            }
            return true;
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }

        private void switchTo(int tab) {
            Haptics.nav(this, 30, 255);
            glide(tab);
        }

        private void glide(int tab) {
            removeCallbacks(mHideLens);
            if (mAnimator != null) {
                mAnimator.cancel();
            }
            float from = mAt;
            mLit = tab;
            mDirection = tab > from ? 1 : -1;
            boolean jelly = mStyle == JELLY;
            ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(jelly ? NavLens.JELLY_JIGGLE_MS : 420);
            animator.setInterpolator(jelly ? null : Motion.STANDARD);
            animator.addUpdateListener(a -> {
                float t = a.getAnimatedFraction();
                float u = t;
                if (jelly) {
                    mJellyWobble = NavLens.jellyWobble(t);
                    t = Math.min(1f, t * NavLens.JELLY_JIGGLE_MS / NavBloom.JELLY_GLIDE_MS);
                    u = NavBloom.jellyGlide(t);
                }
                mAt = from + (tab - from) * u;
                mMotion = (float) Math.sin(Math.PI * t);
                invalidate();
            });
            mAnimator = animator;
            animator.start();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            float r = 20 * mDp;
            // A page under the bar: a colourful backdrop and two cards, so the glass reads.
            mPaint.setShader(new LinearGradient(0, 0, w, h, new int[] {0xFF0B2A5B, 0xFF2F6FB5, 0xFF8FC3E8, 0xFFE07A5F},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(0, 0, w, h, r, r, mPaint);
            mPaint.setShader(null);
            mPaint.setColor(0x55FFFFFF);
            canvas.drawRoundRect(16 * mDp, 14 * mDp, w * 0.55f, 74 * mDp, 12 * mDp, 12 * mDp, mPaint);
            mPaint.setColor(0x55000000);
            canvas.drawRoundRect(w * 0.6f, 14 * mDp, w - 16 * mDp, 74 * mDp, 12 * mDp, 12 * mDp, mPaint);

            float scale = mSize / 100f;
            bar(mRect);
            RectF bar = new RectF(mRect);
            if (mStyle == JELLY) {
                // MEETUBE(nav style): Only the capsule and its contents stretch over the preview page.
                canvas.save();
                canvas.translate(mDirection * NavLens.JELLY_LEAN_DP * mDp * mJellyWobble, 0f);
                canvas.scale(1f + NavLens.JELLY_STRETCH * mJellyWobble, 1f - NavLens.JELLY_SQUASH * mJellyWobble,
                        mDirection > 0 ? bar.left : bar.right, bar.centerY());
            }
            float corner = mStyle == MEETUBE ? Math.min(34 * mDp * scale, bar.height() / 2f) : bar.height() / 2f;
            int baseTint = ContextCompat.getColor(getContext(), R.color.meetube_glass_tint);
            int fill = tint(getContext(), mStyle, baseTint);
            // The frost the real bar blurs the page into, then its tint.
            mPaint.setColor(mLight ? 0x8CFFFFFF : 0x59000000);
            canvas.drawRoundRect(bar, corner, corner, mPaint);
            mPaint.setColor(fill);
            canvas.drawRoundRect(bar, corner, corner, mPaint);
            if (mStyle == JELLY) { // a faint top light on the solid pill
                mPaint.setShader(new LinearGradient(0, bar.top, 0, bar.bottom, 0x14FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(bar, corner, corner, mPaint);
                mPaint.setShader(null);
            }
            // The rim.
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(mDp);
            mPaint.setColor(mStyle == GLASSY ? 0x80FFFFFF : mStyle == JELLY ? 0x1FFFFFFF : 0x4DFFFFFF);
            canvas.drawRoundRect(bar, corner, corner, mPaint);
            mPaint.setStyle(Paint.Style.FILL);

            float pad = PAD_DP * scale * mDp;
            float tabW = (bar.width() - 2 * pad) / ICONS.length;
            float tabH = bar.height() - 2 * pad;
            float litX = bar.left + pad + tabW * (mAt + 0.5f);
            float cy = bar.centerY();
            int plain = ContextCompat.getColor(getContext(), R.color.meetube_nav_bloom_plain);

            // The lit tab's marker.
            if (mStyle == JELLY) {
                canvas.save();
                canvas.clipRect(bar);
                NavBloom.drawSpotlight(canvas, mPaint, litX, cy, tabW, tabH, mMotion, plain);
                canvas.restore();
            } else {
                // The capsule; on Glassy glass it swells into a clear lens over the bar mid-switch.
                float grow = (mStyle == GLASSY ? mMotion : 0.3f * mMotion) * mLensSize;
                float half = tabW / 2f - 2 * mDp + grow * 12 * mDp;
                float halfH = tabH / 2f + grow * (mStyle == GLASSY ? 10 : 3) * mDp;
                RectF pill = new RectF(litX - half, cy - halfH, litX + half, cy + halfH);
                mPaint.setColor(mStyle == GLASSY ? (mLight ? 0x1F000000 : 0x1FFFFFFF)
                        : ContextCompat.getColor(getContext(), R.color.meetube_glass_selected));
                canvas.drawRoundRect(pill, halfH, halfH, mPaint);
                if (mMotion > 0f && mLensFrost > 0) { // the lens's frost, as on the real bar
                    mPaint.setColor(Math.round(255f * mLensFrost / 100f * Math.min(1f, mMotion)) << 24 | (mLight ? 0 : 0xFFFFFF));
                    canvas.drawRoundRect(pill, halfH, halfH, mPaint);
                }
                if (mStyle == GLASSY && mMotion > 0f) { // the lens's rim, only while it moves
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(mDp * (1f + mMotion));
                    mPaint.setColor(Math.round(0x99 * Math.min(1f, mMotion)) << 24 | 0xFFFFFF);
                    canvas.drawRoundRect(pill, halfH, halfH, mPaint);
                    mPaint.setStyle(Paint.Style.FILL);
                } else { // MeeTube's glow
                    int glow = ContextCompat.getColor(getContext(), R.color.mobile_color_primary);
                    mPaint.setShader(new RadialGradient(litX, cy, 30 * mDp * scale,
                            new int[] {(glow & 0x00FFFFFF) | 0x8C000000, glow & 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                    canvas.drawCircle(litX, cy, 30 * mDp * scale, mPaint);
                    mPaint.setShader(null);
                }
            }

            // The tabs: icon over name.
            int idle = mLight ? 0xFF5F6368 : 0xFFB0B0B5;
            int lit = mStyle == MEETUBE ? ContextCompat.getColor(getContext(), R.color.mobile_color_primary)
                    : (mLight ? 0xFF111111 : 0xFFFFFFFF);
            int icon = Math.round(ICON_DP * scale * mDp);
            mText.setTextSize(11 * scale * mDp);
            boolean names = com.newtube.mobile.ui.browse.NavTabs.showLabels(getContext());
            float nameH = names ? 14 * scale * mDp : 0f;
            for (int i = 0; i < ICONS.length; i++) {
                float x = bar.left + pad + tabW * (i + 0.5f);
                boolean on = i == mLit;
                int ink = mStyle == JELLY ? ColorUtils.blendARGB(idle, plain, Math.max(0f, 1f - Math.abs(i - mAt)))
                        : on ? lit : idle;
                float iconTop = cy - (icon + nameH) / 2f;
                Drawable d = mIcons[i];
                d.setTint(ink);
                d.setBounds(Math.round(x - icon / 2f), Math.round(iconTop), Math.round(x + icon / 2f), Math.round(iconTop + icon));
                d.draw(canvas);
                mText.setColor(ink);
                mText.setFakeBoldText(on && mStyle != MEETUBE);
                if (names) {
                    canvas.drawText(mLabels[i], x, iconTop + icon + 12 * scale * mDp, mText);
                }
            }
            if (mStyle == JELLY) {
                canvas.restore();
            }
        }
    }
}
