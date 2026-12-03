package com.tuxunled.android

import android.content.Context
import android.content.pm.PackageManager
import com.tuxunled.shared.isOfficialSignature
import java.security.MessageDigest

/**
 * Reads this install's own signing-certificate fingerprints and
 * checks them against the official key (shared pure logic).
 *
 * Best-effort: any failure reads as "unknown", which the caller
 * treats as not-official and warns about — never a crash, and
 * never a hard block (a rebuild from source signs with its own
 * key, which is legitimate).
 */
fun isOfficialInstall(context: Context): Boolean {
    return try {
        isOfficialSignature(signingFingerprints(context))
    } catch (e: Exception) {
        false
    }
}

private fun signingFingerprints(context: Context): List<String> {
    val info = context.packageManager.getPackageInfo(
        context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
    )
    val signatures = info.signingInfo?.apkContentsSigners?.toList().orEmpty()
    val digest = MessageDigest.getInstance("SHA-256")
    return signatures.map { signature ->
        digest.digest(signature.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
