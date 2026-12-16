package com.titan.tunnel.util

import android.os.Build
import java.io.File

/** Détection de root « au mieux » : dissuasive, contournable par un appareil compromis. */
object RootDetector {
    private val SU_PATHS = listOf(
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/sd/xbin/su",
        "/data/local/xbin/su", "/data/local/bin/su", "/su/bin/su", "/system/app/Superuser.apk"
    )

    fun isRooted(): Boolean =
        Build.TAGS?.contains("test-keys") == true || SU_PATHS.any { File(it).exists() }
}
