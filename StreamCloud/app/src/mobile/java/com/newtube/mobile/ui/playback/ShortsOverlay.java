package com.newtube.mobile.ui.playback;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.player.Media3PlayerController;
import com.newtube.mobile.player.ShortsPeekPlayer;
import com.newtube.mobile.ui.common.GlassDrawable;
import com.newtube.mobile.ui.common.ShortsSeen;

import java.util.List;
import java.util.Locale;

/**
 * MEETUBE(shorts): the TikTok/YouTube-style vertical player, layered on the ordinary one. A video
 * from the Shorts tab ({@link Video#belongsToShorts()}) switches the watch screen into shorts mode:
 * the video fills the screen (the host resizes it), this overlay shows the channel row, title and
 * actions like YouTube's Shorts, and a vertical drag pages to the next / previous short. Tap
 * pauses, double tap likes (with a heart), hold is the player's own 2x. Looping and preloading
 * the next one come from the shared playback controllers.
 *
 * <p>Paging follows the finger 1:1 with the neighbour's portrait thumbnail (oar2, preloaded into
 * Glide's memory cache a moment after each short opens) sliding in behind it, as YouTube's pager
 * does; the thumbnail then covers the screen until the new short is bound, and the host's loading
 * still (same image, same cache key - {@link #portrait}) holds it until the first frame. With no
 * neighbour queued yet the drag only rubber-bands.</p>
 */
final class ShortsOverlay {
    interface Host {
        void onShortsModeChanged(boolean on);

        void playNextShort();

        void playPreviousShort();

        /** Hold (or drop) the playing short's last frame over the video while the next one opens. */
        void freezeShortFrame(boolean freeze);

        /** The swipe will page: start copying the playing short's frame now, so the open finds it ready. */
        void prepareShortFrame();

        void openShortsComments();

        void openShortsMore();

        void openShortsDescription();

        /** The seek line is dragged: the short itself shows the finger's frame (Seek preview quality). */
        void startShortScrub(long positionMs);

        void moveShortScrub(long positionMs);

        /** Let go: play on from here. */
        void endShortScrub(long positionMs);

        void exitShorts();

        /** Mutes the shorts (or unmutes them); true when they are now muted. */
        boolean toggleShortsMute();

        /** The player crops the short to fill its box (the zoom setting), rather than showing it whole. */
        boolean shortFillsBox();

        void openShortsSearch();
    }

    /** The watch page's views the overlay mirrors and forwards to. */
    static final class Watch {
        View like;
        View dislike;
        View share;
        View save;
        View download;
        View subscribe;
        View channel;
        TextView likeCount;
        TextView commentsCount;
        TextView meta;
        TextView subscribeLabel;
        ImageView avatar;
    }

    private static final long OUT_MS = 220;
    /** Issue #612: a flick's slide away takes the finger's speed, up to this long. */
    private static final long OUT_MAX_MS = 320;
    /** A flick this soon after the last one is rapid swiping: it takes the quick slide, not the finger's. */
    private static final long RAPID_MS = 1000;
    private long mPagedAt = -RAPID_MS;
    /**
     * Issue #612: the swipe is claimed only past twice the touch slop, and the short used to jump that
     * far at once. The finger's travel until the claim is left out, so the short starts from where it is.
     */
    private float mDragFrom = Float.NaN;
    private static final long IN_MS = 240;
    private static final float FLING_PX_PER_S = 1200f;
    /** No neighbour to page to: the drag gives a quarter of the finger's travel. */
    private static final float RUBBER_BAND = 0.25f;
    /**
     * MEETUBE(shorts): at once - a swipe inside the old 1.2 s found no neighbour warmed. The
     * thumbnails are small next to the short's first media chunks.
     */
    private static final long NEIGHBOUR_PRELOAD_DELAY_MS = 0;
    /** MEETUBE(shorts-rest): this long in Shorts without a break, and the next swipe gets a nudge. */
    private static final long REST_NUDGE_MS = 30 * 60 * 1000;
    /** The peek stays over a paged-to short until it is bound, or this long at most. */
    private static final long PEEK_COVER_MAX_MS = 2500;
    private static final int PORTRAIT_W = 720;
    private static final int PORTRAIT_H = 1280;
    /** Shorts left in the queue when the next page is asked for. */
    private static final int QUEUE_LOW = 8;

    private final View mOverlay;
    /** Every button, line and scrim of the overlay: all of it but the peek. */
    private final View mChrome;
    private final View mVideo;
    private final TextView mChannel;
    private final TextView mTitle;
    private final TextView mMeta;
    private final TextView mLikes;
    private final TextView mComments;
    private final TextView mSubscribe;
    private final TextView mSeekTime;
    private final ImageView mLikeIcon;
    private final ImageView mDislikeIcon;
    private boolean mLiked;
    private boolean mDisliked;
    /** When Like / Dislike was last tapped (Like: or the short double tapped): only a tap animates its icon. */
    private long mLikeTapAt;
    private long mDislikeTapAt;
    @Nullable private AnimatorSet mCrack;
    /** Settings > Player buttons > Shorts: the side column on the left, for left-handed use. */
    private boolean mActionsLeft;
    private final ImageView mAvatar;
    private final ImageView mFlash;
    private final ImageView mHeart;
    /** Behind the double tap's thumb: a soft glow that blooms and a ring of light that ripples out. */
    private final View mHeartGlow;
    private final View mHeartRing;
    private final ImageView mPeek;
    /** MEETUBE(shorts peek): the next short's real first frame, over its thumbnail (ShortsPeekPlayer). */
    private final TextureView mPeekFrame;
    private final ShortsPeekPlayer mPeekPlayer;
    /** The paged-to short whose first frame the peek still shows, until the player's own lands. */
    @Nullable
    private String mPeekCoverId;
    /** The paged-to short whose own picture came up while the old one was still sliding away. */
    @Nullable
    private String mPictureUpId;
    private final Runnable mUncover = this::uncover;
    /** Where the peek's frame waits while unused: far off screen, but laid out and drawn. */
    private static final float PARKED = 100_000f;
    private final SeekBar mProgress;
    private final Watch mWatch;
    private final Host mHost;
    private boolean mAvatarKnown;
    private Drawable mAvatarOrb;
    private boolean mInPip;
    private final Runnable mPreloadNeighbours = this::preloadNeighbours;
    private final Runnable mHidePeek = this::hidePeek;
    @Nullable
    private Video mCurrent;
    /** The queue's last short when the next page was asked for. */
    @Nullable
    private Video mPagedFrom;
    @Nullable
    private Video mPeekVideo;
    private int mPeekDir;
    private boolean mActive;
    /** MEETUBE(shorts-rest): when this run of Shorts began (or the last nudge). */
    private long mShortsSince;
    private boolean mCommentsOpen;
    private boolean mScrubbing;
    private long mDurationMs;
    /** A swipe committed: the old short slides away while the new one already opens under it. */
    private boolean mPaging;
    private boolean mPagingNext;
    private boolean mPagedOpen;
    private final Runnable mOpenPaged = this::openPaged;
    /** When in the slide the paged-to short opens (share of the slide's duration). */
    private static final float OPEN_AT_SLIDE = 0.4f;
    /** The new short's bind, held until the old one has slid away (its text slides with it). */
    @Nullable
    private Video mPendingBind;

    ShortsOverlay(@NonNull View root, @NonNull View video, @NonNull Host host, @NonNull Watch watch) {
        mOverlay = root.findViewById(R.id.mobile_shorts_overlay);
        mChrome = root.findViewById(R.id.mobile_shorts_chrome);
        mVideo = video;
        mHost = host;
        mWatch = watch;
        mChannel = root.findViewById(R.id.mobile_shorts_channel);
        mTitle = root.findViewById(R.id.mobile_shorts_title);
        mMeta = root.findViewById(R.id.mobile_shorts_meta);
        mLikes = root.findViewById(R.id.mobile_shorts_like_count);
        mComments = root.findViewById(R.id.mobile_shorts_comments_count);
        mSubscribe = root.findViewById(R.id.mobile_shorts_subscribe);
        mSeekTime = root.findViewById(R.id.mobile_shorts_seek_time);
        mLikeIcon = root.findViewById(R.id.mobile_shorts_like);
        mDislikeIcon = root.findViewById(R.id.mobile_shorts_dislike);
        mAvatar = root.findViewById(R.id.mobile_shorts_avatar);
        mFlash = root.findViewById(R.id.mobile_shorts_flash);
        mHeart = root.findViewById(R.id.mobile_shorts_heart);
        mHeartGlow = new View(root.getContext());
        mHeartRing = new View(root.getContext());
        addBehindHeart(root.getContext());
        mPeek = root.findViewById(R.id.mobile_shorts_peek);
        mPeekFrame = root.findViewById(R.id.mobile_shorts_peek_video);
        mPeekFrame.setTranslationY(PARKED);
        mPeekPlayer = new ShortsPeekPlayer(root.getContext(), mPeekFrame, this::onPeekFrame);
        mProgress = root.findViewById(R.id.mobile_shorts_progress);
        ShortsSeen.load(root.getContext());

        forward(R.id.mobile_shorts_like, watch.like, () -> mLikeTapAt = android.os.SystemClock.uptimeMillis());
        forward(R.id.mobile_shorts_dislike, watch.dislike, () -> mDislikeTapAt = android.os.SystemClock.uptimeMillis());
        forward(R.id.mobile_shorts_share, watch.share);
        forward(R.id.mobile_shorts_save, watch.save);
        forward(R.id.mobile_shorts_download, watch.download);
        forward(R.id.mobile_shorts_subscribe, watch.subscribe);
        // The avatar and the name open the channel (#12: with no click of their own the tap fell
        // through to the video, where a double tap likes).
        forward(R.id.mobile_shorts_avatar, watch.channel);
        forward(R.id.mobile_shorts_channel, watch.channel);
        mOverlay.findViewById(R.id.mobile_shorts_comments).setOnClickListener(v -> mHost.openShortsComments());
        mOverlay.findViewById(R.id.mobile_shorts_more).setOnClickListener(v -> mHost.openShortsMore());
        mOverlay.findViewById(R.id.mobile_shorts_back).setOnClickListener(v -> mHost.exitShorts());
        mOverlay.findViewById(R.id.mobile_shorts_search).setOnClickListener(v -> mHost.openShortsSearch());
        mOverlay.findViewById(R.id.mobile_shorts_mute).setOnClickListener(v -> showMuted(mHost.toggleShortsMute()));
        // MEETUBE(glass): as on the player, the buttons over the short (and the play / pause flash)
        // sit on see-through tinted discs (frosted ones of the short with Frosted player buttons on);
        // the actions keep their 48dp discs, the labels their shadows.
        mGlass = com.newtube.mobile.ui.common.Glass.isPlayerFrost(
                root.getContext()) ? root.findViewById(R.id.mobile_player_glass) : null;
        GlassDrawable.applyButton(mOverlay.findViewById(R.id.mobile_shorts_flash), mGlass, 0, true, false); // always a disc, as YouTube's paused short
        fitActionsBelowTopRow(root.getResources().getDisplayMetrics().density);
        arrangeButtons();
        // MEETUBE(shorts description, issue #33): the title opens the Description panel, as YouTube's.
        mTitle.setOnClickListener(v -> mHost.openShortsDescription());

        round(mAvatar);
        mProgress.getThumb().mutate().setAlpha(0);
        applyProgressColor();
        mProgress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    mSeekTime.setText(time(progress * mDurationMs / 1000) + " / " + time(mDurationMs));
                    mHost.moveShortScrub(progress * mDurationMs / 1000);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                mScrubbing = true;
                bar.getThumb().setAlpha(255);
                mSeekTime.setVisibility(View.VISIBLE);
                showChrome(false); // YouTube clears the text while you scrub
                mHost.startShortScrub(bar.getProgress() * mDurationMs / 1000);
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                mScrubbing = false;
                bar.getThumb().setAlpha(mPausedShown ? 255 : 0);
                mSeekTime.setVisibility(View.GONE);
                showChrome(true);
                mHost.endShortScrub(bar.getProgress() * mDurationMs / 1000);
            }
        });

        CountUp likes = new CountUp(mLikes);
        CountUp comments = new CountUp(mComments);
        CountUp meta = new CountUp(mMeta);
        mirror(watch.likeCount, text -> likes.show(isCount(text) ? text
                : mLikes.getContext().getString(R.string.mobile_watch_like), currentId()));
        mirror(watch.commentsCount, text -> comments.show(isCount(text) ? text
                : mComments.getContext().getString(R.string.mobile_comments_title), currentId()));
        mirror(watch.meta, text -> meta.show(text, currentId()));
        mirror(watch.subscribeLabel, mSubscribe::setText);
    }

    /** The portrait still of a short - one request shape for the peek, its preload and the host's still. */
    static RequestBuilder<Drawable> portrait(@NonNull Context context, @NonNull String videoId) {
        // fitCenter, not centerCrop: oar2 is the short's own aspect, and the views showing it crop
        // it into the video's box as the player crops the video - cropped twice, it jumped when
        // the video replaced it.
        return Glide.with(context.getApplicationContext())
                .load("https://i.ytimg.com/vi/" + videoId + "/oar2.jpg")
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(DecodeFormat.PREFER_RGB_565)
                .override(PORTRAIT_W, PORTRAIT_H)
                .fitCenter();
    }

    /**
     * A short fills a phone's screen (zoomed, YouTube's way), cropping a little off a 9:16 short's
     * sides. A tablet's screen is shaped too unlike a short for that: there a short follows the
     * zoom setting, so Default shows all of it - zoomed, a 4:5 short lost a fifth of its width (#25).
     * So does a phone held sideways, where filling would leave a band of the short's middle (#57).
     */
    static boolean fillsScreen(@NonNull Context context) {
        return context.getApplicationContext().getResources().getConfiguration().smallestScreenWidthDp < 600
                && context.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
    }

    /**
     * The peek takes the video's own box (between the system bars), so the still a swipe lands on
     * is framed exactly like the video that replaces it (both crop to fill where shorts play
     * zoomed, {@link #fillsScreen}).
     */
    void alignPeek(int top, int bottom) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mPeek.getLayoutParams();
        if (lp.topMargin != top || lp.bottomMargin != bottom) {
            lp.topMargin = top;
            lp.bottomMargin = bottom;
            mPeek.setLayoutParams(lp);
            FrameLayout.LayoutParams frame = (FrameLayout.LayoutParams) mPeekFrame.getLayoutParams();
            frame.topMargin = top;
            frame.bottomMargin = bottom;
            mPeekFrame.setLayoutParams(frame);
        }
    }

    /** MEETUBE(shorts peek): decode the next short's first frame into the peek, ahead of the swipe. */
    void preparePeek(@NonNull MediaItemFormatInfo formatInfo, @NonNull Media3PlayerController controller) {
        // MEETUBE(issue #459): not on low-end phones. A second decoder next to the main player's
        // left old chips (vivo 1816, Android 8.1) unable to open the next short: black. The swipe
        // shows the thumbnail instead.
        if (mActive && !com.newtube.mobile.ui.common.NavLens.lowEnd(mOverlay.getContext())) {
            uncover();
            mPeekPlayer.prepare(formatInfo, controller);
        }
    }

    /**
     * The player's own first frame of {@code videoId} is on screen: the peek's stand-in goes.
     * True when it stood in (the caller drops its thumbnail at once, not in a fade over the video).
     *
     * <p>A preloaded short gets here before the slide is over, under the old one's frozen frame. The
     * peek must not cover it then: it stood paused over the playing short for ~400 ms (until the next
     * peek was prepared), then the picture jumped.
     */
    boolean onPictureVisible(@Nullable String videoId) {
        if (mPaging && mPagedOpen && mPeekVideo != null && mPeekVideo.videoId.equals(videoId)) {
            mPictureUpId = videoId;
            return true;
        }
        if (mPeekCoverId != null && mPeekCoverId.equals(videoId)) {
            uncover();
            return true;
        }
        return false;
    }

    /** Frees the peek's decoder (the app left, or Shorts did). */
    void releasePeek() {
        uncover();
        mPeekPlayer.release();
    }

    /** A swipe's slide is still running (the paged-to short may already be opening under it). */
    boolean isPaging() {
        return mPaging;
    }

    boolean isActive() {
        return mActive;
    }

    /** MEETUBE(tv): one of the short's buttons has the remote's focus (Up and Down then move between them). */
    boolean holdsFocus() {
        View focus = mOverlay.findFocus();
        return focus != null && focus != mOverlay;
    }

    /** Shorts mode with the video filling the screen (not shrunk above the comments). */
    boolean isFullscreen() {
        return mActive && !mCommentsOpen;
    }

    boolean isCommentsOpen() {
        return mActive && mCommentsOpen;
    }

    /** The comments sheet takes the lower part of the screen; the short shrinks above it. */
    void setCommentsOpen(boolean open) {
        mCommentsOpen = open;
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoLoaderController
                .setShortsCommentsOpen(mActive && open); // auto-scroll waits while they're read
        mOverlay.setVisibility(mActive && !open && !mInPip ? View.VISIBLE : View.GONE);
    }

    /** MEETUBE(shorts-pip): the PiP window shows only the short; the buttons come back on expand. */
    void setInPip(boolean pip) {
        mInPip = pip;
        uncover();
        hidePeek();
        mOverlay.setVisibility(mActive && !mCommentsOpen && !pip ? View.VISIBLE : View.GONE);
    }

    /** Every setVideo: shorts mode follows the video that is playing now. */
    void bind(@Nullable Video item) {
        boolean on = item != null && item.belongsToShorts();
        if (on && mPaging && !item.equals(mCurrent)) {
            mPendingBind = item;
            return;
        }
        if (!on) {
            // Left Shorts mid-slide: nothing to open or bind.
            mPagedOpen = true;
            mPendingBind = null;
            endPaging();
        }
        if (on) {
            boolean fresh = mCurrent == null || !mCurrent.equals(item);
            mCurrent = item;
            ShortsSeen.add(item.videoId);
            mChannel.setText(item.getAuthor());
            mTitle.setText(item.getTitle());
            if (fresh) {
                showPaused(false); // a new short plays
                mTitle.setMaxLines(1);
                com.bumptech.glide.Glide.with(mAvatar).clear(mAvatar);
                mAvatarOrb = com.newtube.mobile.ui.common.ChannelAvatars.placeholder(item.getAuthor());
                mAvatar.setImageDrawable(mAvatarOrb); // the Home cards' breathing orb until it lands
                mAvatarKnown = false;
                showKnownAvatar(item);
                maybeNudgeRest();
                mOverlay.removeCallbacks(mPreloadNeighbours);
                mOverlay.postDelayed(mPreloadNeighbours, NEIGHBOUR_PRELOAD_DELAY_MS);
                pageQueueIfLow();
                if (mPeek.getVisibility() == View.VISIBLE && mPeekDir == 0) {
                    mOverlay.removeCallbacks(mHidePeek);
                    mOverlay.postDelayed(mHidePeek, 60); // the host's still has drawn by then
                }
            }
            // The watch page loads the channel avatar on its own schedule: copy it as it lands
            // (not at once for a new short - the watch page still shows the last one's then).
            if (!fresh) {
                copyAvatar();
            }
            mAvatar.postDelayed(this::copyAvatar, 400);
            mAvatar.postDelayed(this::copyAvatar, 1200);
            mAvatar.postDelayed(this::copyAvatar, 2500);
        }
        if (on != mActive) {
            mActive = on;
            if (on) {
                arrangeButtons(); // Settings > Player buttons may have changed since the last short
            }
            mShortsSince = android.os.SystemClock.elapsedRealtime();
            mCommentsOpen = false;
            com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoLoaderController
                    .setShortsCommentsOpen(false);
            mOverlay.setVisibility(on && !mInPip ? View.VISIBLE : View.GONE);
            if (!on) {
                mCurrent = null;
                releasePeek();
                hidePeek();
                mVideo.setTranslationY(0f);
                mVideo.setAlpha(1f);
            }
            mHost.onShortsModeChanged(on);
        }
    }

    // ponytail: counts from entering Shorts, app in the background included; track resumed time if that nags.
    private void maybeNudgeRest() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (!mActive || now - mShortsSince < REST_NUDGE_MS) {
            return;
        }
        mShortsSince = now; // once per half hour
        com.newtube.mobile.ui.common.Haptics.watch(new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                mOverlay.getContext(), R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_shorts_rest_title)
                .setMessage(R.string.mobile_shorts_rest_message)
                .setPositiveButton(R.string.mobile_shorts_rest_ok, null)
                .show());
    }

    void setLiked(boolean liked) {
        mLikeIcon.setImageResource(liked ? R.drawable.ic_streamcloud_music_heart_filled : R.drawable.ic_streamcloud_music_heart);
        mLikeIcon.setSelected(liked);
        if (liked != mLiked && justTapped(mLikeTapAt)) {
            mLikeTapAt = 0;
            if (liked) {
                popLike();
            } else {
                settle(mLikeIcon);
            }
        }
        mLiked = liked;
    }

    /** The broken heart fills while the short is disliked, as the heart does while it is liked. */
    void setDisliked(boolean disliked) {
        mDislikeIcon.setImageResource(disliked ? R.drawable.ic_streamcloud_music_heart_broken_filled
                : R.drawable.ic_streamcloud_music_heart_broken);
        mDislikeIcon.setSelected(disliked);
        if (disliked != mDisliked && justTapped(mDislikeTapAt)) {
            mDislikeTapAt = 0;
            if (disliked) {
                crackDislike();
            } else {
                settle(mDislikeIcon);
            }
        }
        mDisliked = disliked;
    }

    /** A state that changes within 2 s of its tap is that tap's (a refused like, signed out, never comes). */
    private static boolean justTapped(long tapAt) {
        return tapAt != 0 && android.os.SystemClock.uptimeMillis() - tapAt < 2000;
    }

    /** Like: the heart springs in from small, past full size and back, as it fills. */
    private void popLike() {
        mLikeIcon.animate().cancel();
        mLikeIcon.setScaleX(0.55f);
        mLikeIcon.setScaleY(0.55f);
        mLikeIcon.setRotation(-14f);
        mLikeIcon.animate().scaleX(1f).scaleY(1f).rotation(0f).setStartDelay(0).setDuration(420)
                .setInterpolator(new OvershootInterpolator(3f)).start();
    }

    /** Dislike: the broken heart dips and shudders, as if it cracked. */
    private void crackDislike() {
        View icon = mDislikeIcon;
        icon.animate().cancel();
        if (mCrack != null) {
            mCrack.cancel();
        }
        float dp = icon.getResources().getDisplayMetrics().density;
        AnimatorSet crack = new AnimatorSet();
        crack.playTogether(
                ObjectAnimator.ofFloat(icon, View.ROTATION, 0f, -16f, 12f, -8f, 4f, 0f),
                ObjectAnimator.ofFloat(icon, View.SCALE_X, 1f, 0.75f, 1.12f, 1f),
                ObjectAnimator.ofFloat(icon, View.SCALE_Y, 1f, 0.75f, 1.12f, 1f),
                ObjectAnimator.ofFloat(icon, View.TRANSLATION_Y, 0f, 4 * dp, 0f));
        crack.setDuration(500);
        crack.start();
        mCrack = crack;
    }

    /** Undone: a small press back to size, nothing more. */
    private static void settle(View icon) {
        icon.animate().cancel();
        icon.setRotation(0f);
        icon.setTranslationY(0f);
        icon.setScaleX(0.85f);
        icon.setScaleY(0.85f);
        icon.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(180)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    void setSubscribed(boolean subscribed) {
        mSubscribe.setSelected(subscribed);
    }

    /** MEETUBE(burst): where a like or a subscribe made in Shorts splashes. */
    View likeIcon() {
        return mLikeIcon;
    }

    View subscribeButton() {
        return mSubscribe;
    }

    void setProgress(long positionMs, long durationMs) {
        if (mActive && !mScrubbing && !mPaging) {
            mDurationMs = durationMs;
            mProgress.setProgress(durationMs > 0 ? (int) (positionMs * 1000 / durationMs) : 0);
        }
    }

    /** The tap's answer, as YouTube's: no glyph in the middle; paused shows the paused screen. */
    void flashPlayState(boolean playing) {
        boolean wasPaused = mPausedShown;
        showPaused(!playing);
        if (playing && wasPaused) {
            // a tap to play: the play icon morphs into pause and pops away, as on YouTube
            mFlash.animate().cancel();
            mFlash.setAlpha(1f);
            morphFlash(R.drawable.avd_player_play_to_pause);
            mFlash.animate().alpha(0f).scaleX(1.25f).scaleY(1.25f).setStartDelay(280).setDuration(220)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator()).start();
        }
    }

    private void morphFlash(int avd) {
        android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(mFlash.getContext(), avd);
        mFlash.setImageDrawable(d);
        if (d instanceof android.graphics.drawable.Animatable) {
            ((android.graphics.drawable.Animatable) d).start();
        }
    }

    /**
     * MEETUBE(shorts pause): YouTube's paused short - the "Shorts" heading and the mute button
     * fade in up top, and the seek line thickens with its dot showing. Playing hides them again.
     */
    private void showPaused(boolean paused) {
        if (paused == mPausedShown) {
            return;
        }
        mPausedShown = paused;
        View heading = mOverlay.findViewById(R.id.mobile_shorts_heading);
        View mute = mOverlay.findViewById(R.id.mobile_shorts_mute);
        boolean muteAllowed = WatchLook.isShown(mOverlay.getContext(), "mobile_shorts_mute");
        for (View v : new View[] {heading, mute}) {
            v.animate().cancel();
            if (paused && (v != mute || muteAllowed)) {
                v.setAlpha(0f);
                v.setVisibility(View.VISIBLE);
                v.animate().alpha(1f).setDuration(150).start();
            } else {
                v.setVisibility(View.GONE);
            }
        }
        // the frosted play button in the centre stays while paused, as on YouTube
        mFlash.animate().cancel();
        if (paused) {
            // pops in with a little bounce while the pause icon morphs into play
            morphFlash(R.drawable.avd_player_pause_to_play);
            mFlash.setScaleX(0.6f);
            mFlash.setScaleY(0.6f);
            mFlash.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(260)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
        } else {
            mFlash.animate().alpha(0f).scaleX(1.1f).scaleY(1.1f).setStartDelay(0).setDuration(150)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator()).start();
        }
        if (!mScrubbing) {
            mProgress.getThumb().setAlpha(paused ? 255 : 0);
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            int line = Math.round((paused ? 5 : 3) * mOverlay.getResources().getDisplayMetrics().density);
            mProgress.setMinHeight(line);
            mProgress.setMaxHeight(line);
            mProgress.requestLayout();
        }
    }

    private boolean mPausedShown = true; // so the first bind's showPaused(false) applies

    private void addBehindHeart(Context context) {
        float dp = context.getResources().getDisplayMetrics().density;
        int accent = androidx.core.content.ContextCompat.getColor(context, R.color.mobile_color_primary) & 0xFFFFFF;
        android.graphics.drawable.GradientDrawable glow = new android.graphics.drawable.GradientDrawable();
        glow.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        glow.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(110 * dp);
        glow.setColors(new int[] {accent | 0x8C000000, accent | 0x33000000, accent});
        mHeartGlow.setBackground(glow);
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setStroke(Math.round(3 * dp), 0xE6FFFFFF);
        mHeartRing.setBackground(ring);
        android.view.ViewGroup parent = (android.view.ViewGroup) mHeart.getParent();
        int at = parent.indexOfChild(mHeart);
        int glowSize = Math.round(220 * dp);
        int ringSize = Math.round(120 * dp);
        parent.addView(mHeartGlow, at, new FrameLayout.LayoutParams(glowSize, glowSize, android.view.Gravity.CENTER));
        parent.addView(mHeartRing, at + 1, new FrameLayout.LayoutParams(ringSize, ringSize, android.view.Gravity.CENTER));
        for (View v : new View[] {mHeartGlow, mHeartRing}) {
            v.setAlpha(0f);
            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    /**
     * Double tap (issue #265): a glow blooms behind the thumb and a ring of light ripples out while
     * the thumb springs in, holds, then floats up as it fades. Every step sets its own delay and
     * curve: a chained animate() keeps the last ones, and the old 250 ms delay stuck to the next tap.
     */
    void popHeart() {
        mLikeTapAt = android.os.SystemClock.uptimeMillis(); // the double tap likes: the column's heart pops too
        float dp = mHeart.getResources().getDisplayMetrics().density;
        android.view.animation.Interpolator spring = new OvershootInterpolator(1.4f);
        android.view.animation.Interpolator ease = new DecelerateInterpolator(1.8f);
        android.view.animation.Interpolator leave = new android.view.animation.AccelerateInterpolator(1.4f);

        mHeart.animate().cancel();
        mHeart.setAlpha(0f);
        mHeart.setScaleX(0.3f);
        mHeart.setScaleY(0.3f);
        mHeart.setRotation(-14f);
        mHeart.setTranslationY(0f);
        mHeart.animate().alpha(1f).scaleX(1f).scaleY(1f).rotation(0f)
                .setStartDelay(0).setDuration(340).setInterpolator(spring)
                .withEndAction(() -> mHeart.animate().alpha(0f).translationY(-56 * dp).scaleX(0.85f).scaleY(0.85f)
                        .setStartDelay(260).setDuration(320).setInterpolator(leave).start())
                .start();

        mHeartGlow.animate().cancel();
        mHeartGlow.setAlpha(0f);
        mHeartGlow.setScaleX(0.4f);
        mHeartGlow.setScaleY(0.4f);
        mHeartGlow.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(0).setDuration(260).setInterpolator(ease)
                .withEndAction(() -> mHeartGlow.animate().alpha(0f).scaleX(1.3f).scaleY(1.3f)
                        .setStartDelay(120).setDuration(520).setInterpolator(ease).start())
                .start();

        mHeartRing.animate().cancel();
        mHeartRing.setAlpha(0.9f);
        mHeartRing.setScaleX(0.5f);
        mHeartRing.setScaleY(0.5f);
        mHeartRing.animate().alpha(0f).scaleX(1.9f).scaleY(1.9f)
                .setStartDelay(60).setDuration(560).setInterpolator(ease).start();
    }

    /**
     * A swipe was just claimed, {@code dy} from its touch: the short starts following from there. At
     * once, not on the next move: a quick flick can lift before one, and it paged nowhere.
     */
    void startDrag(float dy) {
        mDragFrom = Float.NaN;
        drag(dy);
    }

    /** The short is off its place: under the finger, sliding away or back. */
    boolean isSliding() {
        return mPaging || mPeekDir != 0;
    }

    /** The short follows the finger; the neighbour's thumbnail comes in behind it. */
    void drag(float dy) {
        int dir = dy < 0 ? 1 : dy > 0 ? -1 : 0; // finger up: the next short comes up from below
        if (mPaging) {
            mVideo.animate().cancel(); // a new swipe inside the slide: land the last one first
            endPaging();
        }
        if (Float.isNaN(mDragFrom)) {
            mDragFrom = dy;
        }
        dy -= mDragFrom;
        if (dir != mPeekDir) {
            showPeek(dir);
        }
        mVideo.animate().cancel();
        // Issue #686: that cancel also stops the swell back from closed comments halfway; left
        // there, every short after it played in that smaller box.
        mVideo.setScaleX(1f);
        mVideo.setScaleY(1f);
        mVideo.setTranslationY(mPeekVideo != null ? dy : dy * RUBBER_BAND);
    }

    void release(float dy, float yVelocity) {
        release(dy, yVelocity, true);
    }

    /** {@code swiped}: a finger paged it (a tick), not a short that ended (issue #134). */
    private void release(float dy, float yVelocity, boolean swiped) {
        float height = Math.max(1, mVideo.getHeight());
        boolean far = Math.abs(dy) > height * 0.18f; // the finger's whole travel, not the short's
        if (!Float.isNaN(mDragFrom) && dy != 0) {
            dy = Math.signum(dy) * Math.max(1f, Math.abs(dy - mDragFrom)); // the way the short moved, same side
        }
        mDragFrom = Float.NaN;
        boolean fling = Math.abs(yVelocity) > FLING_PX_PER_S && Math.signum(yVelocity) == Math.signum(dy);
        if (dy == 0 || mPeekVideo == null || !(far || fling)) {
            mVideo.animate().translationY(0f).setDuration(IN_MS).setInterpolator(new DecelerateInterpolator())
                    .withEndAction(this::hidePeek).start();
            return;
        }
        boolean next = dy < 0;
        mHost.prepareShortFrame();
        if (swiped && com.newtube.mobile.ui.common.Haptics.shortsSwipe(mVideo.getContext())) {
            com.newtube.mobile.ui.common.Haptics.tick(mVideo); // the lightest tick, as the swipe lands
        }
        float left = 1f - Math.min(1f, Math.abs(mVideo.getTranslationY()) / height);
        long duration = Math.max(90, (long) (OUT_MS * left));
        long now = android.os.SystemClock.uptimeMillis();
        boolean rapid = now - mPagedAt < RAPID_MS;
        mPagedAt = now;
        if (fling && !rapid) {
            // Issue #612: the slide starts at the finger's speed (a decelerating slide starts at twice
            // its average), not 2 to 4 times faster as the fixed 220 ms did; a slow lift keeps it.
            long matched = (long) (2000f * height * left / Math.abs(yVelocity));
            duration = Math.max(duration, Math.min(OUT_MAX_MS, matched));
        }
        // The next short opens while the old one is still sliding away (it used to start only once
        // the slide was over, so every swipe waited the slide plus the open). Not at the very lift:
        // the open's main-thread work would stutter the slide where it moves fastest. At 40% of the
        // slide (~65% of its travel) the rest is the slow tail, where a dropped frame does not show.
        mPaging = true;
        mPagingNext = next;
        mPagedOpen = false;
        mOverlay.postDelayed(mOpenPaged, (long) (duration * OPEN_AT_SLIDE));
        mVideo.animate().translationY(next ? -height : height).setDuration(duration)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(this::endPaging).start();
    }

    /**
     * MEETUBE(issue #134): the short ended with Loop shorts off - the next one slides up as if
     * swiped (it opens from the slide). False with no next short queued: the caller opens it.
     */
    boolean pageNext() {
        if (mPaging) {
            return true;
        }
        showPeek(1);
        if (mPeekVideo == null) {
            return false;
        }
        release(-Math.max(1, mVideo.getHeight()), 0, false);
        return true;
    }

    /** The paged-to short opens, under the paged-away one's frozen last frame. */
    private void openPaged() {
        if (!mPaging || mPagedOpen) {
            return;
        }
        mPagedOpen = true;
        mHost.freezeShortFrame(true);
        if (mPagingNext) {
            mHost.playNextShort();
        } else {
            mHost.playPreviousShort();
        }
    }

    /** MEETUBE(progress colour): the scrub line and its thumb in the Shorts colour, white by default. */
    private void applyProgressColor() {
        android.content.res.ColorStateList tint = com.newtube.mobile.ui.common.ProgressColor.shorts(mProgress.getContext()) == com.newtube.mobile.ui.common.ProgressColor.DEFAULT
                ? null : android.content.res.ColorStateList.valueOf(com.newtube.mobile.ui.common.ProgressColor.shortsColors(mProgress.getContext())[0]);
        mProgress.setProgressTintList(tint);
        mProgress.setThumbTintList(tint);
    }

    /** The slide is over (or cut short): the new short takes the screen. */
    private void endPaging() {
        if (!mPaging) {
            return;
        }
        mOverlay.removeCallbacks(mOpenPaged);
        openPaged(); // a slide cut short before its open: open now
        mPaging = false;
        mProgress.setProgress(0);
        applyProgressColor();
        // The thumbnail now fills the screen: it stays there, over the new short's opening video,
        // until the new one is bound (bind hides it) - by now usually already playing under it.
        mPeekDir = 0;
        mPeek.setTranslationY(0f);
        // MEETUBE(shorts peek): a real frame that came in with the swipe stays over the paged-to
        // short until the player's own first frame of it (onPictureVisible). A frame still standing
        // in for the LAST paged-to short (a swipe inside its open) is not this one: park it.
        boolean frame = mPeekCoverId == null && mPeekVideo != null && mPeekFrame.getTranslationY() != PARKED
                && needsCover(mPeekVideo.videoId, mPictureUpId);
        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log("shorts-paged cover=" + (frame ? "peek" : mPictureUpId != null ? "none" : "thumb"));
        mPictureUpId = null;
        mOverlay.removeCallbacks(mUncover);
        mPeekCoverId = frame ? mPeekVideo.videoId : null;
        mPeekFrame.setTranslationY(frame ? 0f : PARKED);
        if (frame) {
            mOverlay.postDelayed(mUncover, PEEK_COVER_MAX_MS);
        }
        mVideo.setTranslationY(0f);
        mOverlay.removeCallbacks(mHidePeek);
        mOverlay.postDelayed(mHidePeek, PEEK_COVER_MAX_MS);
        mHost.freezeShortFrame(false);
        Video pending = mPendingBind;
        mPendingBind = null;
        if (pending != null) {
            bind(pending);
            // Its still (or already its video) has been under the frozen frame since the open.
            hidePeek();
        }
    }

    /** The paged-to short needs the peek over it only until its own picture is up. */
    static boolean needsCover(@Nullable String pagedTo, @Nullable String pictureUp) {
        return pagedTo != null && !pagedTo.equals(pictureUp);
    }

    /**
     * MEETUBE(issue #265): sideways the window is too short for the like column, which grew up over
     * the download / mute / search row. It shrinks from its bottom-right corner just enough to stay
     * below that row; upright it fits and stays full size.
     */
    private void fitActionsBelowTopRow(float density) {
        View actions = mOverlay.findViewById(R.id.mobile_shorts_actions);
        View rightRow = (View) mOverlay.findViewById(R.id.mobile_shorts_download).getParent();
        View leftRow = (View) mOverlay.findViewById(R.id.mobile_shorts_back).getParent();
        actions.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int height = b - t;
            if (height <= 0) {
                return;
            }
            View topRow = mActionsLeft ? leftRow : rightRow; // the column shrinks under the row on its side
            float room = b - topRow.getBottom() - 8 * density;
            float scale = Math.max(0.5f, Math.min(1f, room / height));
            v.setPivotX(mActionsLeft ? 0 : r - l);
            v.setPivotY(height);
            v.setScaleX(scale);
            v.setScaleY(scale);
        });
    }

    @Nullable private com.newtube.mobile.ui.common.GlassSource mGlass;
    @Nullable private String mBare; // each button's circle, as last applied

    /** The buttons' discs, or (Settings > Player buttons > Shorts > Glass circles off) bare icons. */
    private void bubbles() {
        android.content.Context context = mOverlay.getContext();
        int[] side = {R.id.mobile_shorts_like, R.id.mobile_shorts_dislike, R.id.mobile_shorts_comments,
                R.id.mobile_shorts_share, R.id.mobile_shorts_save, R.id.mobile_shorts_more};
        int[] top = {R.id.mobile_shorts_back, R.id.mobile_shorts_download, R.id.mobile_shorts_mute, R.id.mobile_shorts_search};
        StringBuilder state = new StringBuilder();
        for (int[] group : new int[][] {side, top}) {
            for (int id : group) {
                state.append(com.newtube.mobile.ui.common.Glass.buttonBubble(context,
                        context.getResources().getResourceEntryName(id)) ? '1' : '0');
            }
        }
        if (state.toString().equals(mBare)) {
            return;
        }
        mBare = state.toString();
        int at = 0;
        for (int id : side) {
            GlassDrawable.applyButton(mOverlay.findViewById(id), mGlass, 0, true, mBare.charAt(at++) == '0');
        }
        for (int id : top) {
            GlassDrawable.applyButton(mOverlay.findViewById(id), mGlass,
                    Math.round(4 * context.getResources().getDisplayMetrics().density), true, // the minimize disc
                    mBare.charAt(at++) == '0');
        }
    }

    /** Settings > Player buttons > Shorts: each group in the order picked there, the switched-off ones gone. */
    private void arrangeButtons() {
        bubbles();
        arrange(mOverlay.findViewById(R.id.mobile_shorts_actions), WatchLook.KEY_SHORTS_SIDE, WatchLook.SHORTS_SIDE, true);
        arrange((android.view.ViewGroup) mOverlay.findViewById(R.id.mobile_shorts_download).getParent(),
                WatchLook.KEY_SHORTS_TOP, WatchLook.SHORTS_TOP, false);
        placeSide();
        if (!mPausedShown) {
            mOverlay.findViewById(R.id.mobile_shorts_mute).setVisibility(View.GONE); // paused-only, as YouTube's
        }
    }

    /** The side column on the left (left-handed) or the right, the text across from it; its buttons spaced. */
    private void placeSide() {
        Context context = mOverlay.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        mActionsLeft = WatchLook.shortsLeft(context);
        ViewGroup actions = mOverlay.findViewById(R.id.mobile_shorts_actions);
        FrameLayout.LayoutParams column = (FrameLayout.LayoutParams) actions.getLayoutParams();
        column.gravity = Gravity.BOTTOM | (mActionsLeft ? Gravity.START : Gravity.END);
        View info = mOverlay.findViewById(R.id.mobile_shorts_info);
        ViewGroup.MarginLayoutParams text = (ViewGroup.MarginLayoutParams) info.getLayoutParams();
        text.setMarginStart(Math.round((mActionsLeft ? 80 : 16) * dp));
        text.setMarginEnd(Math.round((mActionsLeft ? 16 : 80) * dp));
        // Issue #604: with the buttons on the left the text is mirrored too, the avatar at the far edge
        // and Subscribe next to the buttons.
        ((android.widget.LinearLayout) info).setGravity(mActionsLeft ? Gravity.END : Gravity.START);
        // Issue #647: the row is reordered, not set to RTL; the app has no supportsRtl, so an RTL
        // layout direction is ignored and the row stayed avatar, name, Subscribe.
        ViewGroup row = (ViewGroup) mAvatar.getParent();
        View channel = row.findViewById(R.id.mobile_shorts_channel);
        View subscribe = row.findViewById(R.id.mobile_shorts_subscribe);
        View[] order = mActionsLeft ? new View[] {subscribe, channel, mAvatar} : new View[] {mAvatar, channel, subscribe};
        int[] gaps = mActionsLeft ? new int[] {0, 10, 8} : new int[] {0, 8, 10};
        row.removeAllViews();
        for (int i = 0; i < order.length; i++) {
            ((ViewGroup.MarginLayoutParams) order[i].getLayoutParams()).setMarginStart(Math.round(gaps[i] * dp));
            row.addView(order[i]);
        }
        int gap = Math.round(WatchLook.shortsGap(context) * dp);
        boolean first = true;
        for (int i = 0; i < actions.getChildCount(); i++) {
            View child = actions.getChildAt(i);
            if (!(child instanceof ImageView) || child.getVisibility() == View.GONE) {
                continue; // the labels ride under their buttons
            }
            ((ViewGroup.MarginLayoutParams) child.getLayoutParams()).topMargin = first ? 0 : gap;
            first = false;
        }
        actions.requestLayout();
        info.requestLayout();
    }

    /** Moves each button (with the label under it, in the column) to the end in the saved order. */
    private static void arrange(android.view.ViewGroup row, String key, String[] buttons, boolean column) {
        android.content.Context context = row.getContext();
        for (String name : WatchLook.order(context, key, buttons)) {
            View button = row.findViewById(context.getResources().getIdentifier(name, "id", context.getPackageName()));
            if (button == null) continue;
            int at = row.indexOfChild(button);
            View label = column && at + 1 < row.getChildCount() && row.getChildAt(at + 1) instanceof android.widget.TextView
                    ? row.getChildAt(at + 1) : null;
            // No listener means the watch page has no such button for this video (forward() hid it).
            boolean shown = WatchLook.isShown(context, name) && button.hasOnClickListeners();
            row.removeView(button);
            row.addView(button);
            button.setVisibility(shown ? View.VISIBLE : View.GONE);
            if (label != null) {
                row.removeView(label);
                row.addView(label);
                label.setVisibility(shown ? View.VISIBLE : View.GONE);
            }
        }
        row.requestLayout();
    }

    /** MEETUBE(shorts): a held short shows only itself - every button and line fades until the finger lifts. */
    void setClean(boolean clean) {
        mChrome.animate().cancel();
        mChrome.animate().alpha(clean ? 0f : 1f).setDuration(150).start();
    }

    private void showChrome(boolean show) {
        for (int id : new int[] {R.id.mobile_shorts_info, R.id.mobile_shorts_actions}) {
            mOverlay.findViewById(id).animate().alpha(show ? 1f : 0f).setDuration(150).start();
        }
    }

    private void showPeek(int dir) {
        mPeekDir = dir;
        mPeekVideo = dir != 0 ? neighbour(dir) : null;
        if (mPeekVideo == null || mPeekVideo.videoId == null) {
            mPeekVideo = null;
            mPeek.setVisibility(View.GONE);
            syncPeekFrame();
            return;
        }
        mOverlay.removeCallbacks(mHidePeek);
        // Framed exactly as the player frames the short, or the framing snapped when the video
        // replaced the peek: cropped only when the player crops (the zoom setting), and whole one
        // pinned to the top upright (MobilePlaybackActivity.pinShortTop), centred sideways.
        boolean fill = mHost.shortFillsBox();
        boolean top = mPeek.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
        android.graphics.drawable.Drawable still = mPeek.getDrawable();
        if (top && still != null && still.getIntrinsicWidth() > 0 && mPeek.getWidth() > 0 && mPeek.getHeight() > 0) {
            // As pinShortTop: only a (nearly) full-height short sits at the top, a shorter one centred.
            float shown = (float) mPeek.getWidth() * still.getIntrinsicHeight() / still.getIntrinsicWidth();
            top = mPeek.getHeight() - shown < mPeek.getHeight() * 0.12f;
        }
        mPeek.setScaleType(fill ? ImageView.ScaleType.CENTER_CROP
                : top ? ImageView.ScaleType.FIT_START : ImageView.ScaleType.FIT_CENTER);
        mPeekPlayer.setCrop(fill, top);
        float height = mVideo.getHeight();
        mPeek.setTranslationY(dir > 0 ? height : -height);
        mPeek.setVisibility(View.VISIBLE);
        portrait(mPeek.getContext(), mPeekVideo.videoId).into(mPeek);
        syncPeekFrame();
    }

    /** The neighbour's real frame rides in over its thumbnail when the peek player holds it. */
    private void syncPeekFrame() {
        if (mPeekCoverId != null) {
            return; // still standing in for the short on screen (the same picture as under it)
        }
        boolean show = mPeekVideo != null && mPeekPlayer.hasFrame(mPeekVideo.videoId);
        mPeekFrame.setTranslationY(show ? mPeek.getTranslationY() : PARKED);
    }

    /** A frame landed mid-swipe: it takes over from the thumbnail at once. */
    private void onPeekFrame(@NonNull String videoId) {
        if (mPeekDir != 0 && mPeekVideo != null && videoId.equals(mPeekVideo.videoId)) {
            syncPeekFrame();
        }
    }

    private void uncover() {
        mOverlay.removeCallbacks(mUncover);
        if (mPeekCoverId != null) {
            mPeekCoverId = null;
            syncPeekFrame();
        }
    }

    private void hidePeek() {
        mOverlay.removeCallbacks(mHidePeek);
        mPeekDir = 0;
        mPeekVideo = null;
        mPeek.setVisibility(View.GONE);
        syncPeekFrame(); // parks the frame, unless it stands in for the paged-to short
    }

    /** The short {@code step} places from this one in the queue the Shorts tab built, or null. */
    @Nullable
    private Video neighbour(int step) {
        List<Video> queue = Playlist.instance().getAll();
        int at = mCurrent != null ? queue.indexOf(mCurrent) : -1;
        int to = at + step;
        return at >= 0 && to >= 0 && to < queue.size() ? queue.get(to) : null;
    }

    /**
     * MEETUBE(shorts feed): this close to the queue's end, the Shorts tab fetches its next page, which
     * joins the queue (MobileBrowseActivity.extendShortsQueue) well before the swipe gets there.
     * Before, the queue only grew while the hidden grid behind the player was short of cards.
     */
    private void pageQueueIfLow() {
        List<Video> queue = Playlist.instance().getAll();
        Video last = queue.isEmpty() ? null : queue.get(queue.size() - 1);
        if (last == null || !last.belongsToShorts() || neighbour(QUEUE_LOW) != null) {
            return;
        }
        // MEETUBE(issue #227): a Home shelf's queue grows from the Shorts feed; Home itself has no page for it.
        if (queue.size() == 1) {
            com.newtube.mobile.ui.common.ShortsFeedTail.arm(); // a lone short (a /shorts/ link): the feed follows it
        }
        if (!com.newtube.mobile.ui.common.ShortsFeedTail.extend() && last != mPagedFrom) {
            mPagedFrom = last; // one request per page
            BrowsePresenter.instance(mOverlay.getContext().getApplicationContext()).onScrollEnd(last);
        }
    }

    /** Warm Glide's memory cache with the shorts a swipe can reach, so the peek is there at once. */
    private void preloadNeighbours() {
        if (!mActive) {
            return;
        }
        for (int step : new int[] {1, -1, 2, 3}) {
            Video video = neighbour(step);
            if (video != null && video.videoId != null) {
                portrait(mOverlay.getContext(), video.videoId).preload();
            }
        }
    }

    /** MEETUBE(card avatars): the channel's avatar at once, from ChannelAvatars, not the watch page. */
    private void showKnownAvatar(Video item) {
        android.content.Context context = mAvatar.getContext();
        String url = com.newtube.mobile.ui.common.ChannelAvatars.get(context, item.channelId, item.getAuthor());
        if (url != null) {
            loadAvatar(url);
        } else {
            com.newtube.mobile.ui.common.ChannelAvatars.fetch(context, item.channelId, item.getAuthor(), item.videoId,
                    () -> item.equals(mCurrent), found -> {
                // MEETUBE(issue #172): the lookup can return after the player is destroyed.
                if (item.equals(mCurrent) && mAvatar.isAttachedToWindow()) {
                    loadAvatar(found);
                }
            }, true);
        }
    }

    private void loadAvatar(String url) {
        mAvatarKnown = true;
        com.bumptech.glide.Glide.with(mAvatar).load(url).circleCrop().placeholder(mAvatarOrb)
                .error(mAvatarOrb).transition(com.newtube.mobile.ui.common.ChannelAvatars.FADE).into(mAvatar);
    }

    private void copyAvatar() {
        if (mAvatarKnown) {
            return; // already the channel's own picture
        }
        Drawable avatar = mWatch.avatar != null ? mWatch.avatar.getDrawable() : null;
        if (avatar != null && avatar.getConstantState() != null) {
            mAvatar.setImageDrawable(avatar.getConstantState().newDrawable().mutate());
        }
    }

    private static void round(View view) {
        view.setClipToOutline(true);
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
    }

    private static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** A count has digits; the placeholder and "N/A" (counts hidden by the channel) don't. */
    private static boolean isCount(@Nullable CharSequence text) {
        if (text != null) {
            for (int i = 0; i < text.length(); i++) {
                if (Character.isDigit(text.charAt(i))) {
                    return true; // String.matches compiled a regex on every call, mid-swipe
                }
            }
        }
        return false;
    }

    private interface OnText {
        void set(CharSequence text);
    }

    @Nullable
    private String currentId() {
        return mCurrent != null ? mCurrent.videoId : null;
    }

    /**
     * MEETUBE(shorts counts): a short's count runs up from 0 to itself (fast, easing out) the first
     * time it shows for that short, "2.7K" as 0.0K..2.7K; later changes (a like) just change.
     */
    private static final class CountUp {
        private static final long DURATION_MS = 600;
        private static final java.util.regex.Pattern NUMBER = java.util.regex.Pattern.compile("\\d+(?:[.,]\\d+)*");

        private final TextView mView;
        @Nullable
        private String mShownFor;
        @Nullable
        private ValueAnimator mRun;
        @Nullable
        private CharSequence mTarget;

        CountUp(TextView view) {
            mView = view;
        }

        void show(@Nullable CharSequence text, @Nullable String videoId) {
            // the player re-sets the like count with the same text (bind, metadata, rating): keep counting
            if (mRun != null && mRun.isRunning() && TextUtils.equals(text, mTarget)) {
                return;
            }
            mTarget = text;
            if (mRun != null) {
                mRun.cancel();
                mRun = null;
            }
            java.util.regex.Matcher m = text != null ? NUMBER.matcher(text) : null;
            if (m == null || !m.find() || videoId == null || videoId.equals(mShownFor)) {
                mView.setText(text);
                return;
            }
            mShownFor = videoId;
            String num = m.group();
            // the last separator is a decimal mark unless three digits follow it ("1,234" vs "2,7")
            int sep = Math.max(num.lastIndexOf('.'), num.lastIndexOf(','));
            int decimals = sep >= 0 && num.length() - sep - 1 != 3 ? num.length() - sep - 1 : 0;
            char point = decimals > 0 ? num.charAt(sep) : '.';
            char group = decimals == 0 && sep >= 0 ? num.charAt(sep) : point == '.' ? ',' : '.';
            double target;
            try {
                target = Double.parseDouble(num.replace(String.valueOf(group), "").replace(point, '.'));
            } catch (NumberFormatException e) { // "1.2.3", "1,234.567": not a number after all
                mView.setText(text);
                return;
            }
            String format = (num.indexOf(group) >= 0 ? "%,." : "%.") + decimals + "f";
            CharSequence before = text.subSequence(0, m.start());
            CharSequence after = text.subSequence(m.end(), text.length());
            // MEETUBE(shorts swipe): a wrap_content line (the views line) held at its final width
            // while it counts, or every frame's setText laid out the whole screen (~9 ms) right
            // as the paged-to short slides in. A little spare for a wider digit on the way.
            boolean hold = mView.getLayoutParams() != null
                    && mView.getLayoutParams().width == android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
            if (hold) {
                mView.setWidth((int) Math.ceil(android.text.Layout.getDesiredWidth(text, mView.getPaint())
                        + mView.getPaint().measureText("00"))
                        + mView.getCompoundPaddingLeft() + mView.getCompoundPaddingRight());
            }
            // ...and a shrink-to-fit label (like, comments) sized once, for its final text: auto-size
            // searched for a size on every frame's text, half the count's main-thread time.
            int[] fit = null;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                    && mView.getAutoSizeTextType() == TextView.AUTO_SIZE_TEXT_TYPE_UNIFORM
                    && mView.getAutoSizeStepGranularity() > 0) { // not preset sizes
                fit = new int[] {mView.getAutoSizeMinTextSize(), mView.getAutoSizeMaxTextSize(),
                        mView.getAutoSizeStepGranularity()};
                mView.setText(text); // auto-sized for the final count
                float size = mView.getTextSize();
                mView.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
                mView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
            }
            int[] sizing = fit;
            mRun = ValueAnimator.ofFloat(0f, 1f).setDuration(DURATION_MS);
            mRun.setInterpolator(new DecelerateInterpolator(2f));
            mRun.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    // cancelled too: back to wrap_content and to shrink-to-fit
                    if (hold) {
                        mView.setMinWidth(0);
                        mView.setMaxWidth(Integer.MAX_VALUE);
                    }
                    if (sizing != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        mView.setAutoSizeTextTypeUniformWithConfiguration(sizing[0], sizing[1], sizing[2],
                                android.util.TypedValue.COMPLEX_UNIT_PX);
                    }
                }
            });
            long[] lastSet = {0};
            mRun.addUpdateListener(a -> {
                if (a.getAnimatedFraction() >= 1f) {
                    mView.setText(text); // exactly the source's text at the end
                    return;
                }
                // MEETUBE(shorts swipe): every new text is measured from scratch (no layout cache hit),
                // three counts a frame was ~10% of a fast swipe's main thread: ~30 steps a second
                // read the same and halve it.
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastSet[0] < 30) {
                    return;
                }
                lastSet[0] = now;
                char[] digits = String.format(Locale.US, format, target * a.getAnimatedFraction()).toCharArray();
                for (int i = 0; i < digits.length; i++) {
                    digits[i] = digits[i] == ',' ? group : digits[i] == '.' ? point : digits[i];
                }
                String next = before + new String(digits) + after;
                if (!TextUtils.equals(next, mView.getText())) {
                    mView.setText(next);
                }
            });
            mRun.start();
        }
    }

    private static void mirror(@Nullable TextView source, OnText target) {
        if (source == null) {
            return;
        }
        target.set(source.getText());
        source.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                target.set(s);
            }
        });
    }

    /** The mute button's look: crossed out while the shorts are muted. */
    void showMuted(boolean muted) {
        ImageView mute = mOverlay.findViewById(R.id.mobile_shorts_mute);
        mute.setImageResource(muted ? R.drawable.ic_player_volume_off : R.drawable.ic_player_volume_up);
        mute.setContentDescription(mute.getContext().getString(
                muted ? R.string.mobile_shorts_unmute : R.string.mobile_shorts_mute));
    }

    private void forward(int id, @Nullable View target) {
        forward(id, target, null);
    }

    private void forward(int id, @Nullable View target, @Nullable Runnable tapped) {
        View button = mOverlay.findViewById(id);
        if (target == null) {
            button.setVisibility(View.GONE);
        } else {
            button.setOnClickListener(v -> {
                if (tapped != null) {
                    tapped.run();
                }
                target.performClick();
            });
        }
    }
}
