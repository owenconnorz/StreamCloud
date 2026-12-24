// Background audio (the viewer's setting) while another app is in front: Android freezes or ends an app that is off the
// screen, the video's sound with it, unless a service of the app's says it plays (a foreground one, with the notice
// Android asks of it). Nothing is done here but that: the player and the page stay the activity's (MainActivity
// keepOn, which starts this as the app goes off the screen with a video playing, and ends it).

package io.yash.meetube.tv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

public final class PlayOn extends Service {
    private static final String CHANNEL = "playing";
    private static final int NOTICE = 7103;

    /** Called with the app still in front, or just off it: an ordinary start, which Android takes then (a foreground
     * start would end the app where the viewer is back before the service has run) */
    static void start(Context c) {
        try {
            c.startService(new Intent(c, PlayOn.class));
        } catch (RuntimeException e) {
            // (too late for Android: the sound goes on as long as Android lets it)
            Log.w("MeeTube", "background audio without its service: " + e);
        }
    }

    static void stop(Context c) {
        c.stopService(new Intent(c, PlayOn.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        try {
            startForeground(NOTICE, notice());
        } catch (RuntimeException e) {
            Log.w("MeeTube", "background audio without its service: " + e);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @SuppressWarnings("deprecation")
    private Notification notice() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(
                    new NotificationChannel(CHANNEL, "Background audio", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int fixed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0;
        return b.setSmallIcon(R.drawable.icon).setContentTitle("StreamCloud is playing").setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, fixed)).build();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
