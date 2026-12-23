package com.newtube.mobile.ui.browse;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * NEWTUBE(you-subscreen): Browse's top bar. On a bottom-nav tab it is the brand; a section opened
 * from a You row (Sports, Playlists, ...) is a sub-screen of You, so it gets a back arrow and the
 * section's name - like YouTube's You sub-pages - instead of a brand that gave no hint where the
 * user was or that back returns to You. MEETUBE(glass): both live in the floating brand pill.
 */
final class BrowseTopBar {
    private final TextView mTitle;
    private final TextView mSourcePickerChevron;
    private final View mBack;
    private final View mMark;
    private boolean mSubScreen;
    private CharSequence mSubTitle;

    BrowseTopBar(Activity activity, Runnable onBack) {
        mTitle = activity.findViewById(R.id.mobile_title_bar);
        mSourcePickerChevron = activity.findViewById(R.id.mobile_source_picker_chevron);
        mBack = activity.findViewById(R.id.mobile_title_back);
        mMark = activity.findViewById(R.id.mobile_brand_mark);
        syncMark(activity);
        mBack.setOnClickListener(v -> onBack.run());
        // STREAMCLOUD: on a tab the pill opens the Music source picker; on a sub-screen it goes back.
        activity.findViewById(R.id.mobile_brand_glass).setOnClickListener(v -> {
            if (mBack.getVisibility() == View.VISIBLE) {
                onBack.run();
            } else {
                com.newtube.mobile.ui.common.Motion.nudge(v);
                // STREAMCLOUD: open the same Music source picker used by YouTube Music and Spotify.
                android.content.Intent intent = new android.content.Intent()
                        .setClassName(activity.getPackageName(), "com.streamcloud.app.MainActivity")
                        .putExtra("com.streamcloud.app.OPEN_MUSIC_SOURCE_PICKER", true)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                                | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
                activity.startActivity(intent);
            }
        });
        // MEETUBE(greeting): held, on a tab or a sub-screen, it greets with three shortcuts.
        GreetingOverlay greeting = new GreetingOverlay((androidx.activity.ComponentActivity) activity,
                activity.findViewById(R.id.mobile_greet_overlay), activity.findViewById(R.id.mobile_blur_target), false, null);
        activity.findViewById(R.id.mobile_brand_glass).setOnLongClickListener(v -> {
            greeting.show();
            return true;
        });
    }

    /**
     * STREAMCLOUD: the pill shows the source-picker affordance on the root tab.
     */
    void syncMark(Activity activity) {
        com.newtube.mobile.ui.common.AppIcon.show((ImageView) mMark, true);
        show(mSubScreen, mSubTitle);
    }

    /**
     * The root tab shows the source-picker label; a sub-screen shows its back arrow and title.
     */
    void show(boolean subScreen, CharSequence title) {
        mSubScreen = subScreen;
        mSubTitle = title;
        mBack.setVisibility(subScreen ? View.VISIBLE : View.GONE);
        mMark.setVisibility(subScreen ? View.GONE : View.VISIBLE);
        boolean titled = subScreen && title != null && title.length() > 0;
        com.newtube.mobile.ui.common.BrandLabel.fit(mTitle, titled ? title
                        : mTitle.getContext().getString(R.string.mobile_source_picker_label),
                titled ? null : "meetube");
        mTitle.setContentDescription(titled ? title
                : mTitle.getContext().getString(R.string.mobile_source_picker_description));
        if (titled) mTitle.setText(title); // a section's own title keeps the full 15sp

        // STREAMCLOUD: show a source-picker label and chevron instead of the app name.
        mSourcePickerChevron.setVisibility(subScreen ? View.GONE : View.VISIBLE);
        boolean named = true;
        mTitle.setVisibility(named ? View.VISIBLE : View.GONE);
        float density = mMark.getResources().getDisplayMetrics().density;
        ((View) mMark.getParent()).setPaddingRelative(Math.round((named ? 14 : 11) * density), 0,
                Math.round((named ? 16 : 11) * density), 0);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) mMark.getLayoutParams();
        lp.setMarginEnd(named ? Math.round(8 * density) : 0);
        mMark.setLayoutParams(lp);
    }
}
