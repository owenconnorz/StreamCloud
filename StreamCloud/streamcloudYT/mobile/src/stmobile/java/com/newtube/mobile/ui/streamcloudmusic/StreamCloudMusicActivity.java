package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Intent;
import android.os.Bundle;

/**
 * Canonical StreamCloud Music entry point. The previous activity remains registered so saved
 * Android intents from earlier versions still open the same screen.
 */
public final class StreamCloudMusicActivity extends StreamCloudMusicActivityBase {
      private static final String EXTRA_SPOTIFY_SESSION_COOKIE =
              "com.streamcloud.app.extra.SPOTIFY_SESSION_COOKIE";

      @Override
      protected void onCreate(Bundle state) {
          importSpotifySession(getIntent());
          super.onCreate(state);
      }

      @Override
      protected void onNewIntent(Intent intent) {
          importSpotifySession(intent);
          setIntent(intent);
          super.onNewIntent(intent);
      }

      private static void importSpotifySession(Intent intent) {
          if (intent == null || !intent.hasExtra(EXTRA_SPOTIFY_SESSION_COOKIE)) return;
          String cookie = intent.getStringExtra(EXTRA_SPOTIFY_SESSION_COOKIE);
          if (cookie != null) StreamCloudMusicSpotify.importSessionCookie(cookie);
          intent.removeExtra(EXTRA_SPOTIFY_SESSION_COOKIE);
      }
    }
