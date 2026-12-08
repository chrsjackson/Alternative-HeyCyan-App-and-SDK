package com.fersaiyan.cyanbridge.devices.metarayban

import com.fersaiyan.cyanbridge.BuildConfig

/** What Meta AI answered when asked for the glasses camera; [MetaCameraPermissionContract] returns it. */
sealed interface MetaCameraPermissionResult {
    data object Granted : MetaCameraPermissionResult
    data object Denied : MetaCameraPermissionResult
    data class Failed(val description: String) : MetaCameraPermissionResult
}

/** Whether this build carries the Meta Wearables DAT SDK (it needs a GitHub Packages token to build). */
object MetaDatBuild {
    val included: Boolean get() = BuildConfig.META_DAT_ENABLED

    const val NOT_INCLUDED_MESSAGE =
        "Meta Ray-Ban support isn't included in this build of CyanBridge. It was built without the Meta Wearables SDK."
}
