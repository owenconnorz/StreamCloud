package com.newtube.mobile.ui.common;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * MEETUBE(shake report): a couple of shakes of the phone, on any screen of the app, offers to send
 * the diagnostic log (About's "Send log") in the app's frosted dialog, to report a bug right
 * where it happened. The accelerometer listens only while a screen of ours is in front.
 */
public final class ShakeReport implements SensorEventListener, Application.ActivityLifecycleCallbacks {
    /** Shaking reads 2-4 g on a Pixel (logged); a phone carried or tilted stays near 1 g. */
    private static final float JOLT_G = 2f;
    /** A swing of the shake: a strong jolt. Four of them is a couple of back-and-forth shakes. */
    private static final float SWING_G = 2.5f;
    private static final int SWINGS = 4;
    /** Jolts come every ~70 ms while shaking; a quieter gap than this ends the shake. */
    private static final long GAP_MS = 500;
    private static final long MIN_MS = 500;
    /** After an offer, another shake is a new one (not the same shake running on). */
    private static final long COOLDOWN_MS = 8000;

    @Nullable
    private Activity mResumed;
    private long mShakeAt;
    private long mLastJolt;
    private int mSwings;
    private long mOfferedAt = -COOLDOWN_MS;

    /** Settings > Advanced > Shake to report a bug: on unless turned off. */
    public static boolean isOn(Context context) {
        return context.getSharedPreferences("meetube_shake", Context.MODE_PRIVATE).getBoolean("on", true);
    }

    public static void setOn(Context context, boolean on) {
        context.getSharedPreferences("meetube_shake", Context.MODE_PRIVATE).edit().putBoolean("on", on).apply();
    }

    public static void install(Application app) {
        app.registerActivityLifecycleCallbacks(new ShakeReport());
    }

    /**
     * MEETUBE: the accelerometer stays on from one screen of ours to the next. Turning it off as one
     * paused and on as the next resumed took ~110 ms of the main thread on a vivo, as a song opened.
     */
    private final android.os.Handler mHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    @Nullable
    private SensorManager mListening;
    private final Runnable mStop = this::stop;

    private void stop() {
        if (mListening != null) {
            mListening.unregisterListener(this);
            mListening = null;
        }
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        mHandler.removeCallbacks(mStop);
        SensorManager sensors = (SensorManager) activity.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
        Sensor accelerometer = sensors != null ? sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        if (accelerometer == null || !isOn(activity)) {
            stop();
            return;
        }
        mResumed = activity;
        mSwings = 0;
        mLastJolt = 0;
        if (mListening == null) {
            sensors.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
            mListening = sensors;
        }
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
        if (mResumed != activity) {
            return;
        }
        mResumed = null;
        mHandler.postDelayed(mStop, 1000); // the next screen's resume keeps it on
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float x = event.values[0], y = event.values[1], z = event.values[2];
        float g = (float) Math.sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH;
        if (g < JOLT_G) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - mLastJolt > GAP_MS) {
            mShakeAt = now; // a new shake begins
            mSwings = 0;
        }
        mLastJolt = now;
        if (g >= SWING_G) {
            mSwings++;
        }
        if (mSwings >= SWINGS && now - mShakeAt >= MIN_MS && now - mOfferedAt >= COOLDOWN_MS) {
            mSwings = 0;
            mOfferedAt = now;
            offer();
        }
    }

    private void offer() {
        Activity activity = mResumed;
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || !isOn(activity)) {
            return;
        }
        // Just the round bug button from About, on the alerts' glass: watched before it shows, so
        // SheetGlass frosts it as it attaches.
        android.view.View button = android.view.LayoutInflater.from(activity).inflate(R.layout.mobile_shake_report, null);
        androidx.appcompat.app.AlertDialog dialog = Haptics.watch(
                new MaterialAlertDialogBuilder(activity, R.style.MobileAlertDialog).setView(button).create());
        SheetGlass.alwaysGlass(dialog);
        button.findViewById(R.id.mobile_shake_report_send).setOnClickListener(v -> {
            dialog.dismiss();
            ReportForm.show(activity);
        });
        dialog.show();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
    }

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
    }
}
