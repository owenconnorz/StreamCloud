package com.nuvio.tv.music

import android.content.Context
import android.content.SharedPreferences

/** StreamCloud Music preferences with read/write compatibility for older installs. */
object StreamCloudMusicPreferences {
    private const val CURRENT_NAME = "streamcloud_music_preferences"
    private const val LEGACY_NAME = "meetube"
    private const val MIGRATION_COMPLETE = "_legacy_music_preferences_migrated"
    private val migrationLock = Any()

    fun get(context: Context): SharedPreferences {
        val app = context.applicationContext
        return synchronized(migrationLock) {
            val current = app.getSharedPreferences(CURRENT_NAME, Context.MODE_PRIVATE)
            if (!current.getBoolean(MIGRATION_COMPLETE, false)) {
                val legacy = app.getSharedPreferences(LEGACY_NAME, Context.MODE_PRIVATE)
                val editor = current.edit()
                legacy.all.forEach { (key, value) ->
                    if (!current.contains(key)) copyValue(editor, key, value)
                }
                editor.putBoolean(MIGRATION_COMPLETE, true).apply()
            }
            current
        }
    }

    /** Writes to the new store and mirrors the same setting for downgrade compatibility. */
    fun edit(context: Context, action: SharedPreferences.Editor.() -> Unit) {
        edit(context, action, action)
    }

    fun edit(
        context: Context,
        action: SharedPreferences.Editor.() -> Unit,
        legacyAction: SharedPreferences.Editor.() -> Unit,
    ) {
        val app = context.applicationContext
        get(app).edit().apply(action).apply()
        app.getSharedPreferences(LEGACY_NAME, Context.MODE_PRIVATE)
            .edit()
            .apply(legacyAction)
            .apply()
    }

    private fun copyValue(editor: SharedPreferences.Editor, key: String, value: Any?) {
        when (value) {
            is String -> editor.putString(key, value)
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
        }
    }
}
