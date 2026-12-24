package com.newtube.mobile.ui.browse;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.player.HomePreviewPlayer;

import java.util.function.BooleanSupplier;

/**
 * MEETUBE(home autoplay): YouTube's Home preview. When the feed settles, the card nearest the
 * middle of the screen plays muted right in its thumbnail, with a mute and a captions button on
 * it and a thin progress line, which a drag on the thumbnail's lower half scrubs; scroll it away and it stops, the next centred card takes over.
 * Tapping the card still opens the video (the overlay only swallows its two buttons). Mixes,
 * playlists and music videos preview their first video.
 * Settings > Autoplay previews > Home autoplay picks Off (the default) / Wi-Fi only / Always.
 */
public final class HomePreview implements HomePreviewPlayer.Callback {
    public static final int OFF = 0;
    public static final int WIFI = 1;
    public static final int ALWAYS = 2;

    private static final String PREFS = "meetube_app";
    /** The default wait once the feed stops: next to none, the way previews always started. */
    public static final int SETTLE_MS = 400;
    private static final float MIN_VISIBLE = 0.65f;

    public static int mode(Context context) {
        return prefs(context).getInt("home_autoplay", OFF);
    }

    public static void setMode(Context context, int mode) {
        prefs(context).edit().putInt("home_autoplay", mode).apply();
    }

    /** Search, Subscriptions and channel pages: their own choice, off by default whatever Home's is. */
    public static int feedMode(Context context) {
        return prefs(context).getInt("feed_autoplay", OFF);
    }

    public static void setFeedMode(Context context, int mode) {
        prefs(context).edit().putInt("feed_autoplay", mode).apply();
    }

    /** The previews' top video height, 360 to 2160 (4K); 480 by default, the cap they always had. */
    public static int quality(Context context) {
        return prefs(context).getInt("preview_quality", 480);
    }

    public static void setQuality(Context context, int height) {
        prefs(context).edit().putInt("preview_quality", height).apply();
    }

    /** How long the feed must be still before a card's preview starts, in ms. */
    public static int delayMs(Context context) {
        return prefs(context).getInt("preview_delay_ms", SETTLE_MS);
    }

    public static void setDelayMs(Context context, int ms) {
        prefs(context).edit().putInt("preview_delay_ms", ms).apply();
    }

    /** Issue #320: a tapped card opens where its preview got to, not at 0:00. */
    public static boolean continues(Context context) {
        return prefs(context).getBoolean("home_preview_continue", true);
    }

    public static void setContinues(Context context, boolean on) {
        prefs(context).edit().putBoolean("home_preview_continue", on).apply();
    }

    /** Issue #320: a tapped card that is previewing opens where its preview got to. */
    public void continueInto(Video video) {
        long preview = continueMs(video);
        if (preview > 0) {
            video.pendingPosMs = preview; // over its saved spot too: the preview is the newest
            video.pendingPosResume = true; // its keyframe, as a history resume: an exact seek took seconds
        }
    }

    /** Where {@code video}'s preview is playing now, in ms; 0 when it isn't (or Continue is off). */
    long continueMs(Video video) {
        if (mHolder == null || video == null || video.videoId == null || video.isLive || !continues(mContext)
                || !video.videoId.equals(mPlayer.videoId()) || mTexture.getAlpha() == 0f) {
            return 0;
        }
        long at = mPlayer.positionMs();
        return at >= 3_000 && mPlayer.remainingMs() > 5_000 ? at : 0; // a glance, or the very end: from the usual spot
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private final Context mContext;
    private final RecyclerView mGrid;
    private final BooleanSupplier mAllowed;
    private final java.util.function.IntSupplier mMode;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final float mDp;
    private final FrameLayout mOverlay;
    private final TextureView mTexture;
    private final TextView mCues;
    private final com.newtube.mobile.ui.common.GlowProgressBar mProgress; // glows at its head, as the player's
    private final View mScrub; // the touch strip over the progress line
    private final View mThumb;
    private final GradientDrawable mDot;
    private boolean mDragging;
    private final int[] mAt = new int[2];
    private final ImageView mMute;
    private final ImageView mCc;
    private HomePreviewPlayer mPlayer;
    private final Rect mRect = new Rect();
    @Nullable private VideoCardAdapter.VideoViewHolder mHolder;
    private boolean mMuted;
    @Nullable private android.graphics.drawable.Drawable mBadgeBg;
    @Nullable private CharSequence mBadgeText; // the badge as bound, put back when the preview ends
    private boolean mCaptions;

    private final Runnable mPick = this::pick;
    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (mHolder != null) {
                if (!mDragging) {
                    showProgress(mPlayer.progress());
                }
                long left = mPlayer.remainingMs();
                TextView badge = mHolder.badge();
                // the duration counts down, as on YouTube; a mix's or playlist's badge ("Mix", "24 videos") stays
                if (left >= 0 && badge.getVisibility() == View.VISIBLE
                        && mBadgeText != null && mBadgeText.toString().trim().matches("[\\d:]+")) {
                    long s = (left + 999) / 1000;
                    badge.setText(s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                            : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60));
                }
                mMain.postDelayed(this, 250);
            }
        }
    };

    /** {@code mode}: the screen's setting ({@link #mode} or {@link #feedMode}), read at each pick. */
    public HomePreview(@NonNull RecyclerView grid, @NonNull java.util.function.IntSupplier mode,
                       @NonNull BooleanSupplier allowed) {
        mContext = grid.getContext();
        mGrid = grid;
        mMode = mode;
        mAllowed = allowed;
        mDp = mContext.getResources().getDisplayMetrics().density;
        mMuted = prefs(mContext).getBoolean("home_preview_muted", true);
        mCaptions = prefs(mContext).getBoolean("home_preview_cc", false);

        mOverlay = new FrameLayout(mContext);
        mTexture = new TextureView(mContext);
        mTexture.setAlpha(0f);
        mOverlay.addView(mTexture, new FrameLayout.LayoutParams(-1, -1));
        mCues = new TextView(mContext);
        mCues.setTextColor(Color.WHITE);
        mCues.setTextSize(13);
        mCues.setGravity(Gravity.CENTER);
        mCues.setBackgroundColor(0x99000000);
        mCues.setPadding(dp(6), dp(2), dp(6), dp(2));
        mCues.setVisibility(View.GONE);
        FrameLayout.LayoutParams cues = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cues.bottomMargin = dp(10);
        cues.leftMargin = cues.rightMargin = dp(40);
        mOverlay.addView(mCues, cues);
        mProgress = new com.newtube.mobile.ui.common.GlowProgressBar(mContext, null);
        mProgress.setMax(1000);
        mProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.TRANSPARENT));
        mProgress.setVisibility(View.GONE);
        mOverlay.addView(mProgress, new FrameLayout.LayoutParams(-1, dp(3), Gravity.BOTTOM));
        mThumb = new View(mContext);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xFFFF0033);
        mThumb.setBackground(dot);
        mDot = dot;
        mThumb.setVisibility(View.GONE);
        FrameLayout.LayoutParams thumb = new FrameLayout.LayoutParams(dp(12), dp(12), Gravity.BOTTOM | Gravity.START);
        mOverlay.addView(mThumb, thumb);
        mScrub = new View(mContext);
        mScrub.setVisibility(View.GONE);
        mScrub.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                v.getParent().requestDisallowInterceptTouchEvent(true); // not a feed scroll or a card tap
            }
            scrub(e);
            return true;
        });
        // A sideways drag that starts above the strip, or just under the thumbnail, scrubs as well: the
        // card took it for a tap and opened the video. Taps and up-down scrolls are left alone.
        int slop = ViewConfiguration.get(mContext).getScaledTouchSlop();
        grid.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            private float mDownX;
            private float mDownY;
            private boolean mOnPreview;

            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    mDownX = e.getRawX();
                    mDownY = e.getRawY();
                    mOnPreview = inScrubZone(mDownX, mDownY);
                } else if (e.getPointerCount() > 1) {
                    mOnPreview = false;
                } else if (mOnPreview && e.getActionMasked() == MotionEvent.ACTION_MOVE && mHolder != null
                        && rv.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) {
                    float dx = Math.abs(e.getRawX() - mDownX);
                    if (dx > slop && dx > Math.abs(e.getRawY() - mDownY)) {
                        mOnPreview = false;
                        rv.getParent().requestDisallowInterceptTouchEvent(true); // no pull-to-refresh
                        scrub(e);
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                scrub(e);
            }
        });
        mOverlay.addView(mScrub, new FrameLayout.LayoutParams(-1, dp(28), Gravity.BOTTOM));
        mMute = button(0);
        mMute.setOnClickListener(v -> {
            mMuted = !mMuted;
            prefs(mContext).edit().putBoolean("home_preview_muted", mMuted).apply();
            mPlayer.setMuted(mMuted);
            syncButtons();
        });
        mCc = button(1);
        mCc.setOnClickListener(v -> {
            mCaptions = !mCaptions;
            prefs(mContext).edit().putBoolean("home_preview_cc", mCaptions).apply();
            mPlayer.setCaptions(mCaptions);
            syncButtons();
        });

        mPlayer = new HomePreviewPlayer(mContext, mTexture, this);
        mPlayer.setMuted(mMuted);
        mPlayer.setCaptions(mCaptions);

        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) {
                    schedule();
                } else {
                    mMain.removeCallbacks(mPick);
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (mHolder != null && !(visibleFraction(mHolder) >= MIN_VISIBLE / 2)) {
                    stop(); // scrolled mostly out of sight
                }
            }
        });
    }

    /**
     * The preview on any card list (Search, a channel page): it looks again whenever the list
     * changes. The screen still calls {@link #schedule} on resume, {@link #stop} on pause and
     * {@link #release} on destroy.
     */
    public static HomePreview attach(@NonNull RecyclerView grid, @NonNull java.util.function.IntSupplier mode,
                                     @NonNull BooleanSupplier allowed) {
        HomePreview preview = new HomePreview(grid, mode, allowed);
        RecyclerView.Adapter<?> adapter = grid.getAdapter();
        if (adapter != null) {
            adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
                @Override
                public void onChanged() {
                    preview.onDataChanged();
                }

                @Override
                public void onItemRangeChanged(int start, int count) {
                    preview.onDataChanged();
                }

                @Override
                public void onItemRangeInserted(int start, int count) {
                    preview.onDataChanged();
                }

                @Override
                public void onItemRangeRemoved(int start, int count) {
                    preview.onDataChanged();
                }
            });
        }
        boolean[] was = {false};
        grid.getViewTreeObserver().addOnGlobalLayoutListener(() -> { // e.g. the mini player closed: look again
            boolean now = allowed.getAsBoolean();
            if (now && !was[0]) preview.schedule();
            was[0] = now;
        });
        return preview;
    }

    /** Looks again for the card to play, once the screen has been still for a moment. */
    public void schedule() {
        mMain.removeCallbacks(mPick);
        mMain.postDelayed(mPick, delayMs(mContext));
    }

    /** The feed changed under us: drop a preview whose card now shows another video, else look again. */
    public void onDataChanged() {
        if (mHolder != null && (mHolder.video() == null || !mHolder.video().videoId.equals(mPlayer.videoId()))) {
            stop();
        }
        schedule();
    }

    public void stop() {
        mMain.removeCallbacks(mPick);
        mMain.removeCallbacks(mTick);
        mPlayer.stop();
        detach();
    }

    public void release() {
        stop();
        mPlayer.release();
    }

    private void pick() {
        if (!enabled()) {
            stop();
            return;
        }
        VideoCardAdapter.VideoViewHolder best = null;
        float bestDistance = Float.MAX_VALUE;
        mGrid.getGlobalVisibleRect(mRect);
        float center = mRect.exactCenterY();
        boolean atTop = !mGrid.canScrollVertically(-1);
        for (int i = 0; i < mGrid.getChildCount(); i++) {
            RecyclerView.ViewHolder holder = mGrid.getChildViewHolder(mGrid.getChildAt(i));
            if (!(holder instanceof VideoCardAdapter.VideoViewHolder)) {
                continue;
            }
            VideoCardAdapter.VideoViewHolder card = (VideoCardAdapter.VideoViewHolder) holder;
            Video video = card.video();
            // Mixes, playlists and music videos play too: their card carries the first video's id.
            if (video == null || video.videoId == null || video.isUpcoming || video.isShorts
                    || visibleFraction(card) < MIN_VISIBLE) {
                continue;
            }
            card.thumbnailFrame().getGlobalVisibleRect(mRect);
            // At the top of the feed the first card plays, not the one nearest the middle.
            float distance = atTop ? mRect.top : Math.abs(mRect.exactCenterY() - center);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = card;
            }
        }
        if (best == null) {
            stop();
        } else if (!best.video().videoId.equals(mPlayer.videoId())) {
            start(best);
        } else if (best != mHolder) {
            // the same video on another card (a song and its Mix): carry the preview over, don't restart it
            detach();
            attach(best);
        }
    }

    private boolean enabled() {
        int mode = mMode.getAsInt();
        if (mode == OFF || !mAllowed.getAsBoolean()) {
            return false;
        }
        ConnectivityManager cm = (ConnectivityManager) mContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        return mode == ALWAYS || cm == null || !cm.isActiveNetworkMetered();
    }

    private void start(VideoCardAdapter.VideoViewHolder card) {
        stop();
        mTexture.setAlpha(0f);
        mProgress.setVisibility(View.GONE);
        mScrub.setVisibility(View.GONE);
        mThumb.setVisibility(View.GONE);
        mDragging = false;
        mProgress.getLayoutParams().height = dp(3);
        mMute.setVisibility(View.GONE);
        mCc.setVisibility(View.GONE);
        attach(card);
        mPlayer.setMaxHeight(quality(mContext));
        mPlayer.play(card.video().videoId);
    }

    /** Puts the preview's overlay on {@code card}'s thumbnail, under its duration badge. */
    private void attach(VideoCardAdapter.VideoViewHolder card) {
        mHolder = card;
        mBadgeText = card.badge().getText();
        mBadgeBg = card.badge().getBackground();
        // Inside what the badge's glass frosts, over the thumbnail: the pill keeps its glass and frosts
        // the video. (It used to sit outside and swap the pill for a flat grey one, so the hidden
        // thumbnail's colours would not show through, and that swap blinked on every start.)
        ViewGroup frame = card.thumbnailFrame().findViewById(R.id.video_thumbnail_glass);
        if (frame == null) frame = (ViewGroup) card.thumbnailFrame();
        frame.addView(mOverlay, 1, new FrameLayout.LayoutParams(-1, -1));
    }

    private void detach() {
        if (mHolder != null) {
            if (mBadgeText != null) {
                mHolder.badge().setText(mBadgeText);
                mHolder.badge().setBackground(mBadgeBg);
                mBadgeText = null;
            }
            ViewGroup parent = (ViewGroup) mOverlay.getParent();
            if (parent != null) {
                parent.removeView(mOverlay);
            }
            mHolder = null;
        }
    }

    private float visibleFraction(VideoCardAdapter.VideoViewHolder card) {
        View frame = card.thumbnailFrame();
        if (frame.getHeight() == 0 || !frame.getGlobalVisibleRect(mRect)) {
            return 0f;
        }
        return (float) mRect.height() / frame.getHeight();
    }

    @Override
    public void onFrame() {
        mTexture.animate().alpha(1f).setDuration(200).start();
        int color = com.newtube.mobile.ui.common.ProgressColor.previewColor(mContext);
        mProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
        mDot.setColor(color);
        mProgress.setVisibility(View.VISIBLE);
        mScrub.setVisibility(View.VISIBLE);
        mMute.setVisibility(View.VISIBLE);
        syncButtons();
        mMain.removeCallbacks(mTick);
        mMain.post(mTick);
    }

    @Override
    public void onCues(@NonNull CharSequence text) {
        mCues.setText(text);
        mCues.setVisibility(text.length() > 0 ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onCaptionsAvailable(boolean available) {
        mCc.setVisibility(available ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onEnded() {
        stop();
    }

    /** Is this spot on the screen over the playing preview's lower half, or just under it? */
    private boolean inScrubZone(float rawX, float rawY) {
        if (mHolder == null || mScrub.getVisibility() != View.VISIBLE) {
            return false;
        }
        mOverlay.getLocationOnScreen(mAt);
        return rawX >= mAt[0] && rawX <= mAt[0] + mOverlay.getWidth()
                && rawY >= mAt[1] + mOverlay.getHeight() / 2f && rawY <= mAt[1] + mOverlay.getHeight() + dp(16);
    }

    /** One step of a drag along the progress line: the line follows the finger, lifting it seeks. */
    private void scrub(MotionEvent e) {
        if (mHolder == null) { // the preview ended or left the screen under the finger
            mDragging = false;
            return;
        }
        mOverlay.getLocationOnScreen(mAt);
        float f = Math.max(0f, Math.min(1f, (e.getRawX() - mAt[0]) / Math.max(1, mOverlay.getWidth())));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                if (!mDragging) {
                    mDragging = true;
                    mProgress.getLayoutParams().height = dp(5);
                    mThumb.setVisibility(View.VISIBLE);
                }
                showProgress(f);
                break;
            case MotionEvent.ACTION_UP:
                mPlayer.seekTo(f);
                // fall through
            case MotionEvent.ACTION_CANCEL:
                mDragging = false;
                mProgress.getLayoutParams().height = dp(3);
                mThumb.setVisibility(View.GONE);
                showProgress(e.getActionMasked() == MotionEvent.ACTION_UP ? f : mPlayer.progress());
                break;
            default:
                break;
        }
    }

    private void showProgress(float fraction) {
        mProgress.setProgress(Math.round(1000 * fraction));
        mProgress.requestLayout(); // a drag changes its height
        mThumb.setTranslationX(Math.round(mOverlay.getWidth() * fraction) - dp(6));
    }

    private void syncButtons() {
        mMute.setImageResource(mMuted ? R.drawable.ic_player_volume_off : R.drawable.ic_player_volume_up);
        mCc.setImageResource(mCaptions ? R.drawable.ic_player_cc : R.drawable.ic_player_cc_off);
    }

    /** A round dark button in the card's top right corner; {@code row} 0 is the top one. */
    private ImageView button(int row) {
        ImageView view = new ImageView(mContext);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x66000000);
        view.setBackground(bg);
        view.setPadding(dp(7), dp(7), dp(7), dp(7));
        view.setColorFilter(Color.WHITE);
        view.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP | Gravity.END);
        lp.topMargin = dp(8) + row * dp(42);
        lp.rightMargin = dp(8);
        mOverlay.addView(view, lp);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * mDp);
    }
}
