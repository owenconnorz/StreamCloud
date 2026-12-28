package com.newtube.mobile.ui.meetune;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Compatibility entry point for installs that still target the original MeeTune component name.
 */
public final class MeeTuneActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent launch = getIntent() == null ? new Intent() : new Intent(getIntent());
        launch.setClassName(this, "com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicActivity");
        startActivity(launch);
        finish();
    }
}
