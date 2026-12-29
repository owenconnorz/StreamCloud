package com.streamcloud.app.data.auth

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import com.streamcloud.app.data.ServiceLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Private same-app IPC bridge for the isolated YouTube WebView process.
 * Session cookies are accepted only from another process with StreamCloud's UID.
 */
class YouTubeMusicAuthBridgeProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val appContext = context ?: return Bundle().apply { putBoolean(RESULT_OK, false) }
        if (Binder.getCallingUid() != Process.myUid()) {
            throw SecurityException("Only StreamCloud can update the shared YouTube session.")
        }
        val settings = ServiceLocator.get(appContext).settings
        return when (method) {
            METHOD_SAVE -> {
                val cookie = extras?.getString(EXTRA_COOKIE).orEmpty()
                val name = extras?.getString(EXTRA_NAME).orEmpty().take(160)
                val avatar = extras?.getString(EXTRA_AVATAR).orEmpty().take(2_048)
                val authUser = extras?.getInt(EXTRA_AUTH_USER, -1) ?: -1
                if (!hasYouTubeAuthCookie(cookie) || authUser !in 0..9) {
                    Bundle().apply { putBoolean(RESULT_OK, false) }
                } else {
                    runBlocking(Dispatchers.IO) {
                        settings.saveYtMusicAccount(cookie, name, avatar, authUser)
                    }
                    Bundle().apply { putBoolean(RESULT_OK, true) }
                }
            }
            METHOD_CLEAR -> {
                val authUser = extras?.getInt(EXTRA_AUTH_USER, -1) ?: -1
                if (authUser !in 0..9) {
                    Bundle().apply { putBoolean(RESULT_OK, false) }
                } else {
                    runBlocking(Dispatchers.IO) {
                        settings.clearYtMusicAccountForAuthUser(authUser)
                    }
                    Bundle().apply { putBoolean(RESULT_OK, true) }
                }
            }
            else -> throw IllegalArgumentException("Unknown YouTube auth operation.")
        }
    }

    private fun hasYouTubeAuthCookie(cookie: String): Boolean =
        cookie.split(';').any { pair ->
            val name = pair.substringBefore('=').trim()
            name == "SAPISID" || name == "__Secure-3PAPISID" || name == "__Secure-1PAPISID"
        }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("This provider supports private calls only.")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("This provider supports private calls only.")
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException("This provider supports private calls only.")

    companion object {
        const val METHOD_SAVE = "save_youtube_music_account"
        const val METHOD_CLEAR = "clear_youtube_music_account"
        const val EXTRA_COOKIE = "cookie"
        const val EXTRA_NAME = "name"
        const val EXTRA_AVATAR = "avatar"
        const val EXTRA_AUTH_USER = "auth_user"
        const val RESULT_OK = "ok"
    }
}
