package com.streamcloud.app.cast

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.util.Log
import androidx.media3.common.Player
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.CastContext
import com.newtube.mobile.casting.MusicCastBridgeProtocol
import com.newtube.mobile.casting.SonosPlaybackSource
import com.streamcloud.app.cast.dlna.DlnaDevice
import com.streamcloud.app.cast.dlna.DlnaRepository
import com.streamcloud.app.data.sonos.SonosRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet

/** Bridges MeeTune's player process to the app's Sonos, Google Cast, and DLNA transports. */
class StreamCloudMusicCastBridgeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clients = CopyOnWriteArraySet<Messenger>()
    private val routes = mutableListOf<MediaRouter.RouteInfo>()
    private val incoming = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) = handleRequest(message)
    })

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            while (isActive) {
                publishSnapshot()
                delay(500L)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = incoming.binder

    override fun onDestroy() {
        scope.cancel()
        clients.clear()
        super.onDestroy()
    }

    private fun handleRequest(message: Message) {
        val replyTo = message.replyTo
        when (message.what) {
            MusicCastBridgeProtocol.MSG_REGISTER -> {
                if (replyTo != null) {
                    clients.add(replyTo)
                    sendSnapshot(replyTo)
                }
            }

            MusicCastBridgeProtocol.MSG_UNREGISTER -> {
                if (replyTo != null) clients.remove(replyTo)
            }

            MusicCastBridgeProtocol.MSG_REFRESH_ROUTES -> {
                refreshRoutes()
                DlnaRepository.discover(applicationContext)
                SonosRepository.startDiscovery(applicationContext)
                publishSnapshot()
            }

            MusicCastBridgeProtocol.MSG_CONNECT_GOOGLE -> connectGoogle(message.data)
            MusicCastBridgeProtocol.MSG_CONNECT_DLNA -> connectDlna(message.data)
            MusicCastBridgeProtocol.MSG_SELECT_BLUETOOTH -> selectBluetooth(message.data)

            MusicCastBridgeProtocol.MSG_TOGGLE_PLAYBACK -> togglePlayback()
            MusicCastBridgeProtocol.MSG_SEEK_TO -> seekTo(
                message.data.getLong(MusicCastBridgeProtocol.KEY_SEEK_POSITION_MS, 0L),
            )
            MusicCastBridgeProtocol.MSG_NEXT -> SonosPlaybackSource.skipNext()
            MusicCastBridgeProtocol.MSG_PREVIOUS -> SonosPlaybackSource.skipPrevious()
            MusicCastBridgeProtocol.MSG_DISCONNECT -> disconnect()
            else -> Log.w(TAG, "Ignoring unsupported music cast message ${message.what}")
        }
    }

    private fun connectGoogle(data: Bundle) {
        val routeId = data.getString(MusicCastBridgeProtocol.KEY_ROUTE_ID).orEmpty()
        val route = routes.firstOrNull { it.id == routeId }
            ?: MediaRouter.getInstance(applicationContext).routes.firstOrNull { it.id == routeId }
        val track = SonosPlaybackSource.trackInfo()
        val player = SonosPlaybackSource.player()
        if (route == null || player == null || track == null ||
            !track.isStreamCloudMusic() || track.videoId.isBlank()
        ) {
            publishError("Open a StreamCloud Music song before connecting to Google Cast.")
            return
        }
        val id = track.videoId
        MusicRemoteCast.connectGoogle(
            context = applicationContext,
            route = route,
            videoId = id,
            title = track.title,
            watchUrl = "https://www.youtube.com/watch?v=$id",
            playerOverride = player,
            currentTrackProvider = ::currentTrack,
        )
    }

    private fun connectDlna(data: Bundle) {
        val udn = data.getString(MusicCastBridgeProtocol.KEY_DEVICE_UDN).orEmpty()
        val device = currentDlnaDevices().firstOrNull { it.udn == udn }
        val track = SonosPlaybackSource.trackInfo()
        val player = SonosPlaybackSource.player()
        if (device == null || player == null || track == null ||
            !track.isStreamCloudMusic() || track.videoId.isBlank()
        ) {
            publishError("Open a StreamCloud Music song before connecting to a DLNA device.")
            return
        }
        val id = track.videoId
        MusicRemoteCast.connectDlna(
            context = applicationContext,
            device = device,
            videoId = id,
            title = track.title,
            watchUrl = "https://www.youtube.com/watch?v=$id",
            playerOverride = player,
            currentTrackProvider = ::currentTrack,
        )
    }

    private fun selectBluetooth(data: Bundle) {
        val routeId = data.getString(MusicCastBridgeProtocol.KEY_ROUTE_ID).orEmpty()
        val route = routes.firstOrNull { it.id == routeId } ?: return
        val player = SonosPlaybackSource.player()
        if (player != null) {
            MusicRemoteCast.switchToBluetooth(
                context = applicationContext,
                route = route,
                onSelected = {},
                playerOverride = player,
            )
        }
    }

    private fun togglePlayback() {
        when {
            SonosRepository.castState.value is SonosRepository.CastState.Casting ->
                if (SonosRepository.isSonosPlaying.value) SonosRepository.pause()
                else SonosRepository.resume()
            MusicRemoteCast.state.value is MusicRemoteCast.State.Casting ->
                MusicRemoteCast.togglePlayPause()
        }
    }

    private fun seekTo(positionMs: Long) {
        when {
            SonosRepository.castState.value is SonosRepository.CastState.Casting ->
                SonosRepository.seek(positionMs)
            MusicRemoteCast.state.value is MusicRemoteCast.State.Casting ->
                MusicRemoteCast.seekTo(positionMs)
        }
    }

    private fun disconnect() {
        if (SonosRepository.castState.value is SonosRepository.CastState.Casting) {
            SonosRepository.disconnect()
        }
        if (MusicRemoteCast.state.value is MusicRemoteCast.State.Casting ||
            MusicRemoteCast.state.value is MusicRemoteCast.State.Connecting
        ) {
            MusicRemoteCast.disconnect()
        }
    }

    private fun currentTrack(): Triple<String, String, String>? =
        SonosPlaybackSource.trackInfo()?.let { track ->
            if (!track.isStreamCloudMusic() || track.videoId.isBlank()) null
            else Triple(
                track.videoId,
                track.title,
                "https://www.youtube.com/watch?v=${track.videoId}",
            )
        }

    private fun refreshRoutes() {
        val router = MediaRouter.getInstance(applicationContext)
        val selector = runCatching {
            CastContext.getSharedInstance(applicationContext).mergedSelector
        }.getOrNull()
        routes.clear()
        routes.addAll(router.routes.filter { route ->
            !route.isDefault && (route.isBluetooth || (selector != null && route.matchesSelector(selector)))
        })
    }

    private fun currentDlnaDevices(): List<DlnaDevice> = when (val state = DlnaRepository.state.value) {
        is DlnaRepository.State.Discovering -> state.devices
        is DlnaRepository.State.Ready -> state.devices
        DlnaRepository.State.Idle -> emptyList()
    }

    private fun snapshot(): Bundle = Bundle().apply {
        putString(MusicCastBridgeProtocol.KEY_STATUS, "idle")
        putBoolean(MusicCastBridgeProtocol.KEY_PLAYING, false)
        putLong(MusicCastBridgeProtocol.KEY_POSITION_MS, 0L)
        putLong(MusicCastBridgeProtocol.KEY_DURATION_MS, 0L)

        when (val state = SonosRepository.castState.value) {
            is SonosRepository.CastState.Casting -> {
                putString(MusicCastBridgeProtocol.KEY_STATUS, "casting")
                putString(MusicCastBridgeProtocol.KEY_DESTINATION, "sonos")
                putString(MusicCastBridgeProtocol.KEY_NAME, state.displayName)
                putString(MusicCastBridgeProtocol.KEY_TITLE, state.title)
                putBoolean(MusicCastBridgeProtocol.KEY_PLAYING, SonosRepository.isSonosPlaying.value)
                putLong(MusicCastBridgeProtocol.KEY_POSITION_MS, SonosRepository.sonosPositionMs.value)
                putLong(MusicCastBridgeProtocol.KEY_DURATION_MS, SonosRepository.sonosDurationMs.value)
            }

            SonosRepository.CastState.Connecting -> {
                putString(MusicCastBridgeProtocol.KEY_STATUS, "connecting")
                putString(MusicCastBridgeProtocol.KEY_NAME, "Sonos")
            }

            is SonosRepository.CastState.Error -> {
                if (MusicRemoteCast.state.value is MusicRemoteCast.State.Idle) {
                    putString(MusicCastBridgeProtocol.KEY_STATUS, "error")
                    putString(MusicCastBridgeProtocol.KEY_ERROR, state.message)
                }
            }

            else -> Unit
        }

        when (val remote = MusicRemoteCast.state.value) {
            is MusicRemoteCast.State.Connecting -> {
                putString(MusicCastBridgeProtocol.KEY_STATUS, "connecting")
                putString(MusicCastBridgeProtocol.KEY_NAME, remote.name)
            }

            is MusicRemoteCast.State.Casting -> {
                val playback = MusicRemoteCast.remoteState.value
                putString(MusicCastBridgeProtocol.KEY_STATUS, "casting")
                putString(
                    MusicCastBridgeProtocol.KEY_DESTINATION,
                    if (remote.destination == MusicRemoteCast.DestinationType.GoogleCast) {
                        "google_cast"
                    } else {
                        "dlna"
                    },
                )
                putString(MusicCastBridgeProtocol.KEY_NAME, remote.name)
                putString(MusicCastBridgeProtocol.KEY_TITLE, remote.title)
                putBoolean(MusicCastBridgeProtocol.KEY_PLAYING, playback?.isPlaying == true)
                putLong(MusicCastBridgeProtocol.KEY_POSITION_MS, playback?.positionMs ?: 0L)
                putLong(MusicCastBridgeProtocol.KEY_DURATION_MS, playback?.durationMs ?: 0L)
            }

            is MusicRemoteCast.State.Error -> {
                putString(MusicCastBridgeProtocol.KEY_STATUS, "error")
                putString(MusicCastBridgeProtocol.KEY_ERROR, remote.message)
            }

            MusicRemoteCast.State.Idle -> Unit
        }

        val routeBundles = ArrayList<Bundle>()
        routes.forEach { route ->
            routeBundles += Bundle().apply {
                putString(MusicCastBridgeProtocol.KEY_ROUTE_ID, route.id)
                putString(MusicCastBridgeProtocol.KEY_ROUTE_NAME, route.name.toString())
                putBoolean(MusicCastBridgeProtocol.KEY_ROUTE_BLUETOOTH, route.isBluetooth)
                putBoolean(
                    MusicCastBridgeProtocol.KEY_ROUTE_SELECTED,
                    MediaRouter.getInstance(applicationContext).selectedRoute?.id == route.id,
                )
            }
        }
        putParcelableArrayList(MusicCastBridgeProtocol.KEY_ROUTES, routeBundles)

        val dlnaBundles = ArrayList<Bundle>()
        currentDlnaDevices().forEach { device ->
            dlnaBundles += Bundle().apply {
                putString(MusicCastBridgeProtocol.KEY_DEVICE_UDN, device.udn)
                putString(MusicCastBridgeProtocol.KEY_DEVICE_NAME, device.name)
                putString(MusicCastBridgeProtocol.KEY_DEVICE_HOST, device.host)
                putInt(MusicCastBridgeProtocol.KEY_DEVICE_PORT, device.port)
                putString(
                    MusicCastBridgeProtocol.KEY_DEVICE_CONTROL_PATH,
                    device.avTransportControlPath,
                )
            }
        }
        putParcelableArrayList(MusicCastBridgeProtocol.KEY_DLNA_DEVICES, dlnaBundles)
    }

    private fun publishSnapshot() {
        if (clients.isEmpty()) return
        val state = snapshot()
        clients.forEach { send(it, state) }
    }

    private fun sendSnapshot(client: Messenger) = send(client, snapshot())

    private fun publishError(message: String) {
        val state = snapshot().apply {
            putString(MusicCastBridgeProtocol.KEY_STATUS, "error")
            putString(MusicCastBridgeProtocol.KEY_ERROR, message)
        }
        clients.forEach { send(it, state) }
    }

    private fun send(client: Messenger, data: Bundle) {
        try {
            client.send(Message.obtain(null, MusicCastBridgeProtocol.MSG_STATE).apply {
                setData(Bundle(data))
            })
        } catch (failure: RemoteException) {
            Log.d(TAG, "Removing disconnected music player client", failure)
            clients.remove(client)
        }
    }

    private companion object {
        const val TAG = "MusicCastBridgeService"
    }
}
