package com.nuvio.tv.youtube

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.Executors

/**
 * Serves a track's DASH manifest on the loopback address: the engine makes it, the player wants a URL, so it is held here
 * and handed out as `http://127.0.0.1:<port>/yt/<videoId>.mpd`. Only the device itself can reach it.
 */
object YouTubeMpdServer {
    /** Holds more than MusicStreamResolver remembers, so a remembered link always has its manifest. */
    private val manifests = Collections.synchronizedMap(object : LinkedHashMap<String, ByteArray>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, ByteArray>) = size > 128
    })
    private val pool = Executors.newCachedThreadPool()

    @Volatile private var server: ServerSocket? = null

    /** Stores [mpd] and returns the URL to play it from. */
    @Synchronized
    fun publish(videoId: String, mpd: ByteArray): String {
        manifests[videoId] = YouTubeAudioTracks.tidy(mpd)
        return "http://127.0.0.1:${ensureStarted().localPort}/yt/$videoId.mpd"
    }

    private fun ensureStarted(): ServerSocket {
        server?.takeIf { !it.isClosed }?.let { return it }
        val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        server = socket
        Thread({
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                pool.execute { runCatching { handle(client) } }
            }
        }, "yt-mpd-server").apply { isDaemon = true }.start()
        return socket
    }

    private fun handle(client: Socket) = client.use { c ->
        val request = c.getInputStream().bufferedReader().readLine().orEmpty()
        val body = Regex("""GET /yt/([^./ ]+)\.mpd""").find(request)?.let { manifests[it.groupValues[1]] }
        val head = if (body == null) "HTTP/1.1 404 Not Found\r\nContent-Length: 0"
        else "HTTP/1.1 200 OK\r\nContent-Type: application/dash+xml\r\nContent-Length: ${body.size}"
        c.getOutputStream().apply {
            write("$head\r\nConnection: close\r\n\r\n".toByteArray())
            body?.let(::write)
            flush()
        }
    }
}
