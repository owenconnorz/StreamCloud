package com.newtube.mobile.ui.streamcloudmusic;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Compatibility redirect for old callers; the old native Music page no longer exists. */
public final class StreamCloudMusicActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent launch = getIntent() == null ? new Intent() : new Intent(getIntent());
        launch.setClassName(this, "com.streamcloud.app.ui.MusicSourcePickerActivity");
        launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(launch);
        finish();
    }
}
