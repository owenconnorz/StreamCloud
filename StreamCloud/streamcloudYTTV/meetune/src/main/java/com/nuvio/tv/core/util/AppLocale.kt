package com.nuvio.tv.core.util

import android.content.Context
import com.nuvio.tv.music.StreamCloudMusicPreferences
import android.content.res.Configuration
import java.util.Locale

/** The StreamCloud TV language setting ("": the device's) used by StreamCloud Music. */
object AppLocale {
    private const val KEY = "language"

    fun get(context: Context): String = prefs(context).getString(KEY, "").orEmpty()

    fun set(context: Context, tag: String) =
        StreamCloudMusicPreferences.edit(context) { putString(KEY, tag) }

    private fun prefs(context: Context) = StreamCloudMusicPreferences.get(context)
}

/** This context in the selected StreamCloud TV language. */
fun Context.withAppLocale(): Context {
    val locale = Locale.forLanguageTag(AppLocale.get(this))
    if (locale.language.isEmpty()) return this
    val configuration = Configuration(resources.configuration)
    configuration.setLocale(locale)
    return createConfigurationContext(configuration)
}
