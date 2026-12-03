package com.tuxunled.shared

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the signature-fingerprint comparison (shared). */
class SignatureCheckTest {

    private val official = EXPECTED_SIGNATURE_SHA256
    private val colonUpper =
        "51:64:D4:F3:B2:7B:BD:2C:D9:63:A8:8C:4B:AE:BD:F8:B7:F5:00:77:" +
            "1A:3C:F6:44:71:DA:A5:34:83:76:EF:A5"

    @Test
    fun exactMatchIsOfficial() {
        assertTrue(isOfficialSignature(listOf(official)))
    }

    @Test
    fun colonSeparatedUppercaseMatches() {
        assertTrue(isOfficialSignature(listOf(colonUpper)))
    }

    @Test
    fun wrongFingerprintIsNotOfficial() {
        assertFalse(isOfficialSignature(listOf("00".repeat(32))))
    }

    @Test
    fun emptyListIsNotOfficial() {
        assertFalse(isOfficialSignature(emptyList()))
    }

    @Test
    fun oneMatchAmongManyIsOfficial() {
        assertTrue(isOfficialSignature(listOf("00".repeat(32), official)))
    }
}
