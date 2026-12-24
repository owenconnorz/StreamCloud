package com.newtube.mobile.ui.browse;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.navigation.NavigationBarItemView;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoDownloads;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.common.NavLens;
import com.newtube.mobile.ui.common.NavStyle;

import java.util.ArrayList;

/**
 * MEETUBE(nav bloom, issue #47): a soft glow behind the lit tab's icon, the bar's background. On a
 * switch it slides to the new tab, dimming as it travels and changing colour on the way. The lit
 * icon and its name take the glow's colour. Settings > Customization > Tab glow picks the colour
 * (plain white unless changed) or turns it off; it runs with or without Liquid glass.
 */
public final class NavBloom extends Drawable {
    public static final int MODE_OFF = 0;
    public static final int MODE_TABS = 1;
    public static final int MODE_ACCENT = 2;
    public static final int MODE_WHITE = 3;
    private static final String PREFS = "meetube_app";
    private static final String KEY_MODE = "nav_bloom";
    private static final long GLIDE_MS = 280;
    public static final long JELLY_GLIDE_MS = 280;
    private static final float RADIUS_DP = 30f;
    /** The glow is an ellipse this much flatter than wide: it stays inside the bar. */
    private static final float FLATTEN = 0.8f;
    /** The glow's heart, ~55% of its colour. */
    private static final int HEART_ALPHA = 0x8C;
    /** The glow's strength at evenly spaced steps out from its heart. */
    private static final float[] FALLOFF = {1f, 0.92f, 0.74f, 0.52f, 0.32f, 0.17f, 0.07f, 0.02f, 0f};
    private static int sMode = -1;

    private final BottomNavigationView mBar;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect mRect = new Rect();
    private final float mRadius;
    @Nullable private ValueAnimator mAnimator;
    private int mItemId;
    private int mTintedMode = -1;
    private boolean mTintDirty = true;
    private float mCx = Float.NaN;
    private float mCy;
    private int mColor;
    /** The glow's size, 1 at rest; it dims to a smaller glow mid-glide. */
    private float mSwell = 1f;

    private NavBloom(BottomNavigationView bar) {
        mBar = bar;
        mRadius = RADIUS_DP * bar.getResources().getDisplayMetrics().density;
        mPaint.setDither(true); // the faint outer alphas band into rings without it
    }

    /** Puts the glow on {@code bar}; it follows the bar's selection and the setting from then on. */
    public static void attach(BottomNavigationView bar) {
        NavBloom bloom = new NavBloom(bar);
        bar.setBackground(bloom);
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> bloom.mTintDirty = true); // a rebuilt menu has new item views
        bar.getViewTreeObserver().addOnPreDrawListener(() -> {
            bloom.track();
            return true;
        });
    }

    /** Until the user picks one: the accent (red) in the light theme, the plain white in the dark. */
    public static int mode(Context context) {
        if (sMode == -1) {
            sMode = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_MODE, UNSET);
        }
        // MEETUBE(nav style): untouched, Glassy glass marks the tab with its capsule alone and Minimal
        // jelly with a plain spotlight (drawn wide in draw()); a pick wins on every style.
        int style = NavStyle.style(context);
        if (style != NavStyle.MEETUBE && sMode == UNSET) {
            return style == NavStyle.GLASSY ? MODE_OFF : MODE_WHITE;
        }
        if (sMode == UNSET) {
            // MEETUBE(youtube mode): a plain bar, the filled icon marks the tab; a pick still wins (issue #287)
            if (com.newtube.mobile.ui.common.YouTubeMode.isOn(context)) {
                return MODE_OFF;
            }
            return com.newtube.mobile.ui.common.ThemeMode.isLight(context) ? MODE_ACCENT : MODE_WHITE;
        }
        return sMode;
    }

    private static final int UNSET = -2;

    /** Back to no pick: the default glow for the theme and style. */
    public static void resetMode(Context context) {
        sMode = -1;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_MODE).apply();
    }

    public static void setMode(Context context, int mode) {
        sMode = mode;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_MODE, mode).apply();
    }

    /** Each frame: re-tints after a rebuild or a new setting, and glides to a newly lit tab. */
    private void track() {
        if (mPill != null && mBar.getItemBackground() != null) {
            dropPill(); // re-styled under the drag (onResume): the tabs have a pill again
        }
        int mode = mode(mBar.getContext());
        if (mode != mTintedMode || mTintDirty) {
            tint(mode);
        }
        if (mode == MODE_OFF || mFollowing) {
            return;
        }
        int itemId = mBar.getSelectedItemId();
        if (mHeadingTo != View.NO_ID) {
            // ponytail: a switch dropped mid-glide comes back to the lit tab after 1.5 s
            if (mHeadingTo == itemId || android.os.SystemClock.uptimeMillis() - mHeadingAt > 1500) {
                mHeadingTo = View.NO_ID;
            } else {
                itemId = mHeadingTo;
            }
        }
        View tab = mBar.findViewById(itemId);
        View icon = tab != null ? tab.findViewById(com.google.android.material.R.id.navigation_bar_item_icon_view) : null;
        if (icon == null || icon.getWidth() == 0) {
            return;
        }
        boolean jelly = NavStyle.style(mBar.getContext()) == NavStyle.JELLY;
        View target = jelly ? tab : icon;
        target.getDrawingRect(mRect);
        mBar.offsetDescendantRectToMyCoords(target, mRect);
        float cx = mRect.exactCenterX();
        float cy = mRect.exactCenterY();
        mTabW = tab.getWidth();
        mTabH = tab.getHeight();
        int color = colorFor(mBar.getContext(), mode, itemId);
        if (itemId != mItemId && !Float.isNaN(mCx) && NavLens.enabled(mBar.getContext())) {
            glide(cx, cy, color, jelly);
        } else if (mAnimator == null && (cx != mCx || cy != mCy || color != mColor)) {
            mCx = cx; // first draw, a re-layout, or no motion wanted: no glide
            mCy = cy;
            mColor = color;
            invalidateSelf();
        }
        mItemId = itemId;
    }

    /**
     * MEETUBE(#90): the glow under a finger dragging along the bar, at {@code x} (bar coordinates) in
     * the colour of the tab it is over; NaN lets go, and it glides to the lit tab from there.
     */
    public void follow(float x, int itemId) {
        if (Float.isNaN(x)) {
            mFollowing = false;
            mItemId = View.NO_ID; // the next frame glides it home (or on to the newly picked tab)
            settlePill();
            return;
        }
        carryPill(x);
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
        mFollowing = true;
        mCx = x;
        mColor = colorFor(mBar.getContext(), mode(mBar.getContext()), itemId);
        mSwell = 1f;
        invalidateSelf();
    }

    private boolean mFollowing;

    // MEETUBE(#539): with no lens (its setting off, no Liquid glass, Android 12 and older) a drag popped
    // the icons and left the lit pill behind. The pill is drawn here instead, under the finger.
    private static final float PILL_POP = 1.3f; // as much as the tab under the finger pops
    private static final int[] CHECKED = {android.R.attr.state_checked};
    /** The items' lit background while it is carried; null while the items have it. */
    @Nullable private Drawable mPill;
    private float mPillX;
    private float mPillScale = 1f;
    @Nullable private ValueAnimator mPillAnimator;
    private boolean mPillSettling;

    private void carryPill(float x) {
        Context context = mBar.getContext();
        if (NavLens.enabled(context) && NavLens.supported(context)) {
            return; // the lens is the pill
        }
        mPillX = x;
        if (mPill != null && !mPillSettling) {
            return; // already under the finger
        }
        if (mPill == null) {
            Drawable lit = mBar.getItemBackground();
            if (lit == null || lit.getConstantState() == null) {
                return; // Jelly has no pill: its spotlight is the mark
            }
            mPill = lit.getConstantState().newDrawable().mutate();
            mBar.setItemBackground(null);
            mPillScale = 1f;
        }
        mPillSettling = false;
        float from = mPillScale;
        ValueAnimator grow = ValueAnimator.ofFloat(0f, 1f);
        grow.setDuration(240);
        grow.setInterpolator(new android.view.animation.OvershootInterpolator(2f));
        grow.addUpdateListener(a -> {
            mPillScale = from + (PILL_POP - from) * (float) a.getAnimatedValue();
            invalidateSelf();
        });
        runPill(grow);
    }

    /** One animation on the carried pill at a time. */
    private void runPill(ValueAnimator animator) {
        if (mPillAnimator != null) {
            mPillAnimator.cancel();
        }
        mPillAnimator = animator;
        animator.start();
    }

    /** Let go: the pill glides onto the lit tab and goes back to being its background. */
    private void settlePill() {
        if (mPill == null) {
            return;
        }
        mBar.post(() -> { // the release picks its tab after this call
            View tab = mBar.findViewById(mBar.getSelectedItemId());
            if (mPill == null || mFollowing || tab == null) {
                return;
            }
            mPillSettling = true;
            float fromX = mPillX;
            float fromScale = mPillScale;
            float toX = NavLens.centreInBar(tab, mBar);
            ValueAnimator settle = ValueAnimator.ofFloat(0f, 1f);
            settle.setDuration(180);
            settle.setInterpolator(Motion.STANDARD);
            settle.addUpdateListener(a -> {
                float u = (float) a.getAnimatedValue();
                mPillX = fromX + (toX - fromX) * u;
                mPillScale = fromScale + (1f - fromScale) * u;
                invalidateSelf();
                if (a.getAnimatedFraction() >= 1f) {
                    dropPill();
                }
            });
            runPill(settle);
        });
    }

    /** The pill back to the tabs, wherever the drawn one had got to. */
    private void dropPill() {
        if (mPill == null) {
            return;
        }
        Drawable pill = mPill;
        mPill = null;
        mPillSettling = false;
        if (mPillAnimator != null) {
            mPillAnimator.cancel();
            mPillAnimator = null;
        }
        if (mBar.getItemBackground() == null) { // else NavStyle has already put the style's own
            mBar.setItemBackground(pill);
        }
        invalidateSelf();
    }

    /** A drag that never got to let go (the screen was left): the pill back to the lit tab. */
    public static void restorePill(BottomNavigationView bar) {
        if (bar.getBackground() instanceof NavBloom) {
            NavBloom bloom = (NavBloom) bar.getBackground();
            bloom.mFollowing = false;
            bloom.dropPill();
        }
    }
    /** The tab a lens is gliding to: the glow leaves with the lens, not once it lands (headTo). */
    private int mHeadingTo = View.NO_ID;
    private long mHeadingAt;

    /** The glow starts for {@code itemId} now, before the bar's selection catches up when the lens lands. */
    public static void headTo(BottomNavigationView bar, int itemId) {
        if (bar.getBackground() instanceof NavBloom) {
            NavBloom bloom = (NavBloom) bar.getBackground();
            bloom.mHeadingTo = itemId;
            bloom.mHeadingAt = android.os.SystemClock.uptimeMillis();
            bar.invalidate();
        }
    }
    private float mTabW;
    private float mTabH;

    private void glide(float toX, float toY, int toColor, boolean jelly) {
        if (mAnimator != null) {
            mAnimator.cancel();
        }
        float fromX = mCx;
        float fromY = mCy;
        int fromColor = mColor;
        ArgbEvaluator argb = new ArgbEvaluator();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(jelly ? JELLY_GLIDE_MS : GLIDE_MS);
        animator.setInterpolator(jelly ? null : Motion.STANDARD);
        animator.addUpdateListener(a -> {
            float t = a.getAnimatedFraction();
            float u = jelly ? jellyGlide(t) : (float) a.getAnimatedValue();
            mCx = fromX + (toX - fromX) * u;
            mCy = fromY + (toY - fromY) * u;
            mColor = (int) argb.evaluate(u, fromColor, toColor);
            mSwell = 1f - 0.35f * (float) Math.sin(Math.PI * t);
            if (t >= 1f) {
                mAnimator = null;
            }
            invalidateSelf();
        });
        if (jelly) {
            addJellySmear(animator, Math.abs(toX - fromX));
        }
        mAnimator = animator;
        animator.start();
    }

    /** MEETUBE(nav style): Ease the spotlight in and out with zero velocity at both ends. */
    public static float jellyGlide(float t) {
        return t * t * (3f - 2f * t);
    }

    private void addJellySmear(ValueAnimator animator, float distance) {
        ArrayList<NavigationBarItemView> items = new ArrayList<>();
        for (int i = 0; i < mBar.getMenu().size(); i++) {
            View tab = mBar.findViewById(mBar.getMenu().getItem(i).getItemId());
            if (tab instanceof NavigationBarItemView) {
                items.add((NavigationBarItemView) tab);
            }
        }
        ColorStateList idle = mBar.getItemIconTintList();
        int rest = idle != null ? idle.getDefaultColor() : 0;
        float maxBlur = 3f * mBar.getResources().getDisplayMetrics().density;
        animator.addUpdateListener(a -> {
            if (NavStyle.style(mBar.getContext()) != NavStyle.JELLY) {
                a.cancel();
                return;
            }
            float t = a.getAnimatedFraction();
            // MEETUBE(nav style): The glide's velocity relative to a one-tab switch at peak speed.
            float speed = Math.min(1f, 4f * t * (1f - t) * distance / Math.max(1f, mTabW));
            for (NavigationBarItemView item : items) {
                float dx = Math.abs(NavLens.centreInBar(item, mBar) - mCx);
                float near = Math.max(0f, 1f - dx / Math.max(1, item.getWidth()));
                float light = near * (1f - 0.5f * speed);
                ColorStateList color = ColorStateList.valueOf(ColorUtils.blendARGB(rest, mColor, light));
                item.setIconTintList(color);
                item.setTextColor(color);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    float radius = maxBlur * near * speed;
                    item.setRenderEffect(radius < 0.5f ? null
                            : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
                }
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    for (View item : items) {
                        item.setRenderEffect(null);
                    }
                }
                mAnimator = null;
                mSwell = 1f;
                tint(mode(mBar.getContext()));
            }
        });
    }

    /** The lit icon and name in the glow's colour, or back to the bar's own colours with it off. */
    private void tint(int mode) {
        mTintedMode = mode;
        mTintDirty = false;
        ColorStateList idle = mBar.getItemIconTintList();
        int rest = idle != null ? idle.getDefaultColor() : 0;
        for (int i = 0; i < mBar.getMenu().size(); i++) {
            View child = mBar.findViewById(mBar.getMenu().getItem(i).getItemId());
            if (!(child instanceof NavigationBarItemView)) {
                continue;
            }
            NavigationBarItemView item = (NavigationBarItemView) child;
            ColorStateList list = mode == MODE_OFF ? idle : new ColorStateList(
                    new int[][] {{android.R.attr.state_checked}, {}},
                    new int[] {colorFor(mBar.getContext(), mode, item.getId()), rest});
            item.setIconTintList(list);
            item.setTextColor(mode == MODE_OFF ? mBar.getItemTextColor() : list);
        }
        invalidateSelf();
    }

    /** MEETUBE(issue #130): the glow's colour for a tab, or 0 with the glow off (the held tab's hint). */
    public static int colorOf(Context context, int itemId) {
        int mode = mode(context);
        return mode == MODE_OFF ? 0 : colorFor(context, mode, itemId);
    }

    /** The tab's colour; per tab, Apple's system palette, which reads on the dark and the light glass alike. */
    private static int colorFor(Context context, int mode, int itemId) {
        if (mode == MODE_ACCENT) {
            return ContextCompat.getColor(context, R.color.mobile_color_primary);
        }
        if (mode == MODE_WHITE) { // white on the dark glass; on the light glass white would vanish, so grey
            return ContextCompat.getColor(context, R.color.meetube_nav_bloom_plain);
        }
        if (itemId == MobileBrowseActivity.YOU_ITEM_ID) {
            return 0xFFBF5AF2; // purple
        }
        if (itemId == MobileBrowseActivity.SEARCH_ITEM_ID) {
            return 0xFF40C8E0; // teal
        }
        switch (itemId - MobileBrowseActivity.ITEM_ID_OFFSET) {
            case MediaGroup.TYPE_HOME:
                return ContextCompat.getColor(context, R.color.mobile_color_primary);
            case MediaGroup.TYPE_SUBSCRIPTIONS:
                return 0xFF0A84FF; // blue
            case MediaGroup.TYPE_SHORTS:
                return 0xFFFF375F; // pink
            case MediaGroup.TYPE_HISTORY:
                return 0xFFFF9F0A; // orange
            case VideoDownloads.SECTION_ID:
                return 0xFF30D158; // green
            default:
                return 0xFF5E5CE6; // indigo: any other section
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        drawGlow(canvas);
        drawPill(canvas); // over the glow, as the items' own background is
    }

    private void drawPill(Canvas canvas) {
        View tab = mPill != null ? mBar.findViewById(mBar.getSelectedItemId()) : null;
        if (tab == null) {
            return;
        }
        tab.getDrawingRect(mRect);
        mBar.offsetDescendantRectToMyCoords(tab, mRect);
        mRect.offset(Math.round(mPillX - mRect.exactCenterX()), 0);
        mPill.setBounds(mRect);
        mPill.setState(CHECKED);
        canvas.save();
        canvas.scale(mPillScale, mPillScale, mPillX, mRect.exactCenterY());
        mPill.draw(canvas);
        canvas.restore();
    }

    private void drawGlow(Canvas canvas) {
        if (Float.isNaN(mCx) || mode(mBar.getContext()) == MODE_OFF) {
            return;
        }
        if (NavStyle.style(mBar.getContext()) == NavStyle.JELLY && mTabW > 0) {
            drawSpotlight(canvas, mPaint, mCx, mCy, mTabW, mTabH, (1f - mSwell) / 0.35f, mColor);
            return;
        }
        float r = mRadius * (0.75f + 0.25f * mSwell);
        int alpha = Math.round(HEART_ALPHA * mSwell);
        int rgb = mColor & 0x00FFFFFF;
        // An eased (Gaussian-like) falloff: two straight ramps met in a ring the eye picks out.
        int[] colors = new int[FALLOFF.length];
        for (int i = 0; i < colors.length; i++) {
            colors[i] = rgb | (Math.round(alpha * FALLOFF[i]) << 24);
        }
        mPaint.setShader(new RadialGradient(mCx, mCy, r, colors, null, Shader.TileMode.CLAMP));
        canvas.save();
        canvas.scale(1f, FLATTEN, mCx, mCy);
        canvas.drawCircle(mCx, mCy, r, mPaint);
        canvas.restore();
    }

    /**
     * MEETUBE(nav style): The spotlight flattens in flight and fades to clear inside the tab row.
     */
    public static void drawSpotlight(Canvas canvas, Paint paint, float cx, float cy, float tabW, float tabH,
                                     float squish, int color) {
        if (tabW <= 0f || tabH <= 0f) {
            return;
        }
        float rx = tabW * 0.65f * (1f + 0.15f * squish);
        float ry = tabH * 0.46f * (1f - 0.15f * squish);
        int rgb = color & 0x00FFFFFF;
        int alpha = paint.getAlpha();
        paint.setAlpha(255);
        paint.setShader(new RadialGradient(cx, cy, rx, new int[] {rgb | 0x38000000, rgb | 0x31000000,
                rgb | 0x1A000000, rgb | 0x07000000, rgb}, null, Shader.TileMode.CLAMP));
        canvas.save();
        canvas.scale(1f, ry / rx, cx, cy);
        canvas.drawCircle(cx, cy, rx, paint);
        canvas.restore();
        paint.setShader(null);
        paint.setAlpha(alpha);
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
