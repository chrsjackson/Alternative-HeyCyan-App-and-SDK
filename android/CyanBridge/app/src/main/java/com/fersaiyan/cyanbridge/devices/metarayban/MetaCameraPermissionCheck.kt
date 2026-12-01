package com.fersaiyan.cyanbridge.devices.metarayban

import kotlinx.coroutines.delay

internal sealed interface MetaCameraPermissionCheck {
    data object Granted : MetaCameraPermissionCheck
    data object Denied : MetaCameraPermissionCheck

    /**
     * [reconnecting] is true for DAT's transport errors (NO_DEVICE, NO_DEVICE_WITH_CONNECTION,
     * CONNECTION_ERROR), which clear once the glasses link comes up. Kept SDK-free so the
     * no-Meta build compiles this file and its test.
     */
    data class Failed(val reconnecting: Boolean, val message: String) : MetaCameraPermissionCheck
}

/** Registration/discovery can precede the DAT connection. Retry transport errors, never denial. */
internal suspend fun checkMetaCameraPermissionWithRetry(
    attempts: Int = 8,
    read: suspend () -> MetaCameraPermissionCheck,
): MetaCameraPermissionCheck {
    require(attempts > 0)
    repeat(attempts) { attempt ->
        val result = read()
        val reconnecting = result is MetaCameraPermissionCheck.Failed && result.reconnecting
        if (!reconnecting || attempt == attempts - 1) return result
        delay(500)
    }
    error("No permission result")
}
