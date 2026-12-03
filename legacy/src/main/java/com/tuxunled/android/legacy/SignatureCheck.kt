package com.tuxunled.android.legacy

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.tuxunled.shared.isOfficialSignature
import java.security.MessageDigest

/**
 * Reads this install's own signing-certificate fingerprints and
 * checks them against the official key (shared pure logic).
 *
 * Best-effort: any failure reads as "unknown", which the caller
 * treats as not-official and warns about — never a crash, and
 * never a hard block (a rebuild from source signs with its own
 * key, which is legitimate). API 21-27 falls back to the old
 * signatures array; API 28+ uses apkContentsSigners.
 */
fun isOfficialInstall(context: Context): Boolean {
    return try {
        isOfficialSignature(signingFingerprints(context))
    } catch (e: Exception) {
        false
    }
}

private fun signingFingerprints(context: Context): List<String> {
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        context.packageManager.getPackageInfo(
            context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
        )
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(
            context.packageName, PackageManager.GET_SIGNATURES
        )
    }
    val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        info.signingInfo?.apkContentsSigners?.toList().orEmpty()
    } else {
        @Suppress("DEPRECATION")
        info.signatures?.toList().orEmpty()
    }
    val digest = MessageDigest.getInstance("SHA-256")
    return signatures.map { signature ->
        digest.digest(signature.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
