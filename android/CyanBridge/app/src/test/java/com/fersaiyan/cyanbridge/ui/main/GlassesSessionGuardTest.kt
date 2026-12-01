package com.fersaiyan.cyanbridge.ui.main

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fersaiyan.cyanbridge.glasses.GlassesSession
import com.fersaiyan.cyanbridge.glasses.GlassesSessionCoordinator
import com.fersaiyan.cyanbridge.shared.devices.GlassesFamilyProfiles
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GlassesSessionGuardTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun clear() {
        GlassesSessionCoordinator.clearForDisconnectedDevice()
    }

    @Test
    fun unansweredOneShotCommandStopsBlockingLivePreviewAfterItsTimeout() = runTest {
        val guard = GlassesSessionGuard(context, { GlassesFamilyProfiles.heyCyan }, backgroundScope)
        val permit = requireNotNull(guard.acquireBackgroundGlassesCommand("AI audio stop"))

        // Its SDK callback was replaced by a later glassesControl call, so it never runs.
        guard.warnIfBackgroundGlassesCommandTimesOut(permit, timeoutMs = 6_000)

        advanceTimeBy(5_999)
        runCurrent()
        assertTrue(GlassesSessionCoordinator.isBackgroundCommandActive(permit))
        assertNull(guard.acquireExclusiveGlassesSession(GlassesSession.LIVE_PREVIEW))

        advanceTimeBy(2)
        runCurrent()
        assertFalse(GlassesSessionCoordinator.isBackgroundCommandActive(permit))
        val lease = guard.acquireExclusiveGlassesSession(GlassesSession.LIVE_PREVIEW)
        assertNotNull(lease)

        // A late response releasing the old permit must not touch the new lease.
        GlassesSessionCoordinator.releaseBackgroundCommand(permit)
        assertTrue(GlassesSessionCoordinator.isActive(requireNotNull(lease)))
    }

    @Test
    fun answeredCommandIsNotReleasedTwiceAcrossANewerPermit() = runTest {
        val guard = GlassesSessionGuard(context, { GlassesFamilyProfiles.heyCyan }, backgroundScope)
        val first = requireNotNull(guard.acquireBackgroundGlassesCommand("camera command"))
        guard.warnIfBackgroundGlassesCommandTimesOut(first, timeoutMs = 6_000)

        // The response arrives in time and releases the permit; a new command takes the slot.
        GlassesSessionCoordinator.releaseBackgroundCommand(first)
        val second = requireNotNull(guard.acquireBackgroundGlassesCommand("media-count command"))

        advanceTimeBy(6_001)
        runCurrent()
        assertTrue(GlassesSessionCoordinator.isBackgroundCommandActive(second))
        GlassesSessionCoordinator.releaseBackgroundCommand(second)
    }
}
