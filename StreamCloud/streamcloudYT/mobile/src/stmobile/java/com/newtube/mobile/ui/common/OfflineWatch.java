package com.newtube.mobile.ui.common;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

import com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure;

/**
 * MEETUBE(issue #301): runs {@code onChange} on the main thread when the phone may have gone
 * offline or come back (Wi-Fi and data off, airplane mode), a second after the change, since a
 * Wi-Fi to data handover is "lost" for a moment. Start it in onResume, stop it in onPause.
 */
public final class OfflineWatch extends ConnectivityManager.NetworkCallback {
    private final Context mContext;
    private final Runnable mOnChange;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    public OfflineWatch(Context context, Runnable onChange) {
        mContext = context.getApplicationContext();
        mOnChange = onChange;
    }

    public static boolean offline(Context context) {
        return !LoadFailure.hasValidatedNetwork(context);
    }

    public void start() {
        try {
            manager().registerDefaultNetworkCallback(this);
        } catch (RuntimeException ignored) { // already registered
        }
        mOnChange.run();
    }

    public void stop() {
        try {
            manager().unregisterNetworkCallback(this);
        } catch (RuntimeException ignored) { // never registered
        }
        mHandler.removeCallbacks(mOnChange);
    }

    @Override
    public void onLost(Network network) {
        recheck();
    }

    @Override
    public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
        recheck();
    }

    private void recheck() {
        mHandler.removeCallbacks(mOnChange);
        mHandler.postDelayed(mOnChange, 1000);
    }

    private ConnectivityManager manager() {
        return (ConnectivityManager) mContext.getSystemService(Context.CONNECTIVITY_SERVICE);
    }
}
