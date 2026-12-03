package com.tuxunled.shared

import java.util.Locale

/**
 * App language (v0.8.0): twelve languages plus "follow system".
 *
 * The choice is stored in SharedPreferences ("app_language") as
 * one of the codes below; "system" is the default (first launch
 * follows the device). Pure functions, pinned by unit tests in
 * LanguageTest. Shared by the modern and legacy modules: one
 * copy, one test, instead of the same mapping pasted in both.
 */

/** Stored code for "follow the system language". */
const val LANGUAGE_SYSTEM = "system"

/** Every stored code the language picker offers, "system" first. */
val SUPPORTED_LANGUAGE_CODES = listOf(
    LANGUAGE_SYSTEM,
    "zh", "zh-TW", "en", "ja", "ko", "es", "fr", "de", "ru", "pt", "it", "tr"
)

/**
 * The language's own name, shown as-is in the picker (a language
 * name does not change with the UI language, so this is a
 * constant, not a string resource). "system" has no native name:
 * the picker shows the translated "follow system" label instead.
 */
fun languageNativeName(code: String): String = when (code) {
    "zh" -> "简体中文"
    "zh-TW" -> "繁體中文"
    "en" -> "English"
    "ja" -> "日本語"
    "ko" -> "한국어"
    "es" -> "Español"
    "fr" -> "Français"
    "de" -> "Deutsch"
    "ru" -> "Русский"
    "pt" -> "Português"
    "it" -> "Italiano"
    "tr" -> "Türkçe"
    else -> "English"
}

/**
 * Resolve the stored choice to a concrete language code. A stored
 * language is used as-is; "system" follows the device language,
 * and falls back to English when the device language is not one
 * of the twelve. Traditional Chinese is picked only for TW / HK /
 * MO; other Chinese locales get Simplified.
 */
fun resolveLanguageCode(
    stored: String,
    systemLanguage: String,
    systemCountry: String
): String {
    if (stored != LANGUAGE_SYSTEM) return stored
    return when (systemLanguage) {
        "zh" -> if (systemCountry in setOf("TW", "HK", "MO")) "zh-TW" else "zh"
        "en", "ja", "ko", "es", "fr", "de", "ru", "pt", "it", "tr" ->
            systemLanguage
        else -> "en"
    }
}

/** The java.util.Locale for a resolved language code. */
fun localeFor(code: String): Locale = when (code) {
    "zh" -> Locale.SIMPLIFIED_CHINESE
    "zh-TW" -> Locale.TRADITIONAL_CHINESE
    "en" -> Locale.ENGLISH
    "ja" -> Locale.JAPANESE
    "ko" -> Locale.KOREAN
    "es" -> Locale("es")
    "fr" -> Locale.FRENCH
    "de" -> Locale.GERMAN
    "ru" -> Locale("ru")
    "pt" -> Locale("pt")
    "it" -> Locale.ITALIAN
    "tr" -> Locale("tr")
    else -> Locale.ENGLISH
}
