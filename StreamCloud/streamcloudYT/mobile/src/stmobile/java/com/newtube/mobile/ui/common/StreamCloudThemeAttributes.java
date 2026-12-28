package com.newtube.mobile.ui.common;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * StreamCloud-facing names for theme attributes retained from the upstream resource contract.
 * Keep the legacy IDs here because generated accent overlays and existing layouts still use them.
 */
public final class StreamCloudThemeAttributes {
    public static final int ACCENT = R.attr.meetubeAccent;
    public static final int ACCENT_DEEP = R.attr.meetubeAccentDeep;
    public static final int CARD_CORNER = R.attr.meetubeCardCorner;
    public static final int LOADER = R.attr.meetubeLoader;
    public static final int NAV_MAX_WIDTH = R.attr.meetubeNavMaxWidth;
    public static final int NAV_SIDE_MARGIN = R.attr.meetubeNavSideMargin;
    public static final int NAV_TINT = R.attr.meetubeNavTint;

    private StreamCloudThemeAttributes() {
    }
}
