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
        launch.setClassName(this, "com.nuvio.tv.MainActivity");
        startActivity(launch);
        finish();
    }
}
