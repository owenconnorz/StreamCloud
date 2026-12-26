package com.nuvio.tv.core.util

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** MeeTube TV's own language setting ("": the device's), as it last opened MeeTune ([com.nuvio.tv.MainActivity]). */
object AppLocale {
    private const val KEY = "language"

    fun get(context: Context): String = prefs(context).getString(KEY, "").orEmpty()

    fun set(context: Context, tag: String) = prefs(context).edit().putString(KEY, tag).apply()

    private fun prefs(context: Context) = context.getSharedPreferences("meetube", Context.MODE_PRIVATE)
}

/** This context in MeeTube TV's language. */
fun Context.withAppLocale(): Context {
    val locale = Locale.forLanguageTag(AppLocale.get(this))
    if (locale.language.isEmpty()) return this
    val configuration = Configuration(resources.configuration)
    configuration.setLocale(locale)
    return createConfigurationContext(configuration)
}
