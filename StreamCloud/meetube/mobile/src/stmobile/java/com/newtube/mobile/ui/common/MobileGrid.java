package com.newtube.mobile.ui.common;

import android.content.Context;
import android.content.res.Configuration;
import android.util.DisplayMetrics;

/**
 * Shared feed/grid column math (Home, Search, Channel — was copy-pasted per activity).
 *
 * One full-width card per row on phone portrait (tester feedback: "bigger videos",
 * YouTube-style), ~460dp per column beyond that → 2 columns on phone landscape and on a
 * 10" tablet held upright. A window 1200dp or wider (a tablet sideways) gets a column per
 * 320dp: 4 on a 10" tablet, as YouTube's tablet grid (issue #254). A tablet (smallest width
 * 600dp or more) gets that column per 320dp at any width, so a dense tablet sideways (~1024dp)
 * shows 3 columns, not 2 giant ones (issue #616).
 */
public final class MobileGrid {
    private MobileGrid() {
    }

    public static int computeSpanCount(Context context) {
        Configuration configuration = context.getResources().getConfiguration();
        if (configuration.screenWidthDp != Configuration.SCREEN_WIDTH_DP_UNDEFINED) {
            return computeSpanCountForWidthDp(configuration.screenWidthDp, configuration.smallestScreenWidthDp);
        }

        // Old devices/configuration contexts can omit screenWidthDp. Keep a metrics fallback for
        // them, but prefer Configuration above: display metrics can briefly retain the player's
        // landscape/PiP window while another Activity is being brought back to the foreground.
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int widthDp = Math.round(metrics.widthPixels / metrics.density);
        return computeSpanCountForWidthDp(widthDp);
    }

    /**
     * Configuration-callback variant. Using the callback payload avoids reading display metrics
     * that may still describe the window from before a fullscreen/PiP transition.
     */
    public static int computeSpanCount(Configuration configuration) {
        if (configuration == null
                || configuration.screenWidthDp == Configuration.SCREEN_WIDTH_DP_UNDEFINED) {
            return 1;
        }
        return computeSpanCountForWidthDp(configuration.screenWidthDp, configuration.smallestScreenWidthDp);
    }

    static int computeSpanCountForWidthDp(int widthDp, int smallestWidthDp) {
        int span = computeSpanCountForWidthDp(widthDp);
        // SMALLEST_SCREEN_WIDTH_DP_UNDEFINED is 0, so an unknown smallest width stays on the phone rule
        return smallestWidthDp >= 600 ? Math.max(span, widthDp / 320) : span;
    }

    static int computeSpanCountForWidthDp(int widthDp) {
        if (widthDp >= 1200) {
            return widthDp / 320;
        }
        return Math.max(1, Math.round(widthDp / 460f));
    }
}
