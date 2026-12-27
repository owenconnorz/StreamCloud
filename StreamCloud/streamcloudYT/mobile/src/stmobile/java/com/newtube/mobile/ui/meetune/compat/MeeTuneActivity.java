package com.newtube.mobile.ui.meetune;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicActivity;

/**
 * Compatibility entry point for saved Android components that still target the former activity.
 * Forward the original intent to the canonical StreamCloud Music activity.
 */
public final class MeeTuneActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent launch = getIntent() == null ? new Intent() : new Intent(getIntent());
        launch.setClass(this, StreamCloudMusicActivity.class);
        startActivity(launch);
        finish();
    }
}
