package com.fersaiyan.cyanbridge.devices.metarayban

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract

/**
 * No-Meta build: answers at once that Meta isn't included, so no activity is ever launched.
 * The Meta-SDK version is in src/metadat/java.
 */
class MetaCameraPermissionContract : ActivityResultContract<Unit, MetaCameraPermissionResult>() {
    private val notIncluded = MetaCameraPermissionResult.Failed(MetaDatBuild.NOT_INCLUDED_MESSAGE)

    // Never reached: getSynchronousResult always answers first.
    override fun createIntent(context: Context, input: Unit): Intent = Intent()

    override fun parseResult(resultCode: Int, intent: Intent?): MetaCameraPermissionResult = notIncluded

    override fun getSynchronousResult(
        context: Context,
        input: Unit,
    ): ActivityResultContract.SynchronousResult<MetaCameraPermissionResult> =
        ActivityResultContract.SynchronousResult(notIncluded)
}
