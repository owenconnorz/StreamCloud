package com.newtube.mobile.ui.channel;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.URLSpan;
import android.text.util.Linkify;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.ChannelLinks;
import com.newtube.mobile.ui.common.Haptics;

/**
 * MEETUBE(issue #430): a tap on a channel's description - YouTube's About panel: the whole description,
 * the creator's links and the info rows (url, subscribers, videos, views, joined, country). The
 * labels are YouTube's own, in the feeds' language.
 */
final class ChannelAboutSheet {
    private ChannelAboutSheet() {
    }

    static void show(Activity activity, String channelName, ChannelHeader.About about) {
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(activity));
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 20);
        content.setPadding(pad, dp(activity, 12), pad, dp(activity, 24));

        content.addView(text(activity, channelName, 18, true, R.color.mobile_color_on_surface));
        if (!TextUtils.isEmpty(about.description)) {
            header(activity, content, about.descriptionLabel);
            SpannableString description = new SpannableString(about.description);
            Linkify.addLinks(description, Linkify.WEB_URLS);
            ChannelLinks.apply(description);
            content.addView(linked(text(activity, description, 14, false, R.color.mobile_color_on_surface)));
        }
        if (!about.links.isEmpty()) {
            header(activity, content, about.linksLabel);
            for (String[] link : about.links) {
                content.addView(text(activity, link[0], 14, false, R.color.mobile_color_on_surface));
                SpannableString url = new SpannableString(link[1]);
                url.setSpan(new URLSpan(link[2]), 0, url.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ChannelLinks.apply(url);
                TextView row = linked(text(activity, url, 14, false, R.color.mobile_color_link));
                row.setPadding(0, 0, 0, dp(activity, 10));
                content.addView(row);
            }
        }
        if (!about.info.isEmpty()) {
            header(activity, content, about.infoLabel);
            for (String row : about.info) {
                TextView line = text(activity, row, 14, false, R.color.mobile_color_on_surface_secondary);
                line.setTextIsSelectable(true); // the url and dates, to copy
                line.setPadding(0, 0, 0, dp(activity, 6));
                content.addView(line);
            }
        }

        NestedScrollView scroll = new NestedScrollView(activity);
        scroll.addView(content);
        sheet.setContentView(scroll);
        sheet.show();
    }

    private static void header(Activity activity, LinearLayout content, String label) {
        if (TextUtils.isEmpty(label)) {
            return;
        }
        TextView header = text(activity, label, 16, true, R.color.mobile_color_on_surface);
        header.setPadding(0, dp(activity, 20), 0, dp(activity, 8));
        content.addView(header);
    }

    private static TextView text(Activity activity, CharSequence value, int sp, boolean bold, int color) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(ContextCompat.getColor(activity, color));
        view.setLinkTextColor(ContextCompat.getColor(activity, R.color.mobile_color_link));
        if (bold) {
            view.setTypeface(view.getTypeface(), Typeface.BOLD);
        }
        return view;
    }

    private static TextView linked(TextView view) {
        view.setMovementMethod(LinkMovementMethod.getInstance());
        return view;
    }

    private static int dp(Activity activity, int dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }
}
