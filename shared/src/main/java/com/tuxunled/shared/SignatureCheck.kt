package com.tuxunled.shared

/**
 * Lightweight tamper check (v0.3.0): is this install signed with
 * the official key?
 *
 * The expected value is the SHA-256 fingerprint of the signing
 * certificate — public information (CI prints it for every
 * build), not a secret, so keeping it in source is fine.
 *
 * The check only ever warns: someone who rebuilds from source
 * signs with their own key, and blocking them would punish a
 * legitimate rebuild. So the result feeds a one-time
 * plain-language dialog, never a hard block and never a crash.
 */
const val EXPECTED_SIGNATURE_SHA256 =
    "5164d4f3b27bbd2cd963a88c4baebdf8b7f500771a3cf64471daa5348376efa5"

/**
 * Pure function, pinned by SignatureCheckTest: true when any of
 * the given fingerprints matches the official one. Fingerprints
 * are compared case-insensitively with separators ignored, so
 * "51:64:..." and "5164..." both match.
 */
fun isOfficialSignature(fingerprints: List<String>): Boolean {
    return fingerprints.any { fingerprint ->
        fingerprint.lowercase().filter { it.isLetterOrDigit() } ==
            EXPECTED_SIGNATURE_SHA256
    }
}
