package com.newtube.mobile.ui.streamcloudmusic;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.common.YouTubeMode;
import com.newtube.mobile.ui.playback.MiniPlayerBridge;

import java.util.Objects;

/**
 * StreamCloud Music's mini player: a minimized song docks as a glass pill (cover, title, artist,
 * play/pause) instead of the YouTube tab's video card. It floats above the bar; scrolling
 * down folds the bar into the open tab's circle beside the separate Search button, with the pill
 * between. Scrolling up (or tapping the tab's circle) unfolds it. OG Mode's docked bar never folds.
 */
class StreamCloudMusicMiniPillBase {
    private final Activity mActivity;
    private final View mPill;
    private final View mTab;
    private final View mSearch;
    private final View mNavGlass;
    private final BottomNavigationView mNav;
    private final RecyclerView mList;
    private final MeeTuneMiniPillContentView mPillContent;
    private final MeeTuneMiniArtView mArt;
    private final MeeTuneMiniTitleView mTitle;
    private final MeeTuneMiniArtistView mArtist;
    private final KaraokeChip mKaraoke;
    private final MeeTuneMiniPlayButtonView mPlay;
    private final MeeTuneMiniLikeButtonView mNext;
    private final View mTabIcon;
    private final View mSearchIcon;
    private final int mListPad;
    private final int mDp;
    private Boolean mShownPlaying;
    /** The ring follows the song four times a second while the pill shows. */
    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            ExoPlayer player = MiniPlayerBridge.getPlayer();
            if (player == null || mPill.getVisibility() != View.VISIBLE || !mPill.isAttachedToWindow()) return;
            long duration = player.getDuration();
            // Live: a full ring, as the player's bar (its window grows each refresh: a ring crept and snapped back).
            float level = player.isCurrentMediaItemLive() ? 1f : duration > 0 ? player.getCurrentPosition() / (float) duration : 0f;
            mPlay.setLevel(level);
            mPill.postDelayed(this, 250);
        }
    };
    @Nullable
    private android.graphics.drawable.Drawable mRingArt;
    private final Player.Listener mListener = new Player.Listener() {
        @Override
        public void onEvents(Player player, Player.Events events) {
            refresh();
        }
    };
    @Nullable
    private ExoPlayer mPlayer;
    @Nullable
    private String mArtUrl;
    @Nullable
    private String mThemeRequestArt;
    @Nullable
    private CustomTarget<Bitmap> mThemeTarget;
    private boolean mThemeWasEnabled;
    private float mFold; // 0 bar open, 1 folded
    private float mFoldTo;
    @Nullable
    private ValueAnimator mFolding;
    private int mScrolled;
    private boolean mFlight; // the music player is minimizing onto the pill
    /** STREAMCLOUD MUSIC(resume): the pill shows the saved song, nothing in the player. */
    private boolean mResuming;
    @Nullable
    private SwipeSkip mSwipe;
    @Nullable
    private String mVideoId;
    @Nullable
    private String mTitleText;
    private Video mVideo; // the heart keeps a signed-out like on the phone, title and cover with it
    /** STREAMCLOUD MUSIC(video song): the song's picture plays over the pill's cover. */
    private final android.view.TextureView mArtVideo;
    private boolean mVideoOn;

    StreamCloudMusicMiniPillBase(Activity activity, View navGlass, BottomNavigationView nav, RecyclerView list, Runnable search) {
        mActivity = activity;
        mNavGlass = navGlass;
        mNav = nav;
        mList = list;
        mPill = activity.findViewById(R.id.streamcloud_music_mini);
        mPillContent = activity.findViewById(R.id.streamcloud_music_mini_content);
        mTab = activity.findViewById(R.id.streamcloud_music_mini_tab);
        mSearch = activity.findViewById(R.id.streamcloud_music_search_dock);
        mArt = mPillContent.artView();
        mArt.setOnImageLoadedListener(this::syncArtAccent);
        mTitle = mPillContent.titleView();
        mArtist = mPillContent.artistView();
        mKaraoke = mPillContent.karaokeView();
        mPlay = mPillContent.playView();
        mNext = mPillContent.likeView();
        mTabIcon = activity.findViewById(R.id.streamcloud_music_mini_tab_icon);
        mSearchIcon = activity.findViewById(R.id.streamcloud_music_search_dock_icon);
        // The heart: likes the song on YouTube Music, as the player's own (mNext's place, once Next).
        mNext.setOnClickListener(v -> {
            Haptics.click(v);
            Motion.pop(v);
            StreamCloudMusic.toggleLike(mActivity, mVideo, this::showLike);
        });
        mListPad = list.getPaddingBottom();
        mDp = StreamCloudMusicAdapter.dp(activity, 1);
        mKaraoke.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (mFoldTo > 0f && !chipFitsFolded()) fold(false);
        });
        mArtVideo = mPillContent.videoView();

        mSwipe = new SwipeSkip(mPillContent);
        mPill.setOnTouchListener(mSwipe);
        mPlay.setOnTouchListener(mSwipe); // a swipe that starts on the buttons skips too
        mNext.setOnTouchListener(mSwipe);
        mPill.setOnClickListener(v -> {
            if (!MiniPlayerBridge.isActive()) {
                if (mResuming) {
                    Haptics.click(v);
                    // The player grows its cover out of the pill's, like a song tapped in a list.
                    com.newtube.mobile.ui.playback.PlayerTransitionBridge.prepare(mArt);
                    StreamCloudMusic.resume(mActivity);
                }
                return;
            }
            Haptics.click(v);
            Motion.nudge(v);
            MiniPlayerBridge.setMiniBounds(null); // the music player fades in, it doesn't grow from the pill
            MiniPlayerBridge.expand(mActivity);
        });
        mPlay.setOnClickListener(v -> {
            ExoPlayer player = MiniPlayerBridge.getPlayer();
            if (player == null || mResuming) {
                if (mResuming) {
                    Haptics.click(v);
                    // The player grows its cover out of the pill's, like a song tapped in a list.
                    com.newtube.mobile.ui.playback.PlayerTransitionBridge.prepare(mArt);
                    StreamCloudMusic.resume(mActivity);
                }
                return;
            }
            Haptics.click(v);
            player.setPlayWhenReady(!player.getPlayWhenReady());
            refresh(); // the icon morphs and the glow blooms (fill)
        });
        mTab.setOnClickListener(v -> { // the bar opens back on Home, as a tap on its Home tab
            Haptics.click(v);
            Motion.pop(v);
            fold(false);
            if (mNav.getMenu().findItem(StreamCloudMusicActivity.HOME) != null) {
                mNav.setSelectedItemId(StreamCloudMusicActivity.HOME);
            }
        });
        mSearch.setOnClickListener(v -> {
            Haptics.click(v);
            Motion.pop(v);
            fold(false);
            search.run();
        });
        navGlass.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.post(this::place));
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView view, int dx, int dy) {
                if (dy == 0) return;
                if (!view.canScrollVertically(-1)) {
                    fold(false);
                    return;
                }
                mScrolled = Integer.signum(dy) == Integer.signum(mScrolled) ? mScrolled + dy : dy;
                if (Math.abs(mScrolled) > 24 * mDp) fold(mScrolled > 0);
            }
        });
    }

    /** Shows the pill while a StreamCloud Music song is the mini session; true when it does. */
    boolean sync() {
        ExoPlayer player = MiniPlayerBridge.getPlayer();
        if (player != mPlayer) {
            if (mPlayer != null) mPlayer.removeListener(mListener);
            showVideo(null, false);
            mPlayer = player;
            if (player != null) player.addListener(mListener);
        }
        mVideoOn = false; // back on top: StreamCloud Music may have taken the picture meanwhile
        return refresh();
    }

    /** The video song's picture over the cover, cropped to its square; off for any other song. */
    private void showVideo(@Nullable ExoPlayer player, boolean on) {
        if (on && player != null) {
            if (!mVideoOn) {
                player.setVideoTextureView(mArtVideo);
                mVideoOn = true;
                mArtVideo.setVisibility(View.VISIBLE);
            }
            androidx.media3.common.VideoSize size = player.getVideoSize();
            int w = mArtVideo.getWidth(), h = mArtVideo.getHeight();
            if (size.width > 0 && size.height > 0 && w > 0 && h > 0) {
                float video = size.width * size.pixelWidthHeightRatio / size.height, box = w / (float) h;
                android.graphics.Matrix crop = new android.graphics.Matrix();
                if (video > box) crop.setScale(video / box, 1f, w / 2f, h / 2f);
                else crop.setScale(1f, box / video, w / 2f, h / 2f);
                mArtVideo.setTransform(crop);
            }
        } else if (mVideoOn) {
            if (mPlayer != null) mPlayer.clearVideoTextureView(mArtVideo); // nothing when another view has it now
            mVideoOn = false;
            mArtVideo.setVisibility(View.GONE);
        }
    }

    void release() {
        mPill.removeCallbacks(mTick);
        StreamCloudMusic.setPill(null, null, null);
        if (mPlayer != null) mPlayer.removeListener(mListener);
        mPlayer = null;
        mArt.setOnImageLoadedListener(null);
        clearThemeTarget();
    }

    /** Settings changed while this Music screen is open: recolour from the current album cover. */
    void refreshDynamicTheme() {
        mThemeRequestArt = null;
        syncDynamicTheme(mArtUrl, true);
    }

    private void syncDynamicTheme(@Nullable String art, boolean force) {
        boolean enabled = MusicDynamicTheme.enabled(mActivity);
        if (!enabled || art == null || art.isEmpty()) {
            clearThemeTarget();
            mThemeRequestArt = null;
            if (mThemeWasEnabled) publishDynamicAccent(0);
            mThemeWasEnabled = false;
            return;
        }
        mThemeWasEnabled = true;
        if (!force && Objects.equals(art, mThemeRequestArt)) return;
        mThemeRequestArt = art;
        clearThemeTarget();
        publishDynamicAccent(0); // do not leave the previous song's colour while this cover loads

        String requestedArt = art;
        CustomTarget<Bitmap> target = new CustomTarget<Bitmap>(48, 48) {
            @Override
            public void onResourceReady(@NonNull Bitmap bitmap, @Nullable Transition<? super Bitmap> transition) {
                if (MusicDynamicTheme.enabled(mActivity) && Objects.equals(requestedArt, mThemeRequestArt)
                        && Objects.equals(requestedArt, mArtUrl)) {
                    publishDynamicAccent(MusicDynamicTheme.accent(bitmap, mActivity));
                }
            }

            @Override
            public void onLoadCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
            }

            @Override
            public void onLoadFailed(@Nullable android.graphics.drawable.Drawable errorDrawable) {
                if (Objects.equals(requestedArt, mThemeRequestArt)) publishDynamicAccent(0);
            }
        };
        mThemeTarget = target;
        Glide.with(mArt).asBitmap().load(art).override(48, 48)
                .format(DecodeFormat.PREFER_ARGB_8888).into(target);
    }

    private void clearThemeTarget() {
        if (mThemeTarget != null) {
            // onDestroy can call release() after Glide has marked the Activity destroyed.
            // Clear through the application manager so cleanup never resolves that dead Activity.
            Glide.with(mActivity.getApplicationContext()).clear(mThemeTarget);
            mThemeTarget = null;
        }
    }

    private void publishDynamicAccent(int color) {
        if (mActivity instanceof StreamCloudMusicActivityBase) {
            ((StreamCloudMusicActivityBase) mActivity).setMusicDynamicThemeColor(color);
        }
    }

    /** A new page: the bar comes back. */
    void unfold() {
        fold(false);
    }

    /** The minimize handoff: runs {@code onDrawn} once the pill has been drawn (100 ms at most). */
    void whenDrawn(Runnable onDrawn) {
        ViewTreeObserver observer = mPill.getViewTreeObserver();
        class Gate implements ViewTreeObserver.OnDrawListener, Runnable {
            private boolean mDone;

            @Override
            public void onDraw() {
                mPill.post(this);
            }

            @Override
            public void run() {
                if (mDone) return;
                mDone = true;
                if (observer.isAlive()) observer.removeOnDrawListener(this);
                mPill.postOnAnimation(onDrawn);
            }
        }
        Gate gate = new Gate();
        observer.addOnDrawListener(gate);
        mPill.postDelayed(gate, 100);
        mPill.invalidate();
    }

    /**
     * The music player minimizing at {@code f}: the pill comes up after the finger (fades and rises
     * into place), its cover and name hidden while the player's own fly onto them ({@code carried}).
     * 0 ends it: back up, or the handoff done.
     */
    void fly(float f, @Nullable Video video, boolean playing, boolean carried) {
        if (f <= 0f || video == null) {
            land();
            refresh();
            return;
        }
        if (!mFlight) {
            mFlight = true;
            fill(video, playing);
            if (mPill.getVisibility() != View.VISIBLE) {
                mPill.setTranslationX(0f);
                mPill.setVisibility(View.VISIBLE);
                place();
                padList();
            }
        }
        float shown = Math.min(1f, f);
        mPill.setAlpha(Math.min(1f, shown * 1.6f));
        mPill.setTranslationY((1f - shown) * 32 * mDp);
        // The pill's own cover and name fade in over the flight's last fifth as the player's fade out
        // The Music and video pills differ slightly in size, so a hard swap used to jump.
        float own = carried ? StreamCloudMusic.handoff(shown) : 1f;
        mArt.setAlpha(own);
        mPillContent.setTextAlpha(own);
    }

    /** The flight is over: the pill's own cover and name take over from the player's. */
    void land() {
        if (!mFlight) return;
        mFlight = false;
        mPill.setAlpha(1f);
        mPill.setTranslationY(0f);
        mArt.setAlpha(1f);
        mPillContent.setTextAlpha(1f);
    }

    private void showLike() {
        mNext.setLiked(StreamCloudMusic.liked(mVideoId));
    }

    private void fill(Video video, boolean playing) {
        if (!Objects.equals(video.videoId, mVideoId)) {
            if (mVideoId != null && mPill.isShown()) mPlay.lap();
            mVideoId = video.videoId;
            mVideo = video;
            showLike();
            if (StreamCloudMusic.miniLike(mActivity)) StreamCloudMusic.checkLike(mActivity, mVideoId, this::showLike);
        }
        if (StreamCloudMusic.miniLike(mActivity) != mPillContent.isLikeEnabled()) place();
        boolean changed = !Objects.equals(mTitleText, video.title);
        mTitleText = video.title;
        mTitle.setText(video.title);
        if (changed && mSwipe != null) mSwipe.songChanged();
        mArtist.setText(video.author);
        String art = StreamCloudMusic.art(video);
        if (!Objects.equals(art, mArtUrl)) {
            mArtUrl = art;
            mRingArt = null;
            mPlay.setColor(0);
            mArt.setImageUrl(art);
        }
        syncDynamicTheme(art, false);
        if (mShownPlaying == null || mShownPlaying == playing || !mPill.isShown()) {
            if (mShownPlaying == null || mShownPlaying != playing) setIcon(playing);
        } else {
            morph(playing);
        }
        mShownPlaying = playing;
        syncArtAccent();
        mPill.removeCallbacks(mTick);
        mPill.post(mTick);
    }

    private void syncArtAccent() {
        android.graphics.drawable.Drawable cover = mArt.getDrawable();
        if (cover != null && cover != mRingArt && cover.getIntrinsicWidth() > 0) { // the ring glows in the cover's colour
            mRingArt = cover;
            int accent = com.newtube.mobile.ui.playback.StreamCloudMusicPlayerSkin.accent(cover);
            mPlay.setColor(accent == 0xFFF2F2F2 ? 0 : accent); // a grey cover: the theme's own ink
        }
    }

    /**
     * The song's progress as a glowing arc around pause: a faint full track, the played part over it
     * (a soft wide stroke under a thin bright one) and a small lit head where the song is.
     */
    /** The play/pause icon on a ScaleDrawable, so a morph can shrink the icon and leave the ring be. */
    private void setIcon(boolean playing) {
        mPlay.setPlaying(playing, false);
    }

    /** Play/pause: the icon fades down small, swaps, and grows back while the ring's glow blooms. */
    private void morph(boolean playing) {
        mPlay.setPlaying(playing, true);
    }

    private boolean refresh() {
        if (mFlight) return true; // the player is landing here: fly() keeps the pill up
        Video video = MiniPlayerBridge.getVideo();
        boolean music = video != null && StreamCloudMusic.isMusic(video) && StreamCloudMusic.musicPlayer(mActivity);
        mResuming = false;
        if (!music && video == null && StreamCloudMusic.musicPlayer(mActivity)) {
            org.json.JSONObject saved = StreamCloudMusic.resumeState(mActivity);
            if (saved != null) { // closed while paused (or a restart since): the last song, where it was
                mResuming = true;
                fill(StreamCloudMusic.resumeVideo(saved), false);
                long duration = saved.optLong("dur");
                mPlay.setLevel(duration > 0 ? saved.optLong("pos") / (float) duration : 0f);
                if (mPill.getVisibility() != View.VISIBLE) {
                    mPill.setTranslationX(0f);
                    mPill.setVisibility(View.VISIBLE);
                    place();
                    padList();
                }
                return true;
            }
        }
        if (!music) {
            syncDynamicTheme(null, false);
            showVideo(null, false);
            if (mPill.getVisibility() == View.VISIBLE) {
                fold(false);
                mPill.setVisibility(View.GONE);
                padList();
            }
            return false;
        }
        ExoPlayer player = MiniPlayerBridge.getPlayer();
        fill(video, player != null && player.getPlayWhenReady());
        // Only while docked: open, the player's own card has the picture (taking it here froze that card).
        showVideo(player, StreamCloudMusic.isVideoSong(video) && MiniPlayerBridge.isActive());
        StreamCloudMusic.remember(mActivity, video);
        if (mPill.getVisibility() != View.VISIBLE) {
            mPill.setTranslationX(0f);
            mPill.setVisibility(View.VISIBLE); // no fade: the player's cover has just landed right here
            place();
            padList();
        }
        return true;
    }

    private void padList() {
        boolean above = mPill.getVisibility() == View.VISIBLE;
        mList.setPadding(mList.getPaddingLeft(), mList.getPaddingTop(), mList.getPaddingRight(),
                mListPad + (above ? 64 * mDp : 0));
    }

    private void fold(boolean fold) {
        if (fold && (YouTubeMode.isOn(mActivity) || !chipFitsFolded())) return;
        float to = fold ? 1f : 0f;
        if (mFolding != null && mFolding.isRunning()) {
            if (mFoldTo == to) return;
            mFolding.cancel();
        } else if (mFold == to) {
            return;
        }
        mFoldTo = to;
        mScrolled = 0;
        if (fold) {
            MenuItem open = mNav.getMenu().findItem(StreamCloudMusicActivity.HOME);
            ((ImageView) mActivity.findViewById(R.id.streamcloud_music_mini_tab_icon))
                    .setImageDrawable(open != null ? open.getIcon() : null);
            mTab.setContentDescription(open != null ? open.getTitle() : null);
        }
        mFolding = ValueAnimator.ofFloat(mFold, to);
        mFolding.setDuration(380);
        mFolding.setInterpolator(Motion.STANDARD);
        mFolding.addUpdateListener(a -> {
            mFold = (float) a.getAnimatedValue();
            place();
        });
        mFolding.start();
    }

    private boolean chipFitsFolded() {
        if (mKaraoke.getVisibility() != View.VISIBLE) return true;
        // The folded pill sits between two 56dp circles with 8dp gaps. Its cover,
        // margins and play control use another 108dp; the artist can yield its space.
        int circles = StreamCloudMusic.foldCircles(mActivity) == StreamCloudMusic.FOLD_BOTH ? 2 : 1;
        int available = mNavGlass.getWidth() + 64 * mDp - circles * 64 * mDp
                - StreamCloudMusicAdapter.dp(mActivity, 108);
        return mKaraoke.contentWidth() + StreamCloudMusicAdapter.dp(mActivity, 4) <= available;
    }

    /** Lays the pill, the bar and the two circles out for {@link #mFold}. */
    private void place() {
        View parent = (View) mNavGlass.getParent();
        if (mNavGlass.getHeight() == 0 || parent.getWidth() == 0) return;
        float f = mFold;
        mPillContent.setFoldProgress(f);
        boolean showLike = StreamCloudMusic.miniLike(mActivity);
        mPillContent.setLikeEnabled(showLike);
        int size = 56 * mDp;
        int gap = 8 * mDp;
        int left = mNavGlass.getLeft();
        int right = parent.getWidth() - mSearch.getRight();
        int navBottom = parent.getHeight() - mNavGlass.getBottom();
        int rowBottom = navBottom + (mNavGlass.getHeight() - size) / 2;
        int openBottom = navBottom + mNavGlass.getHeight() + gap;
        // Settings can keep one circle only: the pill runs on to that side's edge.
        int circles = StreamCloudMusic.foldCircles(mActivity);
        boolean tab = circles != StreamCloudMusic.FOLD_SEARCH;
        boolean search = circles != StreamCloudMusic.FOLD_TAB;
        int pillMarginLeft = Math.round(left + (tab ? size + gap : 0) * f);
        int pillMarginRight = Math.round(right + (search ? size + gap : 0) * f);
        margins(mPill, pillMarginLeft, pillMarginRight, Math.round(openBottom + (rowBottom - openBottom) * f));
        // Where the music player's cover and name land as it minimizes: this pill's, open bar or folded.
        int[] at = new int[2];
        parent.getLocationOnScreen(at);
        int pillLeft = at[0] + pillMarginLeft;
        int pillTop = at[1] + parent.getHeight() - Math.round(openBottom + (rowBottom - openBottom) * f) - size;
        int pillWidth = parent.getWidth() - pillMarginLeft - pillMarginRight;
        int textRight = pillLeft + pillWidth - Math.round((6 + 44 + 44 * (1f - f)) * mDp);
        StreamCloudMusic.setPill(this,
                new android.graphics.Rect(pillLeft + 8 * mDp, pillTop + 8 * mDp, pillLeft + 48 * mDp, pillTop + 48 * mDp),
                new android.graphics.Rect(pillLeft + 58 * mDp, pillTop, Math.max(pillLeft + 58 * mDp, textRight), pillTop + size));

        // The open tab end shrinks into its circle; Search stays as its separate button.
        int navWidth = mNavGlass.getWidth();
        int navHeight = mNavGlass.getHeight();
        float open = 1f - f;
        int circleWidth = Math.round(size + (navWidth - size) * open);
        int circleHeight = Math.round(size + (navHeight - size) * open);
        int circleBottom = navBottom + (navHeight - circleHeight) / 2;
        size(mTab, circleWidth, circleHeight);
        margins(mTab, left, 0, circleBottom);
        float swap = Math.min(1f, f / 0.2f); // the bar hands over to its halves at once
        mNavGlass.setAlpha(1f - swap);
        mNavGlass.setVisibility(swap >= 1f ? View.INVISIBLE : View.VISIBLE);
        float icon = Math.max(0f, Math.min(1f, (f - 0.35f) / 0.5f));
        mTab.setAlpha(swap);
        mTab.setVisibility(f > 0f && tab ? View.VISIBLE : View.GONE);
        mSearch.setAlpha(1f);
        mSearch.setVisibility(f < 1f || search ? View.VISIBLE : View.GONE);
        mTabIcon.setAlpha(icon);
        mSearchIcon.setAlpha(1f);
        // Next only on the open bar's wide pill; folded between the circles it's pause alone. It blurs
        // and fades out in the fold's first half while giving up its room, so pause glides to the end.
        float gone = Math.min(1f, f / 0.55f);
        mNext.setAlpha(1f - gone);
        mNext.setScaleX(1f - 0.3f * gone);
        mNext.setScaleY(1f - 0.3f * gone);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            float blur = 10 * mDp * gone;
            mNext.setRenderEffect(blur < 0.5f ? null
                    : android.graphics.RenderEffect.createBlurEffect(blur, blur, android.graphics.Shader.TileMode.DECAL));
        }
        mNext.setVisibility(!showLike ? View.GONE
                : gone >= 1f ? View.INVISIBLE : View.VISIBLE); // its taps stop once it has faded
    }

    /** Dragged down (issue #533): the song stops and the pill goes, not to come back with it. */
    private void dismiss() {
        ExoPlayer player = mResuming ? null : MiniPlayerBridge.getPlayer();
        StreamCloudMusic.forgetResume(mActivity, mVideoId);
        if (player != null) {
            player.setPlayWhenReady(false);
            MiniPlayerBridge.close();
        }
        refresh();
        mPill.setTranslationY(0f);
        mPill.setAlpha(1f);
    }

    /**
     * Dragged down, the pill follows the finger and closes ({@link #dismiss}). Sideways it skips
     * songs like a carousel: the row (cover, name, buttons) follows the finger inside the glass, which
     * stays put (moving it re-blurred it every frame). Let go short of a quarter of the width and it
     * springs home; past it (or flung) the row flies out that way, the song changes (left: next,
     * right: the one before) and the new one's row springs in from the other side once its name is
     * there. A tap stays a tap.
     */
    private final class SwipeSkip implements View.OnTouchListener {
        private final View mRow;
        private final androidx.dynamicanimation.animation.SpringAnimation mSpring;
        private float mDownX;
        private float mDownY;
        private boolean mDragging;
        /** This drag is vertical, either upward to expand or downward to dismiss. */
        private boolean mVertical;
        /** This vertical drag points down and can dismiss the pill. */
        private boolean mDown;
        @Nullable
        private android.view.VelocityTracker mVelocity;
        /** The side the next song's row comes in from (+1 right, -1 left), 0 when none is due. */
        private int mIncoming;
        private final Runnable mLateIn = this::slideIn;

        SwipeSkip(View row) {
            mRow = row;
            mSpring = new androidx.dynamicanimation.animation.SpringAnimation(row,
                    androidx.dynamicanimation.animation.DynamicAnimation.TRANSLATION_X, 0f);
            mSpring.getSpring().setDampingRatio(0.62f).setStiffness(520f);
            mSpring.addUpdateListener((a, value, velocity) -> fade(value));
            mSpring.addEndListener((a, canceled, value, velocity) -> {
                if (!canceled) layer(false);
            });
        }

        /** The row thins as it leaves the middle. */
        private void fade(float x) {
            mRow.setAlpha(Math.max(0f, 1f - 1.5f * Math.abs(x) / Math.max(1, mPill.getWidth())));
        }

        private void layer(boolean on) {
            int type = on ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE;
            if (mRow.getLayerType() != type) mRow.setLayerType(type, null);
        }

        /** The new song's name is in (fill): its row springs in. */
        void songChanged() {
            if (mIncoming != 0) {
                mRow.removeCallbacks(mLateIn);
                slideIn();
            }
        }

        private void slideIn() {
            if (mIncoming == 0) return;
            mRow.animate().cancel();
            mRow.setTranslationX(mIncoming * mPill.getWidth() * 0.35f);
            fade(mRow.getTranslationX());
            mIncoming = 0;
            mSpring.setStartVelocity(0f);
            mSpring.animateToFinalPosition(0f);
        }

        @Override
        public boolean onTouch(View v, android.view.MotionEvent event) {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    mDownX = event.getRawX();
                    mDownY = event.getRawY();
                    mDragging = false;
                    if (mVelocity != null) mVelocity.recycle();
                    mVelocity = android.view.VelocityTracker.obtain();
                    mVelocity.addMovement(event);
                    return false; // the pill's own press and click carry on
                case android.view.MotionEvent.ACTION_MOVE: {
                    if (mVelocity != null) mVelocity.addMovement(event);
                    float dx = event.getRawX() - mDownX;
                    float dy = event.getRawY() - mDownY;
                    if (!mDragging) {
                        int slop = android.view.ViewConfiguration.get(mActivity).getScaledTouchSlop();
                        if (mIncoming != 0 || (Math.abs(dx) < slop && Math.abs(dy) < slop)) {
                            return false;
                        }
                        mDragging = true;
                        mVertical = Math.abs(dy) > Math.abs(dx);
                        mDown = dy > 0f;
                        mSpring.cancel();
                        layer(!mVertical);
                        mPill.getParent().requestDisallowInterceptTouchEvent(true);
                        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(event);
                        cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                        v.onTouchEvent(cancel); // no click when the finger lets go
                        cancel.recycle();
                    }
                    if (mVertical) {
                        float y = mDown ? Math.max(0f, dy) : Math.min(0f, dy);
                        mPill.setTranslationY(y);
                        mPill.setAlpha(mDown
                                ? Math.max(0f, 1f - y / (2f * Math.max(1, mPill.getHeight())))
                                : 1f);
                        return true;
                    }
                    float x = rubber(dx, mPill.getWidth());
                    mRow.setTranslationX(x);
                    fade(x);
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL: {
                    if (!mDragging) return false;
                    mDragging = false;
                    float dx = event.getRawX() - mDownX;
                    float speed = 0f;
                    float downSpeed = 0f;
                    if (mVelocity != null) {
                        mVelocity.addMovement(event);
                        mVelocity.computeCurrentVelocity(1000);
                        speed = mVelocity.getXVelocity();
                        downSpeed = mVelocity.getYVelocity();
                        mVelocity.recycle();
                        mVelocity = null;
                    }
                    if (mVertical && mDown) { // past half its height, or flung: away it goes
                        float dy = event.getRawY() - mDownY;
                        if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                                && (dy > mPill.getHeight() / 2f || (dy > 0 && downSpeed > 800 * mDp))) {
                            Haptics.click(mPill);
                            mPill.animate().translationY(mPill.getHeight() * 1.5f).alpha(0f).setDuration(Motion.EXIT_MS)
                                    .setInterpolator(Motion.EMPHASIZED_ACCELERATE)
                                    .withEndAction(StreamCloudMusicMiniPillBase.this::dismiss).start();
                        } else {
                            mPill.animate().translationY(0f).alpha(1f).setDuration(Motion.EXIT_MS).start();
                        }
                        return true;
                    }
                    if (mVertical) { // swipe up to reopen the player (or resume a saved song)
                        float dy = event.getRawY() - mDownY;
                        boolean expand = event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                                && (dy < -mPill.getHeight() / 2f
                                || (dy < 0f && downSpeed < -800 * mDp));
                        mPill.animate().translationY(0f).alpha(1f).setDuration(Motion.EXIT_MS).start();
                        if (expand) {
                            Haptics.click(mPill);
                            if (mResuming) {
                                com.newtube.mobile.ui.playback.PlayerTransitionBridge.prepare(mArt);
                                StreamCloudMusic.resume(mActivity);
                            } else if (MiniPlayerBridge.isActive()) {
                                MiniPlayerBridge.setMiniBounds(null);
                                MiniPlayerBridge.expand(mActivity);
                            }
                        }
                        return true;
                    }
                    boolean skip = event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            && (Math.abs(dx) > mPill.getWidth() / 4f
                            || (Math.abs(speed) > 800 * mDp && Math.signum(speed) == Math.signum(dx)));
                    if (!skip) {
                        mSpring.setStartVelocity(speed * 0.3f);
                        mSpring.animateToFinalPosition(0f);
                        return true;
                    }
                    Haptics.click(mPill);
                    if (mResuming) { // the saved song has no queue yet: it plays, as a tap
                        StreamCloudMusic.resume(mActivity);
                        mSpring.animateToFinalPosition(0f);
                        return true;
                    }
                    int side = dx < 0 ? -1 : 1;
                    if (side > 0 && !MiniPlayerBridge.hasPrevious()) { // no song before: bounce back, Previous only restarts this one
                        MiniPlayerBridge.previous();
                        mSpring.setStartVelocity(speed * 0.3f); // as a swipe let go short
                        mSpring.animateToFinalPosition(0f);
                        return true;
                    }
                    float left = Math.abs(mPill.getWidth() * 0.6f - Math.abs(mRow.getTranslationX()));
                    long ms = Math.max(90, Math.min(180, Math.round(left / Math.max(1f, Math.abs(speed)) * 1000)));
                    mRow.animate().translationX(side * mPill.getWidth() * 0.6f).alpha(0f).setDuration(ms)
                            .setInterpolator(Motion.EMPHASIZED_ACCELERATE)
                            .withEndAction(() -> {
                                mIncoming = -side;
                                if (side < 0) MiniPlayerBridge.next();
                                else MiniPlayerBridge.previous();
                                mRow.removeCallbacks(mLateIn);
                                mRow.postDelayed(mLateIn, 700); // the name is slow (or the same song restarted)
                            }).start();
                    return true;
                }
                default:
                    return false;
            }
        }
    }

    /** The finger's travel, eased: 1:1 at first, never past 45% of the pill's width. */
    private static float rubber(float dx, int width) {
        float max = width * 0.45f;
        return max <= 0 ? 0 : Math.signum(dx) * max * (1f - 1f / (Math.abs(dx) / max + 1f));
    }

    private static void size(View view, int width, int height) {
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp.width != width || lp.height != height) {
            lp.width = width;
            lp.height = height;
            view.setLayoutParams(lp);
        }
    }

    private static void margins(View view, int left, int right, int bottom) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (lp.leftMargin != left || lp.rightMargin != right || lp.bottomMargin != bottom) {
            lp.leftMargin = left;
            lp.rightMargin = right;
            lp.bottomMargin = bottom;
            view.setLayoutParams(lp);
        }
    }
}
