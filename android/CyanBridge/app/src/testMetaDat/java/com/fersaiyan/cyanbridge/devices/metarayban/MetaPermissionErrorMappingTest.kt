package com.fersaiyan.cyanbridge.devices.metarayban

import com.meta.wearable.dat.core.types.PermissionError
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meta-SDK build only: which DAT permission errors the camera check retries. */
class MetaPermissionErrorMappingTest {
    @Test fun transportErrorsRetry() {
        assertTrue(PermissionError.NO_DEVICE.isReconnectingPermissionError())
        assertTrue(PermissionError.NO_DEVICE_WITH_CONNECTION.isReconnectingPermissionError())
        assertTrue(PermissionError.CONNECTION_ERROR.isReconnectingPermissionError())
    }

    @Test fun missingMetaAiDoesNotRetry() {
        assertFalse(PermissionError.META_AI_NOT_INSTALLED.isReconnectingPermissionError())
    }
}
