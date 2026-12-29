package com.newtube.mobile.ui.streamcloudmusic;

import android.app.Activity;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomnavigation.BottomNavigationView;

/** StreamCloud Music's compact player and in-screen navigation bar. */
public final class StreamCloudMusicMiniPill extends StreamCloudMusicMiniPillBase {
    public StreamCloudMusicMiniPill(Activity activity, View navGlass, BottomNavigationView nav, RecyclerView list, Runnable search) {
        super(activity, navGlass, nav, list, search);
    }
}
