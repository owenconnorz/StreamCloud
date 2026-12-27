package com.newtube.mobile.ui.playback;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.os.Binder;
import android.os.IBinder;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.text.TextUtils;

import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerNotificationManager;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.utils.ClickbaitRemover;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Lightweight foreground service that keeps audio playing when {@link MobilePlaybackActivity} is
 * backgrounded or the screen turns off, and drives the lock-screen / media notification.
 *
 * <p>It does NOT own a player - it reuses the single media3 {@link ExoPlayer} instance created by
 * {@link MobilePlaybackActivity} (handed over through {@link #attachPlayer}). Media3 has no
 * {@code MediaSessionConnector}, so this wires the live player to:
 * <ul>
 *   <li>a {@link MediaSessionCompat} synced by a small inline connector (transport callbacks
 *       routed to the player, prev/next to the reused {@link PlaybackPresenter} queue, playback
 *       state pushed on every player event), and</li>
 *   <li>a media3 {@link PlayerNotificationManager} whose notification listener promotes/demotes
 *       this service to/from the foreground so audio survives on API 34+. The player handed to it
 *       is wrapped in a {@link ForwardingPlayer} that always advertises prev/next and forwards
 *       them to the presenter's queue (our player only ever holds one MediaItem).</li>
 * </ul>
 *
 * <p>The service is bound + started by the Activity while it is in the foreground (the player is
 * created on a visible screen), so the FIRST {@code startForeground} is always reached from the
 * foreground. A RE-attach (engine restart while backgrounded, e.g. a network flap) must not forfeit
 * that grant: {@link #attachPlayer} suppresses the teardown that swapping players would otherwise
 * trigger, and {@code startForeground} is additionally guarded against
 * {@code ForegroundServiceStartNotAllowedException} (API 31+) - see the notification listener.
 * On real finish the Activity calls {@link #detachPlayer()} which clears the player (cancelling
 * the notification -> stopForeground) before the player itself is released.
 */
public class MobilePlaybackService extends Service {

    private static final String TAG = MobilePlaybackService.class.getSimpleName();

    public static final String CHANNEL_ID = "newtube_playback_channel";
    private static final int NOTIFICATION_ID = 41337;
    /** Cap the notification/lock-screen art at a sane size instead of decoding the full-res image. */
    // hqdefault is 480px wide; asking for 512 forced a much larger CDN rendition for a tiny icon.
    private static final int ART_SIZE_PX = 480;

    private static final long SESSION_ACTIONS = PlaybackStateCompat.ACTION_PLAY
            | PlaybackStateCompat.ACTION_PAUSE
            | PlaybackStateCompat.ACTION_PLAY_PAUSE
            | PlaybackStateCompat.ACTION_SEEK_TO
            | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
            | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            | PlaybackStateCompat.ACTION_STOP;

    private final IBinder mBinder = new LocalBinder();

    private PlayerNotificationManager mNotificationManager;
    private MediaSessionCompat mMediaSession;
    private PlaybackPresenter mPresenter;
    // Reused player instance (owned by the Activity).
    private ExoPlayer mPlayer;
    private Player mNotificationPlayer;
    private Player.Listener mSessionSyncListener;
    private boolean mIsForeground;
    private static final long DEMOTE_GRACE_MS = 10_000;
    private final android.os.Handler mDemoteHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mDemote = () -> {
        // MEETUBE(issue #398): 0, not DETACH: the paused notification stays tied to the service, so
        // Android removes it when the app is closed. A detached one outlived the killed process.
        ServiceCompat.stopForeground(this, 0);
        mIsForeground = false;
    };
    /**
     * MEETUBE(shorts swipe): a short's open fires a burst of player events, and each one rebuilt the
     * lock screen's session (state, metadata with its picture, the widgets: binder calls and a bitmap
     * parcel), once more when the picture came. ~30 ms of the main thread per swipe, mid-slide. Now
     * one sync per burst, this long after its first event.
     */
    private static final long SYNC_COALESCE_MS = 300;
    private boolean mSyncPosted;
    private final Runnable mSyncSession = () -> {
        mSyncPosted = false;
        syncSession();
    };
    /** What the session's metadata last said: unchanged, it is not sent again. */
    @Nullable private String mMetadataKey;
    /** MEETUBE(issue #235): the last pause came from a media key and nothing has played since. */
    private boolean mKeyPaused;
    private long mPauseKeyAtMs = -10_000;
    /**
     * A new player is being attached over an old one: the old notification's cancel callback must
     * not stopForeground/stopSelf, or the new player's first ongoing notification would call
     * startForeground from the background (API 31+ crash).
     */
    private boolean mReattaching;
    /** MEETUBE(issue #121): told of a play from outside the screen (see {@link #notifyPlayClicked}). */
    @Nullable private Runnable mOnExternalPlay;

    private final NotificationArtwork<Bitmap> mArtwork = new NotificationArtwork<>();
    // Held so it can be cleared from Glide on release (avoids the leaked SIZE_ORIGINAL target).
    private CustomTarget<Bitmap> mArtTarget;
    /** The notification's tap: the home screen widget opens the same screen. */
    @Nullable private PendingIntent mContentIntent;

    public class LocalBinder extends Binder {
        public MobilePlaybackService getService() {
            return MobilePlaybackService.this;
        }
    }

    /**
     * Context that forces {@link Context#RECEIVER_NOT_EXPORTED} on any 2-arg
     * {@code registerReceiver} call {@link PlayerNotificationManager} makes internally. media3
     * 1.4 is targetSdk-34 aware on its own, but the wrapper is proven on this codebase and
     * harmless, so it stays as belt-and-braces (see the legacy service for the full history).
     */
    private static class NotificationContextWrapper extends ContextWrapper {
        NotificationContextWrapper(Context base) {
            super(base);
        }

        @Override
        public Context getApplicationContext() {
            Context appContext = super.getApplicationContext();
            return appContext == getBaseContext() ? this : new NotificationContextWrapper(appContext);
        }

        @Override
        public Intent registerReceiver(@Nullable BroadcastReceiver receiver, IntentFilter filter) {
            return ContextCompat.registerReceiver(
                    getBaseContext(), receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        }
    }

    /**
     * The single-MediaItem player can't advertise a queue, so prev/next would never show.
     * Advertise them unconditionally and forward to the shared suggestions queue.
     */
    private class QueueForwardingPlayer extends ForwardingPlayer {
        QueueForwardingPlayer(Player player) {
            super(player);
        }

        @Override
        public boolean isCommandAvailable(int command) {
            if (command == COMMAND_SEEK_TO_NEXT || command == COMMAND_SEEK_TO_PREVIOUS
                    || command == COMMAND_SEEK_TO_NEXT_MEDIA_ITEM || command == COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) {
                return true;
            }
            return super.isCommandAvailable(command);
        }

        @Override
        public Commands getAvailableCommands() {
            return super.getAvailableCommands().buildUpon()
                    .addAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS,
                            COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build();
        }

        @Override
        public void seekToNext() {
            skipToNext();
        }

        @Override
        public void seekToNextMediaItem() {
            skipToNext();
        }

        @Override
        public void seekToPrevious() {
            skipToPrevious();
        }

        @Override
        public void seekToPreviousMediaItem() {
            skipToPrevious();
        }

        @Override
        public void play() {
            super.play();
            notifyPlayClicked();
        }

        @Override
        public void pause() {
            com.newtube.mobile.player.Media3PlayerController.pause(getWrappedPlayer());
            notifyPauseClicked();
        }

        /**
         * media3's play action calls {@code prepare()} first when the player is IDLE, which after a
         * fatal error would replay the very media source that just died (stale signed URLs, and on
         * the offline path an immediate re-error). The app owns error recovery - {@link
         * #notifyPlayClicked} reaches ErrorFixerController, which remints the URLs and reloads - so
         * hand IDLE over to it instead. A non-IDLE prepare is a normal one and passes through.
         */
        @Override
        public void prepare() {
            if (getPlaybackState() == Player.STATE_IDLE && mPresenter != null) {
                notifyPlayClicked();
                return;
            }
            super.prepare();
        }
    }

    /**
     * Route a transport-control play into the presenter, not just the player. The player itself is
     * IDLE after a fatal error (a lost connection in a tunnel, a lift, the metro), so
     * {@code setPlayWhenReady(true)} is a no-op there and the notification's play button used to be
     * dead - the only recovery was opening the app and tapping the in-player button.
     * ErrorFixerController turns this into a manual retry; it is a no-op during healthy playback.
     */
    private void notifyPlayClicked() {
        if (mPresenter != null) {
            Utils.post(() -> mPresenter.onPlayClicked());
        }
        Runnable onExternalPlay = mOnExternalPlay;
        if (onExternalPlay != null) {
            Utils.post(onExternalPlay);
        }
    }

    /** MEETUBE(issue #121): the activity shows its controls on a headset, lock screen or notification play. */
    public void setOnExternalPlay(@Nullable Runnable onExternalPlay) {
        mOnExternalPlay = onExternalPlay;
    }

    private void notifyPauseClicked() {
        if (mPresenter != null) {
            Utils.post(() -> mPresenter.onPauseClicked());
        }
    }

    private void skipToNext() {
        if (mPresenter != null) {
            Utils.post(() -> mPresenter.onNextClicked());
        }
    }

    private void skipToPrevious() {
        if (mPresenter != null) {
            Utils.post(() -> mPresenter.onPreviousClicked());
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // The Activity keeps the service bound; nothing to do on plain start.
        return START_NOT_STICKY;
    }

    /**
     * Attach the reused player. Sets up the media session + notification. Safe to call once per
     * player instance; a second call re-attaches (used when the engine is restarted).
     */
    public void attachPlayer(ExoPlayer player, PlaybackPresenter presenter, PendingIntent contentIntent) {
        if (player == null) {
            return;
        }

        // Re-attach cleanly if something was already wired. mReattaching keeps the foreground
        // grant alive across the swap: setPlayer(null) inside releaseInternal synchronously fires
        // onNotificationCancelled, whose usual stopForeground+stopSelf would demote the service
        // right before the new player re-posts the (same-id) notification.
        mReattaching = true;
        try {
            releaseInternal(false);
        } finally {
            mReattaching = false;
        }

        mPresenter = presenter;
        mPlayer = player;
        mNotificationPlayer = new QueueForwardingPlayer(player);

        mMediaSession = new MediaSessionCompat(getApplicationContext(), getPackageName());
        mMetadataKey = null;
        mMediaSession.setCallback(new MediaSessionCompat.Callback() {
            /**
             * MEETUBE(issue #235): some Bluetooth headsets keep their own idea of the play state
             * and send PAUSE, not a toggle, when their one button is pressed. Believing the video
             * still plays, they paused it, then sent PAUSE again to resume - a no-op. A PAUSE on a
             * video a media key paused now plays it. Only then: a car sending PAUSE as it
             * disconnects (the video already paused by the lost route) must not start the speaker.
             */
            @Override
            public boolean onMediaButtonEvent(Intent intent) {
                android.view.KeyEvent key = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                if (key != null && key.getAction() == android.view.KeyEvent.ACTION_DOWN
                        && key.getRepeatCount() == 0 && mPlayer != null) {
                    int code = key.getKeyCode();
                    boolean playing = mPlayer.getPlayWhenReady();
                    Log.d(TAG, "media-key %s playing=%s state=%s keyPaused=%s",
                            android.view.KeyEvent.keyCodeToString(code), playing,
                            mPlayer.getPlaybackState(), mKeyPaused);
                    if (code == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE && !playing && mKeyPaused) {
                        onPlay();
                        return true;
                    }
                    if (playing && (code == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
                            || code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                            || code == android.view.KeyEvent.KEYCODE_HEADSETHOOK)) {
                        // The pause it leads to marks mKeyPaused (mSessionSyncListener). Not set
                        // here: a double press skips to the next video instead of pausing.
                        mPauseKeyAtMs = android.os.SystemClock.elapsedRealtime();
                    }
                }
                return super.onMediaButtonEvent(intent);
            }

            @Override
            public void onPlay() {
                if (mPlayer != null) {
                    mPlayer.setPlayWhenReady(true);
                }
                // Lock screen / headset / Android Auto reach the session, not the notification's
                // own player wrapper - both need the dead-state retry (see notifyPlayClicked).
                notifyPlayClicked();
            }

            @Override
            public void onPause() {
                if (mPlayer != null) {
                    com.newtube.mobile.player.Media3PlayerController.pause(mPlayer);
                }
                notifyPauseClicked();
            }

            @Override
            public void onSeekTo(long pos) {
                if (mPlayer != null) {
                    mPlayer.seekTo(pos);
                }
            }

            @Override
            public void onSkipToNext() {
                skipToNext();
            }

            @Override
            public void onSkipToPrevious() {
                skipToPrevious();
            }

            @Override
            public void onStop() {
                if (mPlayer != null) {
                    mPlayer.setPlayWhenReady(false);
                }
            }
        });
        // vivo's lock screen music card follows the app with a media button receiver (it showed
        // nothing for a session without one); the session activity is what tapping the card opens.
        mMediaSession.setMediaButtonReceiver(PendingIntent.getBroadcast(this, 0,
                new Intent(Intent.ACTION_MEDIA_BUTTON).setClass(this, MediaButtons.class),
                PendingIntent.FLAG_IMMUTABLE));
        if (contentIntent != null) {
            mMediaSession.setSessionActivity(contentIntent);
        }
        mMediaSession.setActive(true);
        mContentIntent = contentIntent;
        NowPlayingWidget.sSession = mMediaSession; // MEETUBE(widget)
        sLive = this;

        // Media3 batches callbacks into one event set. Sync once for that set, rather than rebuilding
        // and sending identical metadata/album-art parcels for each callback during an open or seek.
        mSessionSyncListener = new Player.Listener() {
            @Override
            public void onEvents(Player player, Player.Events events) {
                if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)) {
                    // A headset's single press lands after the double-press window (~300 ms).
                    mKeyPaused = !player.getPlayWhenReady()
                            && android.os.SystemClock.elapsedRealtime() - mPauseKeyAtMs < 1000;
                }
                if (events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_TIMELINE_CHANGED)) {
                    postSyncSession();
                }
            }
        };
        player.addListener(mSessionSyncListener);
        syncSession();

        mNotificationManager = new PlayerNotificationManager.Builder(
                new NotificationContextWrapper(this), NOTIFICATION_ID, CHANNEL_ID)
                .setChannelNameResourceId(R.string.mobile_playback_channel_name)
                .setChannelDescriptionResourceId(R.string.mobile_playback_channel_desc)
                // The picked app icon's mark, as the new-uploads notifications show it; the default keeps its play glyph.
                .setSmallIconResourceId(com.newtube.mobile.ui.common.AppIcon.DEFAULT.equals(
                        com.newtube.mobile.ui.common.AppIcon.current(this)) ? R.drawable.ic_notification_play
                        : com.newtube.mobile.ui.common.AppIcon.mark(this))
                .setMediaDescriptionAdapter(new PlayerNotificationManager.MediaDescriptionAdapter() {
                    @Override
                    public CharSequence getCurrentContentTitle(Player player) {
                        Video video = mPresenter != null ? mPresenter.getVideo() : null;
                        return video != null ? Helpers.toString(video.getTitleFull()) : "";
                    }

                    @Nullable
                    @Override
                    public PendingIntent createCurrentContentIntent(Player player) {
                        // MEETUBE(issue #432): while Discover's reel plays, this (paused) song's tap opens the reel
                        PendingIntent reel = com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicDiscoverService.reelActivity();
                        return reel != null ? reel : contentIntent;
                    }

                    @Nullable
                    @Override
                    public CharSequence getCurrentContentText(Player player) {
                        Video video = mPresenter != null ? mPresenter.getVideo() : null;
                        return video != null ? video.getAuthor() : null;
                    }

                    @Nullable
                    @Override
                    public Bitmap getCurrentLargeIcon(Player player, PlayerNotificationManager.BitmapCallback callback) {
                        return loadArt(callback);
                    }
                })
                .setNotificationListener(new PlayerNotificationManager.NotificationListener() {
                    @Override
                    public void onNotificationPosted(int notificationId, Notification notification, boolean ongoing) {
                        mDemoteHandler.removeCallbacks(mDemote);
                        if (ongoing) {
                            // Promote to foreground so audio keeps playing when backgrounded / screen off.
                            try {
                                startForeground(notificationId, notification);
                                mIsForeground = true;
                            } catch (IllegalStateException e) {
                                // API 31+ ForegroundServiceStartNotAllowedException (an ISE subclass;
                                // catching the parent keeps this API-level agnostic): the foreground
                                // grant is gone and we're in the background. Continue un-promoted -
                                // the Activity binding keeps the service alive and playback + the
                                // notification still work; ensureForeground() re-promotes on the
                                // next Activity resume.
                                Log.e(TAG, "startForeground rejected, continuing un-promoted: " + e);
                                mIsForeground = false;
                            }
                        } else if (mIsForeground) {
                            // Paused: keep the notification but drop foreground state (dismissible), after a
                            // grace. MEETUBE(issue #285): a song change stops the player for a moment, and a
                            // service promoted again from the background has no while-in-use grant, so
                            // Android 17 silenced the next song until the app was opened.
                            mDemoteHandler.postDelayed(mDemote, DEMOTE_GRACE_MS);
                        }
                    }

                    @Override
                    public void onNotificationCancelled(int notificationId, boolean dismissedByUser) {
                        if (mReattaching) {
                            // Old player detaching as part of attachPlayer()'s re-attach; the new
                            // player's notification replaces this one immediately. Keep the
                            // foreground grant and the service alive (see attachPlayer).
                            return;
                        }
                        if (!dismissedByUser && mPlayer != null && mPlayer.getPlayWhenReady()
                                && mPlayer.getPlaybackState() == Player.STATE_IDLE) {
                            // MEETUBE(issue #285): a song change empties the player for a moment and media3
                            // cancels the notification. Dropping foreground here lost the while-in-use grant,
                            // the next song's startForeground was refused, and Android 17 silenced it. Keep
                            // the grant; the next song's notification arrives within the grace.
                            mDemoteHandler.removeCallbacks(mDemote);
                            mDemoteHandler.postDelayed(mDemote, DEMOTE_GRACE_MS);
                            return;
                        }
                        ServiceCompat.stopForeground(MobilePlaybackService.this, ServiceCompat.STOP_FOREGROUND_REMOVE);
                        mIsForeground = false;
                        stopSelf();
                    }
                })
                .build();

        mNotificationManager.setUseNextAction(true);
        mNotificationManager.setUsePreviousAction(true);
        mNotificationManager.setUsePlayPauseActions(true);
        mNotificationManager.setUseStopAction(false);
        // media3 1.5+ dropped the MediaSessionCompat.Token overload; unwrap the platform token
        // (MediaSessionCompat.Token.getToken() returns the framework MediaSession.Token).
        mNotificationManager.setMediaSessionToken(
                (android.media.session.MediaSession.Token) mMediaSession.getSessionToken().getToken());

        // Posts the notification now (if media already loaded) and on every subsequent player event.
        mNotificationManager.setPlayer(mNotificationPlayer);
    }

    /** Detach + tear down media session and notification. Called before the player is released. */
    @Nullable private static MobilePlaybackService sLive;

    /** MEETUBE(issue #432): the notification asks again where its tap goes (Discover's reel came or went). */
    public static void refreshNotification() {
        MobilePlaybackService service = sLive;
        if (service != null && service.mNotificationManager != null) service.mNotificationManager.invalidate();
    }

    public void detachPlayer() {
        releaseInternal(true);
    }

    /**
     * Foreground-recovery hook (called from the Activity's onResume): if a background
     * {@code startForeground} was rejected (see {@code onNotificationPosted}), re-post the current
     * notification now that the app is in the foreground - the promotion is retried and succeeds.
     */
    public void ensureForeground() {
        if (!mIsForeground && mNotificationManager != null) {
            mNotificationManager.invalidate();
        }
    }

    private void releaseInternal(boolean removeNotification) {
        if (mNotificationManager != null) {
            mNotificationManager.setPlayer(null); // triggers onNotificationCancelled -> stopForeground
            mNotificationManager = null;
        }
        if (mPlayer != null && mSessionSyncListener != null) {
            mPlayer.removeListener(mSessionSyncListener);
        }
        mSessionSyncListener = null;
        if (mMediaSession != null) {
            NowPlayingWidget.sSession = null; // MEETUBE(widget)
            NowPlayingWidget.idle(getApplicationContext());
            com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicWidget.idle(getApplicationContext()); // the last song, paused
            mMediaSession.setActive(false);
            mMediaSession.release();
            mMediaSession = null;
        }
        if (removeNotification && mIsForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            mIsForeground = false;
        }
        // Invalidate callbacks before cancelling their requests.
        mArtwork.clear();
        // Release the Glide target so the loaded bitmap + its request can be collected.
        if (mArtTarget != null) {
            try {
                Glide.with(getApplicationContext()).clear(mArtTarget);
            } catch (Exception e) {
                // ignore
            }
            mArtTarget = null;
        }
        mPresenter = null;
        mPlayer = null;
        mNotificationPlayer = null;
    }

    /**
     * MEETUBE(issue #398): the app swiped away from Recents. Playing, the sound (and its notification)
     * goes on in the background; paused or stopped, nothing is left to control, so the notification goes.
     */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Background play off (issue #469): a video stops with the app too; MeeTune's songs play on.
        boolean playOn = com.newtube.mobile.ui.settings.PlayerPages.backgroundPlay(this)
                || com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.isMusic(mPresenter != null ? mPresenter.getVideo() : null);
        if (mPlayer == null || !mPlayer.getPlayWhenReady() || !playOn
                || mPlayer.getPlaybackState() == Player.STATE_ENDED) {
            mDemoteHandler.removeCallbacks(mDemote);
            releaseInternal(true);
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        if (sLive == this) sLive = null;
        mDemoteHandler.removeCallbacks(mDemote);
        mDemoteHandler.removeCallbacks(mSyncSession);
        mSyncPosted = false;
        releaseInternal(true);
        super.onDestroy();
    }

    private void postSyncSession() {
        if (!mSyncPosted) {
            mSyncPosted = true;
            mDemoteHandler.postDelayed(mSyncSession, SYNC_COALESCE_MS);
        }
    }

    /** Push the current player state + metadata into the (lock-screen) media session. */
    private void syncSession() {
        if (mMediaSession == null || mPlayer == null) {
            return;
        }

        int sessionState;
        switch (mPlayer.getPlaybackState()) {
            case Player.STATE_BUFFERING:
                sessionState = PlaybackStateCompat.STATE_BUFFERING;
                break;
            case Player.STATE_READY:
                sessionState = mPlayer.getPlayWhenReady()
                        ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED;
                break;
            case Player.STATE_ENDED:
                sessionState = PlaybackStateCompat.STATE_STOPPED;
                break;
            case Player.STATE_IDLE:
            default:
                sessionState = PlaybackStateCompat.STATE_NONE;
                break;
        }

        mMediaSession.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(SESSION_ACTIONS)
                .setState(sessionState, mPlayer.getCurrentPosition(), mPlayer.getPlaybackParameters().speed)
                .setBufferedPosition(mPlayer.getBufferedPosition())
                .build());
        String key = metadataKey();
        if (!key.equals(mMetadataKey)) {
            mMetadataKey = key;
            mMediaSession.setMetadata(buildMetadata());
        }
        syncWidget(sessionState == PlaybackStateCompat.STATE_PLAYING
                || sessionState == PlaybackStateCompat.STATE_BUFFERING && mPlayer.getPlayWhenReady());
    }

    /** MEETUBE(widget): the home screen's Now playing follows the lock screen's. */
    private void syncWidget(boolean playing) {
        Video video = mPresenter != null ? mPresenter.getVideo() : null;
        if (video == null) {
            return;
        }
        NowPlayingWidget.show(getApplicationContext(), Helpers.toString(video.getTitleFull()), video.getAuthor(),
                art(artworkUrl(video)), playing, mContentIntent);
        // MEETUNE(resume, widgets): a MeeTune song is kept with where it is, for after the app closes.
        if (com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.isMusic(video)) {
            com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusic.saveResume(getApplicationContext(), video,
                    mPlayer.getCurrentPosition(), mPlayer.getDuration(), playing);
            com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicWidget.show(getApplicationContext(), Helpers.toString(video.getTitleFull()),
                    video.getAuthor(), art(artworkUrl(video)), playing, mContentIntent);
        } else {
            com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicWidget.idle(getApplicationContext());
        }
    }

    private String metadataKey() {
        Video video = mPresenter != null ? mPresenter.getVideo() : null;
        return video == null ? "" : video.videoId + '|' + video.getTitleFull() + '|' + video.getAuthor() + '|'
                + video.getSecondTitleFull() + '|' + video.getCardImageUrl() + '|'
                + System.identityHashCode(art(artworkUrl(video))) + '|' + (mPlayer != null ? mPlayer.getDuration() : 0);
    }

    private MediaMetadataCompat buildMetadata() {
        Video video = mPresenter != null ? mPresenter.getVideo() : null;
        if (video == null) {
            return null;
        }

        MediaMetadataCompat.Builder builder = new MediaMetadataCompat.Builder();
        builder.putString(MediaMetadataCompat.METADATA_KEY_TITLE, video.getTitleFull());
        builder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, video.getTitleFull());
        builder.putString(MediaMetadataCompat.METADATA_KEY_ARTIST, video.getAuthor());
        builder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE,
                Helpers.toString(video.getSecondTitleFull()));
        builder.putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, video.getCardImageUrl());
        Bitmap art = art(artworkUrl(video));
        if (art != null) {
            builder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art);
        }
        // Duration for the lock-screen / media-control scrubber. The player returns C.TIME_UNSET
        // (negative) until the timeline is known, so only publish a real positive duration.
        long durationMs = mPlayer != null ? mPlayer.getDuration() : 0;
        if (durationMs > 0) {
            builder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs);
        }
        return builder.build();
    }

    /** The cover loaded for url, or null. A recycled one is dropped, so it loads again (#660). */
    @Nullable
    private Bitmap art(String url) {
        Bitmap art = mArtwork.get(url);
        if (art != null && art.isRecycled()) {
            mArtwork.clear();
            return null;
        }
        return art;
    }

    /** Load the current video thumbnail as the notification/lock-screen large icon (async, cached). */
    @Nullable
    private Bitmap loadArt(PlayerNotificationManager.BitmapCallback callback) {
        Video video = mPresenter != null ? mPresenter.getVideo() : null;
        String url = artworkUrl(video);

        if (TextUtils.isEmpty(url)) {
            mArtwork.clear();
            if (mArtTarget != null) {
                Glide.with(getApplicationContext()).clear(mArtTarget);
                mArtTarget = null;
            }
            return null;
        }

        // Serve the cached bitmap synchronously for the same video.
        Bitmap art = art(url);
        if (art != null) {
            return art;
        }

        // Each notification update supplies a new callback (older ones can be ignored by Media3).
        // Keep the latest callback while the same URL is loading instead of restarting its request.
        // MEETUBE(issue #660): not callback.onBitmap. Media3 builds from that bitmap later, in a posted
        // message, and some phones crashed there on a recycled one ("Can't copy a recycled bitmap").
        // A rebuild asks getCurrentLargeIcon again, and art() checks the cover at that very moment.
        final long request = mArtwork.request(url, bitmap -> {
            if (mNotificationManager != null) mNotificationManager.invalidate();
        });
        if (request == 0) {
            return null;
        }

        // Cancel any in-flight art load before starting a new one (avoids leaking the target).
        if (mArtTarget != null) {
            Glide.with(getApplicationContext()).clear(mArtTarget);
            mArtTarget = null;
        }

        // Bounded target size + .override() so Glide decodes a downscaled bitmap, not SIZE_ORIGINAL.
        mArtTarget = new CustomTarget<Bitmap>(ART_SIZE_PX, ART_SIZE_PX) {
            @Override
            public void onResourceReady(Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
                // MEETUBE(issue #275): our own copy. Glide recycles `resource` once this target is
                // cleared (the next video's load), while the notification and session still hold it:
                // "Can't copy a recycled bitmap" in NotificationCompat.build, on every video.
                Bitmap own = resource.copy(Bitmap.Config.ARGB_8888, false);
                if (own == null) {
                    mArtwork.fail(request);
                    return;
                }
                Video selectedVideo = mPresenter != null ? mPresenter.getVideo() : null;
                if (mArtwork.complete(request, artworkUrl(selectedVideo), own)) {
                    // Artwork can arrive after the last player event. Publish it to the lock screen
                    // now, with the same video identity check used by the notification cache.
                    if (mMediaSession != null) {
                        postSyncSession();
                    }
                }
            }

            @Override
            public void onLoadFailed(@Nullable android.graphics.drawable.Drawable errorDrawable) {
                mArtwork.fail(request);
            }

            @Override
            public void onLoadCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
                // no-op
            }
        };

        Glide.with(getApplicationContext())
                .asBitmap()
                .load(url)
                .override(ART_SIZE_PX, ART_SIZE_PX)
                // MEETUBE: a hardware bitmap's copy below is a GPU readback, ~250 ms of the main thread.
                .disallowHardwareConfig()
                .into(mArtTarget);

        return null;
    }

    private static String artworkUrl(Video video) {
        return ClickbaitRemover.fitThumbnail(video != null ? video.getCardImageUrl() : null,
                ART_SIZE_PX);
    }

    /** Media keys sent to the session's receiver go to the live session; with none playing, nothing. */
    public static class MediaButtons extends android.content.BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            android.view.KeyEvent key = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
            MediaSessionCompat session = NowPlayingWidget.sSession;
            if (key != null && session != null) {
                session.getController().dispatchMediaButtonEvent(key);
            }
        }
    }
}
