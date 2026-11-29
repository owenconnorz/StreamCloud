package com.streamcloud.app.cast.dlna

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object DlnaRepository {

    private const val TAG = "DlnaRepository"

    sealed interface State {
        object Idle : State
        data class Discovering(val devices: List<DlnaDevice> = emptyList()) : State
        data class Ready(
            val devices: List<DlnaDevice>,
            val refreshWarning: String? = null,
        ) : State
    }

    private const val DISCOVERY_REFRESH_INTERVAL_MS = 60_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var discoveryJob: Job? = null
    @Volatile private var lastDiscoveryCompletedAtMs = 0L

    private val _selectedDevice = MutableStateFlow<DlnaDevice?>(null)
    val selectedDevice: StateFlow<DlnaDevice?> = _selectedDevice.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private var pollJob: Job? = null

    @Synchronized
    fun discover(context: Context, forceRefresh: Boolean = false) {
        if (discoveryJob?.isActive == true) return
        val cachedDevices = when (val current = _state.value) {
            is State.Discovering -> current.devices
            is State.Ready -> current.devices
            State.Idle -> emptyList()
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (
            !forceRefresh &&
            lastDiscoveryCompletedAtMs > 0L &&
            now - lastDiscoveryCompletedAtMs < DISCOVERY_REFRESH_INTERVAL_MS
        ) return

        _state.value = State.Discovering(cachedDevices)
        discoveryJob = scope.launch {
            try {
                val found = DlnaDiscovery.discover(context.applicationContext)
                Log.d(TAG, "Discovered ${found.size} DLNA device(s)")
                lastDiscoveryCompletedAtMs = android.os.SystemClock.elapsedRealtime()
                val devices = found.ifEmpty { cachedDevices }
                val warning = if (found.isEmpty() && cachedDevices.isNotEmpty()) {
                    "No devices responded. Showing saved devices."
                } else {
                    null
                }
                _state.value = State.Ready(devices, warning)
            } catch (e: Exception) {
                Log.w(TAG, "DLNA discovery failed: ${e.message}")
                lastDiscoveryCompletedAtMs = android.os.SystemClock.elapsedRealtime()
                _state.value = State.Ready(
                    cachedDevices,
                    if (cachedDevices.isNotEmpty()) {
                        "Could not refresh. Showing saved devices."
                    } else {
                        null
                    },
                )
            } finally {
                discoveryJob = null
            }
        }
    }

    fun selectDevice(device: DlnaDevice?) {
        _selectedDevice.value = device
        if (device == null) {
            pollJob?.cancel()
            pollJob = null
            _isPlaying.value = false
            _positionMs.value = 0L
            _durationMs.value = 0L
        }
    }

    fun startPolling() {
        val device = _selectedDevice.value ?: return
        pollJob?.cancel()
        pollJob = scope.launch {
            while (true) {
                val info = runCatching { DlnaController.getPositionInfo(device) }.getOrNull()
                val state = runCatching { DlnaController.getTransportState(device) }.getOrNull()
                if (info != null) {
                    // A renderer can briefly return an empty/zero position while it is
                    // transitioning tracks. Keep the last valid receiver values during that
                    // gap so the phone UI does not jump back to 0:00.
                    if (info.positionMs >= 0L) _positionMs.value = info.positionMs
                    if (info.durationMs > 0L) _durationMs.value = info.durationMs
                }
                if (state != null) {
                    _isPlaying.value = state == "PLAYING"
                }
                kotlinx.coroutines.delay(1_000)
            }
        }
    }

    fun resetPlaybackState() {
        _isPlaying.value = false
        _positionMs.value = 0L
        _durationMs.value = 0L
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }
}
