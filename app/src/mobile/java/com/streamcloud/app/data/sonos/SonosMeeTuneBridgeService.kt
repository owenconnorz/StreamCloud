package com.streamcloud.app.data.sonos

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
import com.newtube.mobile.casting.SonosBridgeProtocol
import com.newtube.mobile.casting.SonosPlaybackSource
import com.streamcloud.app.cast.MusicRemoteCast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet

/** Runs beside MeeTube's player and exposes StreamCloud Music's Sonos transport to its picker. */
class StreamCloudMusicSonosBridgeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clients = CopyOnWriteArraySet<Messenger>()
    private val incoming = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            handleRequest(message)
        }
    })

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            combine(
                SonosRepository.castState,
                SonosRepository.isSonosPlaying,
            ) { state, playing ->
                snapshot(state, playing)
            }.collect(::publish)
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
            SonosBridgeProtocol.MSG_REGISTER -> {
                if (replyTo != null) {
                    clients.add(replyTo)
                    sendSnapshot(replyTo)
                }
            }

            SonosBridgeProtocol.MSG_UNREGISTER -> {
                if (replyTo != null) clients.remove(replyTo)
            }

            SonosBridgeProtocol.MSG_DISCOVER ->
                SonosRepository.startDiscovery(applicationContext, forceRefresh = true)

            SonosBridgeProtocol.MSG_CONNECT -> connectToRequestedDevice(message.data)

            SonosBridgeProtocol.MSG_TOGGLE_PLAYBACK -> {
                if (SonosRepository.isSonosPlaying.value) SonosRepository.pause()
                else SonosRepository.resume()
            }

            SonosBridgeProtocol.MSG_DISCONNECT -> {
                SonosRepository.disconnect(resumeOnPhone = true)
                SonosPlaybackSource.clear()
                SonosRepository.startDiscovery(applicationContext, forceRefresh = true)
            }

            SonosBridgeProtocol.MSG_CANCEL_CONNECTION ->
                SonosRepository.cancelConnection(applicationContext)

            else -> Log.w(TAG, "Ignoring unsupported Sonos bridge message ${message.what}")
        }
    }

    private fun connectToRequestedDevice(data: Bundle) {
        val track = SonosPlaybackSource.trackInfo()
        val player = SonosPlaybackSource.player()
        if (player == null || track == null || !track.isStreamCloudMusic() || track.videoId.isBlank()) {
            publishError("Open a StreamCloud Music song before connecting to Sonos.")
            return
        }
        val videoId = track.videoId

        val udn = data.getString(SonosBridgeProtocol.KEY_UDN).orEmpty()
        val name = data.getString(SonosBridgeProtocol.KEY_NAME).orEmpty()
        val host = data.getString(SonosBridgeProtocol.KEY_HOST).orEmpty()
        val port = data.getInt(SonosBridgeProtocol.KEY_PORT, 1400)
        val displayName = data.getString(SonosBridgeProtocol.KEY_DISPLAY_NAME)
            ?.takeIf { it.isNotBlank() } ?: name
        if (udn.isBlank() || name.isBlank() || host.isBlank()) {
            publishError("The selected Sonos speaker details are incomplete.")
            return
        }

        MusicRemoteCast.handOffToSonos {
            SonosRepository.connect(
                context = applicationContext,
                device = SonosDevice(udn = udn, name = name, host = host, port = port),
                videoId = videoId,
                title = track.title,
                watchUrl = "https://www.youtube.com/watch?v=$videoId",
                displayName = displayName,
                queuePlayerOverride = player,
                currentTrackProvider = {
                    SonosPlaybackSource.trackInfo()?.let { current ->
                        val currentId = current.videoId
                        if (currentId.isBlank() || !current.isStreamCloudMusic()) null else Triple(
                            currentId,
                            current.title,
                            "https://www.youtube.com/watch?v=$currentId",
                        )
                    }
                },
            )
        }
    }

    private fun snapshot(
        state: SonosRepository.CastState,
        playing: Boolean,
    ): Bundle = Bundle().apply {
        putBoolean(SonosBridgeProtocol.KEY_PLAYING, playing)
        when (state) {
            SonosRepository.CastState.Idle -> putString(SonosBridgeProtocol.KEY_STATUS, "idle")
            SonosRepository.CastState.Discovering -> putString(SonosBridgeProtocol.KEY_STATUS, "discovering")
            is SonosRepository.CastState.DevicesFound -> {
                putString(SonosBridgeProtocol.KEY_STATUS, "devices")
                putBoolean(SonosBridgeProtocol.KEY_REFRESHING, state.isRefreshing)
                putString(SonosBridgeProtocol.KEY_WARNING, state.refreshWarning)
                val targets = ArrayList<Bundle>()
                val seen = mutableSetOf<String>()
                state.groups.forEach { group ->
                    val device = group.coordinatorDevice
                    if (seen.add(device.udn)) {
                        targets += target(device, group.displayName)
                    }
                }
                state.devices.forEach { device ->
                    if (seen.add(device.udn)) targets += target(device, device.name)
                }
                putParcelableArrayList(SonosBridgeProtocol.KEY_TARGETS, targets)
            }

            SonosRepository.CastState.Connecting ->
                putString(SonosBridgeProtocol.KEY_STATUS, "connecting")

            is SonosRepository.CastState.Casting -> {
                putString(SonosBridgeProtocol.KEY_STATUS, "casting")
                putString(SonosBridgeProtocol.KEY_NAME, state.device.name)
                putString(SonosBridgeProtocol.KEY_DISPLAY_NAME, state.displayName)
                putString(SonosBridgeProtocol.KEY_TITLE, state.title)
                putString(SonosBridgeProtocol.KEY_WARNING, state.warning)
                putString(SonosBridgeProtocol.KEY_UDN, state.device.udn)
                putString(SonosBridgeProtocol.KEY_HOST, state.device.host)
                putInt(SonosBridgeProtocol.KEY_PORT, state.device.port)
            }

            is SonosRepository.CastState.Error -> {
                putString(SonosBridgeProtocol.KEY_STATUS, "error")
                putString(SonosBridgeProtocol.KEY_ERROR, state.message)
            }
        }
    }

    private fun target(device: SonosDevice, displayName: String) = Bundle().apply {
        putString(SonosBridgeProtocol.KEY_UDN, device.udn)
        putString(SonosBridgeProtocol.KEY_NAME, device.name)
        putString(SonosBridgeProtocol.KEY_HOST, device.host)
        putInt(SonosBridgeProtocol.KEY_PORT, device.port)
        putString(SonosBridgeProtocol.KEY_DISPLAY_NAME, displayName)
    }

    private fun sendSnapshot(client: Messenger) {
        val state = SonosRepository.castState.value
        val bundle = snapshot(
            state = state,
            playing = SonosRepository.isSonosPlaying.value,
        )
        send(client, bundle)
    }

    private fun publish(bundle: Bundle) {
        clients.forEach { send(it, bundle) }
    }

    private fun publishError(message: String) {
        publish(Bundle().apply {
            putString(SonosBridgeProtocol.KEY_STATUS, "error")
            putString(SonosBridgeProtocol.KEY_ERROR, message)
        })
    }

    private fun send(client: Messenger, bundle: Bundle) {
        try {
            client.send(Message.obtain(null, SonosBridgeProtocol.MSG_STATE).apply {
                data = Bundle(bundle)
            })
        } catch (failure: RemoteException) {
            Log.d(TAG, "Removing disconnected Sonos picker", failure)
            clients.remove(client)
        }
    }

    private companion object {
        const val TAG = "StreamCloudMusicSonosBridge"
    }
}
