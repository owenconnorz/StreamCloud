package com.newtube.mobile.ui.streamcloudmusic;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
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
    private final ImageView mArt;
    private final MeeTuneMiniTitleView mTitle;
    private final MeeTuneMiniArtistView mArtist;
    private final KaraokeChip mKaraoke;
    private final ImageView mPlay;
    private final View mNext;
    private final View mTabIcon;
    private final View mSearchIcon;
    private final int mListPad;
    private final int mDp;
    private final ProgressRing mRing;
    private Boolean mShownPlaying;
    @Nullable
    private android.animation.ValueAnimator mMorph;
    /** The ring follows the song four times a second while the pill shows. */
    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            ExoPlayer player = MiniPlayerBridge.getPlayer();
            if (player == null || mPill.getVisibility() != View.VISIBLE || !mPill.isAttachedToWindow()) return;
            long duration = player.getDuration();
            // Live: a full ring, as the player's bar (its window grows each refresh: a ring crept and snapped back).
            float level = player.isCurrentMediaItemLive() ? 1f : duration > 0 ? player.getCurrentPosition() / (float) duration : 0f;
            mRing.setLevel(level, player.getPlayWhenReady());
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
        mTab = activity.findViewById(R.id.streamcloud_music_mini_tab);
        mSearch = activity.findViewById(R.id.streamcloud_music_search_dock);
        mArt = activity.findViewById(R.id.streamcloud_music_mini_art);
        mTitle = activity.findViewById(R.id.streamcloud_music_mini_title);
        mArtist = activity.findViewById(R.id.streamcloud_music_mini_artist);
        mKaraoke = activity.findViewById(R.id.streamcloud_music_mini_karaoke);
        mPlay = activity.findViewById(R.id.streamcloud_music_mini_play);
        mNext = activity.findViewById(R.id.streamcloud_music_mini_next);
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
        mRing = new ProgressRing(mDp, androidx.core.content.ContextCompat.getColor(activity, R.color.mobile_color_on_surface));
        // The ring is the background (a foreground is cut to the padding and clipped the glow). No press
        // ripple: as a foreground it was a grey box; a tap blooms the ring's glow instead (pulse()).
        mPlay.setBackground(mRing);
        mArt.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 8 * mDp);
            }
        });
        mArt.setClipToOutline(true);
        // The cover and, for a video song, its picture over it, in one rounded holder in the cover's place.
        android.widget.FrameLayout holder = new android.widget.FrameLayout(activity);
        android.view.ViewGroup row = (android.view.ViewGroup) mArt.getParent();
        int at = row.indexOfChild(mArt);
        android.view.ViewGroup.LayoutParams params = mArt.getLayoutParams();
        row.removeView(mArt);
        holder.addView(mArt, new android.widget.FrameLayout.LayoutParams(-1, -1));
        mArtVideo = new android.view.TextureView(activity);
        mArtVideo.setVisibility(View.GONE);
        holder.addView(mArtVideo, new android.widget.FrameLayout.LayoutParams(-1, -1));
        holder.setOutlineProvider(mArt.getOutlineProvider());
        holder.setClipToOutline(true);
        row.addView(holder, at, params);

        mSwipe = new SwipeSkip(((ViewGroup) mPill).getChildAt(0));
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
        ((View) mTitle.getParent()).setAlpha(own);
    }

    /** The flight is over: the pill's own cover and name take over from the player's. */
    void land() {
        if (!mFlight) return;
        mFlight = false;
        mPill.setAlpha(1f);
        mPill.setTranslationY(0f);
        mArt.setAlpha(1f);
        ((View) mTitle.getParent()).setAlpha(1f);
    }

    private void showLike() {
        ((ImageView) mNext).setImageResource(StreamCloudMusic.liked(mVideoId)
                ? R.drawable.ic_streamcloud_music_heart_filled : R.drawable.ic_streamcloud_music_heart);
    }

    private void fill(Video video, boolean playing) {
        if (!Objects.equals(video.videoId, mVideoId)) {
            if (mVideoId != null && mPill.isShown()) mRing.lap();
            mVideoId = video.videoId;
            mVideo = video;
            showLike();
            if (StreamCloudMusic.miniLike(mActivity)) StreamCloudMusic.checkLike(mActivity, mVideoId, this::showLike);
        }
        if (StreamCloudMusic.miniLike(mActivity) == (mNext.getVisibility() == View.GONE)) place();
        boolean changed = !Objects.equals(mTitleText, video.title);
        mTitleText = video.title;
        mTitle.setText(video.title);
        if (changed && mSwipe != null) mSwipe.songChanged();
        mArtist.setText(video.author);
        String art = StreamCloudMusic.art(video);
        if (!Objects.equals(art, mArtUrl)) {
            mArtUrl = art;
            Glide.with(mArt).load(art).into(mArt);
        }
        syncDynamicTheme(art, false);
        if (mShownPlaying == null || mShownPlaying == playing || !mPill.isShown()) {
            if (mShownPlaying == null || mShownPlaying != playing) setIcon(playing);
        } else {
            morph(playing);
        }
        mShownPlaying = playing;
        android.graphics.drawable.Drawable cover = mArt.getDrawable();
        if (cover != null && cover != mRingArt && cover.getIntrinsicWidth() > 0) { // the ring glows in the cover's colour
            mRingArt = cover;
            int accent = com.newtube.mobile.ui.playback.StreamCloudMusicPlayerSkin.accent(cover);
            mRing.setColor(accent == 0xFFF2F2F2 ? 0 : accent); // a grey cover: the theme's own ink
        }
        mPill.removeCallbacks(mTick);
        mPill.post(mTick);
    }

    /**
     * The song's progress as a glowing arc around pause: a faint full track, the played part over it
     * (a soft wide stroke under a thin bright one) and a small lit head where the song is.
     */
    /** The play/pause icon on a ScaleDrawable, so a morph can shrink the icon and leave the ring be. */
    private void setIcon(boolean playing) {
        mPlay.setImageDrawable(new android.graphics.drawable.ScaleDrawable(
                androidx.core.content.ContextCompat.getDrawable(mActivity,
                        playing ? R.drawable.ic_streamcloud_music_pause : R.drawable.ic_streamcloud_music_play),
                android.view.Gravity.CENTER, 1f, 1f));
        mPlay.setImageLevel(10000);
        mPlay.setImageAlpha(255);
    }

    /** Play/pause: the icon fades down small, swaps, and grows back while the ring's glow blooms. */
    private void morph(boolean playing) {
        if (mMorph != null) mMorph.cancel();
        mRing.pulse(playing);
        boolean[] swapped = {false};
        mMorph = android.animation.ValueAnimator.ofFloat(0f, 1f);
        mMorph.setDuration(380);
        mMorph.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float size;
            float alpha;
            if (t < 0.3f) {
                float d = t / 0.3f;
                size = 1f - 0.45f * d;
                alpha = 1f - d;
            } else {
                if (!swapped[0]) {
                    swapped[0] = true;
                    setIcon(playing);
                }
                float u = (t - 0.3f) / 0.7f;
                u = 1f - (1f - u) * (1f - u) * (1f - u); // ease out
                size = 0.55f + 0.45f * u;
                alpha = u;
            }
            mPlay.setImageLevel(Math.round(10000 * size));
            mPlay.setImageAlpha(Math.round(255 * alpha));
        });
        mMorph.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                setIcon(playing);
            }
        });
        mMorph.start();
    }

    public static final class ProgressRing extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF mOval = new android.graphics.RectF();
        private final int mDp;
        private final int mInk;
        private int mColor;
        private float mLevel;
        private boolean mPlaying;
        /** Paused dims the glow; it eases between the two on a tap. */
        private float mGlow = 1f;
        /** A tap's bloom, 0..1 while it runs. */
        private float mPulse;
        private android.animation.ValueAnimator mPulseAnim;
        /** A song change's lap, 0..1 while it runs, -1 when none: see {@link #lap}. */
        private float mLap = -1f;
        private float mLapFrom;
        @Nullable
        private android.animation.ValueAnimator mLapAnim;

        public ProgressRing(int dp, int ink) {
            mDp = dp;
            mInk = ink;
            mColor = ink;
            mPaint.setStyle(android.graphics.Paint.Style.STROKE);
            mPaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        }

        public void setColor(int accent) {
            mColor = accent == 0 ? mInk : accent;
            invalidateSelf();
        }

        public void setLevel(float level, boolean playing) {
            level = Math.max(0f, Math.min(1f, level));
            if (Math.abs(level - mLevel) < 0.0005f && playing == mPlaying) return;
            mLevel = level;
            mPlaying = playing;
            if (mPulseAnim == null || !mPulseAnim.isRunning()) mGlow = playing ? 1f : 0.55f;
            invalidateSelf();
        }

        /**
         * The song changed: the arc runs on round the rest of the circle while its tail chases it,
         * and they meet at the top; the new song's progress grows from there.
         */
        void lap() {
            if (mLapAnim != null) mLapAnim.cancel();
            mLapFrom = mLap >= 0f ? 0f : 360f * mLevel;
            mLapAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
            mLapAnim.setDuration(700);
            mLapAnim.setInterpolator(new android.view.animation.LinearInterpolator());
            mLapAnim.addUpdateListener(a -> {
                mLap = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            mLapAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    mLap = -1f;
                    invalidateSelf();
                }
            });
            mLapAnim.start();
        }

        /** A soft glow in the cover's colour swells out of the ring and fades, with a ring of light. */
        void pulse(boolean playing) {
            if (mPulseAnim != null) mPulseAnim.cancel();
            float from = mGlow;
            float to = playing ? 1f : 0.55f;
            mPulseAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
            mPulseAnim.setDuration(560);
            mPulseAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
            mPulseAnim.addUpdateListener(a -> {
                mPulse = (float) a.getAnimatedValue();
                mGlow = from + (to - from) * mPulse;
                invalidateSelf();
            });
            mPulseAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    mPulse = 0f;
                    invalidateSelf();
                }
            });
            mPulseAnim.start();
        }

        @Override
        public void draw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float r = Math.min(b.width(), b.height()) / 2f - 5.5f * mDp; // the glow and the head's halo stay inside
            float cx = b.exactCenterX(), cy = b.exactCenterY();
            mOval.set(cx - r, cy - r, cx + r, cy + r);
            int rgb = mColor & 0x00FFFFFF;
            if (mPulse > 0f && mPulse < 1f) {
                float fade = (1f - mPulse) * (1f - mPulse);
                float edge = Math.min(b.width(), b.height()) / 2f;
                float bloom = Math.min(edge, r * (0.55f + 0.75f * mPulse));
                int core = Math.round(0x80 * fade);
                mPaint.setStyle(android.graphics.Paint.Style.FILL);
                mPaint.setShader(new android.graphics.RadialGradient(cx, cy, bloom,
                        new int[] {rgb | (core << 24), rgb | ((core * 2 / 5) << 24), rgb},
                        new float[] {0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                mPaint.setColor(0xFFFFFFFF);
                canvas.drawCircle(cx, cy, bloom, mPaint);
                mPaint.setShader(null);
                mPaint.setStyle(android.graphics.Paint.Style.STROKE);
                mPaint.setStrokeWidth(3f * mDp * (1f - mPulse));
                mPaint.setColor(rgb | (Math.round(0xCC * (1f - mPulse)) << 24));
                canvas.drawCircle(cx, cy, Math.min(edge - 2f * mDp, r * (1f + 0.22f * mPulse)), mPaint);
            }
            mPaint.setStyle(android.graphics.Paint.Style.STROKE);
            mPaint.setStrokeWidth(2f * mDp);
            mPaint.setColor((mInk & 0x00FFFFFF) | 0x1F000000);
            canvas.drawOval(mOval, mPaint);
            float tail = 0f, head = 360f * mLevel, glow = mGlow; // paused: the glow dims, the progress stays
            if (mLap >= 0f) {
                float t = mLap;
                head = mLapFrom + (360f - mLapFrom) * (1f - (1f - t) * (1f - t) * (1f - t));
                tail = 360f * t * t * t;
                glow = 1f;
            }
            if (head - tail <= 0.5f) return;
            mPaint.setStrokeWidth(6f * mDp);
            mPaint.setColor(rgb | (Math.round(0x38 * glow) << 24));
            canvas.drawArc(mOval, tail - 90f, head - tail, false, mPaint);
            mPaint.setStrokeWidth(2f * mDp);
            mPaint.setColor(rgb | (Math.round(0xF2 * glow) << 24));
            canvas.drawArc(mOval, tail - 90f, head - tail, false, mPaint);
            double a = Math.toRadians(head - 90f);
            float hx = cx + (float) (r * Math.cos(a)), hy = cy + (float) (r * Math.sin(a));
            mPaint.setStyle(android.graphics.Paint.Style.FILL);
            mPaint.setColor(rgb | (Math.round(0x40 * glow) << 24));
            canvas.drawCircle(hx, hy, 4.5f * mDp, mPaint);
            mPaint.setColor(rgb | (Math.round(0xFF * glow) << 24));
            canvas.drawCircle(hx, hy, 2.2f * mDp, mPaint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable android.graphics.ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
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
                mRing.setLevel(duration > 0 ? saved.optLong("pos") / (float) duration : 0f, false);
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
        android.view.ViewGroup.MarginLayoutParams next = (android.view.ViewGroup.MarginLayoutParams) mNext.getLayoutParams();
        // Its real width: mDp is a dp rounded to whole pixels (3 on a 2.5 or 2.75 screen), and 44 of
        // those pulled pause past the pill's padding, its ring against the rounded end (#516).
        int room = -Math.round(StreamCloudMusicAdapter.dp(mActivity, 44) * f);
        if (next.getMarginStart() != room) {
            next.setMarginStart(room);
            mNext.setLayoutParams(next);
        }
        mNext.setVisibility(!StreamCloudMusic.miniLike(mActivity) ? View.GONE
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
