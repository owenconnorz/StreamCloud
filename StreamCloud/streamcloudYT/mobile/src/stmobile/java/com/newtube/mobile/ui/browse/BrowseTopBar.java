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
    private final View mBack;
    private final View mMark;
    private final View mBrand;
    private boolean mSubScreen;
    private CharSequence mSubTitle;

    BrowseTopBar(Activity activity, Runnable onBack) {
        mTitle = activity.findViewById(R.id.mobile_title_bar);
        mBack = activity.findViewById(R.id.mobile_title_back);
        mMark = activity.findViewById(R.id.mobile_brand_mark);
        mBrand = activity.findViewById(R.id.mobile_brand_glass);
        syncMark(activity);
        mBack.setOnClickListener(v -> onBack.run());
        mBrand.setContentDescription(activity.getString(R.string.mobile_choose_music_source));
        // STREAMCLOUD: the brand pill opens the in-app YouTube Music / Spotify picker.
        mBrand.setOnClickListener(v -> {
            if (mBack.getVisibility() == View.VISIBLE) {
                onBack.run();
            } else {
                com.newtube.mobile.ui.common.Motion.nudge(v);
                try {
                    activity.startActivity(new android.content.Intent()
                            .setClassName(activity.getPackageName(), "com.streamcloud.app.ui.MusicSourcePickerActivity"));
                } catch (android.content.ActivityNotFoundException missing) {
                    android.util.Log.e("StreamCloud", "Music source picker is not available.", missing);
                    com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.open(activity);
                }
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

    void syncMark(Activity activity) {
        com.newtube.mobile.ui.common.AppIcon.show((ImageView) mMark, true);
        show(mSubScreen, mSubTitle);
    }

    /**
     * The root tab shows only the tappable brand icon; a sub-screen shows its back arrow and title.
     */
    void show(boolean subScreen, CharSequence title) {
        mSubScreen = subScreen;
        mSubTitle = title;
        mBack.setVisibility(subScreen ? View.VISIBLE : View.GONE);
        mMark.setVisibility(subScreen ? View.GONE : View.VISIBLE);
        boolean titled = subScreen && title != null && title.length() > 0;
        if (titled) {
            com.newtube.mobile.ui.common.BrandLabel.fit(mTitle, title, null);
        }
        if (titled) mTitle.setText(title); // a section's own title keeps the full 15sp
        mTitle.setVisibility(titled ? View.VISIBLE : View.GONE);
        mBrand.setContentDescription(subScreen
                ? mTitle.getContext().getString(R.string.mobile_dialog_back)
                : mTitle.getContext().getString(R.string.mobile_choose_music_source));
        float density = mMark.getResources().getDisplayMetrics().density;
        ViewGroup brandRow = (ViewGroup) mMark.getParent();
        brandRow.setPaddingRelative(Math.round((subScreen ? 14 : 12) * density), 0,
                Math.round((subScreen ? 16 : 12) * density), 0);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) mMark.getLayoutParams();
        lp.setMarginEnd(Math.round(8 * density));
        mMark.setLayoutParams(lp);
    }
}
