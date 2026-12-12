package com.streamcloud.app.audio.car

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

class CarArtworkProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/*"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Artwork is read-only.")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        require(mode == "r") { "Artwork can only be opened for reading." }
        val context = requireNotNull(context)
        validateCaller(context)
        val source = requireNotNull(uri.getQueryParameter(URL_PARAMETER)) {
            "Artwork URI is missing its source."
        }
        val cacheFile = cachedArtworkFile(context, source)
        if (!cacheFile.isFile || cacheFile.length() == 0L) {
            downloadArtwork(context, source, cacheFile)
        }
        return ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun validateCaller(context: Context) {
        val callerPackages = context.packageManager.getPackagesForUid(Binder.getCallingUid())
            ?.toSet()
            .orEmpty()
        if (callerPackages.none { it in allowedPackages }) {
            throw SecurityException("Only the connected Android Auto host can read car artwork.")
        }
    }

    private fun cachedArtworkFile(context: Context, source: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(source.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val directory = File(context.cacheDir, "android-auto-artwork").apply { mkdirs() }
        return File(directory, "$digest.image")
    }

    private fun downloadArtwork(context: Context, source: String, target: File) {
        val sourceUri = Uri.parse(source)
        val temp = File(target.parentFile, "${target.name}.tmp")
        try {
            when (sourceUri.scheme?.lowercase()) {
                "content" -> {
                    validateLocalArtworkAuthority(context, sourceUri)
                    context.contentResolver.openInputStream(sourceUri)
                        ?.use { input ->
                            temp.outputStream().use { output -> input.copyTo(output) }
                        }
                        ?: error("The source artwork is unavailable.")
                }
                "https" -> downloadHttps(source, temp)
                else -> error("Only HTTPS or local artwork is supported.")
            }
            require(temp.length() in 1..MAX_ARTWORK_BYTES) {
                "Artwork is empty or exceeds the size limit."
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        } catch (error: Exception) {
            temp.delete()
            Log.w(TAG, "Couldn't prepare Android Auto artwork", error)
            throw error
        }
    }

    private fun validateLocalArtworkAuthority(context: Context, uri: Uri) {
        val allowedAuthorities = setOf(
            "media",
            "com.android.providers.media.documents",
            "${context.packageName}.fileprovider",
        )
        require(uri.authority in allowedAuthorities) {
            "Artwork content authority is not supported."
        }
    }

    private fun downloadHttps(source: String, target: File) {
        var current = URL(source)
        repeat(MAX_REDIRECTS + 1) { redirect ->
            validateRemoteHost(current)
            val connection = current.openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = CONNECT_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", "StreamCloud Android Auto")
            try {
                val status = connection.responseCode
                if (status in 300..399) {
                    require(redirect < MAX_REDIRECTS) { "Too many artwork redirects." }
                    val location = connection.getHeaderField("Location")
                        ?: error("Artwork redirect did not include a destination.")
                    current = URL(current, location)
                    require(current.protocol.equals("https", ignoreCase = true)) {
                        "Artwork redirects must remain on HTTPS."
                    }
                    return@repeat
                }
                require(status in 200..299) { "Artwork request failed with HTTP $status." }
                require(connection.contentType.orEmpty().startsWith("image/")) {
                    "Artwork server did not return an image."
                }
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= MAX_ARTWORK_BYTES) { "Artwork exceeds the size limit." }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                return
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun validateRemoteHost(url: URL) {
        require(url.protocol.equals("https", ignoreCase = true)) {
            "Only HTTPS artwork is supported."
        }
        val host = url.host.lowercase()
        require(ARTWORK_HOST_SUFFIXES.any { host == it || host.endsWith(".$it") }) {
            "Artwork host is not in the supported image CDN list."
        }
    }

    companion object {
        private const val TAG = "CarArtworkProvider"
        private const val URL_PARAMETER = "url"
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val MAX_REDIRECTS = 3
        private const val MAX_ARTWORK_BYTES = 8L * 1024L * 1024L
        private val ARTWORK_HOST_SUFFIXES = setOf(
            "googleusercontent.com",
            "ggpht.com",
            "ytimg.com",
            "scdn.co",
            "spotifycdn.com",
        )
        internal val allowedPackages = ConcurrentHashMap.newKeySet<String>()

        fun contentUri(context: Context, source: Uri): Uri? {
            if (source.scheme !in setOf("https", "content")) return null
            return Uri.Builder()
                .scheme("content")
                .authority("${context.packageName}.car-artwork")
                .appendPath("image")
                .appendQueryParameter(URL_PARAMETER, source.toString())
                .build()
        }
    }
}

