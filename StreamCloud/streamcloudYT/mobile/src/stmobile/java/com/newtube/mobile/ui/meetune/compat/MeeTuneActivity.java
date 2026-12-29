package com.newtube.mobile.ui.meetune;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Compatibility entry point for saved Android components that still target the former activity.
 * Forward the original intent to the new MeeTune screen.
 */
public final class MeeTuneActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent launch = getIntent() == null ? new Intent() : new Intent(getIntent());
        launch.setClassName(this, "com.streamcloud.app.MainActivity");
        launch.putExtra("com.streamcloud.app.EXTRA_NAVIGATION_ROUTE", "music");
        launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(launch);
        finish();
    }
}
