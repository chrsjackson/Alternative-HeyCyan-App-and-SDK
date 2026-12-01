package com.fersaiyan.cyanbridge.devices.metarayban

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionError
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.core.types.DatResult

/**
 * Asks Meta AI for the glasses camera. Wraps DAT's own permission contract so screens never
 * import the SDK; src/metadatoff/java has the no-SDK version. Launch with `launch(Unit)`.
 */
class MetaCameraPermissionContract : ActivityResultContract<Unit, MetaCameraPermissionResult>() {
    private val delegate = Wearables.RequestPermissionContract()

    override fun createIntent(context: Context, input: Unit): Intent =
        delegate.createIntent(context, Permission.CAMERA)

    override fun parseResult(resultCode: Int, intent: Intent?): MetaCameraPermissionResult =
        delegate.parseResult(resultCode, intent).toCameraPermissionResult()

    override fun getSynchronousResult(
        context: Context,
        input: Unit,
    ): ActivityResultContract.SynchronousResult<MetaCameraPermissionResult>? =
        delegate.getSynchronousResult(context, Permission.CAMERA)?.let {
            ActivityResultContract.SynchronousResult(it.value.toCameraPermissionResult())
        }
}

private fun DatResult<PermissionStatus, PermissionError>.toCameraPermissionResult(): MetaCameraPermissionResult =
    fold(
        onSuccess = { status ->
            if (status == PermissionStatus.Granted) MetaCameraPermissionResult.Granted else MetaCameraPermissionResult.Denied
        },
        onFailure = { error, _ -> MetaCameraPermissionResult.Failed(error.description) },
    )
