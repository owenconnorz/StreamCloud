package com.newtube.mobile.player;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.datasource.HttpDataSource;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.AudioLoudness;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.listener.PlayerEventListener;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.TrackSelectorManager;
import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;
import com.newtube.mobile.ui.common.UsageStats;
import com.newtube.mobile.discord.DiscordPresence;
import com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic;

import android.os.Handler;
import android.os.Looper;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Media3 twin of {@code ExoPlayerController}: same public surface (so the
 * {@code MobilePlaybackActivity} delegation block is unchanged), same
 * {@link PlayerEventListener} semantics towards the shared presenter/controllers - but the engine
 * behind it is androidx.media3. Track selection goes through {@link Media3TrackAdapter} instead
 * of the legacy {@code TrackSelectorManager}.
 *
 * <p>SABR is not implemented on this engine (the vendored SABR MediaSource is exoplayer2-bound).
 * The shared {@code VideoLoaderController} prefers DASH whenever DASH formats exist, so
 * {@link #openSabr} only fires for SABR-only responses - it falls back to the LQ URL list when
 * present, else surfaces a source error into the normal reload path.</p>
 */
public class Media3PlayerController implements Player.Listener {
    private static final String TAG = Media3PlayerController.class.getSimpleName();

    /**
     * NEWTUBE(open-latency): the generated-MPD build (XML generation + XML re-parse, the measured
     * 50-160ms info->prepare gap) runs here instead of the main thread. Process-wide single thread:
     * builds are strictly ordered, and a per-instance executor would leak (nothing shuts it down -
     * same rule as the factory's CRONET_EXECUTOR).
     */
    private static final ExecutorService SOURCE_BUILD_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Media3SourceBuild");
        thread.setDaemon(true);
        return thread;
    });

    private final Context mContext;
    private final Media3SourceFactory mMediaSourceFactory;
    private final PlayerEventListener mEventListener;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    /** Open generation: bumped on every open/reset/release so a stale off-main build never prepares. */
    private final SourceBuildGeneration mOpenGeneration = new SourceBuildGeneration();
    private Media3TrackAdapter mTrackAdapter;
    private DefaultTrackSelector mTrackSelector;
    private Media3NextPreloader mNextPreloader;
    private ExoPlayer mPlayer;
    private WeakReference<Video> mVideo;
    private boolean mOnSourceChanged;
    private boolean mIsEnded;
    /**
     * NetPath milestone 4 gate: media3 re-renders a "first" frame on every surface/stream refresh
     * (a live window slide every ~2s made this line fire 400+ times per session) - log only the
     * first one per open. Reset in {@link #resetPlayerState()}, which every open* path runs, so a
     * real reload logs again.
     */
    private boolean mFirstFrameLogged;
    /** NEWTUBE(still-lift): this open's first frame, for the watch page's loading still. */
    private final OpenFirstFrame mOpenFirstFrame = new OpenFirstFrame();
    /**
     * NEWTUBE(still-lift): media3's Player.Listener callback carries no render time, the
     * AnalyticsListener one does (see OpenFirstFrame).
     */
    private final androidx.media3.exoplayer.analytics.AnalyticsListener mFirstFrameListener =
            new androidx.media3.exoplayer.analytics.AnalyticsListener() {
                @Override
                public void onRenderedFirstFrame(EventTime eventTime, Object output, long renderTimeMs) {
                    mOpenFirstFrame.onRenderedFirstFrame(mOpenGeneration.current(), renderTimeMs);
                }
            };
    /**
     * NEWTUBE(focus-grace): an error-reload's own play() was observed being killed by an external
     * AUDIO_FOCUS_LOSS landing ~200ms after re-prepare (Pixel 9, 2026-07-13) - recovery succeeded
     * but playback sat paused until the user noticed. A focus loss that lands within this window
     * of a prepare() is startup interference, not the user leaving for another media app: retry
     * play() ONCE. If the other holder still has focus, media3's own focus request suppresses the
     * retry and playback stays paused - no fight loop.
     */
    private static final long FOCUS_GRACE_MS = 5_000;
    private long mLastPrepareMs;
    private boolean mFocusGraceUsed;
    /** Who asked for the last pause, taken at the call: inside a player callback the listener's own stack names nobody. */
    @Nullable private String mPauseBy;
    private boolean mSabrSourceActive;
    /** Whether the active SABR source is the automatic fallback rather than the opt-in preference. */
    private boolean mSabrWasFallback;
    /**
     * MEETUBE(issue #109): the video whose preferred SABR source failed; its reloads play DASH.
     * One slot: only another SABR failure overwrites it, and that video is then the one to spare.
     */
    @Nullable private String mSabrDeclinedVideoId;
    private Runnable mOnVideoLoaded;
    /** NEWTUBE(readiness): the answer the last generated-DASH open played (see getMediaReadinessHoldMs). */
    @Nullable
    private volatile MediaItemFormatInfo mReadinessAnswer;
    // NEWTUBE(live): last resort for a pathological live stream - rate-limits BLW recoveries.
    private long mLastLiveEdgeRecoveryMs;

    /**
     * NEWTUBE(prepare-stash): one-slot (videoId, MediaSource) pre-built for the likely NEXT video
     * (autoplay prefetch, see {@code VideoLoaderController.preloadNextVideoIfNeeded}) so the
     * auto-advance {@link #openDash(MediaItemFormatInfo)} skips the MPD XML generation+parse.
     * Written on {@link #SOURCE_BUILD_EXECUTOR}, consumed at most once on main (media3 sources
     * are consumed once by this controller) - both under the stash monitor. Invalidated in
     * {@link #resetPlayerState()} (every open runs it, so a mismatching entry never outlives the
     * open that skipped it) and {@link #release()}; overwritten by newer pre-builds. A never-used
     * entry holds no player resources until {@link Media3NextPreloader} adopts it for bounded
     * sample loading. The preloader explicitly releases its loaders/periods on cancellation and
     * removes that prepared raw source from this stash; an untouched entry is a plain GC.
     */
    private final SourceStash<MediaItemFormatInfo, MediaSource> mSourceStash = new SourceStash<>();

    /** NEWTUBE(open-phases): release-build milestones between prepare and first frame. */
    private final OpenPhaseLog mOpenPhaseLog = new OpenPhaseLog();
    /** NEWTUBE(keep-codec): foreground mode was dropped by {@link #onBackgroundAudio} and is owed back. */
    private boolean mKeepCodecSuspended;
    /**
     * NEWTUBE(loudness): the volume callers set (master volume, mute, the close fades) and what
     * {@link #getVolume()} reports, kept apart from {@link #mLoudnessGain}, YouTube's normalization of
     * the playing audio track ("Auto volume adjustment"). Media3 gets the capped volume times that
     * gain; AudioEffects supplies any boost. Separate so a
     * caller that saves and restores the volume never bakes one track's normalization into the next.
     */
    private float mUserVolume = AudioEffects.FULL_VOLUME;
    private float mLoudnessGain = 1f;
    /** MEETUBE(voice-over): the original sound's level under a Yandex voice translation (1 = untouched). */
    private float mOriginalGain = 1f;
    /** MEETUNE(crossfade): 0..1 over the user's volume while a song fades in; 1 otherwise. */
    private float mFadeGain = 1f;
    /** The crossfade drives {@link #mFadeGain} (it set it below 1): song-change fades stay out of its way. */
    private boolean mExternalFade;
    /**
     * MEETUNE(smooth switch): a song changed by hand (next, previous, a tap in the queue) eases out over
     * {@link #SWITCH_OUT_MS} before it stops, and the next one rises over {@link #SWITCH_IN_MS}. An open
     * that arrives during the fade-out waits for it ({@link #mPendingOpen}).
     */
    private static final long SWITCH_OUT_MS = 800;
    private static final long SWITCH_IN_MS = 1200;
    /** Pause eases out, play eases back in (same setting). */
    private static final long PAUSE_OUT_MS = 350;
    private static final long PLAY_IN_MS = 600;
    /** A fade ends at this level, then the gain drops to 0: below it the cut cannot be heard. */
    private static final float FADE_FLOOR_DB = -40f;
    private long mFadeInMs = SWITCH_IN_MS;
    private boolean mFadingPause;
    @Nullable private static Media3PlayerController sCurrent;
    @Nullable private Runnable mSwitchFade;
    @Nullable private Runnable mPendingOpen;
    private boolean mFadeInArmed;
    private boolean mFadingOut;
    @Nullable private AudioEffects mAudioEffects;
    /**
     * NEWTUBE(loudness): follows the format the audio renderer is actually fed. Not
     * onTracksChanged: an adaptive audio selection holds several formats of a group (the stable-
     * volume variant shares the group of its itag) and switches between them without a tracks event.
     */
    private final androidx.media3.exoplayer.analytics.AnalyticsListener mLoudnessListener =
            new androidx.media3.exoplayer.analytics.AnalyticsListener() {
                @Override
                public void onAudioInputFormatChanged(EventTime eventTime, Format format,
                        @Nullable androidx.media3.exoplayer.DecoderReuseEvaluation decoderReuseEvaluation) {
                    updateLoudnessGain(format);
                }

                @Override
                public void onAudioTrackInitialized(EventTime eventTime,
                        androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig audioTrackConfig) {
                    if (mAudioEffects != null) {
                        mAudioEffects.onSoundStarted(); // MEETUBE(issue #655)
                    }
                    mUnderruns = 0;
                    NetPath.log("audio-track rate=" + audioTrackConfig.sampleRate + " enc=" + audioTrackConfig.encoding
                            + " ch=" + audioTrackConfig.channelConfig + " buf=" + audioTrackConfig.bufferSize
                            + " offload=" + audioTrackConfig.offload + " session=" + (mPlayer != null ? mPlayer.getAudioSessionId() : -1)
                            + " vol=" + playerVolume() + " user=" + mUserVolume + " fade=" + mFadeGain
                            + " loud=" + mLoudnessGain + " orig=" + mOriginalGain);
                }

                /** Sound reports in the release log: "no sound" and crackle reports come from phones we don't have. */
                private int mUnderruns;

                @Override
                public void onAudioUnderrun(EventTime eventTime, int bufferSize, long bufferSizeMs,
                        long elapsedSinceLastFeedMs) {
                    if (++mUnderruns <= 5 || mUnderruns % 50 == 0) {
                        NetPath.log("audio-underrun n=" + mUnderruns + " bufMs=" + bufferSizeMs
                                + " sinceFeedMs=" + elapsedSinceLastFeedMs);
                    }
                }

                @Override
                public void onAudioSinkError(EventTime eventTime, Exception audioSinkError) {
                    NetPath.log("audio-sink-error " + NetPath.trunc(String.valueOf(audioSinkError), 160));
                }

                @Override
                public void onAudioSessionIdChanged(EventTime eventTime, int audioSessionId) {
                    if (mAudioEffects != null) {
                        mAudioEffects.attach(audioSessionId);
                    }
                }
            };
    /**
     * NEWTUBE(resume-seek): the snap seek. PREVIOUS_SYNC can only resolve to a real sync point (a
     * DASH segment start from the loaded index) at or before the target - never to an arbitrary
     * "target - tolerance" edge the way a bounded tolerance falls back - and it is only issued
     * after the loading segment's start was checked to lie 0.5-8 s before the target (see
     * {@link ResumeSeekSnap}). The resume seek itself is EXACT so that the snap decision, not the
     * player-wide scrub tolerance (which may land up to 1 s AFTER), decides where a resume lands.
     */
    static final androidx.media3.exoplayer.SeekParameters RESUME_SNAP_PARAMETERS =
            androidx.media3.exoplayer.SeekParameters.PREVIOUS_SYNC;
    private final ResumeSeekSnap mResumeSnap = new ResumeSeekSnap();
    /** NEWTUBE(wall-memory): this open's media requests, for the one-minute wall's signature. */
    private final MediaRequestLedger mMediaRequests = new MediaRequestLedger();
    /** NEWTUBE(wall-swap): the watched generated-DASH VOD open, armed for a seamless swap. */
    @Nullable
    private volatile MediaRepoint.Session mRepoint;
    /** NEWTUBE(wall-swap): stream start (ms) of this open's latest audio and video media requests. */
    private long mLastAudioLoadStartMs = -1;
    private long mLastVideoLoadStartMs = -1;
    /**
     * NEWTUBE(recovery-resume): the video whose playback a source error just stopped, and when. Its
     * reload resumes EXACTLY where it stopped: the history resume's keyframe snap (ResumeSeekSnap)
     * rewound the recovery 2-6 s, frames the user had just watched (issue #84).
     */
    @Nullable
    private String mRecoveryResumeVideoId;
    /** elapsedRealtime of this open's first audio media request, to quantify a snap's audio cost. */
    private long mAudioChunkStartedAtMs;
    /** Media start time of that request (its audio segment), to see if a snap crosses into the previous one. */
    private long mAudioChunkStartMs = C.TIME_UNSET;
    /** The first video media request of an open carries the index-derived segment start. */
    private final androidx.media3.exoplayer.analytics.AnalyticsListener mResumeListener =
            new androidx.media3.exoplayer.analytics.AnalyticsListener() {
                @Override
                public void onLoadStarted(EventTime eventTime,
                        androidx.media3.exoplayer.source.LoadEventInfo loadEventInfo,
                        androidx.media3.exoplayer.source.MediaLoadData mediaLoadData, int retryCount) {
                    if (mediaLoadData.dataType != C.DATA_TYPE_MEDIA || !isCurrentPeriod(eventTime)) {
                        return;
                    }
                    if (mediaLoadData.mediaStartTimeMs != C.TIME_UNSET) {
                        if (mediaLoadData.trackType == C.TRACK_TYPE_AUDIO) {
                            mLastAudioLoadStartMs = mediaLoadData.mediaStartTimeMs;
                        } else if (mediaLoadData.trackType == C.TRACK_TYPE_VIDEO) {
                            mLastVideoLoadStartMs = mediaLoadData.mediaStartTimeMs;
                        }
                    }
                    if (mediaLoadData.trackType == C.TRACK_TYPE_AUDIO && mAudioChunkStartedAtMs == 0) {
                        mAudioChunkStartedAtMs = android.os.SystemClock.elapsedRealtime();
                        mAudioChunkStartMs = mediaLoadData.mediaStartTimeMs;
                    } else if (mediaLoadData.trackType == C.TRACK_TYPE_VIDEO) {
                        onVideoChunkStart(mediaLoadData.mediaStartTimeMs, mediaLoadData.mediaEndTimeMs);
                    }
                }

                @Override
                public void onLoadCompleted(EventTime eventTime,
                        androidx.media3.exoplayer.source.LoadEventInfo loadEventInfo,
                        androidx.media3.exoplayer.source.MediaLoadData mediaLoadData) {
                    if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA && loadEventInfo.bytesLoaded > 0
                            && mediaLoadData.mediaStartTimeMs != C.TIME_UNSET && isCurrentPeriod(eventTime)) {
                        mMediaRequests.onServed(mediaLoadData.mediaStartTimeMs);
                    }
                }

                @Override
                public void onLoadError(EventTime eventTime,
                        androidx.media3.exoplayer.source.LoadEventInfo loadEventInfo,
                        androidx.media3.exoplayer.source.MediaLoadData mediaLoadData, java.io.IOException error,
                        boolean wasCanceled) {
                    if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA
                            && mediaLoadData.mediaStartTimeMs != C.TIME_UNSET && isCurrentPeriod(eventTime)
                            && MediaRequestLedger.isForbidden(error)) {
                        mMediaRequests.onForbidden(mediaLoadData.mediaStartTimeMs);
                    }
                }
            };

    public Media3PlayerController(Context context, PlayerEventListener eventListener) {
        mContext = context.getApplicationContext();
        mMediaSourceFactory = new Media3SourceFactory(context);
        mEventListener = eventListener;
        // NEWTUBE(viewport): the small-window cap is process-wide so it survives an engine restart
        // (release + fresh selector) while pinned. A NEW playback screen starts full size: a cap
        // left by a previous instance (PiP dismissed, mini card closed) must not carry over.
        clearSmallWindowViewport("new-session");
        // A dropped build is a legitimate outcome, but a SILENT one is indistinguishable from a
        // player that was never asked to open anything - both leave a spinner at 00:00 and no log.
        // One line per drop is what makes that difference readable in a NetPath trace.
        mOpenGeneration.setDropListener((stage, generation, currentGeneration) ->
                NetPath.log("source-build dropped stage=" + stage + " gen=" + generation
                        + " current=" + currentGeneration + " video=" + getVideoId()));
    }

    // ---------------------------------------------------------------------------------
    // Open
    // ---------------------------------------------------------------------------------

    public void openSabr(MediaItemFormatInfo formatInfo) {
        mReadinessAnswer = null; // not a gated route
        if (SabrSourcePreference.isEnabled(mContext) && SabrFormatAdapter.eligible(formatInfo)) {
            // A preferred SABR source displaced a working DASH route, so its failure is the
            // user's experiment failing and stays terminal. A fallback SABR source is the only
            // thing standing between a link-less response and "unplayable": if it fails, the
            // normal client/reload recovery must still get its turn.
            mSabrWasFallback = !SabrSourcePreference.isPreferred(mContext);
            mOpenGeneration.next(); // Also invalidate old queued source builds when this build fails.
            try {
                if (!java.util.Objects.equals(getVideoId(), formatInfo.getVideoId())) {
                    throw new IllegalArgumentException("Mismatched SABR video");
                }
                openMediaSource(mMediaSourceFactory.fromSabrFormatInfo(formatInfo), "sabr-vod");
            } catch (RuntimeException failure) {
                NetPath.log("sabr source-build stopped reason=" + failure.getClass().getSimpleName());
                if (!mSabrWasFallback && formatInfo.containsDashFormats()) {
                    mSabrDeclinedVideoId = formatInfo.getVideoId(); // the preference never costs the video
                    openDash(formatInfo);
                    return;
                }
                if (mPlayer != null) mPlayer.stop();
                mEventListener.onEngineError(ExoPlaybackException.TYPE_SOURCE, -1, sabrTerminalError());
            }
            return;
        }
        Log.e(TAG, "openSabr: SABR-only response on the media3 engine; trying the LQ url list");

        if (formatInfo.containsUrlFormats()) {
            mReadinessAnswer = formatInfo;
            openMediaSource(mMediaSourceFactory.fromUrlList(formatInfo.createUrlList(),
                    ReadinessGate.forAnswer(formatInfo)), "sabr-fallback");
        } else {
            // Feed the regular error path (ErrorFixer -> reload) instead of hanging silently.
            mEventListener.onEngineError(
                    ExoPlaybackException.TYPE_SOURCE, -1,
                    new IllegalStateException("SABR-only stream isn't supported by the media3 engine yet"));
        }
    }

    public boolean allowsAutomaticSourceRecovery() { return !mSabrSourceActive || mSabrWasFallback; }

    /**
     * NEWTUBE(readiness): how much longer the open answer's media may legitimately be held back
     * for its pre-roll ads (see ReadinessGate); 0 when it is not waiting.
     */
    public long getMediaReadinessHoldMs() {
        // NEWTUBE(wall-swap): a refused request waiting for the recovery's answer is not a stall.
        MediaRepoint.Session repoint = mRepoint;
        long swapWaitMs = repoint != null ? repoint.waitLeftMs() : 0;
        if (swapWaitMs > 0) {
            return swapWaitMs;
        }
        MediaItemFormatInfo answer = mReadinessAnswer;
        if (answer == null || !java.util.Objects.equals(answer.getVideoId(), getVideoId())) {
            return 0;
        }
        return ReadinessGate.holdLeftMs(answer);
    }

    public void openDash(MediaItemFormatInfo formatInfo) {
        // Only the opt-in experiment displaces working DASH links. The default-on fallback never
        // reaches this route: it exists for responses that have no links to displace.
        if (SabrSourcePreference.isPreferred(mContext) && SabrFormatAdapter.eligible(formatInfo)
                && !java.util.Objects.equals(formatInfo.getVideoId(), mSabrDeclinedVideoId)) {
            openSabr(formatInfo);
            return;
        }
        mReadinessAnswer = mMediaSourceFactory.playbackFormats(formatInfo);
        final MediaItemFormatInfo playbackInfo = mReadinessAnswer;
        // NEWTUBE(prepare-stash): a pre-built source for this exact video skips the XML gen+parse
        // AND the executor round-trip - prepare fires synchronously, within ~1ms of this call.
        if (!formatInfo.isLive()) {
            MediaSource stashed = takeStashedSource(formatInfo);
            if (stashed != null) {
                // Adopt exactly like a fresh build: bump the open generation first (any in-flight
                // off-main build is stale now), then the same openMediaSource path (whose
                // resetPlayerState bumps again - the off-main route also bumps twice per open).
                mOpenGeneration.next();
                openMediaSource(stashed, "dash-mpd-stash");
                return;
            }
        }

        // "dash-mpd-live" only fires on the last-resort live route (no dash/hls manifest url).
        SourceBuildTiming timing = new SourceBuildTiming();
        openMediaSourceOffMain(() -> mMediaSourceFactory.fromDashFormatInfo(playbackInfo, timing),
                formatInfo.isLive() ? "dash-mpd-live" : "dash-mpd", timing);
    }

    /**
     * NEWTUBE(prepare-stash): pre-build the DASH MediaSource for the likely next video and stash
     * it (see the stash field doc). Same factory entry point as {@link #openDash} on the same
     * executor, so cache routing / ABR wiring are identical to a normal build. Live videos are
     * skipped (their manifest must stay URL-loaded so it can refresh); an id-less info can't be
     * matched at open time. Failures leave no entry - the real open just builds normally.
     */
    public void prebuildNextSource(MediaItemFormatInfo formatInfo, boolean preloadMedia) {
        // Prebuilding a DASH source is wasted only when SABR is going to displace it anyway.
        if (SabrSourcePreference.isPreferred(mContext)) return;
        if (formatInfo == null || formatInfo.getVideoId() == null || formatInfo.isLive()) {
            return;
        }

        final String videoId = formatInfo.getVideoId();
        final PlaybackAudioFormats playbackInfo = mMediaSourceFactory.playbackFormats(formatInfo);
        final String stashKey = sourceStashKey(videoId, playbackInfo.stableVolume);
        final int generation = mOpenGeneration.current();

        if (mSourceStash.contains(stashKey, formatInfo)) {
            return; // already stashed (the minute tick fires again inside the 80s window)
        }

        SOURCE_BUILD_EXECUTOR.execute(mOpenGeneration.guard(generation, "prebuild", () -> {
            if (mSourceStash.contains(stashKey, formatInfo)) {
                return; // another queued prebuild already published this exact next video
            }
            MediaSource mediaSource;
            try {
                mediaSource = mMediaSourceFactory.fromDashFormatInfo(playbackInfo);
            } catch (Throwable e) { // never kill the build thread
                Log.e(TAG, "prebuildNextSource: build failed: " + e);
                mediaSource = null;
            }

            if (mediaSource != null) {
                final MediaSource result = mediaSource;
                mOpenGeneration.publishIfCurrent(generation, "prebuild-publish",
                        () -> mSourceStash.offerIfAbsent(stashKey, formatInfo, result));
                // Manager/player interactions belong to main. Recorded live/OTF keeps only the
                // existing XML prebuild; its normalized manifest must not start speculative loads.
                // MEETUBE(shorts): media itself only for a swiped-to short (or with the debug prop);
                // ordinary autoplay keeps NewTube's source-only stash.
                if ((preloadMedia || Media3PlayerInitializer.preloadEveryNextMedia())
                        && !formatInfo.isLiveContent() && !formatInfo.isUnplayable()) {
                    // NEWTUBE(readiness): an answer that announced pre-roll ads may have its media
                    // held back until its ready time; the sample preload starts then, rather than
                    // spending its load deadline asleep in the gate.
                    long untilReadyMs = ReadinessGate.untilReadyMs(formatInfo);
                    if (untilReadyMs > 0) {
                        NetPath.log("next-preload defer video=" + videoId + " ms=" + untilReadyMs
                                + " reason=readiness");
                    }
                    mMainHandler.postDelayed(mOpenGeneration.guard(generation, "preload-deliver", () -> {
                        if (!mSourceStash.containsSource(result)) {
                            return;
                        }
                        if (mNextPreloader != null) {
                            mNextPreloader.offer(videoId, result);
                        }
                    }), untilReadyMs);
                }
            }
        }));
    }

    /** MEETUBE(shorts peek): the main player's track settings (quality preset, viewport), or null before it is built. */
    @Nullable
    public DefaultTrackSelector.Parameters trackParameters() {
        return mTrackSelector != null ? mTrackSelector.getParameters() : null;
    }

    /**
     * MEETUBE(shorts peek): a fresh DASH source for {@code formatInfo}, built on the prebuild
     * executor like {@link #prebuildNextSource}, handed to {@code onMain} on main (null when SABR
     * would play it instead, or the build failed). Not stashed: the caller owns it.
     */
    public void buildSourceAsync(MediaItemFormatInfo formatInfo, java.util.function.Consumer<MediaSource> onMain) {
        if (SabrSourcePreference.isPreferred(mContext) || formatInfo.isLive()) {
            onMain.accept(null);
            return;
        }
        SOURCE_BUILD_EXECUTOR.execute(() -> {
            MediaSource source;
            try {
                source = mMediaSourceFactory.fromDashFormatInfo(formatInfo);
            } catch (Throwable e) { // never kill the build thread
                Log.e(TAG, "buildSourceAsync: build failed: " + e);
                source = null;
            }
            MediaSource result = source;
            mMainHandler.post(() -> onMain.accept(result));
        });
    }

    /**
     * Consume only a source built from the same format answer: a fresh answer for the same video
     * (after a network switch) can carry other URLs and tracks. Logs the NetPath consult line only
     * when an entry exists - at most one {@code prepare-stash hit|miss} line per open.
     */
    @Nullable
    private MediaSource takeStashedSource(MediaItemFormatInfo formatInfo) {
        String videoId = formatInfo.getVideoId();
        MediaSource stashed = null;

        synchronized (mSourceStash) {
            if (!mSourceStash.hasSource()) {
                return null; // nothing stashed -> no consult line
            }
            stashed = mSourceStash.take(sourceStashKey(videoId,
                    AudioPreferences.isStableVolumeEnabled(mContext)), formatInfo);
            // A different video is cleared by resetPlayerState. A replaced answer drops here.
        }

        if (stashed != null && mNextPreloader != null) {
            stashed = mNextPreloader.take(videoId, stashed);
        }
        NetPath.log("prepare-stash " + (stashed != null ? "hit " : "miss ") + videoId);
        return stashed;
    }

    private void discardPreparedStash(MediaSource source) {
        mSourceStash.discard(source);
    }

    private void clearStashedSource() {
        mSourceStash.clear();
    }

    /** MEETUBE(issue #177): a preload made under the old audio setting cannot serve the next open. */
    private static String sourceStashKey(@Nullable String videoId, boolean stableVolume) {
        return videoId != null ? videoId + ":stable=" + stableVolume : null;
    }

    /**
     * Stash invalidation for {@link #resetPlayerState()}. Every open runs reset - and the
     * loading pipeline ({@code VideoLoaderController.loadVideo}) runs it BEFORE the format info
     * even arrives, i.e. before {@link #openDash} could consume the entry. An unconditional clear
     * there would wipe the pre-built next-source at the very start of the auto-advance it was
     * built for (the same self-eviction that made the first negative-cache cut inert). So: since
     * {@code loadVideo} calls {@code setVideo(item)} right before reset, the target of the
     * current open is known - keep the entry ONLY if it matches, drop anything else (manual tap
     * on a different video, engine restarts, ...). The matching entry that then goes unused
     * (e.g. the open dispatch picks another route) is consumed-or-dropped by the openMediaSource
     * reset of that same open or the next one's mismatch drop.
     */
    private void dropMismatchedStash() {
        mSourceStash.dropExcept(sourceStashKey(getVideoId(), AudioPreferences.isStableVolumeEnabled(mContext)));
    }

    public void openDash(InputStream dashManifest) {
        mReadinessAnswer = null;
        openMediaSource(mMediaSourceFactory.fromDashManifest(dashManifest), "dash-mpd");
    }

    public void openDashUrl(String dashManifestUrl) {
        mReadinessAnswer = null;
        openMediaSource(mMediaSourceFactory.fromDashManifestUrl(dashManifestUrl), "dash-url");
    }

    public void openHlsUrl(String hlsPlaylistUrl) {
        mReadinessAnswer = null;
        openMediaSource(mMediaSourceFactory.fromHlsPlaylist(hlsPlaylistUrl), "hls");
    }

    public void openUrlList(List<String> urlList) {
        mReadinessAnswer = null;
        if (urlList != null && urlList.size() == 1 && com.newtube.mobile.downloads.PartialPlay.is(urlList.get(0))) {
            // MEETUBE(issue #619): what an unfinished download already has
            openMediaSource(com.newtube.mobile.downloads.PartialPlay.source(mContext, urlList.get(0)), "progressive");
            return;
        }
        if (urlList != null && urlList.size() == 1 && com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicAddons.is(urlList.get(0))) {
            // MEETUNE(add-ons): a song only an add-on has
            openMediaSource(com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicAddons.source(mContext, urlList.get(0)), "progressive");
            return;
        }
        // MEETUBE(subtitles): a downloaded video's saved track rides along, shown from the start.
        java.io.File subtitle = urlList != null && urlList.size() == 1 && !urlList.get(0).startsWith("http")
                ? com.newtube.mobile.downloads.DownloadSubtitles.find(mContext, getVideoId()) : null;
        if (subtitle != null) {
            String language = com.newtube.mobile.downloads.DownloadSubtitles.languageOf(subtitle);
            openMediaSource(mMediaSourceFactory.fromLocalWithSubtitles(urlList.get(0), subtitle, language), "progressive");
            if (mTrackSelector != null) {
                mTrackSelector.setParameters(mTrackSelector.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setPreferredTextLanguage(language));
            }
            return;
        }
        openMediaSource(mMediaSourceFactory.fromUrlList(urlList), "progressive");
    }

    /**
     * NEWTUBE(delivery): a VOD answer with no usable adaptive formats, over its HLS manifest
     * (VodDelivery), behind the answer's readiness gate like generated DASH.
     */
    public void openHlsVod(MediaItemFormatInfo formatInfo) {
        mReadinessAnswer = formatInfo;
        openMediaSource(mMediaSourceFactory.fromHlsPlaylist(formatInfo.getHlsManifestUrl(),
                ReadinessGate.forAnswer(formatInfo)), "hls-vod");
    }

    /** NEWTUBE(readiness): the answer's progressive formats, behind its readiness gate. */
    public void openProgressive(MediaItemFormatInfo formatInfo) {
        mReadinessAnswer = formatInfo;
        openMediaSource(mMediaSourceFactory.fromUrlList(formatInfo.createUrlList(),
                ReadinessGate.forAnswer(formatInfo)), "progressive");
    }

    public void openMerged(MediaItemFormatInfo formatInfo, String hlsPlaylistUrl) {
        mReadinessAnswer = mMediaSourceFactory.playbackFormats(formatInfo); // its DASH half is gated
        final MediaItemFormatInfo playbackInfo = mReadinessAnswer;
        openMediaSourceOffMain(() -> mMediaSourceFactory.fromMerged(playbackInfo, hlsPlaylistUrl), "dash-mpd+hls",
                new SourceBuildTiming());
    }

    public void openMerged(InputStream dashManifest, String hlsPlaylistUrl) {
        mReadinessAnswer = null;
        openMediaSource(mMediaSourceFactory.fromMerged(dashManifest, hlsPlaylistUrl), "dash-mpd+hls");
    }

    /**
     * NEWTUBE(open-latency): build the MediaSource (MPD XML generation + parse, 50-160ms) on the
     * background executor, then hand it to {@link #openMediaSource} back on main. The open
     * generation skips obsolete queued work before XML generation, and checks again on main so
     * an open/reset/release during the build cannot prepare over the newer video. URL-only paths
     * stay synchronous - they are already lazy (no XML work at open time).
     */
    private void openMediaSourceOffMain(Supplier<MediaSource> mediaSourceBuilder, String netPathType,
            SourceBuildTiming timing) {
        final int generation = mOpenGeneration.next();
        timing.queuedAtMs = android.os.SystemClock.elapsedRealtime();
        timing.queuedAtOpenMs = NetPath.elapsedMs();

        SOURCE_BUILD_EXECUTOR.execute(mOpenGeneration.guard(generation, () -> {
            timing.startedAtMs = android.os.SystemClock.elapsedRealtime();
            MediaSource mediaSource;
            try {
                mediaSource = mediaSourceBuilder.get();
            } catch (Throwable e) { // never kill the build thread; surface the normal error path
                Log.e(TAG, "openMediaSourceOffMain: source build failed: " + e);
                mediaSource = null;
            }
            timing.builtAtMs = android.os.SystemClock.elapsedRealtime();

            final MediaSource result = mediaSource;
            mMainHandler.post(mOpenGeneration.guard(generation, "deliver", () -> {
                long deliveredAtMs = android.os.SystemClock.elapsedRealtime();
                long deliveredAtOpenMs = NetPath.elapsedMs();
                openMediaSource(result, netPathType);
                // NEWTUBE(open-phases): info -> prepare was a flat 40-50 ms median on the Pixel
                // (release, compiled) for every open; this splits it into executor queueing, XML
                // generation, XML parse + source creation, and the main-thread hop back. Written
                // AFTER prepare() so the line itself is never on the open's critical path; its +X
                // is the delivery time, i.e. the moment prepare started.
                NetPath.log(NetPath.context() + " source-build +" + deliveredAtOpenMs
                        + " type=" + netPathType + ' ' + timing.describe(deliveredAtMs));
            }));
        }));
    }

    /** MEETUNE: where the song openMediaSource starts begins, else 0. Cleared by the resume it replaces. */
    private long mSongStartMs;
    /** YouTube Music's sound of the song that is open through StreamCloud Music sources, else null. */
    @Nullable private MediaSource mSongSource;
    /** MEETUNE: the saved position VideoStateController's resume will seek the song to (0: none). */
    private long mSongSavedMs;

    /**
     * StreamCloud Music resumes a song at its saved position, past skipped SponsorBlock segments.
     * segment it would open in (a music video's non-music intro).
     */
    private long songStartMs() {
        mSongSavedMs = 0;
        Video video = getVideo();
        if (video == null || video.isLive || video.pendingPosMs > 0 || !StreamCloudMusic.isMusic(video)) return 0;
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService.State state =
                com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService
                        .instance(mContext).getByVideoId(video.videoId);
        mSongSavedMs = state != null ? Math.max(0, state.positionMs) : 0;
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SponsorBlockController sponsor =
                com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter.instance(mContext).getController(
                        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SponsorBlockController.class);
        return sponsor != null ? sponsor.startAfterSkip(video, mSongSavedMs) : mSongSavedMs;
    }

    private void openMediaSource(@Nullable MediaSource mediaSource, String netPathType) {
        if (mPlayer == null) {
            // Nothing downstream reports this, so without a line here the open simply evaporates:
            // no prepare, no error, no NetPath milestone - just a player stuck at 00:00.
            NetPath.log("source-open skipped reason=no-engine type=" + netPathType
                    + " video=" + getVideoId());
            return;
        }

        if (mFadingOut) { // still easing the last song out: open after it
            mPendingOpen = () -> openMediaSource(mediaSource, netPathType);
            return;
        }

        if (mediaSource == null) {
            mEventListener.onEngineError(
                    ExoPlaybackException.TYPE_SOURCE, -1,
                    new IllegalStateException("Can't build a media source for this video"));
            return;
        }

        resetPlayerState(); // same video-artifact fix as the legacy controller
        mSabrSourceActive = "sabr-vod".equals(netPathType);

        if (mTrackAdapter != null) {
            mTrackAdapter.onSourceChanged();
            // MEETUBE(issue #256): read per video, so a Settings change applies to the next one.
            mTrackAdapter.setPreferredAudioLanguages(AudioPreferences.preferredAudioLanguages(mContext),
                    AudioPreferences.isAutoDubAllowed(mContext));
        }
        mOnSourceChanged = true;
        mEventListener.onSourceChanged(getVideo());

        mOpenPhaseLog.onPrepare();
        mResumeSnap.onPrepare();
        mAudioChunkStartedAtMs = 0;
        mAudioChunkStartMs = C.TIME_UNSET;
        mMediaRequests.reset();
        mLastAudioLoadStartMs = -1;
        mLastVideoLoadStartMs = -1;
        armRepoint(netPathType);
        PlayerInfrastructureWarmup.onPlaybackPreparing();
        // MEETUBE(issue #435): the answer's track loudness before the first sample. The format's own
        // value only lands once the renderer reads it (posted to main), so a loud video used to start
        // at full volume for a moment, or at the previous video's gain.
        updateLoudnessGain(null);
        // MEETUNE: a song opens at its saved spot. The resume seek waits for the tracks to reach the
        // main thread, by then the song had played its first second from 0:00, so it started, cut and jumped.
        mSongStartMs = songStartMs();
        // StreamCloud Music plays from the listener's add-on when available; otherwise keep mediaSource.
        MediaSource playing = com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicAddons.over(mContext, getVideo(), mediaSource);
        mSongSource = playing != mediaSource ? mediaSource : null;
        if (mSongStartMs > 0) mPlayer.setMediaSource(playing, mSongStartMs);
        else mPlayer.setMediaSource(playing);
        mPlayer.prepare();
        sendFirstFrameFence();
        if (mNextPreloader != null) {
            mNextPreloader.onSourceOpened(mediaSource);
        }
        mLastPrepareMs = System.currentTimeMillis();
        mFocusGraceUsed = false;

        NetPath.logPrepare(getVideoId(), netPathType); // NetPath milestone 3: source prepared
    }

    // ---------------------------------------------------------------------------------
    // NEWTUBE(wall-swap) and NEWTUBE(recovery-resume)
    // ---------------------------------------------------------------------------------

    /** Arms the open just prepared when it is the watched video's generated-DASH VOD source. */
    private void armRepoint(String netPathType) {
        disarmRepoint();
        boolean dash = "dash-mpd".equals(netPathType) || "dash-mpd-stash".equals(netPathType)
                || "dash-mpd+hls".equals(netPathType);
        MediaItemFormatInfo answer = mReadinessAnswer;
        if (!dash || answer == null || (getVideo() != null && getVideo().isLive)) {
            return;
        }
        mRepoint = MediaRepoint.arm(getVideoId(), answer, this::onSwapNeeded);
    }

    private void disarmRepoint() {
        MediaRepoint.Session session = mRepoint;
        mRepoint = null;
        MediaRepoint.disarm(session);
    }

    /** A loader thread: an armed open's request was refused past what it played. */
    private void onSwapNeeded(MediaRepoint.Session session, Uri refused) {
        String mime = refused.isHierarchical() ? refused.getQueryParameter("mime") : null;
        final boolean audio = mime != null && mime.startsWith("audio");
        final String itag = MediaRepoint.itagOf(refused);
        mMainHandler.post(() -> {
            if (mRepoint != session || mPlayer == null) {
                session.fail();
                return;
            }
            // The refused request's stream start, for the wall's signature: its load-started event
            // was queued on this looper before the request went out, so it has been read by now.
            long forbiddenStartMs = audio ? mLastAudioLoadStartMs : mLastVideoLoadStartMs;
            mMediaRequests.onForbidden(forbiddenStartMs);
            NetPath.log(NetPath.context() + " wall-swap request video=" + session.videoId
                    + " itag=" + itag + " track=" + (audio ? "audio" : "video")
                    + " forbiddenStartMs=" + forbiddenStartMs + " pos=" + mPlayer.getCurrentPosition()
                    + " bufferedMs=" + (mPlayer.getBufferedPosition() - mPlayer.getCurrentPosition())
                    + " swap=" + session.swaps() + "/" + MediaRepoint.MAX_SWAPS);
            mEventListener.onMediaRefusedAhead();
        });
    }

    /**
     * NEWTUBE(wall-swap): the recovery walk's answer for the waiting open. The refused requests,
     * and every later one, go to its URLs for the same files.
     */
    public boolean repointMedia(MediaItemFormatInfo formatInfo) {
        MediaRepoint.Session session = mRepoint;
        if (session == null || !session.isPending() || formatInfo == null
                || formatInfo.isUnplayable() || formatInfo.isLive()
                || !session.videoId.equals(formatInfo.getVideoId())) {
            return false;
        }
        // MEETUBE(issue #177): recovery keeps this open's audio policy even if Settings changed.
        boolean stableVolume = mReadinessAnswer instanceof PlaybackAudioFormats
                && ((PlaybackAudioFormats) mReadinessAnswer).stableVolume;
        MediaItemFormatInfo playbackInfo = PlaybackAudioFormats.select(formatInfo, stableVolume);
        java.util.Map<String, String> answer = MediaRepoint.keyedUrls(playbackInfo);
        java.util.Map<String, String> targets = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, String> entry : answer.entrySet()) {
            if (session.keys.contains(entry.getKey())) {
                targets.put(entry.getKey(), entry.getValue());
            }
        }
        java.util.Set<String> refused = session.refusedKeys();
        boolean landed = session.land(targets, ReadinessGate.forAnswer(formatInfo));
        NetPath.log(NetPath.context() + " wall-swap " + (landed ? "landed" : "mismatch")
                + " video=" + session.videoId + " files=" + targets.size() + "/" + session.keys.size()
                + " refusedFiles=" + refused.size()
                + " missing=" + (refused.size() - countContained(refused, targets.keySet()))
                + " untilReadyMs=" + ReadinessGate.untilReadyMs(formatInfo));
        if (!landed && com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG) {
            // Keys are (id, itag, lmt, xtags): no signature, no ip, no expiry.
            NetPath.log(NetPath.context() + " wall-swap keys open=" + session.keys + " answer=" + answer.keySet());
        }
        if (landed) {
            mReadinessAnswer = playbackInfo;
            // The wall's evidence is per answer: what the old one served says nothing about this one.
            mMediaRequests.reset();
        }
        return landed;
    }

    private static int countContained(java.util.Set<String> keys, java.util.Set<String> in) {
        int n = 0;
        for (String key : keys) {
            if (in.contains(key)) {
                n++;
            }
        }
        return n;
    }

    /** NEWTUBE(wall-swap): a refused request of the watched open waits for an answer. */
    public boolean isRepointPending() {
        MediaRepoint.Session session = mRepoint;
        return session != null && session.isPending();
    }

    /** NEWTUBE(wall-swap): no answer for the waiting open: its refusal surfaces as before. */
    public void cancelRepoint() {
        MediaRepoint.Session session = mRepoint;
        if (session != null && session.isPending()) {
            NetPath.log(NetPath.context() + " wall-swap cancelled video=" + session.videoId);
            session.fail();
        }
    }

    private void noteRecoveryResume() {
        Video video = getVideo();
        if (mPlayer == null || video == null || video.isLive || mPlayer.isCurrentMediaItemLive()
                || mPlayer.getCurrentPosition() <= 0) {
            return;
        }
        mRecoveryResumeVideoId = video.videoId;
    }

    /**
     * Consumes the recovery mark: whether this resume is the reload of a source error. The mark
     * lives until the next resume, however long the outage kept the reload away (the retry
     * schedule runs minutes); a resume of another video drops it.
     */
    private boolean isRecoveryResume() {
        String videoId = mRecoveryResumeVideoId;
        mRecoveryResumeVideoId = null;
        return recoveryResumeExactEnabled() && videoId != null && videoId.equals(getVideoId());
    }

    /** Always on in release; debug/benchmark builds can A/B it with {@code debug.arc.recovery_exact=0}. */
    static boolean recoveryResumeExactEnabled() {
        return !((com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                || com.liskovsoft.smartyoutubetv2.tv.BuildConfig.BENCHMARK)
                && "0".equals(DebugMediaShaper.prop("debug.arc.recovery_exact")));
    }

    // ---------------------------------------------------------------------------------
    // Transport
    // ---------------------------------------------------------------------------------

    public long getPositionMs() {
        if (mPlayer == null) {
            return -1;
        }

        return mPlayer.getCurrentPosition();
    }

    /** NEWTUBE(wall-memory): this open's media requests (see PlayerEngine.getForbiddenMediaStartMs). */
    public MediaRequestLedger getMediaRequests() {
        return mMediaRequests;
    }

    public void setPositionMs(long positionMs) {
        if (mPlayer == null || positionMs < 0) {
            return;
        }
        // Scrubs, SponsorBlock/chapter skips, share-link timestamps, live-edge jumps: exact (within
        // the player-wide tolerance) and never replaced by a pending resume snap.
        mResumeSnap.onOtherSeek();
        seekTo(positionMs);
    }

    private void seekTo(long positionMs) {
        if (mNextPreloader != null) {
            mNextPreloader.onSeek();
        }
        // A pending seek before the timeline is known is accepted; once duration is known,
        // clamp tiny overflows instead of dropping the jump (same fix as the legacy controller).
        long durationMs = getDurationMs();
        mPlayer.seekTo(durationMs >= 0 ? Math.min(positionMs, durationMs) : positionMs);
    }

    /**
     * NEWTUBE(resume-seek): the automatic history ("continue watching") position of an open - see
     * {@link ResumeSeekSnap}. Lands on the keyframe at or before {@code positionMs} (at most 10 s
     * earlier, in practice the start of its ~5 s segment), like YouTube's own resume, instead of
     * decoding every frame from that keyframe up to the exact millisecond before the first one
     * shows. Live streams and positions at the very end stay exact.
     */
    public void seekToResumePosition(long positionMs) {
        if (mPlayer == null || positionMs < 0) {
            return;
        }
        if (mSongStartMs > 0 && positionMs == mSongSavedMs) { // MEETUNE: the song already opened there (or past its intro)
            mSongStartMs = 0;
            return;
        }
        boolean live = mPlayer.isCurrentMediaItemLive()
                || (getVideo() != null && getVideo().isLive);
        if (isRecoveryResume()) {
            // NEWTUBE(recovery-resume): the reload after a source error goes back to exactly where
            // the picture stopped; a keyframe snap would replay seconds the user just watched.
            NetPath.log(NetPath.context() + " resume-seek exact reason=recovery target=" + positionMs);
            ownSeek(positionMs, androidx.media3.exoplayer.SeekParameters.EXACT);
            return;
        }
        if (!resumeSnapEnabled() || !mResumeSnap.onResumeRequest(positionMs, getDurationMs(), live)) {
            seekTo(positionMs); // the pre-snap behavior: player-wide seek parameters
            return;
        }
        // cacheMB: how full the 512 MB LRU media cache is when a resume starts - the resume's
        // READY wait is only explained by a cache miss if its range was evicted or never stored.
        androidx.media3.datasource.cache.Cache cache = Media3PlayerCache.get(mContext);
        NetPath.log(NetPath.context() + " resume-seek target=" + positionMs + " armed cacheMB="
                + (cache != null ? cache.getCacheSpace() / (1024 * 1024) : -1));
        // Exact: makes media3 request the segment that contains the target; the snap decision
        // follows when that request starts (onVideoChunkStart).
        ownSeek(positionMs, androidx.media3.exoplayer.SeekParameters.EXACT);
    }

    private void onVideoChunkStart(long chunkStartMs, long chunkEndMs) {
        if (mPlayer == null || !mResumeSnap.isArmed()) {
            return;
        }
        long target = mResumeSnap.armedTargetMs();
        long audioInFlightMs = mAudioChunkStartedAtMs == 0 ? -1
                : android.os.SystemClock.elapsedRealtime() - mAudioChunkStartedAtMs;
        int decision = mResumeSnap.onVideoChunkStart(chunkStartMs, chunkEndMs,
                mPlayer.getCurrentPosition(), audioInFlightMs);
        switch (decision) {
            case ResumeSeekSnap.SNAP:
                // audioInFlightMs quantifies the one cost of the snap: a started audio request is
                // restarted at the snapped position (-1 = not started yet: nothing to restart).
                NetPath.log(NetPath.context() + " resume-seek snap target=" + target
                        + " segmentStart=" + chunkStartMs + " audioInFlightMs=" + audioInFlightMs
                        + audioChunkTag(chunkStartMs));
                ownSeek(target, RESUME_SNAP_PARAMETERS);
                break;
            case ResumeSeekSnap.SKIP_NEAR:
            case ResumeSeekSnap.SKIP_FAR:
            case ResumeSeekSnap.SKIP_AUDIO:
                NetPath.log(NetPath.context() + " resume-seek skipped target=" + target
                        + " segmentStart=" + chunkStartMs + " audioInFlightMs=" + audioInFlightMs
                        + audioChunkTag(chunkStartMs)
                        + " reason=" + (decision == ResumeSeekSnap.SKIP_NEAR ? "near"
                                : decision == ResumeSeekSnap.SKIP_FAR ? "far" : "audio-busy"));
                break;
            case ResumeSeekSnap.DROPPED_MOVED:
                NetPath.log(NetPath.context() + " resume-seek dropped reason=moved pos="
                        + mPlayer.getCurrentPosition());
                break;
            default:
                break;
        }
    }

    /**
     * Whether a snap to {@code snappedMs} leaves the audio segment the first audio request asked
     * for ({@code crossesAudioChunk=y}: that request is cancelled and the previous 10 s segment is
     * loaded instead). Known only once the audio request has started.
     */
    private String audioChunkTag(long snappedMs) {
        if (mAudioChunkStartMs == C.TIME_UNSET) {
            return "";
        }
        return " audioChunkStart=" + mAudioChunkStartMs
                + " crossesAudioChunk=" + (snappedMs < mAudioChunkStartMs ? "y" : "n");
    }

    /**
     * A seek of the resume machinery: recorded as ours (its SEEK discontinuity must not cancel the
     * snap), issued with {@code parameters} for this one seek; the previous (player-wide)
     * parameters are restored right after. setSeekParameters and seekTo reach the playback thread
     * in order, so only this seek resolves with {@code parameters}.
     */
    private void ownSeek(long positionMs, androidx.media3.exoplayer.SeekParameters parameters) {
        androidx.media3.exoplayer.SeekParameters previous = mPlayer.getSeekParameters();
        mPlayer.setSeekParameters(parameters);
        long durationMs = getDurationMs();
        mResumeSnap.noteOwnSeek(durationMs >= 0 ? Math.min(positionMs, durationMs) : positionMs);
        seekTo(positionMs);
        mPlayer.setSeekParameters(previous);
    }

    /** Always on in release; debug/benchmark builds can A/B it with {@code debug.arc.resume_snap=0}. */
    static boolean resumeSnapEnabled() {
        return !((com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                || com.liskovsoft.smartyoutubetv2.tv.BuildConfig.BENCHMARK)
                && "0".equals(DebugMediaShaper.prop("debug.arc.resume_snap")));
    }

    /** Events of an earlier source/period (queued across a new open) must not drive this open's snap. */
    private boolean isCurrentPeriod(androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime eventTime) {
        if (mPlayer == null || eventTime.mediaPeriodId == null) {
            return false;
        }
        androidx.media3.common.Timeline timeline = mPlayer.getCurrentTimeline();
        int periodIndex = mPlayer.getCurrentPeriodIndex();
        if (timeline.isEmpty() || periodIndex < 0 || periodIndex >= timeline.getPeriodCount()) {
            return false;
        }
        return eventTime.mediaPeriodId.periodUid.equals(timeline.getUidOfPeriod(periodIndex));
    }

    /**
     * NEWTUBE(resume-seek): the position history and resume should store - the real playback
     * position, except that it never reports earlier than a snapped-over resume target the user
     * has not watched back to yet (open and leave at once must not lose that segment of progress).
     */
    public long getHistoryPositionMs() {
        return mResumeSnap.historyPositionMs(getPositionMs());
    }

    private void reportResumeSnap(long snappedMs, boolean adjusted) {
        long target = mResumeSnap.awaitingTargetMs();
        if (target == C.TIME_UNSET) {
            return;
        }
        mResumeSnap.onReported();
        NetPath.log(NetPath.context() + " resume-seek target=" + target + " snapped=" + snappedMs
                + " earlyMs=" + (target - snappedMs) + " adjusted=" + (adjusted ? "y" : "n")
                + " mode=previous-sync");
    }

    public long getDurationMs() {
        if (mPlayer == null) {
            return -1;
        }

        long duration = mPlayer.getDuration();
        return duration != C.TIME_UNSET ? duration : -1;
    }

    /**
     * MEETUBE(live seek bar): where a live stream's playing target is right now, in the window's own
     * time, or -1. The window's duration grows only at each manifest refresh (5 s), so a seek bar
     * measured against it crept forward and snapped back every refresh; the clock moves on between.
     */
    public long getLiveEdgeMs() {
        if (mPlayer == null || !mPlayer.isCurrentMediaItemLive()) return -1;
        androidx.media3.common.Timeline timeline = mPlayer.getCurrentTimeline();
        if (timeline.isEmpty()) return -1;
        androidx.media3.common.Timeline.Window window =
                timeline.getWindow(mPlayer.getCurrentMediaItemIndex(), new androidx.media3.common.Timeline.Window());
        if (window.windowStartTimeMs == C.TIME_UNSET || window.elapsedRealtimeEpochOffsetMs == C.TIME_UNSET) return -1;
        long target = window.liveConfiguration != null && window.liveConfiguration.targetOffsetMs != C.TIME_UNSET
                ? window.liveConfiguration.targetOffsetMs : 0;
        return window.getCurrentUnixTimeMs() - window.windowStartTimeMs - target;
    }

    public void setPlayWhenReady(boolean play) {
        if (mPlayer == null) {
            return;
        }
        if (!play) mPauseBy = pauseCaller();
        // MEETUNE(smooth switch): with smooth song changes on, a pause eases out and a play eases in.
        boolean smooth = !mExternalFade && !mFadingOut && StreamCloudMusic.isMusic(getVideo()) && StreamCloudMusic.smoothSwitch(mContext);
        if (play && mFadingPause) {
            mFadingPause = false; // changed its mind mid-fade: rise again from where it is
            ramp(true, PLAY_IN_MS, null);
            return;
        }
        if (!play && smooth && mPlayer.isPlaying()) {
            if (mFadingPause) return;
            mFadingPause = true;
            mFadeInArmed = false;
            ramp(false, PAUSE_OUT_MS, () -> {
                mFadingPause = false;
                if (mPlayer != null) mPlayer.setPlayWhenReady(false);
                armFadeIn(PLAY_IN_MS);
            });
            return;
        }
        if (play && smooth && !mPlayer.isPlaying() && mSwitchFade == null && !mFadeInArmed) {
            applyFadeGain(0f); // paused some other way (focus, a headset): still ease back in
            armFadeIn(PLAY_IN_MS);
        }
        mPlayer.setPlayWhenReady(play);
    }

    /** The service's notification, lock screen and headset pause go through the same fade. */
    public static void pause(Player player) {
        Media3PlayerController c = sCurrent;
        if (c != null && c.mPlayer == player) c.setPlayWhenReady(false);
        else player.setPlayWhenReady(false);
    }

    public boolean getPlayWhenReady() {
        return mPlayer != null && mPlayer.getPlayWhenReady() && !mFadingPause;
    }

    /** MEETUNE: the audio track playing now, for the music player's format line. */
    @androidx.annotation.Nullable
    public androidx.media3.common.Format getPlayingAudioFormat() {
        return mPlayer != null ? mPlayer.getAudioFormat() : null;
    }

    public boolean isPlaying() {
        if (mPlayer == null) {
            return false;
        }

        return mPlayer.getPlaybackState() == Player.STATE_READY && mPlayer.getPlayWhenReady();
    }

    public boolean isLoading() {
        return mPlayer != null && mPlayer.isLoading();
    }

    public boolean containsMedia() {
        // Must be media-item based, NOT playback-state based: a fatal player error puts ExoPlayer
        // in STATE_IDLE BEFORE onPlayerError is dispatched, and VideoStateController's error-path
        // position save is guarded by containsMedia(). With the state-based check every
        // error-reload resumed from a stale persisted position (observed on-device: a 403 loop
        // replaying the same 41s forever because the death position was never saved).
        return mPlayer != null && mPlayer.getMediaItemCount() > 0;
    }

    public void resetPlayerState() {
        // Any in-flight off-main source build is now stale (a new open resets first, and
        // openMediaSource itself resets) - drop it instead of letting it prepare later.
        mOpenGeneration.invalidate(this::dropMismatchedStash);
        if (mNextPreloader != null) {
            mNextPreloader.onReset(getVideoId());
        }
        mFirstFrameLogged = false; // new open = a fresh NetPath first-frame milestone
        mResumeSnap.onPrepare();
        disarmRepoint();
        mPendingOpen = null;

        boolean smooth = !mExternalFade && StreamCloudMusic.isMusic(getVideo()) && StreamCloudMusic.smoothSwitch(mContext);
        if (mFadingOut) {
            return; // already easing out; it stops the player when done
        }
        stopSwitchFade();
        if (smooth && containsMedia() && mPlayer.isPlaying() && mFadeGain > 0.01f) {
            fadeOutThenStop();
            return;
        }
        if (containsMedia()) {
            mPlayer.stop();
            mPlayer.clearMediaItems();
        }
        if (smooth) {
            applyFadeGain(0f);
            armFadeIn(SWITCH_IN_MS);
        } else if (!mExternalFade) {
            applyFadeGain(1f);
        }
    }

    private void fadeOutThenStop() {
        mFadingOut = true;
        ramp(false, SWITCH_OUT_MS, () -> {
            mFadingOut = false;
            if (mPlayer != null) {
                mPlayer.stop();
                mPlayer.clearMediaItems();
            }
            armFadeIn(SWITCH_IN_MS);
            StreamCloudMusic.smoothSwitchHint(mContext);
            Runnable open = mPendingOpen;
            mPendingOpen = null;
            if (open != null) open.run();
        });
    }

    private void armFadeIn(long ms) {
        mFadeInArmed = true;
        mFadeInMs = ms;
    }

    /**
     * Eases {@link #mFadeGain} to full (in) or to silence (out), then runs {@code done}. The level moves
     * evenly in dB, which the ear hears as an even fade; an even amplitude curve stays loud until its
     * last moment and sounds like a cut. A ramp from part way takes the matching part of {@code ms}.
     */
    private void ramp(boolean in, long ms, @Nullable Runnable done) {
        if (mSwitchFade != null) mMainHandler.removeCallbacks(mSwitchFade);
        float fromDb = mFadeGain > 0.01f ? 20f * (float) Math.log10(mFadeGain) : FADE_FLOOR_DB;
        float toDb = in ? 0f : FADE_FLOOR_DB;
        long span = Math.max(1, (long) (ms * (toDb - fromDb) / (in ? -FADE_FLOOR_DB : FADE_FLOOR_DB)));
        long start = android.os.SystemClock.uptimeMillis();
        mSwitchFade = new Runnable() {
            @Override
            public void run() {
                float t = Math.min(1f, (android.os.SystemClock.uptimeMillis() - start) / (float) span);
                applyFadeGain(t >= 1f && !in ? 0f : (float) Math.pow(10, (fromDb + (toDb - fromDb) * t) / 20));
                if (t < 1f) {
                    mMainHandler.postDelayed(this, 16);
                    return;
                }
                mSwitchFade = null;
                if (done != null) done.run();
            }
        };
        mMainHandler.post(mSwitchFade);
    }

    private void stopSwitchFade() {
        if (mSwitchFade != null) {
            mMainHandler.removeCallbacks(mSwitchFade);
            mSwitchFade = null;
        }
        mFadeInArmed = false;
        mFadingOut = false;
        mFadingPause = false;
    }

    // ---------------------------------------------------------------------------------
    // Wiring
    // ---------------------------------------------------------------------------------

    public void setPlayer(ExoPlayer player) {
        mPlayer = player;
        sCurrent = this;
        mKeepCodecSuspended = false; // a new player starts with its builder's foreground mode
        mUserVolume = com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoStateController
                .fullVolume(mContext); // a new player starts at full volume
        mLoudnessGain = 1f;
        player.addListener(this);
        player.addAnalyticsListener(mOpenPhaseLog);
        player.addAnalyticsListener(mResumeListener);
        player.addAnalyticsListener(mFirstFrameListener);
        player.addAnalyticsListener(mLoudnessListener);
        // MEETUBE(issue #177): the main session owns its effects; preloading has no effects owner.
        if (mAudioEffects != null) {
            mAudioEffects.release();
        }
        mAudioEffects = new AudioEffects(mContext);
        mAudioEffects.attach(player.getAudioSessionId());
    }

    public void setTrackSelector(DefaultTrackSelector trackSelector) {
        mTrackSelector = trackSelector;
        mTrackAdapter = new Media3TrackAdapter(trackSelector);
        Media3TrackAdapter.loadForceQuality(mContext);
        Media3TrackAdapter.captionLanguage(mContext); // #596: loads the preference the selection reads
        VideoCodec.get(mContext); // issue #501: loads the preference the selection reads
        mTrackAdapter.setPreferOriginalAudio(true); // NEWTUBE(mobile): match the legacy default
        applyPersistedFormats();
    }

    /** The initializer's shared builder guarantees preload/foreground looper and allocator parity. */
    public void attachPreloader(@Nullable DefaultPreloadManager.Builder builder,
            @Nullable DefaultTrackSelector preloadTrackSelector) {
        if (mNextPreloader != null) {
            mNextPreloader.release();
        }
        boolean enabled = builder != null && preloadTrackSelector != null;
        NetPath.log("next-preload enabled=" + (enabled ? "y" : "n"));
        if (!enabled) {
            mNextPreloader = null;
            return;
        }
        mNextPreloader = new Media3NextPreloader(builder, mTrackSelector, preloadTrackSelector,
                () -> mPlayer, this::discardPreparedStash);
    }

    /** Seed the adapter with the persisted picks (legacy applyShield720pFix analog). */
    private void applyPersistedFormats() {
        com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData playerData =
                com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(mContext);
        // NEWTUBE(quality-pin): the per-session video override (an explicit rung picked while the
        // Auto default is persisted) must survive an engine restart (error fix, settings change),
        // exactly as VideoStateController.restoreVideoFormat restores temp first on a new source.
        FormatItem tempVideo = playerData.getTempVideoFormat();
        selectFormat(tempVideo != null ? tempVideo : playerData.getFormat(FormatItem.TYPE_VIDEO));
        selectFormat(playerData.getStoredAudioPreference()); // never a stored language pick (#52)
        selectFormat(playerData.getFormat(FormatItem.TYPE_SUBTITLE));
    }

    public Media3SourceFactory getMediaSourceFactory() {
        return mMediaSourceFactory;
    }

    public void release() {
        disarmRepoint();
        // Also prevents a running prebuild from repopulating the stash after this cleanup.
        mOpenGeneration.invalidate(this::clearStashedSource);
        if (mNextPreloader != null) {
            mNextPreloader.release();
            mNextPreloader = null;
        }

        stopSwitchFade();
        mPendingOpen = null;
        if (mPlayer != null) {
            if (mPlayer.isPlaying()) {
                UsageStats.playing(false, StreamCloudMusic.isMusic(getVideo())); // MEETUBE(stats): listener is removed before stop
            }
            mPlayer.removeListener(this);
            mPlayer.removeAnalyticsListener(mOpenPhaseLog);
            mPlayer.removeAnalyticsListener(mResumeListener);
            mPlayer.removeAnalyticsListener(mFirstFrameListener);
            mPlayer.removeAnalyticsListener(mLoudnessListener);
            if (mAudioEffects != null) {
                mAudioEffects.release();
                mAudioEffects = null;
            }
            mPlayer.stop();
            mPlayer.clearMediaItems();
            mPlayer.clearVideoSurface();
            mPlayer.release();
            mPlayer = null;
            if (sCurrent == this) sCurrent = null;
        }
        DiscordPresence.update(mContext, this); // MEETUBE(discord): released, the card goes
        mHoldBase = null;
        mTempoTrim = 1f;
    }

    /**
     * NEWTUBE(keep-codec): the watch page entered ({@code true}) or left true background audio.
     * Media3 wants foreground mode off while the app is not in the foreground; what that mode can
     * retain here is narrow, and turning it off is not free, so only the case that matters is
     * handled:
     * <ul>
     *   <li>A player with media (READY/BUFFERING/ENDED): the background-audio track disable makes
     *       media3 reselect tracks, and {@code ExoPlayerImplInternal.enableRenderers} resets every
     *       renderer the new selection leaves disabled - the video decoder is released there,
     *       foreground mode or not. Nothing to do; above all, no blocking call next to live
     *       audio.</li>
     *   <li>An IDLE player (between an open's stop() and its prepare, or parked after an error):
     *       no reselection runs, so a decoder kept by foreground mode would stay allocated while
     *       another app may want it. Foreground mode is dropped, which resets the disabled
     *       renderers on the playback thread. {@code setForegroundMode(false)} blocks this thread
     *       for at most the player's release timeout (500 ms) and turns a timeout into a player
     *       error - harmless here because nothing is playing, and that one error is filtered in
     *       {@link #onPlayerError}.</li>
     * </ul>
     * Leaving background audio restores the mode ({@code setForegroundMode(true)} never blocks).
     * PiP and the Browse mini player show live video and never come here.
     */
    public void onBackgroundAudio(boolean background) {
        if (mPlayer == null) {
            return;
        }
        if (!background) {
            if (mKeepCodecSuspended) {
                mKeepCodecSuspended = false;
                mPlayer.setForegroundMode(true);
                NetPath.log(NetPath.context() + " codec-keep resumed");
            }
            return;
        }
        if (mKeepCodecSuspended || !Media3PlayerInitializer.keepCodecsEnabled()) {
            return;
        }
        if (mPlayer.getPlaybackState() != Player.STATE_IDLE) {
            NetPath.log(NetPath.context() + " codec-keep background state=" + mPlayer.getPlaybackState()
                    + " action=none reason=track-disable-resets-video");
            return;
        }
        mKeepCodecSuspended = true;
        long startMs = android.os.SystemClock.elapsedRealtime();
        mPlayer.setForegroundMode(false);
        NetPath.log(NetPath.context() + " codec-keep suspended state=idle blockedMs="
                + (android.os.SystemClock.elapsedRealtime() - startMs));
    }

    static boolean isKeepCodecReleaseTimeout(@Nullable PlaybackException error) {
        if (error == null || error.errorCode != PlaybackException.ERROR_CODE_TIMEOUT) {
            return false;
        }
        for (Throwable cause = error.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof androidx.media3.exoplayer.ExoTimeoutException) {
                return ((androidx.media3.exoplayer.ExoTimeoutException) cause).timeoutOperation
                        == androidx.media3.exoplayer.ExoTimeoutException.TIMEOUT_OPERATION_SET_FOREGROUND_MODE;
            }
        }
        return false;
    }

    public void setVideo(Video video) {
        mVideo = new WeakReference<>(video);
        UsageStats.updateScreen(); // MEETUNE(stats): count the player on the new side even while it loads
    }

    public Video getVideo() {
        return mVideo != null ? mVideo.get() : null;
    }

    private String getVideoId() {
        Video video = getVideo();
        return video != null ? video.videoId : null;
    }

    public void setOnVideoLoaded(Runnable onVideoLoaded) {
        mOnVideoLoaded = onVideoLoaded;
    }

    // ---------------------------------------------------------------------------------
    // Formats
    // ---------------------------------------------------------------------------------

    public List<FormatItem> getVideoFormats() {
        return mTrackAdapter != null ? mTrackAdapter.getFormats(TrackSelectorManager.RENDERER_INDEX_VIDEO) : null;
    }

    /** MEETUBE(issue #85): the video rungs the decoder reports beyond it (Media3TrackAdapter). */
    public List<FormatItem> getVideoFormatsBeyondDecoder() {
        return mTrackAdapter != null ? mTrackAdapter.getVideoFormatsBeyondDecoder() : null;
    }

    /** MEETUBE(issue #85): lets the next {@link #selectFormat} of {@code item} pin a rung beyond the decoder. */
    public void allowBeyondDecoder(FormatItem item) {
        Media3TrackAdapter.allowBeyondDecoder(item);
    }

    public List<FormatItem> getAudioFormats() {
        return mTrackAdapter != null ? mTrackAdapter.getFormats(TrackSelectorManager.RENDERER_INDEX_AUDIO) : null;
    }

    public List<FormatItem> getSubtitleFormats() {
        return mTrackAdapter != null ? mTrackAdapter.getFormats(TrackSelectorManager.RENDERER_INDEX_SUBTITLE) : null;
    }

    /** MEETUBE(issue #388): Wi-Fi <-> mobile data mid-video; on main, from MeteredNetworkMonitor. */
    static void onNetworkKindChanged() {
        Media3PlayerController current = sCurrent;
        if (current == null || current.mPlayer == null) {
            return;
        }
        com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData playerData =
                com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(current.mContext);
        // Only when the two qualities differ, and never over a pick made in the player's sheet
        // (it holds for its video) or the error fixer's rescue.
        if (playerData.getCellularVideoFormat() == null || playerData.getTempVideoFormat() != null
                || playerData.getVideoVideoFormat(current.getVideoId()) != null) {
            return;
        }
        FormatItem format = playerData.getFormat(FormatItem.TYPE_VIDEO);
        NetPath.log("quality network-change video=" + current.getVideoId() + " -> " + format);
        current.selectFormat(format);
    }

    public void selectFormat(FormatItem formatItem) {
        if (formatItem != null && mTrackAdapter != null) {
            // A subtitle pick (the settings' language lands ~1 s into each short) leaves the next
            // video's preload alone: it never loads text tracks.
            if (mNextPreloader != null && formatItem.getType() != FormatItem.TYPE_SUBTITLE) {
                mNextPreloader.cancel("format-change");
            }
            mTrackAdapter.selectFormat(formatItem);
            mEventListener.onTrackSelected(formatItem);
        }
    }

    /**
     * NEWTUBE(bg-audio): disable/enable the VIDEO track type for true background audio-only
     * playback (see {@link Media3TrackAdapter#setVideoTrackDisabled}). Routed through the adapter
     * so the track selector has a single owner for its parameters.
     */
    /** StreamCloud Music streaming quality caps songs; YouTube videos play without a cap. */
    public void setMaxAudioBitrate(int bitsPerSecond) {
        if (mTrackAdapter != null) {
            mTrackAdapter.setMaxAudioBitrate(bitsPerSecond);
        }
    }

    /** MEETUBE(issue #491): the seek bar drag loads at most this height; 0 puts the video's own pick back. */
    public void holdVideoQuality(int height) {
        if (mTrackAdapter != null) {
            mTrackAdapter.holdVideoQuality(height);
        }
    }

    public void setVideoTrackDisabled(boolean disabled) {
        if (disabled && mNextPreloader != null) {
            mNextPreloader.cancel("background-audio");
        }
        if (mTrackAdapter != null) {
            mTrackAdapter.setVideoTrackDisabled(disabled);
        }
    }

    /**
     * NEWTUBE(viewport): the video is now drawn into a small window (system PiP, the Browse mini
     * card) of {@code widthPx x heightPx} real pixels - fetch NEW chunks at the rung that window can
     * show. Not a selector-parameter change (see {@link VideoViewportCap} for why that would drop
     * the buffer and rebuffer): the track set, the stream and every buffered chunk stay, explicit
     * quality picks and the background-audio video disable are untouched. Repeated calls with a new
     * size (PiP resize) just move the cap.
     */
    public void setSmallWindowViewport(String mode, int widthPx, int heightPx) {
        VideoViewportCap.shared().set(mode, widthPx, heightPx);
    }

    /**
     * Same, sized from the window's configuration (PiP entry/resize): real pixels from its
     * {@code screen*Dp} and the system density (the application context's, which the activity's
     * UI scale override doesn't touch).
     */
    public void setSmallWindowViewport(String mode, @Nullable android.content.res.Configuration windowConfig) {
        int[] pixels = VideoViewportCap.windowPixels(windowConfig,
                mContext.getResources().getConfiguration().densityDpi);
        if (pixels == null) {
            NetPath.log("viewport " + mode + " ignored reason=no-window-size");
            return;
        }
        setSmallWindowViewport(mode, pixels[0], pixels[1]);
    }

    /** Full-size player again: lift the cap; ABR up-switches and refetches beyond 25 s natively. */
    public void clearSmallWindowViewport(String reason) {
        VideoViewportCap.shared().clear(reason);
    }

    public FormatItem getVideoFormat() {
        return mTrackAdapter != null ? mTrackAdapter.getSelectedFormat(TrackSelectorManager.RENDERER_INDEX_VIDEO) : null;
    }

    /**
     * MEETUBE(issue #35): the HDR setting, on a screen that can show HDR, puts YouTube's HDR streams
     * in the manifest (YouTubeMPDBuilder). Applies from the next video opened.
     */
    public static void applyHdrSetting(android.content.Context context) {
        com.liskovsoft.youtubeapi.formatbuilders.mpdbuilder.YouTubeMPDBuilder.setHdrEnabled(
                com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData.instance(context).isHdrEnabled()
                        && isHdrDisplay(context));
    }

    /**
     * MEETUBE(issue #618): a TV box's screen is HDR only while its TV is on and in an HDR mode, so one check at
     * start left HDR out for the whole run when the app started before the TV. Checked again on every display change.
     */
    public static void watchHdrDisplay(android.content.Context context) {
        applyHdrSetting(context);
        android.hardware.display.DisplayManager displays = (android.hardware.display.DisplayManager)
                context.getSystemService(android.content.Context.DISPLAY_SERVICE);
        if (displays == null) {
            return;
        }
        displays.registerDisplayListener(new android.hardware.display.DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int displayId) {}
            @Override public void onDisplayRemoved(int displayId) {}
            @Override public void onDisplayChanged(int displayId) {
                if (displayId == android.view.Display.DEFAULT_DISPLAY) {
                    applyHdrSetting(context);
                }
            }
        }, new android.os.Handler(android.os.Looper.getMainLooper()));
    }

    public static boolean isHdrDisplay(android.content.Context context) {
        android.hardware.display.DisplayManager displays = (android.hardware.display.DisplayManager)
                context.getSystemService(android.content.Context.DISPLAY_SERVICE);
        android.view.Display display = displays != null ? displays.getDisplay(android.view.Display.DEFAULT_DISPLAY) : null;
        return android.os.Build.VERSION.SDK_INT >= 26 && display != null && display.isHdr();
    }

    /**
     * The video stream on screen right now. In Auto {@link #getVideoFormat()} is the Auto ceiling
     * (a preset such as 1080p60), not a stream, so it can't say what is playing (issue #8).
     */
    @Nullable
    public FormatItem getPlayingVideoFormat() {
        Format format = mPlayer != null ? mPlayer.getVideoFormat() : null;
        return format != null ? com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.ExoFormatItem.from(
                Media3FormatConverter.toMediaTrack(TrackSelectorManager.RENDERER_INDEX_VIDEO, format)) : null;
    }

    public FormatItem getAudioFormat() {
        return mTrackAdapter != null ? mTrackAdapter.getSelectedFormat(TrackSelectorManager.RENDERER_INDEX_AUDIO) : null;
    }

    public FormatItem getSubtitleFormat() {
        return mTrackAdapter != null ? mTrackAdapter.getSelectedFormat(TrackSelectorManager.RENDERER_INDEX_SUBTITLE) : null;
    }

    // ---------------------------------------------------------------------------------
    // Speed / pitch / volume
    // ---------------------------------------------------------------------------------

    /**
     * NEWTUBE(hold-speed): while press-and-hold plays the video at 2x, the speed AND pitch the
     * person chose (a hold without audio time-stretching moves the pitch too, and letting go must
     * give back a pitch set on its own); null when no hold is on.
     */
    @Nullable
    private PlaybackParameters mHoldBase;
    /** MEETUNE(automix): {@link #setTempoTrim}, 1 when off. */
    private float mTempoTrim = 1f;

    /** The chosen speed - during a press-and-hold boost, the speed it returns to. */
    public float getSpeed() {
        if (mHoldBase != null) {
            return mHoldBase.speed;
        }
        return mPlayer != null ? mPlayer.getPlaybackParameters().speed / mTempoTrim : -1;
    }

    /**
     * MEETUNE(automix): plays at the chosen speed times {@code trim}, pitch kept, to lock an incoming song's beat
     * to the outgoing one's. Like a press-and-hold boost nothing saves or shows it ({@link #getSpeed} keeps the
     * chosen speed); 1 ends it.
     */
    public void setTempoTrim(float trim) {
        if (mPlayer == null || trim <= 0) {
            return;
        }
        if (mHoldBase != null) { // mid-hold: the hold ends on the trimmed speed
            mHoldBase = new PlaybackParameters(mHoldBase.speed / mTempoTrim * trim, mHoldBase.pitch);
            mTempoTrim = trim;
            return;
        }
        PlaybackParameters now = mPlayer.getPlaybackParameters();
        float speed = now.speed / mTempoTrim * trim;
        mTempoTrim = trim;
        mPlayer.setPlaybackParameters(new PlaybackParameters(speed, now.pitch));
    }

    /**
     * The speed playback runs at right now - {@link #getSpeed()} except during a press-and-hold
     * boost. For what times itself against the playback (SponsorBlock's skip window), never for
     * what is saved or shown as the speed.
     */
    public float getEffectiveSpeed() {
        return mPlayer != null ? mPlayer.getPlaybackParameters().speed : -1;
    }

    public void setSpeed(float speed) {
        setSpeed(speed, true);
    }

    /**
     * {@code remember} false: no speed-changed event, so the speed memory (global, per channel, per
     * video) keeps the video speed while a StreamCloud Music song uses its own speed.
     */
    public void setSpeed(float speed, boolean remember) {
        if (mPlayer != null && speed > 0) {
            if (mHoldBase != null) {
                mHoldBase = withSpeed(mHoldBase, speed); // chosen mid-hold: the hold ends on it
            } else {
                mPlayer.setPlaybackParameters(withSpeed(mPlayer.getPlaybackParameters(), speed * mTempoTrim));
            }

            if (remember) {
                mEventListener.onSpeedChanged(speed);
            }
        }
    }

    /**
     * NEWTUBE(hold-speed): play at {@code speed} while a finger holds the video (YouTube's
     * press-and-hold 2x). Temporary by design: no speed-changed event, so nothing persists it
     * (VideoStateController saves per-channel/per-video speeds from that event), and
     * {@link #getSpeed()} keeps answering the chosen speed for anything saved meanwhile.
     */
    public void beginHoldSpeed(float speed) {
        if (mPlayer == null || speed <= 0) {
            return;
        }
        if (mHoldBase == null) {
            mHoldBase = mPlayer.getPlaybackParameters();
        }
        mPlayer.setPlaybackParameters(withSpeed(mHoldBase, speed));
    }

    /** Back to the chosen speed and pitch after {@link #beginHoldSpeed}. */
    public void endHoldSpeed() {
        if (mHoldBase == null) {
            return;
        }
        PlaybackParameters base = mHoldBase;
        mHoldBase = null;
        if (mPlayer != null) {
            mPlayer.setPlaybackParameters(base);
        }
    }

    public boolean isHoldSpeedOn() {
        return mHoldBase != null;
    }

    /** {@code from} at {@code speed}: the pitch stays with audio time-stretching, else follows the speed. */
    private PlaybackParameters withSpeed(PlaybackParameters from, float speed) {
        return PlayerTweaksData.instance(mContext).isAudioTimeStretchingEnabled()
                ? new PlaybackParameters(speed, from.pitch) : new PlaybackParameters(speed, speed);
    }

    public float getPitch() {
        if (mHoldBase != null) {
            return mHoldBase.pitch;
        }
        return mPlayer != null ? mPlayer.getPlaybackParameters().pitch : -1;
    }

    public void setPitch(float pitch) {
        if (mPlayer != null && pitch > 0) {
            if (mHoldBase != null) {
                mHoldBase = new PlaybackParameters(mHoldBase.speed, pitch); // the hold ends on it
            } else {
                mPlayer.setPlaybackParameters(new PlaybackParameters(mPlayer.getPlaybackParameters().speed, pitch));
            }
        }
    }

    public void setVolume(float volume) {
        if (mPlayer != null && volume >= 0 && !Float.isInfinite(volume)) {
            mUserVolume = volume;
            // MEETUBE(issue #177): media3 stays at <= 1; the session effect supplies the boost.
            mPlayer.setVolume(playerVolume());
            if (mAudioEffects != null) {
                mAudioEffects.setVolume(volume);
            }
        }
    }

    /** MEETUNE(crossfade): a fade over the user's volume, which stays as set ({@link #getVolume}). */
    /** MEETUNE(crossfade): the volume before any fade (the user's, times loudness), for the tail to match. */
    public float getBaseVolume() {
        return Math.min(mUserVolume, 1f) * mLoudnessGain;
    }

    public void setFadeGain(float gain) {
        if (gain >= 1f && !mExternalFade) {
            return; // the crossfade resetting a fade it never started: leave a song-change fade running
        }
        stopSwitchFade(); // the crossfade owns the fade now
        mExternalFade = gain < 1f;
        applyFadeGain(gain);
    }

    private void applyFadeGain(float gain) {
        mFadeGain = Math.max(0f, Math.min(1f, gain));
        if (mPlayer != null) {
            mPlayer.setVolume(playerVolume());
        }
        if (mAudioEffects != null) {
            mAudioEffects.setFade(mFadeGain);
        }
    }

    /**
     * media3's volume: the user's (at most 1, the session effect boosts past it) times loudness.
     * MEETUNE(crossfade, issue #444): a fade comes off the boost first ({@link AudioEffects#setFade}),
     * then this - the first two thirds of a fade only take the boost down.
     */
    private float playerVolume() {
        return Math.min(mUserVolume * mFadeGain, 1f) * mLoudnessGain * mOriginalGain;
    }

    /** MEETUBE(voice-over): turns the original sound down under the translated voice; 1 restores it. */
    public void setOriginalGain(float gain) {
        gain = Math.max(0f, Math.min(1f, gain));
        if (gain != mOriginalGain) {
            mOriginalGain = gain;
            if (mPlayer != null) {
                mPlayer.setVolume(playerVolume());
            }
        }
    }

    /** MEETUNE(crossfade): the player itself, for the position and speed a crossfade follows. */
    @Nullable
    public ExoPlayer getExoPlayer() {
        return mPlayer;
    }

    public float getVolume() {
        return mPlayer != null ? mUserVolume : 1;
    }

    /**
     * NEWTUBE(loudness): re-derive the normalization from the audio format now playing, so a new
     * video, a dub or a stable-volume variant each get their own value.
     */
    private void updateLoudnessGain(@Nullable Format audio) {
        if (mPlayer == null) {
            return;
        }

        Video video = getVideo();
        AudioLoudness loudness = video != null ? video.loudness : null;
        Float db = null;
        float gain = 1f;
        if (loudness != null && PlayerTweaksData.instance(mContext).isPlayerAutoVolumeEnabled()
                && (!StreamCloudMusic.isMusic(video) || StreamCloudMusic.loudness(mContext))) {
            db = audio != null ? loudness.dbFor(audio.id, audio.label, audio.language) : loudness.getTrackDb();
            gain = AudioLoudness.gain(db);
        }
        if (gain != mLoudnessGain) {
            mLoudnessGain = gain;
            mPlayer.setVolume(playerVolume());
            NetPath.log("loudness video=" + getVideoId() + " format=" + (audio != null ? audio.id : "track") + " db=" + db
                    + " gain=" + gain);
        }
    }

    // ---------------------------------------------------------------------------------
    // Player.Listener -> PlayerEventListener translation
    // ---------------------------------------------------------------------------------

    @Override
    public void onTracksChanged(Tracks tracks) {
        if (tracks.getGroups().isEmpty()) {
            return;
        }

        if (mNextPreloader != null) {
            mNextPreloader.onForegroundTracksChanged();
        }

        if (mTrackAdapter != null) {
            mTrackAdapter.onTracksChanged(tracks);
        }

        if (mOnSourceChanged) {
            mOnSourceChanged = false;

            mEventListener.onVideoLoaded(getVideo());
            UsageStats.videoOpened(StreamCloudMusic.isMusic(getVideo())); // MEETUBE(stats)
            DiscordPresence.update(mContext, this); // MEETUBE(discord): next song or video

            if (mOnVideoLoaded != null) {
                mOnVideoLoaded.run();
            }
        }

        FormatItem videoFormat = getVideoFormat();
        if (videoFormat != null) {
            mEventListener.onTrackChanged(videoFormat);
        }
    }

    @Override
    public void onPlaybackStateChanged(int playbackState) {
        if (mNextPreloader != null) {
            mNextPreloader.update();
        }
        if (playbackState == Player.STATE_READY && mResumeSnap.onReady()) {
            // Never snap back once playable (e.g. audio-only playback whose video came back later).
            NetPath.log(NetPath.context() + " resume-seek expired reason=ready");
        }
        dispatchStateChange(getPlayWhenReady(), playbackState);
    }

    @Override
    public void onIsLoadingChanged(boolean isLoading) {
        if (mNextPreloader != null) {
            mNextPreloader.update();
        }
    }

    @Override
    public void onIsPlayingChanged(boolean isPlaying) {
        if (isPlaying && mFadeInArmed && mSwitchFade == null) {
            mFadeInArmed = false;
            ramp(true, mFadeInMs, null);
        }
        UsageStats.playing(isPlaying, StreamCloudMusic.isMusic(getVideo())); // MEETUBE(stats): watch or listen time
        DiscordPresence.update(mContext, this); // MEETUBE(discord): play shows the card, pause takes it down
    }

    @Override
    public void onPlaybackParametersChanged(androidx.media3.common.PlaybackParameters parameters) {
        DiscordPresence.update(mContext, this); // MEETUBE(discord): speed is divided out of the card's times
    }

    @Override
    public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
        if (mNextPreloader != null) {
            mNextPreloader.update();
        }
        if (!playWhenReady) {
            // MEETUBE(issue #278): every pause names its reason and, for a call from the app, its caller,
            // so a diagnostics log tells a tap from the focus, a headset or a setting.
            String by = pauseCaller();
            if ("-".equals(by) && mPauseBy != null) by = mPauseBy;
            NetPath.log("pause reason=" + reason + " by=" + by);
        }
        mPauseBy = null;
        // NEWTUBE(focus-grace): see FOCUS_GRACE_MS. One retry per prepare.
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                && !mFocusGraceUsed
                && System.currentTimeMillis() - mLastPrepareMs < FOCUS_GRACE_MS) {
            mFocusGraceUsed = true;
            android.util.Log.d("NetPath", "focus-grace: AUDIO_FOCUS_LOSS "
                    + (System.currentTimeMillis() - mLastPrepareMs) + "ms after prepare - retrying play once");
            mMainHandler.postDelayed(() -> {
                if (mPlayer != null && !mPlayer.getPlayWhenReady()) {
                    mPlayer.setPlayWhenReady(true);
                }
            }, 750);
        }

        // MEETUNE(resume after interruption): another app took the sound for good (a reel, a voice
        // note); a song plays on once that app goes quiet, like other music apps.
        mMainHandler.removeCallbacks(mQuietCheck);
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                && StreamCloudMusic.isMusic(getVideo())) {
            mInterruptedAt = System.currentTimeMillis();
            mQuietChecks = 0;
            mMainHandler.postDelayed(mQuietCheck, 1_000);
        }

        if (mPlayer != null) {
            dispatchStateChange(playWhenReady, mPlayer.getPlaybackState());
        }
    }

    private long mInterruptedAt;
    private int mQuietChecks;
    /** Every second: two quiet seconds (no other app playing, no call) and the song plays on; gives up after 30 min. */
    private final Runnable mQuietCheck = new Runnable() {
        @Override
        public void run() {
            if (mPlayer == null || mPlayer.getPlayWhenReady() || !StreamCloudMusic.isMusic(getVideo())
                    || System.currentTimeMillis() - mInterruptedAt > 30 * 60_000) {
                return;
            }
            android.media.AudioManager audio = (android.media.AudioManager) mContext.getSystemService(Context.AUDIO_SERVICE);
            boolean quiet = audio != null && !audio.isMusicActive() && audio.getMode() == android.media.AudioManager.MODE_NORMAL;
            mQuietChecks = quiet ? mQuietChecks + 1 : 0;
            if (mQuietChecks >= 2) {
                NetPath.log("resume after interruption");
                mPlayer.setPlayWhenReady(true);
                return;
            }
            mMainHandler.postDelayed(this, 1_000);
        }
    };

    /** The first app frame above the player that asked for a pause, or "-" (the player itself: focus, noisy, end). */
    private static String pauseCaller() {
        for (StackTraceElement e : new Throwable().getStackTrace()) {
            String c = e.getClassName();
            if ((c.startsWith("com.newtube") || c.startsWith("com.liskovsoft")) && !c.startsWith(Media3PlayerController.class.getName())) {
                return c.substring(c.lastIndexOf('.') + 1) + "." + e.getMethodName() + ":" + e.getLineNumber();
            }
        }
        return "-";
    }

    /** Reconstructs the legacy (playWhenReady, state) callback semantics the presenter expects. */
    private void dispatchStateChange(boolean playWhenReady, int playbackState) {
        boolean isPlayPressed = playbackState == Player.STATE_READY && playWhenReady;
        boolean isPausePressed = playbackState == Player.STATE_READY && !playWhenReady;
        boolean isPlaybackEnded = playbackState == Player.STATE_ENDED && playWhenReady;
        boolean isBuffering = playbackState == Player.STATE_BUFFERING && playWhenReady;

        // Fix chapters (seek and play) after playback ends
        if (isPlaybackEnded && mIsEnded) {
            return;
        }

        if (isPlayPressed) {
            mEventListener.onPlay();
        } else if (isPausePressed) {
            mEventListener.onPause();
        } else if (isPlaybackEnded) {
            mEventListener.onPlayEnd();
            mIsEnded = true;
        } else if (isBuffering) {
            mEventListener.onBuffering();
        }

        if (getPositionMs() < getDurationMs()) {
            mIsEnded = false;
        }
    }

    @Override
    public void onPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT && newPosition != null) {
            reportResumeSnap(newPosition.positionMs, /* adjusted= */ true);
        }
        // Any seek that is not ours - also the raw ones that bypass setPositionMs (media session /
        // lock screen, the double-tap overlay) - cancels a pending snap and the history floor.
        if (reason == Player.DISCONTINUITY_REASON_SEEK && newPosition != null
                && mResumeSnap.onSeekDiscontinuity(newPosition.positionMs)) {
            NetPath.log(NetPath.context() + " resume-seek cancelled reason=other-seek to="
                    + newPosition.positionMs);
        }
        if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
            if (mNextPreloader != null) {
                mNextPreloader.onSeek();
            }
            mEventListener.onSeekEnd();
            DiscordPresence.update(mContext, this); // MEETUBE(discord): new times for the card's bar
            // SmartTube 6331ce5: seek completion resets the buffering watchdog. Media3 may
            // already have emitted BUFFERING, with no further state transition until data arrives.
            // Re-arm only an actively playing seek; paused or already-ready seeks must stay idle.
            if (mPlayer != null && mPlayer.getPlayWhenReady()
                    && mPlayer.getPlaybackState() == Player.STATE_BUFFERING) {
                mEventListener.onBuffering();
            }
        }
    }

    /**
     * NEWTUBE(still-lift): {@code elapsedRealtime} at which the stream this open prepared released
     * its first frame to the surface; 0 while it has not, and after any newer open/reset/release.
     * A late first-frame event of the previous stream never counts (see OpenFirstFrame).
     */
    public long getOpenFirstFrameRealtimeMs() {
        return mOpenFirstFrame.renderedAtMs(mOpenGeneration.current());
    }

    /**
     * NEWTUBE(still-lift): right after {@code prepare()} (so after resetPlayerState's generation
     * bump and any stop it sent), a message the playback thread handles after them and delivers
     * on the main looper - the fence OpenFirstFrame counts first-frame events from. It only runs a
     * callback: no effect on playback. If it cannot be sent, the still keeps the texture path.
     */
    private void sendFirstFrameFence() {
        final int generation = mOpenGeneration.current();
        mOpenFirstFrame.onPrepare(generation);
        try {
            mPlayer.createMessage((messageType, payload) -> mOpenFirstFrame.onFence(generation))
                    .setLooper(Looper.getMainLooper())
                    .send();
        } catch (RuntimeException e) {
            Log.e(TAG, "sendFirstFrameFence: " + e);
        }
    }

    @Override
    public void onRenderedFirstFrame() {
        if (!mFirstFrameLogged) {
            mFirstFrameLogged = true;
            NetPath.logFirstFrame(getVideoId()); // NetPath milestone 4: first frame rendered
            // A snap that needed no adjustment (the saved position already sat on a keyframe).
            if (mPlayer != null) {
                reportResumeSnap(mPlayer.getCurrentPosition(), /* adjusted= */ false);
            }
        }
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        if (isKeepCodecReleaseTimeout(error)) {
            // Our own onBackgroundAudio(true) on an IDLE player: media3 turned the late codec
            // release into this error. Nothing was playing and nothing failed to load, so it
            // must not reach the reload/quarantine machinery (see onBackgroundAudio).
            NetPath.log(NetPath.context() + " codec-keep release-timeout ignored");
            return;
        }
        // MEETUNE(add-ons): the add-on's sound broke off: YouTube Music's goes on from the same spot.
        if (mSongSource != null && mPlayer != null && com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicAddons.failed(getVideoId())) {
            mPlayer.setMediaSource(mSongSource, mPlayer.getCurrentPosition());
            mSongSource = null;
            mPlayer.prepare();
            return;
        }
        if (mNextPreloader != null) {
            mNextPreloader.onForegroundError();
        }
        Log.e(TAG, "onPlayerError: " + error);
        NetPath.logError(getVideoId(), error); // NetPath milestone 5: player error
        // Debug playground and benchmark only: keep a synthetic one-shot media fault active until
        // Media3 really gives up, then make the app-level client/transport reload clean. No
        // property means a no-op, and release builds never construct the shaper in the first place.
        if (com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                || com.liskovsoft.smartyoutubetv2.tv.BuildConfig.BENCHMARK) {
            DebugMediaShaper.disarmOneShotPoisonForRecovery();
        }
        if (mSabrSourceActive) {
            if (!mSabrWasFallback) {
                // MEETUBE(issue #109): the opt-in preference failing used to stop the video ("SABR
                // playback stopped"). Now the reload below plays this video over DASH (openDash
                // skips SABR for it), from where it was.
                mSabrDeclinedVideoId = getVideoId();
            }
            noteRecoveryResume(); // its recovery may land on DASH
            int type = error instanceof ExoPlaybackException
                    ? ((ExoPlaybackException) error).type : ExoPlaybackException.TYPE_UNEXPECTED;
            // Hand the real cause to the shared fixer and let it reload: a fallback source's
            // answer carried no URL formats, so that reload remints onto another client - the same
            // recovery a plain source error gets. Its own attempt caps bound the loop.
            NetPath.log(NetPath.context() + " sabr " + (mSabrWasFallback ? "fallback" : "preferred")
                    + " failed; deferring to recovery");
            mEventListener.onEngineError(type, -1, error.getCause() != null ? error.getCause() : error);
            return;
        }

        // NEWTUBE(live): playhead fell out of the live DVR window (device slept, long pause).
        // media3's canonical recovery: jump to the default (live-edge) position and re-prepare the
        // same source - near-instant vs the generic full video reload below. Rate-limited so a
        // pathological stream still falls through to the full reload.
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && mPlayer != null
                && System.currentTimeMillis() - mLastLiveEdgeRecoveryMs > 15_000) {
            Log.e(TAG, "onPlayerError: behind live window, re-preparing at the live edge");
            mLastLiveEdgeRecoveryMs = System.currentTimeMillis();
            mPlayer.seekToDefaultPosition();
            mPlayer.prepare();
            mPlayer.setPlayWhenReady(true);
            return;
        }

        int type = ExoPlaybackException.TYPE_UNEXPECTED;
        int rendererIndex = -1;
        if (error instanceof ExoPlaybackException) {
            type = ((ExoPlaybackException) error).type;
            if (type == ExoPlaybackException.TYPE_RENDERER) {
                rendererIndex = ((ExoPlaybackException) error).rendererIndex;
            }
        }

        Throwable nested = error.getCause() != null ? error.getCause() : error;
        if (type == ExoPlaybackException.TYPE_SOURCE) {
            rendererIndex = inferSourceRendererIndex(nested);
            noteRecoveryResume();
        }

        // The legacy TYPE_* int values match media3's, so the shared error-fixer logic holds.
        mEventListener.onEngineError(type, rendererIndex, nested);
    }

    private com.liskovsoft.smartyoutubetv2.common.app.models.playback.TerminalSourceException sabrTerminalError() {
        return new com.liskovsoft.smartyoutubetv2.common.app.models.playback.TerminalSourceException(
                mContext.getString(com.liskovsoft.smartyoutubetv2.tv.R.string.sabr_vod_stopped));
    }

    /**
     * Media3 reports HTTP failures as TYPE_SOURCE with renderer=-1 even though the failing DataSpec
     * still names its YouTube itag. Match that short id against the active explicit targets so the
     * shared recovery code never blames an audio preference for a video failure (or vice versa).
     * Auto/preset selections intentionally remain unknown: a client-wide URL remint is the right
     * first response and there is no concrete user pin to relax.
     */
    private int inferSourceRendererIndex(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (!(cause instanceof HttpDataSource.HttpDataSourceException)) {
                continue;
            }

            Uri uri = ((HttpDataSource.HttpDataSourceException) cause).dataSpec.uri;
            String itag = uri != null && uri.isHierarchical() ? uri.getQueryParameter("itag") : null;
            int rendererIndex = rendererIndexForTargetId(itag);
            if (rendererIndex != TrackSelectorManager.RENDERER_INDEX_UNKNOWN) {
                android.util.Log.d("NetPath", "source-error inferred-renderer=" + rendererIndex
                        + " itag=" + itag);
            }
            return rendererIndex;
        }

        return TrackSelectorManager.RENDERER_INDEX_UNKNOWN;
    }

    private int rendererIndexForTargetId(@Nullable String formatId) {
        if (formatId == null || mTrackAdapter == null) {
            return TrackSelectorManager.RENDERER_INDEX_UNKNOWN;
        }
        if (targetIdEquals(TrackSelectorManager.RENDERER_INDEX_VIDEO, formatId)) {
            return TrackSelectorManager.RENDERER_INDEX_VIDEO;
        }
        if (targetIdEquals(TrackSelectorManager.RENDERER_INDEX_AUDIO, formatId)) {
            return TrackSelectorManager.RENDERER_INDEX_AUDIO;
        }
        if (targetIdEquals(TrackSelectorManager.RENDERER_INDEX_SUBTITLE, formatId)) {
            return TrackSelectorManager.RENDERER_INDEX_SUBTITLE;
        }
        return TrackSelectorManager.RENDERER_INDEX_UNKNOWN;
    }

    private boolean targetIdEquals(int rendererIndex, String formatId) {
        FormatItem target = mTrackAdapter.getSelectedFormat(rendererIndex);
        return target != null && formatId.equals(target.getFormatId());
    }
}
