package com.streamcloud.app.data.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class UpdateApkCleanupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            UpdateApkCleanup.cleanupAfterInstallerReturns(context.applicationContext)
        }
    }
}
