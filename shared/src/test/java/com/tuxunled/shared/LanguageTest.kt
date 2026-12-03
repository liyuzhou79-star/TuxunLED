package com.tuxunled.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LanguageTest {

    @Test
    fun storedLanguageIsUsedAsIs() {
        assertEquals(
            "ja",
            resolveLanguageCode("ja", "en", "US")
        )
        assertEquals(
            "zh-TW",
            resolveLanguageCode("zh-TW", "zh", "CN")
        )
    }

    @Test
    fun systemFollowsDeviceLanguage() {
        assertEquals("en", resolveLanguageCode("system", "en", "US"))
        assertEquals("ja", resolveLanguageCode("system", "ja", "JP"))
        assertEquals("ko", resolveLanguageCode("system", "ko", "KR"))
        assertEquals("es", resolveLanguageCode("system", "es", "MX"))
        assertEquals("pt", resolveLanguageCode("system", "pt", "BR"))
        assertEquals("tr", resolveLanguageCode("system", "tr", "TR"))
    }

    @Test
    fun systemChineseSplitsByRegion() {
        assertEquals("zh", resolveLanguageCode("system", "zh", "CN"))
        assertEquals("zh", resolveLanguageCode("system", "zh", "SG"))
        assertEquals("zh-TW", resolveLanguageCode("system", "zh", "TW"))
        assertEquals("zh-TW", resolveLanguageCode("system", "zh", "HK"))
        assertEquals("zh-TW", resolveLanguageCode("system", "zh", "MO"))
    }

    @Test
    fun systemUnknownLanguageFallsBackToEnglish() {
        assertEquals("en", resolveLanguageCode("system", "ar", "EG"))
        assertEquals("en", resolveLanguageCode("system", "th", "TH"))
        assertEquals("en", resolveLanguageCode("system", "vi", "VN"))
    }

    @Test
    fun localeForMapsEveryCode() {
        assertEquals(Locale.SIMPLIFIED_CHINESE, localeFor("zh"))
        assertEquals(Locale.TRADITIONAL_CHINESE, localeFor("zh-TW"))
        assertEquals(Locale.ENGLISH, localeFor("en"))
        assertEquals(Locale.JAPANESE, localeFor("ja"))
        assertEquals(Locale.KOREAN, localeFor("ko"))
        assertEquals("es", localeFor("es").language)
        assertEquals(Locale.FRENCH, localeFor("fr"))
        assertEquals(Locale.GERMAN, localeFor("de"))
        assertEquals("ru", localeFor("ru").language)
        assertEquals("pt", localeFor("pt").language)
        assertEquals(Locale.ITALIAN, localeFor("it"))
        assertEquals("tr", localeFor("tr").language)
        assertEquals(Locale.ENGLISH, localeFor("xx"))
    }

    @Test
    fun nativeNamesAreNotEmpty() {
        for (code in SUPPORTED_LANGUAGE_CODES) {
            if (code == LANGUAGE_SYSTEM) continue
            val name = languageNativeName(code)
            assertEquals(true, name.isNotBlank())
        }
        assertEquals(13, SUPPORTED_LANGUAGE_CODES.size)
    }
}
