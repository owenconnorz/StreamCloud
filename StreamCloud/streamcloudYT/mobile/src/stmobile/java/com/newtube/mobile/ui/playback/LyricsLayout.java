package com.newtube.mobile.ui.playback;

import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Layout rules shared by the full player and watch-page lyrics. */
final class LyricsLayout {
    private LyricsLayout() {
    }

    /** A long lyric must wrap to its viewport, not measure itself wider than the viewport. */
    static void matchParentWidth(TextView line) {
        line.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
