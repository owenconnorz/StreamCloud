package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Intent;

import androidx.annotation.Nullable;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

/**
 * MEETUBE(issue #432): keeps Discover's song playing with the app in the background. media3 posts the
 * media notification and holds the foreground while it plays; Discover owns the session and its player.
 */
class StreamCloudMusicDiscoverServiceBase extends MediaSessionService {
    @Nullable static MediaSession sSession;

    /** Where a tap on any of the app's media notifications goes while the reel plays; null without one. */
    @Nullable
    public static android.app.PendingIntent reelActivity() {
        MediaSession session = sSession;
        return session != null ? session.getSessionActivity() : null;
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        MediaSession session = sSession;
        if (session == null) { // a restart after the process died: Discover is gone with its player
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!isSessionAdded(session)) addSession(session);
        return super.onStartCommand(intent, flags, startId);
    }

    @Nullable
    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return sSession;
    }
}
