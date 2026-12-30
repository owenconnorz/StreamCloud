package com.newtube.mobile.ui.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Glass;
import com.newtube.mobile.ui.common.GlassChipTrack;
import com.newtube.mobile.ui.common.StreamCloudThemeAttributes;
import com.newtube.mobile.ui.playback.WatchLook;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * MEETUBE(player buttons editor): Settings > Player buttons is the player you edit in place. The
 * app's segmented chips pick the normal player, full screen or Shorts; the picture under them is that
 * screen drawn at its real layout (the dp positions of activity_mobile_playback and
 * mobile_shorts_overlay, scaled to fit). Tap a button to hide or show it (a hidden one stays as a
 * faded ghost in its spot), hold and drag a Shorts button to move it, and the pill under the picture
 * turns the glass circles on or off for that player. Every change is saved at once and redrawn.
 */
final class ButtonsPreview extends View {
    private static final int TAB_VIDEO = 0;
    private static final int TAB_FULL = 1;
    private static final int TAB_SHORTS = 2;
    private static int sTab = TAB_VIDEO; // kept while the app runs, so a page rebuild doesn't jump back
    private static boolean sGlassMode; // a tap gives a button its glass circle (or takes it), not hides it

    // each screen's real size in dp (a 411dp-wide phone; full screen is its landscape)
    private static final float[] REAL_W = {411, 680, 411}; // full screen: a smaller landscape phone, so it reads bigger
    private static final float[] REAL_H = {231, 412, 910};

    /** Something on the picture that answers a tap: a button, the glass pill, or a fixed button. */
    private static final class Hit {
        final RectF rect = new RectF();
        @Nullable String[] keys;    // a button's settings (two for previous / next)
        @Nullable String orderKey;  // a Shorts row: hold and drag to move
        @Nullable String glassKey;  // the view whose glass circle a tap flips in glass mode
        boolean glass;
        String label = "";
    }

    private final float mDp;
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final List<Hit> mHits = new ArrayList<>();
    private final android.util.SparseArray<Drawable> mDrawables = new android.util.SparseArray<>();
    private final SharedPreferences.OnSharedPreferenceChangeListener mListener = (prefs, key) -> invalidate();
    private final Access mAccess;
    private final int mAccent;
    private boolean mDiscs;
    // the picture's transform: real dp -> this view's pixels
    private float mOx;
    private float mOy;
    private float mScale;

    // touch: a tap, or (Shorts) a hold that turns into a drag
    private final int mSlop;
    @Nullable private Hit mDown;
    private float mDownX;
    private float mDownY;
    private boolean mMoved;
    @Nullable private String mDragKey;
    @Nullable private String mDragOrderKey;
    @Nullable private List<String> mDragOrder;
    private float mDragX;
    private float mDragY;
    private final Runnable mHold = this::startDrag;

    private ButtonsPreview(Context context) {
        super(context);
        mDp = context.getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeCap(Paint.Cap.ROUND);
        mLine.setStrokeJoin(Paint.Join.ROUND);
        TypedValue accent = new TypedValue();
        if (!context.getTheme().resolveAttribute(StreamCloudThemeAttributes.ACCENT, accent, true)) {
            mAccent = 0xFFFFC107;
        } else if (accent.type >= TypedValue.TYPE_FIRST_COLOR_INT && accent.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            mAccent = accent.data;
        } else {
            mAccent = ContextCompat.getColorStateList(context, accent.resourceId).getDefaultColor();
        }
        mAccess = new Access();
        ViewCompat.setAccessibilityDelegate(this, mAccess);
    }

    /** The row: the app's segmented chips over the picture. */
    static SettingsRow row(Context context) {
        return SettingsRow.custom(context.getString(R.string.mobile_settings_player_buttons), (parent, page) -> {
            Context c = parent.getContext();
            float dp = c.getResources().getDisplayMetrics().density;
            LinearLayout box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            GlassChipTrack tabs = new GlassChipTrack(c);
            ButtonsPreview preview = new ButtonsPreview(c);
            tabs.setChips(Arrays.asList(c.getString(R.string.mobile_settings_buttons_tab_video),
                    c.getString(R.string.mobile_settings_buttons_tab_full), c.getString(R.string.mobile_settings_buttons_tab_shorts)));
            tabs.setSelected(sTab);
            // the order lists under the picture: the watch row's for Video and Full screen, the Shorts two for Shorts
            LinearLayout videoLists = new LinearLayout(c);
            videoLists.setOrientation(LinearLayout.VERTICAL);
            videoLists.addView(header(c, box, R.string.mobile_settings_watch_buttons_order));
            videoLists.addView(WatchButtonsEditor.row(c).custom.create(box, page));
            LinearLayout shortsLists = new LinearLayout(c);
            shortsLists.setOrientation(LinearLayout.VERTICAL);
            shortsLists.addView(header(c, box, R.string.mobile_settings_shorts_side_place));
            GlassChipTrack side = new GlassChipTrack(c);
            side.setChips(Arrays.asList(c.getString(R.string.mobile_settings_shorts_side_right),
                    c.getString(R.string.mobile_settings_shorts_side_left)));
            side.setSelected(WatchLook.shortsLeft(c) ? 1 : 0);
            side.setOnPicked(index -> WatchLook.setShortsLeft(c, index == 1)); // the preview redraws on the pref
            LinearLayout.LayoutParams sideLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    Math.round(44 * dp));
            sideLp.setMargins(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), 0);
            shortsLists.addView(side, sideLp);
            LinearLayout spacing = new LinearLayout(c);
            spacing.setOrientation(LinearLayout.VERTICAL);
            spacing.setPaddingRelative(Math.round(26 * dp), 0,
                    c.getResources().getDimensionPixelSize(R.dimen.mobile_settings_row_inset), 0);
            AppPages.navSlider(spacing, c.getString(R.string.mobile_settings_shorts_side_gap), 0, WatchLook.SHORTS_GAP_MAX,
                    WatchLook.shortsGap(c), "%d dp", v -> WatchLook.setShortsGap(c, v));
            shortsLists.addView(spacing);
            shortsLists.addView(header(c, box, R.string.mobile_settings_shorts_buttons_side));
            shortsLists.addView(WatchButtonsEditor.shortsRow(c, R.string.mobile_settings_shorts_buttons_side,
                    WatchLook.KEY_SHORTS_SIDE, WatchLook.SHORTS_SIDE).custom.create(box, page));
            shortsLists.addView(header(c, box, R.string.mobile_settings_shorts_buttons_top));
            shortsLists.addView(WatchButtonsEditor.shortsRow(c, R.string.mobile_settings_shorts_buttons_top,
                    WatchLook.KEY_SHORTS_TOP, WatchLook.SHORTS_TOP).custom.create(box, page));
            Runnable lists = () -> {
                videoLists.setVisibility(sTab == TAB_SHORTS ? View.GONE : View.VISIBLE);
                shortsLists.setVisibility(sTab == TAB_SHORTS ? View.VISIBLE : View.GONE);
            };
            lists.run();
            tabs.setOnPicked(index -> {
                if (index != sTab) {
                    sTab = index;
                    lists.run();
                    preview.requestLayout();
                    preview.invalidate();
                }
            });
            LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    Math.round(44 * dp));
            tabsLp.setMargins(Math.round(8 * dp), Math.round(8 * dp), Math.round(8 * dp), Math.round(4 * dp));
            box.addView(tabs, tabsLp);
            GlassChipTrack mode = new GlassChipTrack(c);
            mode.setChips(Arrays.asList(c.getString(R.string.mobile_settings_buttons_mode_show),
                    c.getString(R.string.mobile_settings_buttons_mode_glass)));
            mode.setSelected(sGlassMode ? 1 : 0);
            mode.setOnPicked(index -> {
                sGlassMode = index == 1;
                preview.requestLayout();
                preview.invalidate();
            });
            box.addView(mode, new LinearLayout.LayoutParams(tabsLp));
            box.addView(preview, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            box.addView(videoLists);
            box.addView(shortsLists);
            return box;
        });
    }

    /** A settings group title (the page's own header row), over one of the order lists. */
    private static View header(Context context, android.view.ViewGroup parent, int title) {
        ComposeSettingsHeaderView header = (ComposeSettingsHeaderView) android.view.LayoutInflater.from(context)
                .inflate(R.layout.item_mobile_settings_header, parent, false);
        header.setTextResource(title);
        return header;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        prefs(com.newtube.mobile.preferences.StreamCloudPreferenceFiles.UI_LEGACY)
                .registerOnSharedPreferenceChangeListener(mListener);
        prefs(com.newtube.mobile.preferences.StreamCloudAppPreferences.LEGACY_NAME)
                .registerOnSharedPreferenceChangeListener(mListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        prefs(com.newtube.mobile.preferences.StreamCloudPreferenceFiles.UI_LEGACY)
                .unregisterOnSharedPreferenceChangeListener(mListener);
        prefs(com.newtube.mobile.preferences.StreamCloudAppPreferences.LEGACY_NAME)
                .unregisterOnSharedPreferenceChangeListener(mListener);
        removeCallbacks(mHold);
        super.onDetachedFromWindow();
    }

    private SharedPreferences prefs(String name) {
        if (com.newtube.mobile.preferences.StreamCloudAppPreferences.LEGACY_NAME.equals(name)) {
            return com.newtube.mobile.preferences.StreamCloudAppPreferences.get(getContext());
        }
        if (com.newtube.mobile.preferences.StreamCloudPreferenceFiles.UI_LEGACY.equals(name)) {
            return com.newtube.mobile.preferences.StreamCloudPreferenceFiles
                    .open(getContext(), com.newtube.mobile.preferences.StreamCloudPreferenceFiles.UI_LEGACY);
        }
        return getContext().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    /** The picture's size on screen: the full width, or a phone-tall short centred. */
    private float pictureWidth(int width) {
        return sTab == TAB_SHORTS ? pictureHeight(width) * REAL_W[TAB_SHORTS] / REAL_H[TAB_SHORTS] : width - 24 * mDp;
    }

    private float pictureHeight(int width) {
        return sTab == TAB_SHORTS ? 600 * mDp : (width - 24 * mDp) * REAL_H[sTab] / REAL_W[sTab];
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, Math.round(8 * mDp + pictureHeight(width) + (sTab == TAB_VIDEO ? WATCH_ROW : 0) * mDp
                + (sGlassMode ? 96 : 40) * mDp));
    }

    // ---- drawing ----

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        mHits.clear();
        Context context = getContext();
        mDiscs = sTab == TAB_SHORTS ? Glass.shortsBubbles(context) : Glass.playerBubbles(context); // the pill's state
        float w = pictureWidth(getWidth());
        float h = pictureHeight(getWidth());
        mOx = (getWidth() - w) / 2;
        mOy = 8 * mDp;
        mScale = w / (REAL_W[sTab] * mDp);
        canvas.save();
        mRect.set(mOx, mOy, mOx + w, mOy + h);
        Path clip = new Path();
        clip.addRoundRect(mRect, 16 * mDp, 16 * mDp, Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.translate(mOx, mOy);
        canvas.scale(mScale, mScale);
        float rw = REAL_W[sTab];
        float rh = REAL_H[sTab];
        // the "video": a dark scene that reads the same in the light and dark themes
        mFill.setColor(0xFF000000); // a shader takes the paint's alpha: a see-through disc's left the picture black
        mFill.setShader(new LinearGradient(0, 0, 0, rh * mDp, 0xFF4A5566, 0xFF15181E, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, rw * mDp, rh * mDp, mFill);
        mFill.setShader(null);
        if (sTab == TAB_SHORTS) {
            drawShort(canvas, rw, rh);
        } else if (sTab == TAB_FULL) {
            drawFull(canvas, rw, rh);
        } else {
            drawNormal(canvas, rw, rh);
        }
        canvas.restore();
        float y = mOy + h + 26 * mDp;
        if (sTab == TAB_VIDEO) {
            drawWatchRow(canvas, mOy + h + 12 * mDp);
            y += WATCH_ROW * mDp;
        }
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(Typeface.DEFAULT);
        mText.setTextSize(13 * mDp);
        mText.setColor(color(R.color.mobile_color_on_surface_secondary));
        canvas.drawText(context.getString(sGlassMode ? R.string.mobile_settings_buttons_hint_glass
                : sTab == TAB_SHORTS ? R.string.mobile_settings_buttons_hint_drag
                : R.string.mobile_settings_buttons_hint_tap), getWidth() / 2f, y, mText);
        if (sGlassMode) {
            drawGlassPill(canvas, y + 16 * mDp);
        }
        mAccess.invalidateRoot();
    }

    private static final float WATCH_ROW = 47; // the pills (35dp) and the gap above them

    /** The watch page's pills under the video (include_watch_details_compact), in the order picked; hold to drag. */
    private void drawWatchRow(Canvas canvas, float top) {
        Context context = getContext();
        List<String> order = order(WatchLook.KEY_ORDER, WatchLook.WATCH_BUTTONS);
        float cy = top + 17.5f * mDp;
        float x = mOx;
        float dragW = 0;
        for (String key : order) {
            float w = watchPillWidth(key);
            Hit hit = new Hit();
            hit.rect.set(x, top - 4 * mDp, x + w, top + 39 * mDp);
            hit.keys = new String[] {key};
            hit.orderKey = WatchLook.KEY_ORDER;
            hit.label = context.getString(watchLabel(key));
            mHits.add(hit);
            if (key.equals(mDragKey)) {
                dragW = w; // drawn last, under the finger
            } else {
                watchPill(canvas, key, x, cy, w);
            }
            x += w + 6 * mDp;
        }
        if (mDragKey != null && order.contains(mDragKey)) {
            watchPill(canvas, mDragKey, mDragX - dragW / 2, cy, dragW);
        }
    }

    private float watchPillWidth(String key) {
        if ("mobile_watch_like".equals(key)) {
            mText.setTextSize(13 * mDp);
            return 2 * (10 + 19 + 5 + 10) * mDp + 2 * mText.measureText("12K") + mDp;
        }
        return 39 * mDp;
    }

    private void watchPill(Canvas canvas, String key, float x, float cy, float w) {
        boolean shown = WatchLook.isShown(getContext(), key);
        int ink = color(R.color.mobile_color_on_surface);
        mRect.set(x, cy - 17.5f * mDp, x + w, cy + 17.5f * mDp);
        if (shown) {
            mFill.setColor(color(R.color.streamcloud_glass_fill));
            canvas.drawRoundRect(mRect, 17.5f * mDp, 17.5f * mDp, mFill);
            mLine.setColor(color(R.color.streamcloud_glass_stroke));
            mLine.setStrokeWidth(0.5f * mDp);
            canvas.drawRoundRect(mRect, 17.5f * mDp, 17.5f * mDp, mLine);
        } else {
            mLine.setColor(ink);
            mLine.setAlpha(110);
            mLine.setStrokeWidth(1.5f * mDp);
            mLine.setPathEffect(new DashPathEffect(new float[] {4 * mDp, 4 * mDp}, 0));
            canvas.drawRoundRect(mRect, 17.5f * mDp, 17.5f * mDp, mLine);
            mLine.setPathEffect(null);
        }
        int alpha = shown ? 255 : 90;
        if ("mobile_watch_like".equals(key)) {
            float half = w / 2;
            mText.setTextAlign(Paint.Align.LEFT);
            mText.setTypeface(Typeface.DEFAULT);
            mText.setTextSize(13 * mDp);
            mText.setColor(ink);
            mText.setAlpha(alpha);
            inkIcon(canvas, R.drawable.ic_watch_thumb_up_outline, x + 19.5f * mDp, cy, ink, alpha);
            canvas.drawText("12K", x + 34 * mDp, cy + 4.5f * mDp, mText);
            inkIcon(canvas, R.drawable.ic_watch_thumb_down_outline, x + half + 19.5f * mDp, cy, ink, alpha);
            mFill.setColor(color(R.color.mobile_color_divider));
            canvas.drawRect(x + half - mDp / 2, cy - 8 * mDp, x + half + mDp / 2, cy + 8 * mDp, mFill);
        } else {
            inkIcon(canvas, watchIcon(key), x + w / 2, cy, ink, alpha);
        }
        if (!shown) {
            mLine.setColor(ink);
            mLine.setAlpha(200);
            mLine.setStrokeWidth(2 * mDp);
            float d = 7 * mDp;
            float c = x + w / 2;
            canvas.drawLine(c - d, cy + d, c + d, cy - d, mLine);
        }
    }

    /** A 19dp icon at a view point, in the page's own ink (the watch page is themed, not over the video). */
    private void inkIcon(Canvas canvas, int res, float cx, float cy, int ink, int alpha) {
        Drawable icon = ContextCompat.getDrawable(getContext(), res).mutate();
        icon.setTint(ink);
        int half = Math.round(9.5f * mDp);
        icon.setBounds(Math.round(cx) - half, Math.round(cy) - half, Math.round(cx) + half, Math.round(cy) + half);
        icon.setAlpha(alpha);
        icon.draw(canvas);
    }

    private static int watchIcon(String key) {
        switch (key) {
            case "mobile_watch_save": return R.drawable.ic_player_playlist_add;
            case "mobile_watch_share": return R.drawable.ic_watch_share;
            case "mobile_watch_ask": return R.drawable.ic_watch_ask;
            case "mobile_watch_music": return R.drawable.ic_watch_lyrics;
            default: return R.drawable.ic_watch_download;
        }
    }

    private static int watchLabel(String key) {
        switch (key) {
            case "mobile_watch_like": return R.string.mobile_watch_like;
            case "mobile_watch_save": return R.string.mobile_watch_save;
            case "mobile_watch_share": return R.string.mobile_watch_share;
            case "mobile_watch_ask": return R.string.mobile_ask;
            case "mobile_watch_music": return R.string.mobile_lyrics;
            default: return R.string.dialog_download;
        }
    }

    private int color(int res) {
        return ContextCompat.getColor(getContext(), res);
    }

    private void drawGlassPill(Canvas canvas, float top) {
        String text = getContext().getString(mDiscs ? R.string.mobile_settings_buttons_glass_all_off
                : R.string.mobile_settings_buttons_glass_all_on);
        mText.setTextSize(14 * mDp);
        float w = mText.measureText(text) + 40 * mDp;
        Hit hit = new Hit();
        hit.rect.set(getWidth() / 2f - w / 2, top, getWidth() / 2f + w / 2, top + 40 * mDp);
        hit.glass = true;
        hit.label = text;
        mHits.add(hit);
        mFill.setColor(color(R.color.mobile_color_pill));
        canvas.drawRoundRect(hit.rect, 20 * mDp, 20 * mDp, mFill);
        mText.setColor(color(R.color.mobile_color_on_surface));
        canvas.drawText(text, hit.rect.centerX(), hit.rect.centerY() + 5 * mDp, mText);
    }

    // Positions below are the real screens' dp: measured on a 411dp phone and read from the layouts.

    private void drawNormal(Canvas canvas, float w, float h) {
        topBar(canvas, w, 32, false);
        center(canvas, w, h / 2);
        float row = h - 26;
        timePill(canvas, 9, row);
        float x = pill(canvas, "240p", w - 53, row, R.string.mobile_settings_player_inline_pills, "mobile_player_pills_inline");
        x = pill(canvas, "1x", x - 7, row, R.string.mobile_settings_player_inline_pills, "mobile_player_pills_inline");
        // the audio track and Yandex voice buttons sit with them here too, each shown or hidden on its own
        if (WatchLook.isShown(getContext(), "mobile_player_pills_inline")) {
            x = pill(canvas, "EN", x - 7, row, R.string.mobile_player_audio_track, "mobile_player_audio_track_pill");
            pill(canvas, "Y", x - 7, row, R.string.mobile_player_voice, "mobile_player_voice_pill");
        }
        fixed(canvas, R.drawable.ic_player_fullscreen, w - 25, row, 24, 20, "mobile_player_fullscreen");
        seekBar(canvas, 0, w, h - 1.5f);
    }

    private void drawFull(Canvas canvas, float w, float h) {
        topBar(canvas, w, 36, true);
        button(canvas, R.drawable.ic_player_unlocked, 79, h / 2, 22, 22, "mobile_player_lock", R.string.mobile_player_lock,
                "mobile_player_lock");
        center(canvas, w, h / 2);
        float row = h - 91;
        timePill(canvas, 47, row);
        float x = pill(canvas, "240p", w - 130, row, R.string.mobile_player_quality, "mobile_player_quality_pill");
        x = pill(canvas, "1x", x - 8, row, R.string.mobile_player_speed, "mobile_player_speed_pill");
        x = pill(canvas, "EN", x - 8, row, R.string.mobile_player_audio_track, "mobile_player_audio_track_pill");
        pill(canvas, "Y", x - 8, row, R.string.mobile_player_voice, "mobile_player_voice_pill");
        disc(canvas, w - 115, row, 15, true, Glass.buttonBubble(getContext(), "mobile_player_actions_toggle"));
        chevron(canvas, w - 115, row, false, 0xFFFFFFFF);
        hit(w - 115, row, 15).glassKey = "mobile_player_actions_toggle";
        fixed(canvas, R.drawable.ic_player_fullscreen_exit, w - 68, row, 24, 20, "mobile_player_fullscreen");
        seekBar(canvas, 52, w - 59, h - 65);
        String[] actions = {"mobile_player_like", "mobile_player_dislike", "mobile_player_comments",
                "mobile_player_chat", "mobile_player_download", "mobile_player_share", "mobile_player_ask"};
        int[] icons = {R.drawable.ic_watch_thumb_up_outline, R.drawable.ic_watch_thumb_down_outline,
                R.drawable.ic_watch_comment, R.drawable.ic_watch_chat, R.drawable.ic_watch_download,
                R.drawable.ic_watch_share, R.drawable.ic_watch_ask};
        int[] labels = {R.string.mobile_watch_like, R.string.mobile_watch_dislike, R.string.mobile_comments_entry,
                R.string.mobile_live_chat_entry, R.string.dialog_download, R.string.mobile_watch_share,
                R.string.mobile_ask};
        // the actions share one glass pill (the row's), not a circle each
        if (Glass.buttonBubble(getContext(), "mobile_player_actions")) {
            mFill.setColor(0x47000000);
            mRect.set(48 * mDp, (h - 47) * mDp, (94 + 40 * (actions.length - 1)) * mDp, (h - 9) * mDp);
            canvas.drawRoundRect(mRect, 19 * mDp, 19 * mDp, mFill);
            mLine.setColor(sGlassMode ? mAccent : 0x40FFFFFF);
            mLine.setStrokeWidth((sGlassMode ? 2.5f : 1) * mDp);
            canvas.drawRoundRect(mRect, 19 * mDp, 19 * mDp, mLine);
            if (sGlassMode) {
                check(canvas, mRect.right / mDp - 4, mRect.top / mDp + 2);
            }
        } else if (sGlassMode) {
            mRect.set(48 * mDp, (h - 47) * mDp, (94 + 40 * (actions.length - 1)) * mDp, (h - 9) * mDp);
            mLine.setColor(0x80FFFFFF);
            mLine.setStrokeWidth(1.5f * mDp);
            mLine.setPathEffect(new DashPathEffect(new float[] {3 * mDp, 3 * mDp}, 0));
            canvas.drawRoundRect(mRect, 19 * mDp, 19 * mDp, mLine);
            mLine.setPathEffect(null);
        }
        for (int i = 0; i < actions.length; i++) {
            button(canvas, icons[i], 71 + 40 * i, h - 28, 18, 19, "mobile_player_actions", labels[i], actions[i]);
        }
        // "More videos", bottom right: always there
        mText.setTextAlign(Paint.Align.RIGHT);
        mText.setTypeface(Typeface.DEFAULT_BOLD);
        mText.setTextSize(15 * mDp);
        mText.setColor(0xFFFFFFFF);
        canvas.drawText(getContext().getString(R.string.mobile_player_more_videos), (w - 66) * mDp, (h - 23) * mDp, mText);
        chevron(canvas, w - 66 - mText.measureText(getContext().getString(R.string.mobile_player_more_videos)) / mDp - 16,
                h - 28, true, 0xFFFFFFFF);
    }

    /** The speed button draws in the spot it took (Speed button setting). */
    private int speedIcon(int icon, String key) {
        return key.equals(WatchLook.speedReplaces(getContext())) ? R.drawable.ic_player_speed : icon;
    }

    private int speedLabel(int label, String key) {
        return key.equals(WatchLook.speedReplaces(getContext())) ? R.string.mobile_player_speed : label;
    }

    /** Minimize and audio on the left (with the title in full screen), cast, captions and settings on the right. */
    private void topBar(Canvas canvas, float w, float y, boolean full) {
        fixed(canvas, R.drawable.ic_player_minimize, full ? 68 : 24, y, 24, 20, "mobile_player_back");
        button(canvas, speedIcon(R.drawable.ic_player_headphones, "mobile_player_audio"), full ? 118 : 68, y, 24, 20,
                "mobile_player_audio", speedLabel(R.string.mobile_player_audio_only, "mobile_player_audio"), "mobile_player_audio");
        if (full) {
            bar(canvas, 149, y - 4, 120, 9, 0xE6FFFFFF);
        }
        float right = full ? w - 64 : w - 21;
        float step = full ? 51 : 42;
        fixed(canvas, R.drawable.ic_mobile_settings, right, y, 24, 20, "mobile_player_more");
        button(canvas, speedIcon(R.drawable.ic_player_cc_off, "mobile_player_subtitles"), right - step, y, 24, 20,
                "mobile_player_subtitles", speedLabel(R.string.mobile_player_subtitles, "mobile_player_subtitles"),
                "mobile_player_subtitles");
        button(canvas, speedIcon(R.drawable.ic_mobile_cast, "mobile_player_cast"), right - 2 * step, y, 24, 20,
                "mobile_player_cast", speedLabel(R.string.mobile_cast_button, "mobile_player_cast"), "mobile_player_cast");
        if (!com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.off(getContext())) { // Music off: no button to set
            button(canvas, R.drawable.ic_streamcloud_music_mark, right - 3 * step, y, 24, 20, "mobile_player_streamcloud_music",
                    R.string.mobile_player_open_streamcloud_music, "mobile_player_streamcloud_music"); // songs only (#417)
        }
    }

    private void center(Canvas canvas, float w, float y) {
        fixed(canvas, R.drawable.ic_player_pause, w / 2, y, 36, 32, "mobile_player_play_pause");
        button(canvas, R.drawable.ic_player_previous, w / 2 - 76, y, 24, 20, "mobile_player_previous",
                R.string.mobile_settings_player_prev_next, "mobile_player_previous", "mobile_player_next");
        button(canvas, R.drawable.ic_player_next, w / 2 + 76, y, 24, 20, "mobile_player_next",
                R.string.mobile_settings_player_prev_next, "mobile_player_previous", "mobile_player_next");
    }

    /** "0:42 / 3:15" and the chapter after it. */
    private void timePill(Canvas canvas, float x, float y) {
        float end = pill(canvas, "0:42 / 3:15", x, y, 0, (String[]) null, true);
        bar(canvas, end + 8, y - 4, 70, 8, 0xCCFFFFFF);
    }

    private void seekBar(Canvas canvas, float from, float to, float y) {
        mFill.setColor(0x4DFFFFFF);
        canvas.drawRect(from * mDp, (y - 1.5f) * mDp, to * mDp, (y + 1.5f) * mDp, mFill);
        mFill.setColor(mAccent);
        float played = from + (to - from) * 0.35f;
        canvas.drawRect(from * mDp, (y - 1.5f) * mDp, played * mDp, (y + 1.5f) * mDp, mFill);
    }

    private void drawShort(Canvas canvas, float w, float h) {
        // the top-left: back
        fixed(canvas, R.drawable.ic_mobile_back_arrow, 24, 28, 24, 20, "mobile_shorts_back");
        // the top-right row, ending 4dp from the edge: 48dp buttons
        List<String> top = order(WatchLook.KEY_SHORTS_TOP, WatchLook.SHORTS_TOP);
        List<float[]> topSlots = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) {
            topSlots.add(new float[] {w - 4 - 24 - 48 * (top.size() - 1 - i), 28});
        }
        drawRow(canvas, top, topSlots, WatchLook.KEY_SHORTS_TOP, false);
        // the column beside the short: 64dp wide, 6dp from the edge, 28dp up; 42dp buttons, a label
        // under each but More, 14dp apart
        List<String> side = order(WatchLook.KEY_SHORTS_SIDE, WatchLook.SHORTS_SIDE);
        List<float[]> sideSlots = new ArrayList<>();
        float bottom = h - 28;
        boolean left = WatchLook.shortsLeft(getContext());
        int gap = WatchLook.shortsGap(getContext());
        float[] centres = new float[side.size()];
        for (int i = side.size() - 1; i >= 0; i--) {
            boolean label = !"mobile_shorts_more".equals(side.get(i));
            if (label) {
                bottom -= 18;
            }
            centres[i] = bottom - 21;
            bottom -= 42 + 14 + gap;
        }
        for (float c : centres) {
            sideSlots.add(new float[] {left ? 38 : w - 38, c});
        }
        drawRow(canvas, side, sideSlots, WatchLook.KEY_SHORTS_SIDE, true);
        // bottom left: the channel row (avatar, name, Subscribe), the title and the meta line
        // (mirrored, at the right edge, when the column is on the left)
        mFill.setColor(0x99FFFFFF);
        canvas.drawCircle((left ? w - 34 : 34) * mDp, (h - 95) * mDp, 18 * mDp, mFill);
        bar(canvas, left ? w - 60 - 90 : 60, h - 99, 90, 9, 0xE6FFFFFF);
        float subscribe = left ? w - 160 - 92 : 160;
        mRect.set(subscribe * mDp, (h - 111) * mDp, (subscribe + 92) * mDp, (h - 79) * mDp);
        mFill.setColor(0xFFFFFFFF);
        canvas.drawRoundRect(mRect, 16 * mDp, 16 * mDp, mFill);
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(Typeface.DEFAULT_BOLD);
        mText.setTextSize(13 * mDp);
        mText.setColor(0xFF000000);
        canvas.drawText(getContext().getString(R.string.mobile_watch_subscribe), mRect.centerX(), mRect.centerY() + 4.5f * mDp, mText);
        bar(canvas, left ? w - 16 - 220 : 16, h - 62, 220, 9, 0xE6FFFFFF);
        bar(canvas, left ? w - 16 - 120 : 16, h - 40, 120, 8, 0x99FFFFFF);
        seekBar(canvas, 0, w, h - 1.5f);
    }

    /** A Shorts row (or column) in its order, one button per slot; the one being dragged follows the finger. */
    private void drawRow(Canvas canvas, List<String> buttons, List<float[]> slots, String orderKey, boolean labels) {
        for (int i = 0; i < buttons.size(); i++) {
            String key = buttons.get(i);
            float[] at = slots.get(i);
            if (key.equals(mDragKey)) {
                Hit slot = hit(at[0], at[1], 24);
                slot.orderKey = orderKey;
                continue; // drawn last, under the finger
            }
            Hit hit = button(canvas, shortsIcon(key), at[0], at[1], labels ? 22 : 24, labels ? 21 : 20, key,
                    shortsLabel(key), key);
            hit.orderKey = orderKey;
            if (labels && !"mobile_shorts_more".equals(key)) {
                mText.setTextAlign(Paint.Align.CENTER);
                mText.setTypeface(Typeface.DEFAULT_BOLD);
                mText.setTextSize(12 * mDp);
                mText.setColor(WatchLook.isShown(getContext(), key) ? 0xFFFFFFFF : 0x59FFFFFF);
                canvas.drawText(getContext().getString(shortsLabel(key)), at[0] * mDp, (at[1] + 21 + 15) * mDp, mText);
            }
        }
        if (mDragKey != null && buttons.contains(mDragKey)) {
            float x = (mDragX - mOx) / mScale / mDp;
            float y = (mDragY - mOy) / mScale / mDp;
            float[] first = slots.get(0);
            float cx = labels ? first[0] : x;
            float cy = labels ? y : first[1];
            mFill.setColor(0x66FFFFFF);
            canvas.drawCircle(cx * mDp, cy * mDp, 28 * mDp, mFill);
            icon(canvas, shortsIcon(mDragKey), cx, cy, 28, WatchLook.isShown(getContext(), mDragKey) ? 255 : 90);
        }
    }

    private List<String> order(String orderKey, String[] buttons) {
        if (mDragOrder != null && orderKey.equals(mDragOrderKey)) {
            return mDragOrder;
        }
        return WatchLook.order(getContext(), orderKey, buttons);
    }

    private static int shortsIcon(String key) {
        switch (key) {
            case "mobile_shorts_like": return R.drawable.ic_streamcloud_music_heart;
            case "mobile_shorts_dislike": return R.drawable.ic_streamcloud_music_heart_broken;
            case "mobile_shorts_comments": return R.drawable.ic_shorts_comment;
            case "mobile_shorts_share": return R.drawable.ic_watch_share;
            case "mobile_shorts_save": return R.drawable.ic_shorts_save;
            case "mobile_shorts_more": return R.drawable.ic_mobile_more_vert;
            case "mobile_shorts_mute": return R.drawable.ic_player_volume_up;
            case "mobile_shorts_search": return R.drawable.ic_mobile_search;
            default: return R.drawable.ic_watch_download;
        }
    }

    private static int shortsLabel(String key) {
        switch (key) {
            case "mobile_shorts_like": return R.string.mobile_watch_like;
            case "mobile_shorts_dislike": return R.string.mobile_watch_dislike;
            case "mobile_shorts_comments": return R.string.mobile_comments_title;
            case "mobile_shorts_share": return R.string.mobile_watch_share;
            case "mobile_shorts_save": return R.string.mobile_watch_save;
            case "mobile_shorts_more": return R.string.mobile_menu_more;
            case "mobile_shorts_mute": return R.string.mobile_shorts_mute;
            case "mobile_shorts_search": return R.string.mobile_search_button;
            default: return R.string.dialog_download;
        }
    }

    /** A tap target around a real-dp point, at least 40dp on screen however small the picture. */
    private Hit hit(float cx, float cy, float radius) {
        float x = mOx + cx * mDp * mScale;
        float y = mOy + cy * mDp * mScale;
        float r = Math.max(radius * mDp * mScale, 20 * mDp);
        Hit hit = new Hit();
        hit.rect.set(x - r, y - r, x + r, y + r);
        mHits.add(hit);
        return hit;
    }

    /** A button that's always there: a tap says it can't be hidden. */
    private void fixed(Canvas canvas, int res, float cx, float cy, float size, float disc, @Nullable String glassKey) {
        if (glassKey != null) {
            disc(canvas, cx, cy, disc, true, Glass.buttonBubble(getContext(), glassKey));
        }
        icon(canvas, res, cx, cy, size, 255);
        hit(cx, cy, Math.max(size, disc)).glassKey = glassKey;
    }

    /** A button that can be hidden: shown, or a faded ghost with a dashed ring and a slash. */
    private Hit button(Canvas canvas, int res, float cx, float cy, float size, float disc, @Nullable String glassKey,
                       int label, String... keys) {
        boolean shown = WatchLook.isShown(getContext(), keys[0]);
        if (!shown || !"mobile_player_actions".equals(glassKey)) { // the actions sit on their row's one pill
            disc(canvas, cx, cy, disc, shown, glassKey != null && Glass.buttonBubble(getContext(), glassKey));
        }
        icon(canvas, res, cx, cy, size, shown ? 255 : 90);
        if (!shown) {
            mLine.setColor(0xCCFFFFFF);
            mLine.setStrokeWidth(2 * mDp);
            float d = size * 0.55f * mDp;
            canvas.drawLine(cx * mDp - d, cy * mDp + d, cx * mDp + d, cy * mDp - d, mLine);
        }
        Hit hit = hit(cx, cy, disc);
        hit.keys = keys;
        hit.glassKey = glassKey;
        hit.label = getContext().getString(label);
        return hit;
    }

    /** The glass circle behind a button (GlassDrawable's see-through tint and rim), or a hidden one's dashed ring. */
    private void disc(Canvas canvas, float cx, float cy, float r, boolean shown, boolean glass) {
        if (!shown) {
            mLine.setColor(0x99FFFFFF);
            mLine.setStrokeWidth(1.5f * mDp);
            mLine.setPathEffect(new DashPathEffect(new float[] {4 * mDp, 4 * mDp}, 0));
            canvas.drawCircle(cx * mDp, cy * mDp, r * mDp, mLine);
            mLine.setPathEffect(null);
        } else if (glass) {
            mFill.setColor(0x47000000);
            canvas.drawCircle(cx * mDp, cy * mDp, r * mDp, mFill);
            mLine.setColor(sGlassMode ? mAccent : 0x40FFFFFF);
            mLine.setStrokeWidth((sGlassMode ? 2.5f : 1) * mDp);
            canvas.drawCircle(cx * mDp, cy * mDp, r * mDp, mLine);
            if (sGlassMode) {
                check(canvas, cx + r * 0.72f, cy - r * 0.72f);
            }
        } else if (sGlassMode) {
            // glass mode: where a circle could go
            mLine.setColor(0x80FFFFFF);
            mLine.setStrokeWidth(1.5f * mDp);
            mLine.setPathEffect(new DashPathEffect(new float[] {3 * mDp, 3 * mDp}, 0));
            canvas.drawCircle(cx * mDp, cy * mDp, r * mDp, mLine);
            mLine.setPathEffect(null);
        }
    }

    /** Glass mode's "this one has its circle": an accent badge with a dark tick. */
    private void check(Canvas canvas, float cx, float cy) {
        mFill.setColor(mAccent);
        canvas.drawCircle(cx * mDp, cy * mDp, 7 * mDp, mFill);
        mLine.setColor(0xFF000000);
        mLine.setStrokeWidth(1.8f * mDp);
        canvas.drawLine((cx - 3.2f) * mDp, cy * mDp, (cx - 0.8f) * mDp, (cy + 2.4f) * mDp, mLine);
        canvas.drawLine((cx - 0.8f) * mDp, (cy + 2.4f) * mDp, (cx + 3.4f) * mDp, (cy - 2.6f) * mDp, mLine);
    }

    private void icon(Canvas canvas, int res, float cx, float cy, float size, int alpha) {
        Drawable icon = mDrawables.get(res);
        if (icon == null) {
            icon = ContextCompat.getDrawable(getContext(), res).mutate();
            icon.setTint(0xFFFFFFFF);
            mDrawables.put(res, icon);
        }
        int half = Math.round(size * mDp / 2);
        int x = Math.round(cx * mDp);
        int y = Math.round(cy * mDp);
        icon.setBounds(x - half, y - half, x + half, y + half);
        icon.setAlpha(alpha);
        icon.draw(canvas);
    }

    /** A rounded bar standing for text (a title, a channel name). */
    private void bar(Canvas canvas, float x, float y, float w, float h, int color) {
        mFill.setColor(color);
        mRect.set(x * mDp, y * mDp, (x + w) * mDp, (y + h) * mDp);
        canvas.drawRoundRect(mRect, h / 2 * mDp, h / 2 * mDp, mFill);
    }

    private void chevron(Canvas canvas, float cx, float cy, boolean up, int color) {
        mLine.setColor(color);
        mLine.setStrokeWidth(2 * mDp);
        float d = 5 * mDp;
        float x = cx * mDp;
        float y = cy * mDp + (up ? d / 2 : -d / 2);
        float tip = up ? y - d : y + d;
        canvas.drawLine(x - d, y, x, tip, mLine);
        canvas.drawLine(x, tip, x + d, y, mLine);
    }

    private float pill(Canvas canvas, String text, float right, float cy, int label, @Nullable String... keys) {
        return pill(canvas, text, right, cy, label, keys, false);
    }

    /**
     * The player's dark pill (bg_mobile_player_pill: #B3000000, 26dp tall) with {@code text}, ending at
     * {@code x} (or starting there, {@code fromLeft}); a ghost if hidden. Returns its other edge, in dp.
     */
    private float pill(Canvas canvas, String text, float x, float cy, int label, @Nullable String[] keys, boolean fromLeft) {
        boolean shown = keys == null || WatchLook.isShown(getContext(), keys[0]);
        int iconRes = "1x".equals(text) ? R.drawable.ic_player_speed : "240p".equals(text) ? R.drawable.ic_player_quality
                : "EN".equals(text) ? R.drawable.ic_player_audio_track : 0;
        // the round icon look: a 26dp circle with the icon (the voice button's is its bold Y)
        boolean letter = "Y".equals(text);
        if ((iconRes != 0 || letter) && WatchLook.iconPills(getContext())) {
            float l = fromLeft ? x : x - 26;
            if (shown) {
                mFill.setColor(0xB3000000);
                canvas.drawCircle((l + 13) * mDp, cy * mDp, 13 * mDp, mFill);
            } else {
                disc(canvas, l + 13, cy, 13, false, false);
            }
            if (letter) {
                mText.setTextAlign(Paint.Align.CENTER);
                mText.setTypeface(Typeface.DEFAULT_BOLD);
                mText.setTextSize(16 * mDp);
                mText.setColor(shown ? 0xFFFFFFFF : 0x5AFFFFFF); // white on the dark pill, in either theme
                canvas.drawText(text, (l + 13) * mDp, cy * mDp - (mText.ascent() + mText.descent()) / 2, mText);
            } else {
                icon(canvas, iconRes, l + 13, cy, 16, shown ? 255 : 90);
            }
            Hit hit = hit(l + 13, cy, 13);
            if (keys != null) {
                hit.keys = keys;
                hit.label = getContext().getString(label);
            }
            return fromLeft ? l + 26 : l;
        }
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(Typeface.DEFAULT_BOLD);
        mText.setTextSize(13 * mDp);
        float w = mText.measureText(text) / mDp + 24;
        float l = fromLeft ? x : x - w;
        mRect.set(l * mDp, (cy - 13) * mDp, (l + w) * mDp, (cy + 13) * mDp);
        if (shown) {
            mFill.setColor(0xB3000000);
            canvas.drawRoundRect(mRect, 13 * mDp, 13 * mDp, mFill);
        } else {
            mLine.setColor(0x99FFFFFF);
            mLine.setStrokeWidth(1.5f * mDp);
            mLine.setPathEffect(new DashPathEffect(new float[] {4 * mDp, 4 * mDp}, 0));
            canvas.drawRoundRect(mRect, 13 * mDp, 13 * mDp, mLine);
            mLine.setPathEffect(null);
        }
        mText.setColor(shown ? 0xFFFFFFFF : 0x59FFFFFF);
        canvas.drawText(text, (l + w / 2) * mDp, (cy + 4.5f) * mDp, mText);
        if (keys != null) {
            Hit hit = hit(l + w / 2, cy, Math.max(w / 2, 13));
            hit.keys = keys;
            hit.label = getContext().getString(label);
        } else {
            hit(l + w / 2, cy, 13);
        }
        return fromLeft ? l + w : l;
    }

    // ---- touch ----

    @Nullable
    private Hit hitAt(float x, float y) {
        Hit best = null;
        float bestD = Float.MAX_VALUE;
        for (Hit hit : mHits) {
            if (hit.rect.contains(x, y)) {
                float d = (float) Math.hypot(hit.rect.centerX() - x, hit.rect.centerY() - y);
                if (d < bestD) {
                    bestD = d;
                    best = hit;
                }
            }
        }
        return best;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDown = hitAt(event.getX(), event.getY());
                mDownX = event.getX();
                mDownY = event.getY();
                mMoved = false;
                if (mDown != null && mDown.orderKey != null && !sGlassMode) {
                    postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                }
                return mDown != null;
            case MotionEvent.ACTION_MOVE:
                if (mDragKey != null) {
                    mDragX = event.getX();
                    mDragY = event.getY();
                    reorder();
                    invalidate();
                } else if (Math.hypot(event.getX() - mDownX, event.getY() - mDownY) > mSlop) {
                    mMoved = true;
                    removeCallbacks(mHold);
                }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(mHold);
                if (mDragKey != null) {
                    WatchLook.setOrder(getContext(), mDragOrderKey, new ArrayList<>(mDragOrder));
                    endDrag();
                } else if (mDown != null && !mMoved) {
                    perform(mDown);
                }
                mDown = null;
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mHold);
                endDrag();
                mDown = null;
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private void startDrag() {
        if (mDown == null || mDown.keys == null || mDown.orderKey == null) {
            return;
        }
        getParent().requestDisallowInterceptTouchEvent(true);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        mDragKey = mDown.keys[0];
        mDragOrderKey = mDown.orderKey;
        String[] all = WatchLook.KEY_SHORTS_TOP.equals(mDragOrderKey) ? WatchLook.SHORTS_TOP
                : WatchLook.KEY_ORDER.equals(mDragOrderKey) ? WatchLook.WATCH_BUTTONS : WatchLook.SHORTS_SIDE;
        mDragOrder = new ArrayList<>(WatchLook.order(getContext(), mDragOrderKey, all));
        mDragX = mDown.rect.centerX();
        mDragY = mDown.rect.centerY();
        invalidate();
    }

    /** Moves the dragged button to the slot nearest the finger. */
    private void reorder() {
        float best = Float.MAX_VALUE;
        int index = -1;
        int at = 0;
        for (Hit hit : mHits) {
            if (mDragOrderKey.equals(hit.orderKey)) {
                float d = WatchLook.KEY_ORDER.equals(mDragOrderKey) ? Math.abs(hit.rect.centerX() - mDragX)
                        : (float) Math.hypot(hit.rect.centerX() - mDragX, hit.rect.centerY() - mDragY);
                if (d < best) {
                    best = d;
                    index = at;
                }
                at++;
            }
        }
        if (index >= 0 && mDragOrder.indexOf(mDragKey) != index) {
            mDragOrder.remove(mDragKey);
            mDragOrder.add(index, mDragKey);
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    private void endDrag() {
        mDragKey = null;
        mDragOrderKey = null;
        mDragOrder = null;
        invalidate();
    }

    private void perform(Hit hit) {
        Context context = getContext();
        if (hit.glass) {
            Glass.setAllBubbles(context, sTab == TAB_SHORTS, !mDiscs);
        } else if (sGlassMode) {
            if (hit.glassKey == null) {
                Toast.makeText(context, R.string.mobile_settings_buttons_no_glass, Toast.LENGTH_SHORT).show();
                return;
            }
            Glass.setButtonBubble(context, hit.glassKey, !Glass.buttonBubble(context, hit.glassKey));
        } else if (hit.keys != null) {
            boolean show = !WatchLook.isShown(context, hit.keys[0]);
            for (String key : hit.keys) {
                WatchLook.setShown(context, key, show);
            }
        } else {
            Toast.makeText(context, R.string.mobile_settings_buttons_always, Toast.LENGTH_SHORT).show();
            return;
        }
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
    }

    @Override
    protected boolean dispatchHoverEvent(MotionEvent event) {
        return mAccess.dispatchHoverEvent(event) || super.dispatchHoverEvent(event);
    }

    /** TalkBack: each button and the glass pill is its own item, with its state and a tap action. */
    private final class Access extends ExploreByTouchHelper {
        Access() {
            super(ButtonsPreview.this);
        }

        @Override
        protected int getVirtualViewAt(float x, float y) {
            Hit hit = hitAt(x, y);
            return hit == null || hit.label.isEmpty() ? INVALID_ID : mHits.indexOf(hit);
        }

        @Override
        protected void getVisibleVirtualViews(List<Integer> ids) {
            for (int i = 0; i < mHits.size(); i++) {
                if (!mHits.get(i).label.isEmpty()) {
                    ids.add(i);
                }
            }
        }

        @Override
        protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
            if (id >= mHits.size()) {
                node.setContentDescription("");
                node.setBoundsInParent(new Rect());
                return;
            }
            Hit hit = mHits.get(id);
            node.setContentDescription(hit.label);
            Rect bounds = new Rect();
            hit.rect.roundOut(bounds);
            node.setBoundsInParent(bounds);
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
            if (sGlassMode && hit.glassKey != null) {
                node.setCheckable(true);
                node.setChecked(Glass.buttonBubble(getContext(), hit.glassKey));
            } else if (!sGlassMode && hit.keys != null) {
                node.setCheckable(true);
                node.setChecked(WatchLook.isShown(getContext(), hit.keys[0]));
            }
        }

        @Override
        protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
            if (action == AccessibilityNodeInfoCompat.ACTION_CLICK && id < mHits.size()) {
                perform(mHits.get(id));
                return true;
            }
            return false;
        }
    }
}
