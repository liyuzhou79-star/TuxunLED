package com.tuxunled.android.legacy

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import com.tuxunled.shared.LANGUAGE_SYSTEM
import com.tuxunled.shared.localeFor
import com.tuxunled.shared.resolveLanguageCode
import java.util.Locale

/**
 * App language glue (v0.8.0), same contract as the modern
 * module's LocaleHelper — the pure mapping lives in :shared
 * (Language.kt), this file only touches Android APIs.
 *
 * The choice is stored in "tuxunled_prefs" under "app_language":
 * "system" (the default — first launch follows the device) or
 * one of the twelve language codes. The system locale is read
 * from Resources.getSystem(), never from Locale.getDefault():
 * once the app has applied a language, the JVM default is that
 * language, so reading it back would "follow" the app instead
 * of the device.
 */
object LocaleHelper {
    const val PREFS_NAME = "tuxunled_prefs"
    const val KEY_LANGUAGE = "app_language"

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** The device locale, straight from the system resources. */
    fun systemLocale(): Locale {
        val locales = Resources.getSystem().configuration.locales
        return if (locales.isEmpty) Locale.getDefault() else locales[0]
    }

    /** The stored choice itself ("system" or a language code). */
    fun storedCode(context: Context): String =
        prefs(context).getString(KEY_LANGUAGE, LANGUAGE_SYSTEM)
            ?: LANGUAGE_SYSTEM

    /** The concrete language code in effect right now. */
    fun currentCode(context: Context): String {
        val system = systemLocale()
        return resolveLanguageCode(
            storedCode(context), system.language, system.country
        )
    }

    fun saveCode(context: Context, code: String) {
        prefs(context).edit().putString(KEY_LANGUAGE, code).apply()
    }

    /** Wrap a base context with the in-effect locale, so the
     * activity's resources load the right strings. Called from
     * attachBaseContext. */
    fun wrap(base: Context): Context {
        val locale = localeFor(currentCode(base))
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    /** The locale a context's resources are actually using.
     * configuration.locales needs API 24+; below that the
     * deprecated configuration.locale is the only way. */
    fun contextLocale(context: Context): Locale {
        val config = context.resources.configuration
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val locales = config.locales
            if (locales.isEmpty) Locale.getDefault() else locales[0]
        } else {
            @Suppress("DEPRECATION")
            config.locale
        }
    }

    /** True when this context's resources are NOT in the
     * in-effect language — e.g. the user picked a language in
     * another activity and came back here. The caller recreates
     * the activity then. Compares language + country only. */
    fun localeMismatch(context: Context): Boolean {
        val current = contextLocale(context)
        val wanted = localeFor(currentCode(context))
        return current.language != wanted.language ||
            current.country != wanted.country
    }
}
