package com.streamcloud.app.cast

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.util.Log
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.CastContext
import com.newtube.mobile.casting.MusicCastBridgeProtocol
import com.newtube.mobile.casting.SonosPlaybackSource
import com.streamcloud.app.data.ytmusic.YtPlayback
import com.streamcloud.app.data.sonos.SonosRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet

/** Connects MeeTube's live player to Google Cast and Android audio routes. */
class StreamCloudMusicCastBridgeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clients = CopyOnWriteArraySet<Messenger>()
    private var mediaRouter: MediaRouter? = null
    private var routeSelector = MediaRouteSelector.EMPTY
    private val incoming = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            handleRequest(message)
        }
    })

    override fun onCreate() {
        super.onCreate()
        startRouteDiscovery()
        scope.launch {
            combine(MusicRemoteCast.state, MusicRemoteCast.remoteState) { state, playback ->
                stateBundle(state, playback?.isPlaying ?: false)
            }.collect(::publish)
        }
    }

    override fun onBind(intent: Intent?): IBinder = incoming.binder

    override fun onDestroy() {
        mediaRouter?.removeCallback(routeCallback)
        mediaRouter = null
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

            MusicCastBridgeProtocol.MSG_CONNECT_GOOGLE ->
                connectGoogle(message.data.getString(MusicCastBridgeProtocol.KEY_ROUTE_ID).orEmpty())

            MusicCastBridgeProtocol.MSG_SELECT_BLUETOOTH ->
                selectBluetooth(message.data.getString(MusicCastBridgeProtocol.KEY_ROUTE_ID).orEmpty())

            MusicCastBridgeProtocol.MSG_TOGGLE_PLAYBACK ->
                MusicRemoteCast.togglePlayPause()

            MusicCastBridgeProtocol.MSG_DISCONNECT ->
                MusicRemoteCast.disconnect(resumeOnPhone = true)

            MusicCastBridgeProtocol.MSG_REFRESH_ROUTES ->
                sendSnapshotToAll()

            else -> Log.w(TAG, "Ignoring unsupported music cast message ${message.what}")
        }
    }

    private fun startRouteDiscovery() {
        val router = MediaRouter.getInstance(applicationContext)
        mediaRouter = router
        try {
            val castContext = CastContext.getSharedInstance(applicationContext)
            castContext.mergedSelector?.let { routeSelector = it }
        } catch (failure: Exception) {
            Log.w(TAG, "Google Cast discovery could not start", failure)
        }
        router.addCallback(
            routeSelector,
            routeCallback,
            MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or
                MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
        )
    }

    private val routeCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) =
            sendSnapshotToAll()

        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) =
            sendSnapshotToAll()

        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) =
            sendSnapshotToAll()

        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) =
            sendSnapshotToAll()

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) =
            sendSnapshotToAll()
    }

    private fun connectGoogle(routeId: String) {
        val player = SonosPlaybackSource.player()
        val track = SonosPlaybackSource.trackInfo()
        if (player == null || track == null || !track.isStreamCloudMusic() || track.videoId.isBlank()) {
            publishError("Open a StreamCloud Music song before connecting to Google Cast.")
            return
        }
        if (routeId.isBlank()) {
            publishError("The selected Google Cast route is no longer available.")
            return
        }
        val router = MediaRouter.getInstance(applicationContext)
        val route = router.routes.firstOrNull { it.id == routeId && !it.isBluetooth }
        if (route == null) {
            publishError("The selected Google Cast speaker is no longer available.")
            return
        }

        val item = player.currentMediaItem
        val metadata = item?.mediaMetadata
        val title = metadata?.title?.toString()?.takeIf { it.isNotBlank() } ?: track.title
        val artist = metadata?.artist?.toString().orEmpty()
        val album = metadata?.albumTitle?.toString().orEmpty()
        val artwork = metadata?.artworkUri?.toString()
        SonosRepository.disconnect(resumeOnPhone = false)
        MusicRemoteCast.connectGoogle(
            context = applicationContext,
            route = route,
            player = player,
            videoId = track.videoId,
            title = title,
            watchUrl = YtPlayback.watchUrl(track.videoId),
            artist = artist,
            album = album,
            artworkUrl = artwork,
        )
    }

    private fun selectBluetooth(routeId: String) {
        val player = SonosPlaybackSource.player()
        val track = SonosPlaybackSource.trackInfo()
        if (player == null || track == null || !track.isStreamCloudMusic()) {
            publishError("Open a StreamCloud Music song before choosing Bluetooth output.")
            return
        }
        val router = MediaRouter.getInstance(applicationContext)
        val route = router.routes.firstOrNull { it.id == routeId && it.isBluetooth }
        if (route == null) {
            publishError("The Bluetooth audio route is no longer available. Connect the speaker and try again.")
            return
        }
        SonosRepository.disconnect(resumeOnPhone = false)
        MusicRemoteCast.switchToBluetooth(applicationContext, route, player) {
            publishSnapshot()
        }
    }

    private fun stateBundle(
        state: MusicRemoteCast.State,
        playing: Boolean,
    ) = when (state) {
        MusicRemoteCast.State.Idle -> bluetoothSnapshot(playing)
        is MusicRemoteCast.State.Connecting -> baseSnapshot("connecting", state.name, playing)
        is MusicRemoteCast.State.Casting -> baseSnapshot("casting", state.name, playing).apply {
            putString(MusicCastBridgeProtocol.KEY_TITLE, state.title)
        }
        is MusicRemoteCast.State.Error -> baseSnapshot("error", "", playing).apply {
            putString(MusicCastBridgeProtocol.KEY_ERROR, state.message)
        }
    }.apply(::addAvailableRoutes)

    private fun bluetoothSnapshot(playing: Boolean) = run {
        val selected = mediaRouter?.selectedRoute
        if (selected?.isBluetooth == true) {
            baseSnapshot("bluetooth", selected.name.toString(), playing)
        } else {
            baseSnapshot("idle", "", playing)
        }
    }

    private fun addAvailableRoutes(bundle: android.os.Bundle) {
        val router = mediaRouter ?: return
        val selectedId = router.selectedRoute?.id
        val targets = ArrayList<android.os.Bundle>()
        router.routes.forEach { route ->
            if (route.isDefault || !route.isEnabled) return@forEach
            if (!route.isBluetooth && !route.matchesSelector(routeSelector)) return@forEach
            targets += android.os.Bundle().apply {
                putString(MusicCastBridgeProtocol.KEY_ROUTE_ID, route.id)
                putString(MusicCastBridgeProtocol.KEY_ROUTE_NAME, route.name.toString())
                putBoolean(MusicCastBridgeProtocol.KEY_ROUTE_BLUETOOTH, route.isBluetooth)
                putBoolean(MusicCastBridgeProtocol.KEY_ROUTE_SELECTED, route.id == selectedId)
            }
        }
        bundle.putParcelableArrayList(MusicCastBridgeProtocol.KEY_ROUTES, targets)
    }

    private fun baseSnapshot(status: String, name: String, playing: Boolean) =
        android.os.Bundle().apply {
            putString(MusicCastBridgeProtocol.KEY_STATUS, status)
            putString(MusicCastBridgeProtocol.KEY_NAME, name)
            putBoolean(MusicCastBridgeProtocol.KEY_PLAYING, playing)
        }

    private fun sendSnapshot(client: Messenger) {
        val state = MusicRemoteCast.state.value
        val playing = MusicRemoteCast.remoteState.value?.isPlaying ?: false
        send(client, stateBundle(state, playing))
    }

    private fun publishSnapshot() {
        sendSnapshotToAll()
    }

    private fun publish(bundle: android.os.Bundle) {
        clients.forEach { send(it, bundle) }
    }

    private fun publishError(message: String) {
        publish(baseSnapshot("error", "", false).apply {
            putString(MusicCastBridgeProtocol.KEY_ERROR, message)
            addAvailableRoutes(this)
        })
    }

    private fun sendSnapshotToAll() {
        clients.forEach(::sendSnapshot)
    }

    private fun send(client: Messenger, bundle: android.os.Bundle) {
        try {
            client.send(Message.obtain(null, MusicCastBridgeProtocol.MSG_STATE).apply {
                data = android.os.Bundle(bundle)
            })
        } catch (failure: RemoteException) {
            Log.d(TAG, "Removing disconnected Music picker", failure)
            clients.remove(client)
        }
    }

    private companion object {
        const val TAG = "StreamCloudMusicCast"
    }
}
