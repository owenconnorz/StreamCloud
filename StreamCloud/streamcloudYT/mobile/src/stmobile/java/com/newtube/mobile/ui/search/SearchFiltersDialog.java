package com.newtube.mobile.ui.search;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListPopupWindow;


import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;

import java.util.function.IntConsumer;

/**
 * MEETUBE(search filters, #11): YouTube's own "Search filters" dialog - Type, Duration, Upload date
 * and Prioritize dropdowns, then the Features chips - with YouTube's current choices. It replaces
 * the TV presenter's radio list, which still offered filters YouTube has dropped (last hour, sort by
 * upload date or rating).
 */
final class SearchFiltersDialog {
    // {label, flag}; each row's first entry (flag 0) is its "no filter".
    private static final int[][][] ROWS = {
            {{R.string.mobile_search_filter_type},
                    {R.string.mobile_search_filter_all, 0},
                    {R.string.mobile_search_filter_videos, SearchOptions.TYPE_VIDEO},
                    {R.string.mobile_search_filter_shorts, SearchOptions.TYPE_SHORTS},
                    {R.string.mobile_search_filter_channels, SearchOptions.TYPE_CHANNEL},
                    {R.string.mobile_search_filter_playlists, SearchOptions.TYPE_PLAYLIST},
                    {R.string.mobile_search_filter_movies, SearchOptions.TYPE_MOVIE}},
            {{R.string.mobile_search_filter_duration},
                    {R.string.mobile_search_filter_any, 0},
                    {R.string.mobile_search_filter_under_3, SearchOptions.DURATION_UNDER_3},
                    {R.string.mobile_search_filter_3_20, SearchOptions.DURATION_BETWEEN_3_20},
                    {R.string.mobile_search_filter_over_20, SearchOptions.DURATION_OVER_20}},
            {{R.string.mobile_search_filter_upload_date},
                    {R.string.mobile_search_filter_anytime, 0},
                    {R.string.mobile_search_filter_today, SearchOptions.UPLOAD_DATE_TODAY},
                    {R.string.mobile_search_filter_this_week, SearchOptions.UPLOAD_DATE_THIS_WEEK},
                    {R.string.mobile_search_filter_this_month, SearchOptions.UPLOAD_DATE_THIS_MONTH},
                    {R.string.mobile_search_filter_this_year, SearchOptions.UPLOAD_DATE_THIS_YEAR}},
            {{R.string.mobile_search_filter_prioritize},
                    {R.string.mobile_search_filter_relevance, 0},
                    {R.string.mobile_search_filter_popularity, SearchOptions.SORT_BY_VIEW_COUNT}},
    };

    private static final int[][] FEATURES = {
            {R.string.mobile_search_filter_live, SearchOptions.FEATURE_LIVE},
            {R.string.mobile_search_filter_4k, SearchOptions.FEATURE_4K},
            {R.string.mobile_search_filter_hd, SearchOptions.FEATURE_HD},
            {R.string.mobile_search_filter_subtitles, SearchOptions.FEATURE_SUBTITLES},
            {R.string.mobile_search_filter_creative_commons, SearchOptions.FEATURE_CREATIVE_COMMONS},
            {R.string.mobile_search_filter_360, SearchOptions.FEATURE_360},
            {R.string.mobile_search_filter_vr180, SearchOptions.FEATURE_VR180},
            {R.string.mobile_search_filter_3d, SearchOptions.FEATURE_3D},
            {R.string.mobile_search_filter_hdr, SearchOptions.FEATURE_HDR},
            {R.string.mobile_search_filter_location, SearchOptions.FEATURE_LOCATION},
            {R.string.mobile_search_filter_purchased, SearchOptions.FEATURE_PURCHASED},
    };

    private SearchFiltersDialog() {
    }

    /** Show the dialog for {@code options}; Apply hands the new options to {@code onApply}. */
    static void show(Activity activity, int options, IntConsumer onApply) {
        LayoutInflater inflater = LayoutInflater.from(activity);
        View content = inflater.inflate(R.layout.mobile_search_filters, null);
        ViewGroup rows = content.findViewById(R.id.mobile_search_filters_rows);
        int[] chosen = new int[ROWS.length]; // each row's chosen flag

        for (int r = 0; r < ROWS.length; r++) {
            int[][] all = ROWS[r];
            if (r == 0 && com.newtube.mobile.ui.common.ShortsFilter.off(activity)) { // MEETUBE(shorts off)
                java.util.List<int[]> kept = new java.util.ArrayList<>();
                for (int[] entry : all) {
                    if (entry.length < 2 || entry[1] != SearchOptions.TYPE_SHORTS) kept.add(entry);
                }
                all = kept.toArray(new int[0][]);
            }
            int[][] row = all;
            int index = r;
            ComposeSearchFilterRowView rowView = (ComposeSearchFilterRowView)
                    inflater.inflate(R.layout.mobile_search_filter_row, rows, false);
            rowView.setLabel(row[0][0]);
            for (int i = row.length - 1; i >= 1; i--) {
                if (i == 1 || (options & row[i][1]) != 0) {
                    chosen[r] = row[i][1];
                    rowView.setValue(row[i][0]);
                    break;
                }
            }
            rowView.setOnClickListener(v ->
                    showChoices(activity, rowView, row, flag -> chosen[index] = flag));
            rows.addView(rowView, r);
        }

        ChipGroup features = content.findViewById(R.id.mobile_search_filters_features);
        int gap = Math.round(8 * activity.getResources().getDisplayMetrics().density);
        features.setChipSpacingHorizontal(gap); // plain pills carry no touch padding as Chips did
        features.setChipSpacingVertical(gap);
        for (int[] feature : FEATURES) {
            // MEETUBE(glass): frosted pills as Search's chips; a picked one is the solid pill.
            ComposeSearchChipView chip = (ComposeSearchChipView)
                    inflater.inflate(R.layout.mobile_search_chip, features, false);
            ((ViewGroup.MarginLayoutParams) chip.getLayoutParams()).setMarginEnd(0); // the group spaces them
            chip.setElevation(0); // on the dialog's glass, not over a page
            chip.setText(feature[0]);
            chip.setTag(feature[1]);
            com.newtube.mobile.ui.common.GlassDrawable.applyPage(chip, null, 0);
            chip.setTag(R.id.mobile_search_filters_features, chip.getBackground());
            pick(chip, (options & feature[1]) != 0);
            chip.setOnClickListener(v -> {
                pick(chip, !chip.isSelected());
                com.newtube.mobile.ui.common.Motion.pop(chip);
            });
            features.addView(chip);
        }

        androidx.appcompat.app.AlertDialog filters = Haptics.watch(new MaterialAlertDialogBuilder(activity, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_search_filters)
                .setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.mobile_search_filter_apply, (dialog, which) -> {
                    int result = 0;
                    for (int flag : chosen) {
                        result |= flag;
                    }
                    for (int i = 0; i < features.getChildCount(); i++) {
                        View chip = features.getChildAt(i);
                        if (chip.isSelected()) {
                            result |= (int) chip.getTag();
                        }
                    }
                    onApply.accept(result);
                })
                .show());
        // MEETUBE(glass): frosted with the results under it, like the sheets (the 28dp card's corners).
        View panel = filters.findViewById(androidx.appcompat.R.id.parentPanel);
        if (panel != null) {
            panel.post(() -> com.newtube.mobile.ui.common.SheetGlass.frost(panel, activity.getWindow(),
                    28 * activity.getResources().getDisplayMetrics().density));
            enter(panel, content, features);
        }
    }

    /** Opening: the card grows in, its rows clear out of frost and the feature pills follow one by one. */
    private static void enter(View panel, View content, ViewGroup features) {
        panel.setScaleX(0.9f);
        panel.setScaleY(0.9f);
        panel.animate().scaleX(1f).scaleY(1f).setDuration(com.newtube.mobile.ui.common.Motion.FROST_MS)
                .setInterpolator(com.newtube.mobile.ui.common.Motion.EMPHASIZED_DECELERATE).start();
        com.newtube.mobile.ui.common.Motion.frostIn(content);
        float rise = 12 * panel.getResources().getDisplayMetrics().density;
        for (int i = 0; i < features.getChildCount(); i++) {
            View chip = features.getChildAt(i);
            chip.setAlpha(0f);
            chip.setTranslationY(rise);
            chip.animate().alpha(1f).translationY(0f).setStartDelay(120 + 25L * i)
                    .setDuration(com.newtube.mobile.ui.common.Motion.ENTER_MS)
                    .setInterpolator(com.newtube.mobile.ui.common.Motion.EMPHASIZED_DECELERATE).start();
        }
    }

    /** A feature pill on or off: solid when picked, the frosted glass when not. */
    private static void pick(ComposeSearchChipView chip, boolean picked) {
        chip.setSelectedState(picked);
        if (picked) {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(18 * chip.getResources().getDisplayMetrics().density);
            bg.setColor(com.newtube.mobile.ui.common.GlassDrawable.pickedPill(chip.getContext()));
            chip.setBackground(bg);
        } else {
            chip.setBackground((android.graphics.drawable.Drawable) chip.getTag(R.id.mobile_search_filters_features));
        }
        chip.setTextColor(picked ? com.newtube.mobile.ui.common.GlassDrawable.pickedInk(chip.getContext())
                : com.newtube.mobile.ui.common.GlassDrawable.pageInk(chip.getContext()));
    }

    private static void showChoices(Activity activity, ComposeSearchFilterRowView value, int[][] row, IntConsumer onPick) {
        String[] labels = new String[row.length - 1];
        for (int i = 1; i < row.length; i++) {
            labels[i - 1] = activity.getString(row[i][0]);
        }
        ListPopupWindow popup = new ListPopupWindow(activity);
        popup.setAdapter(new ArrayAdapter<>(activity, R.layout.mobile_search_filter_choice, labels));
        popup.setAnchorView(value);
        popup.setModal(true);
        popup.setBackgroundDrawable(com.newtube.mobile.ui.common.SheetGlass.menuSurface(activity));
        popup.setOnItemClickListener((parent, view, position, id) -> {
            value.setValue(row[position + 1][0]);
            onPick.accept(row[position + 1][1]);
            popup.dismiss();
        });
        popup.show();
    }

}
