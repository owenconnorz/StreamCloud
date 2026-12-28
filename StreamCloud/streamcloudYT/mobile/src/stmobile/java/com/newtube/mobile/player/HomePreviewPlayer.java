package com.newtube.mobile.player;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.liskovsoft.youtubeapi.service.YouTubeMediaItemService;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;

/**
 * MEETUBE(home autoplay): the muted preview that plays on the centred Home card, as YouTube's does.
 * One small ExoPlayer on a TextureView: it resolves the video's /player answer, builds the same DASH
 * source the main player would (same transports and media cache), and plays it capped to 480p, or the
 * height Settings > Autoplay previews picks (up to 4K).
 * Muted by default; captions off by default, drawn by the caller from {@link Callback#onCues}.
 *
 * <p>ponytail: a failure (a 403, SABR-only, a past stream's replay) just leaves the thumbnail; nothing
 * retries the same link.
 */
public final class HomePreviewPlayer {
    public interface Callback {
        /** The first frame is on the texture: fade the video in. */
        void onFrame();

        /** The caption line to show now, or empty. */
        void onCues(@NonNull CharSequence text);

        /** The video has captions to switch on. */
        void onCaptionsAvailable(boolean available);

        void onEnded();
    }

    private static final ExecutorService BUILD = Executors.newSingleThreadExecutor();
    private static final int MAX_BITRATE = 2_500_000;

    private final Context mContext;
    private final TextureView mView;
    private final Callback mCallback;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    @Nullable private Media3SourceFactory mFactory;
    @Nullable private ExoPlayer mPlayer;
    @Nullable private DefaultTrackSelector mSelector;
    @Nullable private Disposable mFetch;
    @Nullable private String mVideoId;
    /** The video whose 403 was already recovered once: a second one leaves the thumbnail. */
    @Nullable private String mRetried;
    private int mGeneration;
    private boolean mMuted = true;
    private boolean mPaused;
    private boolean mCaptions;
    private int mVideoW;
    private int mVideoH;
    private int mMaxHeight = 480;
    /**
     * The texture the video draws into, kept across the view leaving the window (see keepSurface).
     * With setVideoTextureView, a preview scrolled off its card destroyed the texture, and ExoPlayer
     * held the UI thread until the decoder let go of it: ~46 ms, a visible hitch mid-scroll.
     */
    @Nullable private SurfaceTexture mTexture;
    @Nullable private Surface mSurface;

    public HomePreviewPlayer(@NonNull Context context, @NonNull TextureView view, @NonNull Callback callback) {
        mContext = context.getApplicationContext();
        mView = view;
        mCallback = callback;
        mView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> applyTransform());
        keepSurface();
    }

    /** One texture for the view's whole life: off the window it is kept, back on it is handed back. */
    private void keepSurface() {
        mView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(@NonNull SurfaceTexture texture, int width, int height) {
                useTexture(texture);
            }

            @Override
            public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture texture, int width, int height) {
            }

            @Override
            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture texture) {
                return texture != mTexture; // ours stays alive for the next attach; release() frees it
            }

            @Override
            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture texture) {
            }
        });
        mView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                if (mTexture != null && mView.getSurfaceTexture() == null) {
                    mView.setSurfaceTexture(mTexture); // before its first draw: no new texture, no surface swap
                }
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
            }
        });
    }

    private void useTexture(SurfaceTexture texture) {
        if (texture == mTexture) {
            return;
        }
        if (mSurface != null) {
            mSurface.release();
        }
        mTexture = texture;
        mSurface = new Surface(texture);
        if (mPlayer != null) {
            mPlayer.setVideoSurface(mSurface);
        }
    }

    @Nullable
    public String videoId() {
        return mVideoId;
    }

    public void play(@NonNull String videoId) {
        stop();
        mVideoId = videoId;
        final int generation = mGeneration;
        mFetch = YouTubeMediaItemService.instance().getFormatInfoObserve(videoId)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(info -> build(info, generation), error -> fail(generation, error));
    }

    private void build(@Nullable MediaItemFormatInfo info, int generation) {
        if (generation != mGeneration) {
            return;
        }
        // a live stream plays at its live edge over HLS; a past stream's replay is still left out
        boolean live = info != null && info.isLive() && info.getHlsManifestUrl() != null;
        if (info == null || info.isUnplayable() || (!live && (info.isLive() || info.isLiveContent()))) {
            fail(generation, null);
            return;
        }
        if (mFactory == null) {
            mFactory = new Media3SourceFactory(mContext);
        }
        final Media3SourceFactory factory = mFactory;
        BUILD.execute(() -> {
            MediaSource source = null;
            try {
                source = live ? factory.fromHlsPlaylist(info.getHlsManifestUrl())
                        : SabrSourcePreference.isPreferred(mContext) ? null : factory.fromDashFormatInfo(info);
            } catch (Throwable e) { // never kill the build thread
                NetPath.log("home-preview build failed: " + e);
            }
            final MediaSource result = source;
            mMain.post(() -> {
                if (generation != mGeneration) {
                    return;
                }
                if (result == null) {
                    fail(generation, null);
                    return;
                }
                ExoPlayer player = player();
                player.setMediaSource(result);
                player.setVolume(mMuted ? 0f : 1f);
                if (!mMuted) com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicSongPill.quiet(); // Music pill: the preview's sound wins
                player.prepare();
                player.setPlayWhenReady(!mPaused);
                NetPath.log("home-preview play video=" + mVideoId);
            });
        });
    }

    private void fail(int generation, @Nullable Throwable error) {
        if (generation == mGeneration) {
            NetPath.log("home-preview skip video=" + mVideoId + (error != null ? " " + error : ""));
            mVideoId = null;
            mCallback.onEnded();
        }
    }

    public void setMuted(boolean muted) {
        mMuted = muted;
        if (mPlayer != null) {
            if (!muted) com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicSongPill.quiet(); // Music pill: turned up, the song pauses
            mPlayer.setVolume(muted ? 0f : 1f);
        }
    }

    public void setCaptions(boolean on) {
        mCaptions = on;
        if (mSelector != null) {
            mSelector.setParameters(mSelector.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on));
        }
        if (!on) {
            mCallback.onCues("");
        }
    }

    /** MEETUNE(discover, #410): the feed's play button. Home's previews never pause. */
    public void setPaused(boolean paused) {
        mPaused = paused; // paused while it loads: it stays so once built
        if (mPlayer != null) mPlayer.setPlayWhenReady(!paused);
    }

    /** Milliseconds left, or -1 until the duration is known. */
    public long remainingMs() {
        return mPlayer == null || mPlayer.getDuration() == C.TIME_UNSET || mPlayer.isCurrentMediaItemLive()
                ? -1 : Math.max(0, mPlayer.getDuration() - mPlayer.getCurrentPosition());
    }

    /** Where the preview is now, in ms (0 before it plays). */
    public long positionMs() {
        return mPlayer == null ? 0 : Math.max(0, mPlayer.getCurrentPosition());
    }

    /** 0..1 of the video played so far. */
    public float progress() {
        if (mPlayer == null || mPlayer.getDuration() <= 0 || mPlayer.isCurrentMediaItemLive()) {
            return 0f;
        }
        return Math.min(1f, (float) mPlayer.getCurrentPosition() / mPlayer.getDuration());
    }

    /** Jumps to {@code fraction} (0..1) of the video. */
    public void seekTo(float fraction) {
        if (Float.isNaN(fraction)) return;
        float clamped = Math.max(0f, Math.min(1f, fraction));
        if (mPlayer != null && mPlayer.getDuration() > 0 && !mPlayer.isCurrentMediaItemLive()) {
            mPlayer.seekTo((long) (mPlayer.getDuration() * clamped));
        }
    }

    /** Ends the current preview but keeps the decoder for the next one. */
    public void stop() {
        mGeneration++;
        mVideoId = null;
        mVideoW = 0;
        if (mFetch != null) {
            mFetch.dispose();
            mFetch = null;
        }
        if (mPlayer != null) {
            mPlayer.stop();
            mPlayer.clearMediaItems();
        }
        mCallback.onCues("");
    }

    public void release() {
        stop();
        if (mPlayer != null) {
            mPlayer.release();
            mPlayer = null;
            mSelector = null;
        }
        if (mSurface != null) {
            mSurface.release();
            mSurface = null;
        }
        if (mTexture != null && mView.getSurfaceTexture() != mTexture) {
            mTexture.release(); // off the window: no view will free it
        }
        mTexture = null; // on the window: the view frees it when it leaves
    }

    /** The top quality, as a 16:9 video's height: 480 (the default) to 2160; the next play uses it. */
    public void setMaxHeight(int height) {
        if (height == mMaxHeight) return;
        mMaxHeight = height;
        applyMaxHeight();
    }

    private void applyMaxHeight() {
        if (mSelector == null) return;
        // A square of the 16:9 width: caps the long side, so a portrait Short gets the same quality.
        int side = (mMaxHeight * 16 + 8) / 9; // 480 -> 854, 2160 -> 3840
        mSelector.setParameters(mSelector.buildUponParameters()
                .setMaxVideoSize(side, side)
                .setMaxVideoBitrate(mMaxHeight <= 480 ? MAX_BITRATE : Integer.MAX_VALUE));
    }

    /** The player itself, made on first use (MeeTune Discover hands it to its media session). */
    public ExoPlayer player() {
        if (mPlayer == null) {
            mSelector = new DefaultTrackSelector(mContext);
            mSelector.setParameters(mSelector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !mCaptions)
                    .setPreferredTextLanguage(Locale.getDefault().getLanguage())
                    .setSelectUndeterminedTextLanguage(true)
                    .clearViewportSizeConstraints()); // the screen's size would hold 4K back to 1080p
            applyMaxHeight();
            mPlayer = new ExoPlayer.Builder(mContext)
                    .setTrackSelector(mSelector)
                    .setLoadControl(new DefaultLoadControl.Builder()
                            .setBufferDurationsMs(5000, 15000, 1000, 1500).build())
                    .build();
            AudioEffects.boost(mContext, mPlayer);
            if (mView.getSurfaceTexture() != null) {
                useTexture(mView.getSurfaceTexture());
            }
            if (mSurface != null) {
                mPlayer.setVideoSurface(mSurface);
            }
            mPlayer.addListener(new Player.Listener() {
                @Override
                public void onRenderedFirstFrame() {
                    mCallback.onFrame();
                }

                @Override
                public void onVideoSizeChanged(@NonNull VideoSize size) {
                    mVideoW = Math.round(size.width * size.pixelWidthHeightRatio);
                    mVideoH = size.height;
                    applyTransform();
                }

                @Override
                public void onTracksChanged(@NonNull Tracks tracks) {
                    TrackGroup first = null;
                    boolean selected = false;
                    for (Tracks.Group group : tracks.getGroups()) {
                        if (group.getType() == C.TRACK_TYPE_TEXT) {
                            if (first == null) {
                                first = group.getMediaTrackGroup();
                            }
                            selected |= group.isSelected();
                        }
                    }
                    mCallback.onCaptionsAvailable(first != null);
                    if (mCaptions && first != null && !selected && mSelector != null) {
                        mSelector.setParameters(mSelector.buildUponParameters()
                                .setOverrideForType(new TrackSelectionOverride(first, 0)));
                    }
                }

                @Override
                public void onCues(@NonNull CueGroup cueGroup) {
                    // Auto-generated captions roll up: a new cue repeats the line before it, and two cues can
                    // be on screen at once, so a plain join showed each line twice. Each line once, the last two.
                    java.util.LinkedHashSet<String> lines = new java.util.LinkedHashSet<>();
                    for (Cue cue : cueGroup.cues) {
                        if (cue.text != null) {
                            for (String line : cue.text.toString().split("\n")) {
                                if (!line.trim().isEmpty()) {
                                    lines.add(line.trim());
                                }
                            }
                        }
                    }
                    java.util.List<String> shown = new java.util.ArrayList<>(lines);
                    String text = android.text.TextUtils.join("\n", shown.subList(Math.max(0, shown.size() - 2), shown.size()));
                    mCallback.onCues(mCaptions ? text : "");
                }

                @Override
                public void onPlaybackStateChanged(int state) {
                    if (state == Player.STATE_ENDED) {
                        mCallback.onEnded();
                    }
                }

                @Override
                public void onPlayerError(@NonNull PlaybackException error) {
                    NetPath.log("home-preview error video=" + mVideoId + " code=" + error.getErrorCodeName());
                    String videoId = mVideoId;
                    if (videoId != null && !videoId.equals(mRetried)
                            && error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
                        // A media 403 is routine (the first /player client's links are often refused):
                        // recover as the player's ErrorFixerController and the car do, then fresh links.
                        mRetried = videoId;
                        int generation = mGeneration;
                        BUILD.execute(() -> {
                            com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoService.instance().anchorRouteToVideo(videoId);
                            com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoService.instance().markCurrentPlaybackRouteForbidden();
                            com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance().applyNoPlaybackFix();
                            mMain.post(() -> {
                                if (generation == mGeneration) play(videoId);
                            });
                        });
                        return;
                    }
                    mVideoId = null;
                    mCallback.onEnded();
                }
            });
        }
        return mPlayer;
    }

    /** The picture fills the card like its thumbnail (centre-crop); a texture alone would stretch it. */
    private void applyTransform() {
        int w = mView.getWidth();
        int h = mView.getHeight();
        if (w == 0 || h == 0 || mVideoW == 0 || mVideoH == 0) {
            return;
        }
        float videoAspect = (float) mVideoW / mVideoH;
        float viewAspect = (float) w / h;
        float sx = videoAspect > viewAspect ? videoAspect / viewAspect : 1f;
        float sy = videoAspect > viewAspect ? 1f : viewAspect / videoAspect;
        Matrix m = new Matrix();
        m.setScale(sx, sy, w / 2f, h / 2f);
        mView.setTransform(m);
    }
}
