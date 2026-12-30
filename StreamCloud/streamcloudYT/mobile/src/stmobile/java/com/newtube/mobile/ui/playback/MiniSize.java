package com.newtube.mobile.ui.playback;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.ui.AspectRatioFrameLayout;

import com.google.android.material.card.MaterialCardView;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.StreamCloudThemeAttributes;
import com.newtube.mobile.ui.common.GlassView;
import com.newtube.mobile.ui.common.GlassSource;

/**
 * MEETUBE(issue #188): the floating mini player's type and size (Settings > Customization), and
 * its compact corner buttons, small and set in from the corners so a tap on the picture to expand
 * does not land on Close or Audio.
 *
 * <p>Default (called Card) is the 16:9 card (pinch to resize it). Minimal is a bar that is the video itself,
 * cropped to fill it, with the title and channel, pause and close over it (issue #226). Minimal 2
 * is a frosted pill with the whole video in a 16:9 window, then the title. Disabled has no card:
 * minimizing closes.
 *
 * <p>MEETUBE(issue #543): Pill is MeeTune's mini player for videos: the video as a
 * rounded square cover, title and channel, pause in a progress ring. As a scroll folds the bar into
 * bubbles it goes down into the row between them (NavFold.cardHomeY).
 */
public final class MiniSize {
    public static final int DEFAULT = 0;
    public static final int MINIMAL = 1; // the bar is the video (issue #226), title and buttons over it
    public static final int MINIMAL2 = 2; // frosted glass pill, the picture then the title
    public static final int DISABLED = 3;
    public static final int PILL = 4; // MEETUBE(issue #543): MeeTune's pill, the video its cover

    private static final String PREFS = "mini_pip";
    private static final String KEY = "size_percent";
    private static final String KEY_TYPE = "type";
    private static final String KEY_CORNER = "corner_dp";
    private static final String KEY_SHADOW = "shadow";
    public static final int CORNER_DEFAULT = 18;
    private static final int MIN_PERCENT = 60;
    private static final int MAX_PERCENT = 500;

    private MiniSize() {
    }

    public static int type(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_TYPE, DEFAULT);
    }

    public static void setType(Context context, int type) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_TYPE, type).apply();
    }

    /** MEETUBE(issue #528): how round the Default card is, 0 for square corners. */
    public static int cornerDp(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_CORNER, CORNER_DEFAULT);
    }

    public static void setCornerDp(Context context, int dp) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_CORNER, dp).apply();
    }

    /** MEETUBE(issue #528): the Default card's drop shadow. */
    public static boolean shadow(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SHADOW, true);
    }

    public static void setShadow(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SHADOW, on).apply();
    }

    /** The biggest size the Default card can take on this screen, in percent. */
    public static int maxPercent(Context context) {
        float fit = (context.getResources().getDisplayMetrics().widthPixels - 16 * dp(context)) * 100f / baseWidth(context);
        return Math.max(MIN_PERCENT, Math.min(MAX_PERCENT, (int) fit));
    }

    public static int minPercent() {
        return MIN_PERCENT;
    }

    /** The Default card's width as a part of the screen's, for a settings preview. */
    public static float widthFraction(Context context, int percent) {
        float screen = context.getResources().getDisplayMetrics().widthPixels;
        return Math.min(baseWidth(context) * percent / 100f, screen - 16 * dp(context)) / screen;
    }

    /** Back to the card older versions had: 18 dp corners, a shadow, the usual size. */
    public static void resetLook(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_CORNER).remove(KEY_SHADOW).remove(KEY).apply();
    }

    static boolean isBar(Context context) {
        int type = type(context);
        return type == MINIMAL || type == MINIMAL2 || type == PILL;
    }

    public static int percent(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 100);
    }

    public static void setPercent(Context context, int percent) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY, Math.max(MIN_PERCENT, Math.min(MAX_PERCENT, percent))).apply();
    }

    private static float dp(Context context) {
        return context.getResources().getDisplayMetrics().density;
    }

    /** The picture's size: the whole card, or the bar's 16:9 window. */
    public static int height(Context context) {
        if (type(context) == PILL) {
            return Math.round(40 * dp(context)); // its cover (#543)
        }
        if (isBar(context)) {
            return Math.round(64 * dp(context)); // a pinch sizes only the Default card
        }
        return Math.round(width(context) * 9f / 16f);
    }

    public static int width(Context context) {
        if (type(context) == MINIMAL) {
            return cardWidth(context); // MEETUBE(issue #226): the whole bar
        }
        if (isBar(context)) {
            return Math.round(height(context) * 16f / 9f);
        }
        return Math.round(Math.min(baseWidth(context) * percent(context) / 100f,
                context.getResources().getDisplayMetrics().widthPixels - 16 * dp(context)));
    }

    /** The card's own width: the picture for Default, a bar across the screen otherwise. */
    public static int cardWidth(Context context) {
        if (!isBar(context)) {
            return width(context);
        }
        float dp = dp(context);
        // MEETUBE(issue #616): no wider than the nav bar, which it sits over (endMargin centres it)
        return Math.round(Math.min(context.getResources().getDisplayMetrics().widthPixels - 24 * dp,
                context.getResources().getDimension(R.dimen.streamcloud_nav_max_width)));
    }

    /** The card's height: the picture's, but for the pill, which is the bubbles' (#543). */
    static int cardHeight(Context context) {
        return type(context) == PILL ? Math.round(56 * dp(context)) : height(context);
    }

    /** Where the picture starts inside the card: its left edge; the pill's 16:9 centres on its square cover. */
    public static int pictureOffset(Context context) {
        return type(context) == PILL
                ? Math.round(8 * dp(context)) - (width(context) - height(context)) / 2 : 0;
    }

    private static float baseWidth(Context context) {
        return context.getResources().getDimension(R.dimen.streamcloud_mini_width);
    }

    /** MEETUBE(issue #233): the Default card can grow almost edge to edge in its actual parent. */
    static float maxWidth(View card) {
        Context context = card.getContext();
        View parent = (View) card.getParent();
        int width = parent != null && parent.getWidth() > 0 ? parent.getWidth()
                : context.getResources().getDisplayMetrics().widthPixels;
        return Math.min(baseWidth(context) * MAX_PERCENT / 100f, width - 16 * dp(context));
    }

    static float minWidth(View card) {
        return Math.min(baseWidth(card.getContext()) * MIN_PERCENT / 100f, maxWidth(card));
    }

    /** MEETUBE(issue #233): persist and relayout once, after the transform-only pinch ends. */
    static void commitWidth(View card, float width) {
        setPercent(card.getContext(), Math.round(width * 100f / baseWidth(card.getContext())));
        ViewGroup.LayoutParams params = card.getLayoutParams();
        params.width = Math.round(width);
        params.height = Math.round(width * 9f / 16f);
        card.setLayoutParams(params);
    }

    /** The card's gap from the screen's end edge; the minimize morph lands on it too (issue #273). */
    public static int endMargin(Context context) {
        if (!isBar(context)) {
            return Math.round(8 * dp(context));
        }
        // MEETUBE(issue #616): a bar is centred like the nav bar under it; on a tablet or a phone on its
        // side the bar is capped and centred while the card hugged the right edge, half over it
        return Math.max(Math.round(12 * dp(context)),
                (context.getResources().getDisplayMetrics().widthPixels - cardWidth(context)) / 2);
    }

    /** Sizes and styles the card and its buttons; call where the card's buttons are styled. */
    public static void apply(Activity activity) {
        float dp = dp(activity);
        boolean bar = isBar(activity);
        int type = type(activity);
        boolean pill = type == PILL;
        MaterialCardView card = activity.findViewById(R.id.mobile_mini_player);
        // NavFold has the pill between its bubbles: this screen coming back keeps it there (#543)
        boolean inRow = pill && card != null && Boolean.TRUE.equals(card.getTag());
        if (card != null) {
            ViewGroup.LayoutParams params = card.getLayoutParams();
            if (!inRow) {
                params.width = bar ? cardWidth(activity) : Math.round(Math.min(width(activity), maxWidth(card)));
                setEndMargin((ViewGroup.MarginLayoutParams) params, endMargin(activity));
            }
            params.height = bar ? cardHeight(activity) : Math.round(params.width * 9f / 16f);
            card.setLayoutParams(params);
            boolean frosted = type == MINIMAL2 || pill;
            card.setCardBackgroundColor(frosted ? Color.TRANSPARENT : Color.BLACK);
            // a shadow shows through a see-through card; the Default card's can be turned off (#528)
            card.setCardElevation(frosted || (!bar && !shadow(activity)) ? 0 : 8 * dp);
            card.setRadius(frosted ? cardHeight(activity) / 2f : (bar ? CORNER_DEFAULT : cornerDp(activity)) * dp);
            card.setStrokeWidth(bar && !pill ? Math.round(dp) : 0); // the pill's glass draws its own rim
            card.setPreventCornerOverlap(bar); // MEETUBE(issue #233): the picture reaches the rounded edge
            frost((ViewGroup) card.getChildAt(0), type, activity);
            scrim((ViewGroup) card.getChildAt(0), type == MINIMAL);
        }
        View frame = activity.findViewById(R.id.mobile_mini_player_frame);
        if (frame != null) {
            styleFrame(frame, type);
        }
        int box = Math.round(36 * dp);
        int pad = Math.round(9 * dp);
        int margin = Math.round(6 * dp);
        View close = activity.findViewById(R.id.mobile_mini_close);
        View audio = activity.findViewById(R.id.mobile_mini_audio);
        View pause = activity.findViewById(R.id.mobile_mini_play_pause);
        if (close != null) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) close.getLayoutParams();
            params.width = box;
            params.height = box;
            params.gravity = bar ? Gravity.END | Gravity.CENTER_VERTICAL : Gravity.TOP | Gravity.END;
            params.setMargins(margin, margin, margin, margin);
            close.setLayoutParams(params);
            close.setPadding(pad, pad, pad, pad);
            close.setScaleX(1f); // the folded pill's is 0 (pillEnd)
            close.setScaleY(1f);
            close.setClickable(true); // and its taps, which pillEnd took off
        }
        if (audio != null) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) audio.getLayoutParams();
            params.width = bar ? 0 : box; // a bar has no audio button
            params.height = bar ? 0 : box;
            // MEETUBE(issue #233): bottom-left, YouTube's place for it; pause keeps top-left.
            params.gravity = Gravity.BOTTOM | Gravity.LEFT;
            params.setMargins(margin, margin, margin, margin);
            audio.setLayoutParams(params);
            int audioPad = bar ? 0 : pad; // padding on a 0-size button still drew its icon over the bar
            audio.setPadding(audioPad, audioPad, audioPad, audioPad);
            // the buttons' fades set its visibility and alpha, never its scale: 0 keeps it unseen
            audio.setScaleX(bar ? 0f : 1f);
            audio.setScaleY(bar ? 0f : 1f);
        }
        if (pause != null) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) pause.getLayoutParams();
            params.width = pill ? Math.round(44 * dp) : box;
            params.height = params.width;
            params.gravity = bar ? Gravity.END | Gravity.CENTER_VERTICAL : Gravity.TOP | Gravity.START;
            // MEETUBE(issue #233): small corner controls; the bars keep their original placement.
            params.setMargins(bar ? 0 : margin, bar ? 0 : margin, bar ? Math.round(48 * dp) : margin, bar ? 0 : margin);
            pause.setLayoutParams(params);
            int icon = pill ? Math.round(12 * dp) : pad;
            pause.setPadding(icon, icon, icon, icon);
            ((android.widget.ImageView) pause).setImageTintList(pill ? ColorStateList.valueOf(
                    androidx.core.content.ContextCompat.getColor(activity, R.color.mobile_color_on_surface)) : null);
            if (!pill) {
                pause.setForeground(null); // the pill's ring (bindText)
            }
        }
        ProgressBar progress = activity.findViewById(R.id.mobile_mini_progress);
        if (progress != null) {
            progress.setScaleY(pill ? 0f : 1f); // the pill's ring shows it
            int color = com.newtube.mobile.ui.common.ProgressColor.miniColor(activity); // MEETUBE(progress colour)
            progress.setProgressTintList(ColorStateList.valueOf(color));
            if (pause != null && pause.getForeground() instanceof MusicProgressRing) {
                ((MusicProgressRing) pause.getForeground()).setColor(color); // picked while this screen stayed alive
            }
        }
        View text = activity.findViewById(R.id.mobile_mini_text);
        if (text != null) {
            text.setVisibility(bar ? View.VISIBLE : View.GONE);
            if (bar) {
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) text.getLayoutParams();
                boolean over = type == MINIMAL; // over the video, left of the buttons
                params.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
                params.width = pill ? ViewGroup.LayoutParams.MATCH_PARENT // between pillEnd's margins
                        : over ? cardWidth(activity) - Math.round(124 * dp)
                        : cardWidth(activity) - width(activity) - Math.round(108 * dp);
                params.setMarginStart(over ? Math.round(14 * dp) : width(activity) + Math.round(10 * dp));
                params.setMarginEnd(0);
                text.setLayoutParams(params);
                for (int id : new int[] {R.id.mobile_mini_title, R.id.mobile_mini_channel}) {
                    View line = activity.findViewById(id);
                    if (line != null) { // readable over a bright frame
                        boolean title = id == R.id.mobile_mini_title;
                        int color = pill ? androidx.core.content.ContextCompat.getColor(activity,
                                title ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary)
                                : title ? Color.WHITE : 0xB3FFFFFF;
                        int maxLines = title && !pill ? 2 : 1;
                        float shadowRadius = over ? 4 * dp : 0;
                        float shadowOffsetY = over ? dp : 0;
                        if (line instanceof ComposeMiniPlayerLabelView) {
                            ((ComposeMiniPlayerLabelView) line).setDisplayStyle(
                                    color, maxLines, shadowRadius, shadowOffsetY, 0xCC000000);
                        } else if (line instanceof TextView) {
                            TextView text = (TextView) line;
                            text.setShadowLayer(shadowRadius, 0, shadowOffsetY, 0xCC000000);
                            text.setTextColor(color);
                            text.setMaxLines(maxLines);
                        }
                    }
                }
            }
        }
        if (pill && card != null) {
            pillEnd(card, !inRow);
        } else if (card != null) {
            card.setTag(null);
        }
    }

    /**
     * The app declares no RTL support, so once a view has a right margin (setMargins, as MiniPip
     * and the buttons here use) Android ignores setMarginEnd alone: set both.
     */
    public static void setEndMargin(ViewGroup.MarginLayoutParams params, int end) {
        params.rightMargin = end;
        params.setMarginEnd(end);
    }

    /**
     * MEETUBE(issue #543): the pill's right end: pause alone. {@code close}: the bar is open, not
     * folded between the bubbles (the card's tag).
     */
    public static void pillEnd(View card, boolean close) {
        float dp = dp(card.getContext());
        card.setTag(!close);
        View x = card.findViewById(R.id.mobile_mini_close);
        // No Close on the pill, open or folded: a swipe left, right or down closes it, as MeeTune's.
        x.setScaleX(0f); // scale, as the audio button: the fades set alpha and visibility
        x.setScaleY(0f);
        // pause sits on the X's spot, and a view scaled to 0 still takes taps there: pause closed the video
        x.setClickable(false);
        View pause = card.findViewById(R.id.mobile_mini_play_pause);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) pause.getLayoutParams();
        params.setMargins(0, 0, 0, 0);
        setEndMargin(params, Math.round(6 * dp));
        pause.setLayoutParams(params);
        // the open pill's cover is the video's 16:9; folded between the bubbles, a square
        View frame = card.findViewById(R.id.mobile_mini_player_frame);
        int cover = close ? width(card.getContext()) : height(card.getContext());
        if (frame.getLayoutParams().width != cover) {
            frame.getLayoutParams().width = cover;
            frame.requestLayout();
        }
        View text = card.findViewById(R.id.mobile_mini_text);
        params = (FrameLayout.LayoutParams) text.getLayoutParams();
        params.setMarginStart(Math.round(18 * dp) + cover);
        params.setMarginEnd(Math.round(54 * dp));
        text.setLayoutParams(params);
    }

    /** The picture's window in the card for {@code type}; a floating window sets Default's and back. */
    static void styleFrame(View frame, int type) {
        Context context = frame.getContext();
        float dp = dp(context);
        boolean pill = type == PILL;
        boolean bar = type == MINIMAL || type == MINIMAL2 || pill;
        int side = Math.round(40 * dp);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) frame.getLayoutParams();
        params.width = pill ? side : bar ? width(context) : ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = pill ? side : ViewGroup.LayoutParams.MATCH_PARENT;
        params.gravity = bar && type != MINIMAL ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER;
        params.setMarginStart(pill ? Math.round(8 * dp) : 0);
        frame.setLayoutParams(params);
        if (frame instanceof AspectRatioFrameLayout) {
            // MEETUBE(issue #226): Minimal's video fills the bar and the pill's its cover, cropped;
            // elsewhere it is whole, letterboxed in its window (issue #9, #225).
            ((AspectRatioFrameLayout) frame).setResizeMode(type == MINIMAL || pill
                    ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM : AspectRatioFrameLayout.RESIZE_MODE_FIT);
        }
        if (pill) {
            frame.addOnLayoutChangeListener(COVER_CENTRE);
            frame.setOutlineProvider(COVER_SQUARE);
            frame.setClipToOutline(true);
        } else {
            frame.removeOnLayoutChangeListener(COVER_CENTRE);
            frame.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            frame.setClipToOutline(false);
            frame.setTranslationX(0f);
        }
    }

    /** ZOOM grows the pill's frame past its square (the layout height): slide its middle into place. */
    private static final View.OnLayoutChangeListener COVER_CENTRE = (v, l, t, r, b, ol, ot, or, ob) -> {
        float shift = (v.getLayoutParams().width - (r - l)) / 2f;
        v.setTranslationX(v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -shift : shift);
        v.invalidateOutline();
    };

    private static final android.view.ViewOutlineProvider COVER_SQUARE = new android.view.ViewOutlineProvider() {
        @Override
        public void getOutline(View view, android.graphics.Outline outline) {
            int w = view.getLayoutParams().width;
            int h = view.getLayoutParams().height;
            int x = (view.getWidth() - w) / 2;
            int y = (view.getHeight() - h) / 2;
            outline.setRoundRect(x, y, x + w, y + h, 8 * dp(view.getContext()));
        }
    };

    /** A floating window is the video alone, whatever the type: no glass, black behind. */
    static void fill(MaterialCardView card) {
        frost((ViewGroup) card.getChildAt(0), DEFAULT, null);
        scrim((ViewGroup) card.getChildAt(0), false);
        card.setCardBackgroundColor(Color.BLACK);
        styleFrame(card.findViewById(R.id.mobile_mini_player_frame), DEFAULT);
        card.findViewById(R.id.mobile_mini_text).setVisibility(View.GONE); // apply() shows it again
    }

    /**
     * Minimal 2's frost: a GlassView (the nav pill's glass) under the bar's content, blurring the
     * page (Home's or a channel's glass source; elsewhere its tint alone).
     */
    private static void frost(ViewGroup inner, int type, Activity activity) {
        String tag = type == PILL ? "mini_pill_glass" : type == MINIMAL2 ? "mini_frost" : null;
        for (String old : new String[] {"mini_frost", "mini_pill_glass"}) {
            View existing = inner.findViewWithTag(old);
            if (existing != null && !old.equals(tag)) {
                inner.removeView(existing);
            }
        }
        if (tag == null || inner.findViewWithTag(tag) != null) {
            return;
        }
        GlassView glass = new GlassView(activity);
        glass.setTag(tag);
        View source = activity.findViewById(R.id.mobile_blur_target);
        if (source == null) {
            source = activity.findViewById(R.id.mobile_channel_glass_source);
        }
        if (source == null) {
            source = activity.findViewById(R.id.mobile_search_glass_source);
        }
        glass.setSource(source instanceof GlassSource ? (GlassSource) source : null);
        inner.addView(glass, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (type == PILL) { // the nav bubbles' glass and tint, so the three read as one set
            android.util.TypedValue tint = new android.util.TypedValue();
            activity.getTheme().resolveAttribute(StreamCloudThemeAttributes.NAV_TINT, tint, true);
            glass.setTint(tint.data);
            com.newtube.mobile.ui.common.NavStyle.applyPill(glass);
        }
    }

    /**
     * MEETUBE(issue #226): Minimal's shade over the video, dark under the title on the left and the
     * buttons on the right, lighter between, so both read over any frame.
     */
    private static void scrim(ViewGroup inner, boolean on) {
        View existing = inner.findViewWithTag("mini_scrim");
        if (!on) {
            if (existing != null) {
                inner.removeView(existing);
            }
            return;
        }
        if (existing != null) {
            return;
        }
        View shade = new View(inner.getContext());
        shade.setTag("mini_scrim");
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {0xD9000000, 0x8C000000, 0x33000000, 0xA6000000}));
        shade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Right over the video (index 0 is the frame, or the frost under it).
        int at = inner.indexOfChild(inner.findViewById(R.id.mobile_mini_player_frame)) + 1;
        inner.addView(shade, at, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** The playing video's title and channel into the bar (a no-op for the card). */
    public static void bindText(Activity activity) {
        if (!isBar(activity)) {
            return;
        }
        View title = activity.findViewById(R.id.mobile_mini_title);
        View channel = activity.findViewById(R.id.mobile_mini_channel);
        Video video = MiniPlayerBridge.getVideo();
        if (title == null || channel == null || video == null) {
            return;
        }
        set(title, video.getTitle());
        set(channel, video.getAuthor());
        if (type(activity) == PILL) {
            ring(activity);
        }
    }

    /** MEETUBE(issue #543): the position as MeeTune's ring round pause; the hosts tick this. */
    private static void ring(Activity activity) {
        View pause = activity.findViewById(R.id.mobile_mini_play_pause);
        ProgressBar progress = activity.findViewById(R.id.mobile_mini_progress);
        androidx.media3.exoplayer.ExoPlayer player = MiniPlayerBridge.getPlayer();
        if (pause == null || progress == null || player == null) {
            return;
        }
        if (!(pause.getForeground() instanceof MusicProgressRing)) {
            MusicProgressRing ring = new MusicProgressRing((int) dp(activity),
                    androidx.core.content.ContextCompat.getColor(activity, R.color.mobile_color_on_surface));
            ring.setColor(com.newtube.mobile.ui.common.ProgressColor.miniColor(activity));
            pause.setForeground(ring);
        }
        ((MusicProgressRing) pause.getForeground())
                .setLevel(progress.getProgress() / 1000f, player.getPlayWhenReady());
    }

    private static void set(View view, CharSequence text) {
        if (view instanceof ComposeMiniPlayerLabelView) {
            ((ComposeMiniPlayerLabelView) view).setText(text);
        } else if (view instanceof TextView) {
            TextView textView = (TextView) view;
            if (!String.valueOf(textView.getText()).equals(String.valueOf(text))) {
                textView.setText(text);
            }
        }
    }
}
