package com.fersaiyan.cyanbridge.glasses.offlineauth

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GatedRetrySlotTest {
    @Test
    fun retryRunsOnceThenTheSlotIsEmpty() = runBlocking {
        val slot = GatedRetrySlot()
        var transferModeResends = 0
        slot.register { transferModeResends++ }

        slot.claimable()!!.invoke()
        assertEquals(1, transferModeResends)

        // A later refused command (the AI-photo shutter) finds nothing to resend.
        assertNull(slot.claimable())
    }

    @Test
    fun clearedRetryIsNeverRun() {
        val slot = GatedRetrySlot()
        slot.register { error("must not run after the sync ended") }
        slot.clear()
        assertNull(slot.claimable())
    }

    @Test
    fun runningAnOldClaimKeepsANewerRegistration() = runBlocking {
        val slot = GatedRetrySlot()
        val runs = mutableListOf<String>()
        slot.register { runs += "first" }
        val firstClaim = slot.claimable()!!

        slot.register { runs += "second" }
        firstClaim.invoke()

        slot.claimable()!!.invoke()
        assertEquals(listOf("first", "second"), runs)
    }
}
