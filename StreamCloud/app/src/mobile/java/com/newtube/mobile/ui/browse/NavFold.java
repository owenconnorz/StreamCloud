package com.newtube.mobile.ui.browse;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.newtube.mobile.ui.common.GlassView;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.common.NavHider;
import com.newtube.mobile.ui.common.NavStyle;
import com.newtube.mobile.ui.common.YouTubeMode;
import com.newtube.mobile.ui.playback.MiniSize;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.function.BooleanSupplier;

/**
 * MEETUBE(search fab, issue #511): NavHider's Morph, for every screen that shows the bar (Browse, a
 * channel, Search). A scroll down shrinks the bar into a Search bubble in the corner Settings picked,
 * or splits it into Home's and Search's, as MeeTune's; or Home's alone. A scroll up
 * stretches them back into the bar. One glass changing shape all the way (corners always round, so it
 * stays a capsule), on a spring; a morph cut short turns round from the shape it had reached.
 */
public final class NavFold implements NavHider.Morph {
    private final GlassView mBar;
    private final BottomNavigationView mTabs;
    private final View mSearchFab;
    private final View mTabFab;
    private final BooleanSupplier mHeld;
    private final Runnable mOnChange;
    private View[] mFabs = new View[0];
    private boolean mOut;
    @Nullable
    private ValueAnimator mAnim;
    /** MEETUBE(issue #543): the mini pill narrowing into the row, or opening back out. */
    @Nullable
    private ValueAnimator mCardAnim;
    private final Rect mSearchRect = new Rect();
    private final Rect mTabRect = new Rect();

    /**
     * {@code searchFab} and {@code tabFab} are 56dp glass bubbles beside the bar in its parent, their
     * icon their first child; {@code onTab} opens the bar back (the hider's show, and the top bar's);
     * {@code held} true keeps the usual slide (Shorts); {@code onChange} runs as they come and go (the mini card's lift).
     */
    public NavFold(NavHider hider, GlassView bar, BottomNavigationView tabs, View searchFab, View tabFab,
                   Runnable onSearch, Runnable onTab, BooleanSupplier held, Runnable onChange) {
        mBar = bar;
        mTabs = tabs;
        mSearchFab = searchFab;
        mTabFab = tabFab;
        mHeld = held;
        mOnChange = onChange;
        searchFab.setOnClickListener(v -> onSearch.run());
        tabFab.setOnClickListener(v -> { // the bar opens back on Home, as a tap on its Home tab
            Motion.pop(v);
            onTab.run();
            int home = MediaGroup.TYPE_HOME + MobileBrowseActivity.ITEM_ID_OFFSET;
            if (tabs.getMenu().findItem(home) != null) {
                tabs.setSelectedItemId(home);
            }
        });
        for (View fab : new View[] {searchFab, tabFab}) {
            // A layout pass anywhere (a list row, the mini card) lays a bubble out in its corner
            // again: for a frame a stray circle showed there mid-morph. Put it back where the morph has it.
            fab.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                Rect at = morphRect(v);
                if (mAnim != null && v.getVisibility() == View.VISIBLE
                        && (l != at.left || t != at.top || r != at.right || b != at.bottom)) {
                    v.layout(at.left, at.top, at.right, at.bottom);
                }
            });
            if (YouTubeMode.isOn(bar.getContext())) {
                // The bubbles the docked bar leaves behind sit above the gesture area too.
                int margin = ((ViewGroup.MarginLayoutParams) fab.getLayoutParams()).bottomMargin;
                androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(fab, (v, insets) -> {
                    YouTubeMode.marginBottom(v, margin + insets.getInsets(
                            androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom);
                    return insets;
                });
            }
        }
        hider.setMorph(this);
        applySettings();
    }

    public boolean isOut() {
        return mOut;
    }

    /** Settings > Customization's size and corners; true when the bubbles out are no longer the ones asked for. */
    public boolean applySettings() {
        for (View fab : new View[] {mSearchFab, mTabFab}) {
            NavStyle.applyBubble((GlassView) fab);
            boolean left = fabLeft(fab);
            ViewGroup.LayoutParams params = fab.getLayoutParams();
            if (params instanceof ConstraintLayout.LayoutParams) {
                ConstraintLayout.LayoutParams c = (ConstraintLayout.LayoutParams) params;
                if (left != (c.startToStart == ConstraintLayout.LayoutParams.PARENT_ID)) {
                    c.startToStart = left ? ConstraintLayout.LayoutParams.PARENT_ID : ConstraintLayout.LayoutParams.UNSET;
                    c.endToEnd = left ? ConstraintLayout.LayoutParams.UNSET : ConstraintLayout.LayoutParams.PARENT_ID;
                    fab.setLayoutParams(c);
                }
            } else if (params instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams f = (FrameLayout.LayoutParams) params;
                int gravity = android.view.Gravity.BOTTOM | (left ? android.view.Gravity.START : android.view.Gravity.END);
                if (f.gravity != gravity) {
                    f.gravity = gravity;
                    fab.setLayoutParams(f);
                }
            }
        }
        return mOut && !java.util.Arrays.equals(mFabs, fabs());
    }

    @Override
    public boolean hide(float travel) {
        View[] fabs = fabs();
        if (mHeld.getAsBoolean() || fabs.length == 0) {
            return false;
        }
        mFabs = fabs;
        if (fabs[fabs.length - 1] == mTabFab) {
            showTabIcon();
        }
        mOut = true;
        morph(true, travel);
        return true;
    }

    @Override
    public boolean show() {
        if (!mOut) {
            return false;
        }
        mOut = false;
        morph(false, 0f);
        return true;
    }

    /** Shorts (no Search there): the bubbles just go, the bar stays down. */
    public void drop() {
        if (!mOut) {
            return;
        }
        mOut = false;
        cancel();
        for (View fab : mFabs) {
            fab.animate().alpha(0f).setDuration(Motion.FADE_OUT_MS)
                    .withEndAction(() -> fab.setVisibility(View.INVISIBLE)).start();
        }
        mOnChange.run();
    }

    /** How far above the bar's slide a card at {@code x} (its translation) rests: over a bubble when it would cover one. */
    private float lift(@Nullable View card, float x) {
        float lift = 0f;
        if (mOut && card != null) {
            float left = card.getLeft() + x;
            for (View fab : mFabs) {
                Rect button = restRect(fab);
                if (left < button.right && left + card.getWidth() > button.left) {
                    lift = button.height() + ((ViewGroup.MarginLayoutParams) fab.getLayoutParams()).bottomMargin;
                }
            }
        }
        return lift;
    }

    /**
     * Where a mini card's home is at {@code x} with the bar slid {@code navY}: stopped above a bubble
     * on that side (#125, #632), or (MEETUBE(issue #543)) the pill narrowed into the row between them, as MeeTune's.
     */
    public float cardHomeY(@Nullable View card, float navY, float x) {
        if (card == null || MiniSize.type(card.getContext()) != MiniSize.PILL) {
            return navY - lift(card, x);
        }
        View root = (View) card.getParent();
        if (root.getWidth() == 0) {
            return navY;
        }
        float dp = card.getResources().getDisplayMetrics().density;
        int edge = Math.round(12 * dp);
        int width = MiniSize.cardWidth(card.getContext());
        int end = MiniSize.endMargin(card.getContext()); // centred over the bar (#616)
        int left = card.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? end : root.getWidth() - end - width;
        int right = left + width;
        float homeY = navY; // never laid out yet: the bar's slide lands it about in the row anyway
        if (mOut) {
            left = edge;
            right = root.getWidth() - edge;
            int gap = Math.round(8 * dp);
            for (View fab : mFabs) {
                Rect button = restRect(fab);
                if (button.centerX() < root.getWidth() / 2) {
                    left = button.right + gap;
                } else {
                    right = button.left - gap;
                }
                if (card.getHeight() > 0) {
                    homeY = button.bottom - card.getBottom();
                }
            }
        }
        span(card, left, right);
        MiniSize.pillEnd(card, !mOut);
        return homeY;
    }

    /** The end-aligned {@code card} across {@code left..right} of its parent. */
    private void span(View card, int left, int right) {
        ViewGroup parent = (ViewGroup) card.getParent();
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) card.getLayoutParams();
        int width = right - left;
        int end = card.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                ? left - parent.getPaddingLeft() : parent.getWidth() - parent.getPaddingRight() - right;
        if (mCardAnim != null) {
            mCardAnim.cancel();
        }
        int fromWidth = params.width;
        int fromEnd = params.getMarginEnd();
        if (fromWidth == width && fromEnd == end) {
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(card.isShown() ? 220 : 0);
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            params.width = lerp(fromWidth, width, t);
            MiniSize.setEndMargin(params, lerp(fromEnd, end, t));
            card.setLayoutParams(params);
        });
        mCardAnim = anim;
        anim.start();
    }

    /** The bubbles a scroll down folds the bar into, as Settings > Customization says. */
    private View[] fabs() {
        int circles = NavTabs.scrollCircles(mBar.getContext());
        boolean search = circles != NavTabs.CIRCLES_TAB
                && mTabs.getMenu().findItem(MobileBrowseActivity.SEARCH_ITEM_ID) != null;
        boolean tab = circles != NavTabs.CIRCLES_SEARCH;
        return search && tab ? new View[] {mSearchFab, mTabFab} : search ? new View[] {mSearchFab}
                : tab ? new View[] {mTabFab} : new View[0];
    }

    /** Home's bubble always wears Home's icon, filled as the bar shows a lit tab, whatever page is open. */
    private void showTabIcon() {
        ImageView icon = (ImageView) ((ViewGroup) mTabFab).getChildAt(0);
        if (icon.getDrawable() == null) {
            Drawable home = androidx.core.content.ContextCompat.getDrawable(mBar.getContext(), R.drawable.ic_nav_home);
            if (home != null) {
                home.setState(new int[] {android.R.attr.state_checked});
                icon.setImageDrawable(home.getCurrent());
            }
            mTabFab.setContentDescription(mBar.getContext().getString(R.string.streamcloud_music_home));
        }
    }

    private void morph(boolean toButton, float travel) {
        View[] fabs = mFabs;
        int count = fabs.length;
        GlassView bar = mBar;
        // How much of the tabs shows now (a morph cut short turns round from there).
        float tabsFrom = bar.getAlpha() * mTabs.getAlpha();
        cancel();
        Rect whole = new Rect(bar.getLeft(), bar.getTop(), bar.getRight(), bar.getBottom());
        View[] icons = new View[count];
        Rect[] from = new Rect[count];
        Rect[] to = new Rect[count];
        float[] iconFrom = new float[count];
        for (int i = 0; i < count; i++) {
            View fab = fabs[i];
            icons[i] = ((ViewGroup) fab).getChildAt(0);
            boolean shown = fab.getVisibility() == View.VISIBLE;
            fab.animate().cancel();
            Rect button = restRect(fab);
            // Two bubbles: the bar splits at its middle, each half shrinking into its own corner's.
            Rect share = new Rect(whole);
            if (count > 1) {
                if (button.centerX() < whole.centerX()) {
                    share.right = whole.centerX();
                } else {
                    share.left = whole.centerX();
                }
            }
            from[i] = shown ? new Rect(fab.getLeft(), fab.getTop(), fab.getRight(), fab.getBottom())
                    : toButton ? share : button;
            to[i] = toButton ? button : share;
            iconFrom[i] = shown ? icons[i].getAlpha() : 0f;
            // The bubbles are the only glass while they morph; the bar lends just its tabs (its own
            // glass and shadow off), so no second outline ever shows.
            fab.setAlpha(1f);
            icons[i].setAlpha(iconFrom[i]);
            fab.setVisibility(View.VISIBLE);
        }
        bar.setGlassShown(false);
        bar.setAlpha(1f);
        mTabs.setAlpha(tabsFrom);
        bar.setTranslationY(0f);
        bar.setTranslationZ(1f); // the tabs fade over the glass, not under it

        // Back to the bar without passing it: a bulge over the whole bar's width landed ~30px out past
        // its end, doubling the edge as the bar faded in under it.
        Motion.Spring spring = toButton ? new Motion.Spring(0f, 1f, 0f, 300f, 0.68f, 0.002f)
                : new Motion.Spring(0f, 1f, 0f, 340f, 1f, 0.002f);
        ValueAnimator morph = ValueAnimator.ofFloat(0f, 1f);
        morph.setDuration(Math.max(1, spring.durationMs));
        morph.setInterpolator(spring);
        morph.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float f = a.getAnimatedFraction();
            // Two halves join as MeeTune's do: the whole bar's glass comes in under them as they meet
            // and they fade off it, no snap from two capsules to one bar at the end.
            float join = !toButton && count > 1 ? clamp01((t - 0.7f) / 0.3f) : 0f;
            if (join > 0f) {
                bar.setGlassShown(true);
                bar.setTranslationZ(-1f); // under the halves, so they fade off it rather than it covering them
            }
            for (int i = 0; i < count; i++) {
                if (join > 0f) {
                    fabs[i].setAlpha(1f - join);
                }
                Rect at = morphRect(fabs[i]);
                at.set(lerp(from[i].left, to[i].left, t), lerp(from[i].top, to[i].top, t),
                        lerp(from[i].right, to[i].right, t), lerp(from[i].bottom, to[i].bottom, t));
                fabs[i].layout(at.left, at.top, at.right, at.bottom);
                icons[i].setAlpha(toButton ? iconFrom[i] + (1f - iconFrom[i]) * clamp01((f - 0.25f) / 0.4f)
                        : iconFrom[i] * (1f - clamp01(f / 0.2f)));
            }
            if (toButton) {
                mTabs.setAlpha(tabsFrom * (1f - clamp01(f / 0.15f))); // gone before the glass shrinks off them
            } else {
                mTabs.setAlpha(tabsFrom + (1f - tabsFrom) * clamp01((t - 0.75f) / 0.25f)); // once the glass is under them
            }
        });
        morph.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (mAnim != animation) {
                    return; // turned round: the new morph owns the views
                }
                mAnim = null;
                bar.setTranslationZ(0f);
                bar.setGlassShown(true);
                mTabs.setAlpha(1f);
                if (toButton) {
                    bar.setAlpha(0f);
                    bar.setTranslationY(travel); // out of the way of taps, as NavHider's slide leaves it
                } else {
                    bar.setAlpha(1f);
                    for (View fab : fabs) {
                        fab.setVisibility(View.INVISIBLE);
                        fab.requestLayout(); // back to its own corner for next time
                    }
                }
            }
        });
        mAnim = morph;
        morph.start();
        mOnChange.run();
    }

    private void cancel() {
        ValueAnimator morph = mAnim;
        mAnim = null;
        if (morph != null) {
            morph.cancel();
            // Whoever cut it short owns the bar next: give it back whole (its glass and tabs).
            mBar.setGlassShown(true);
            mTabs.setAlpha(1f);
        }
    }

    /** Where a bubble rests: its corner, by its layout params (its bounds move while it morphs). */
    private Rect restRect(View fab) {
        View root = (View) fab.getParent();
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) fab.getLayoutParams();
        int size = params.width;
        int bottom = root.getHeight() - params.bottomMargin;
        int left = fabLeft(fab) ? params.leftMargin : root.getWidth() - params.rightMargin - size;
        return new Rect(left, bottom - size, left + size, bottom);
    }

    /** Search's bubble sits in the corner Settings picked; Home's in the other one. */
    private boolean fabLeft(View fab) {
        return NavTabs.searchFabLeft(mBar.getContext()) != (fab == mTabFab);
    }

    private Rect morphRect(View fab) {
        return fab == mTabFab ? mTabRect : mSearchRect;
    }

    private static int lerp(int from, int to, float t) {
        return Math.round(from + (to - from) * t);
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
