package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.network.IPv4FirstDns
import java.util.concurrent.TimeUnit
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol

/** The HTTP client the player and downloads read audio with. */
internal object PlayerPlaybackNetworking {
    private val client by lazy {
        OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 32 })
            .dns(IPv4FirstDns())
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun createHttpClient(): OkHttpClient = client
}
