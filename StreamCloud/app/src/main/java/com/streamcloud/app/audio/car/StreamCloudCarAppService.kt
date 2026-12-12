package com.streamcloud.app.audio.car

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import androidx.car.app.R as CarAppR
import com.streamcloud.app.BuildConfig
import com.streamcloud.app.audio.MusicPlaybackService

internal const val ACTION_SHOW_MEDIA_PLAYBACK =
    "androidx.car.app.media.action.SHOW_MEDIA_PLAYBACK"

class StreamCloudCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (BuildConfig.DEBUG) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(CarAppR.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(): Session = StreamCloudCarSession()

    companion object {
        fun isEnabled(context: Context): Boolean =
            context.packageManager.getComponentEnabledSetting(component(context)) !=
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED

        fun setEnabled(context: Context, enabled: Boolean) {
            context.packageManager.setComponentEnabledSetting(
                component(context),
                if (enabled) {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                },
                PackageManager.DONT_KILL_APP,
            )
        }

        private fun component(context: Context) =
            ComponentName(context, StreamCloudCarAppService::class.java)
    }
}

private class StreamCloudCarSession : Session() {
    private lateinit var media: CarMediaConnection

    override fun onCreateScreen(intent: Intent): Screen {
        if (!::media.isInitialized) {
            media = CarMediaConnection(carContext, lifecycle)
        }
        val home = CarBrowseScreen(
            carContext = carContext,
            media = media,
            parentId = MusicPlaybackService.ROOT_ID,
            title = carContext.getString(com.streamcloud.app.R.string.app_name),
        )
        if (intent.action != ACTION_SHOW_MEDIA_PLAYBACK) return home
        carContext.getCarService(ScreenManager::class.java).push(home)
        return CarNowPlayingScreen(carContext, media)
    }

    override fun onNewIntent(intent: Intent) {
        if (intent.action != ACTION_SHOW_MEDIA_PLAYBACK) return
        val screens = carContext.getCarService(ScreenManager::class.java)
        if (screens.top !is CarNowPlayingScreen) {
            screens.pushWithinLimit(CarNowPlayingScreen(carContext, media))
        }
    }
}

