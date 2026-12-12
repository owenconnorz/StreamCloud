package com.streamcloud.app.data.updater

import android.app.BroadcastOptions
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UpdateInstallEvent(
    val sessionId: Int,
    val status: Int,
    val message: String?,
    val confirmationIntent: Intent? = null,
)

object UpdateInstallEvents {
    private val mutable = MutableStateFlow<UpdateInstallEvent?>(null)
    val state = mutable.asStateFlow()

    internal fun publish(event: UpdateInstallEvent) {
        mutable.value = event
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_RESULT) return
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val confirmation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

        UpdateInstallEvents.publish(
            UpdateInstallEvent(sessionId, status, message, confirmation),
        )
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> confirmation?.let {
                openConfirmationOrNotify(context, sessionId, it)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                UpdateApkCleanup.clearPendingInstall(context)
                UpdateApkCleanup.deleteManagedApks(context.cacheDir)
            }
            else -> UpdateApkCleanup.clearPendingInstall(context)
        }
    }

    private fun openConfirmationOrNotify(context: Context, sessionId: Int, confirmation: Intent) {
        val allowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                val options = BroadcastOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        BroadcastOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                    )
                }
                context.startActivity(
                    Intent(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    options.toBundle(),
                )
                true
            }.getOrDefault(false)
        } else {
            runCatching {
                context.startActivity(Intent(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
        }
        if (allowed || !notificationsAllowed(context)) return

        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "App updates", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            sessionId,
            Intent(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            sessionId,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Confirm StreamCloud update")
                .setContentText("Tap to continue the Android installation.")
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun notificationsAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    companion object {
        const val ACTION_INSTALL_RESULT = "com.streamcloud.app.action.UPDATE_INSTALL_RESULT"
        private const val CHANNEL_ID = "streamcloud-update-install"
    }
}
