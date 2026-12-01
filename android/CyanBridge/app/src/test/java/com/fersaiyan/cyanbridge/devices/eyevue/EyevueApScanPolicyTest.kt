package com.fersaiyan.cyanbridge.devices.eyevue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EyevueApScanPolicyTest {
    private val ssid = "DH-TwI-1C1538"
    private val since = 5_000_000L

    private fun result(ssid: String = this.ssid, bssid: String, level: Int = -50, at: Long = since + 1) =
        EyevueApScanCandidate(ssid, bssid, level, at)

    @Test
    fun aResultFromBeforeTheStartCommandIsNotTrusted() {
        // The glasses restart their AP for each start command, so an older sighting says nothing.
        assertNull(EyevueApScanPolicy.freshBssid(listOf(result(bssid = "02:77:5c:1c:15:38", at = since - 1)), ssid, since))
    }

    @Test
    fun theStrongestFreshMatchIsPinned() {
        val results = listOf(
            result(bssid = "02:77:5c:1c:15:38", level = -70),
            result(bssid = "02:77:5c:1c:15:39", level = -40),
            result(ssid = "Home", bssid = "aa:bb:cc:dd:ee:ff", level = -20),
        )
        assertEquals("02:77:5c:1c:15:39", EyevueApScanPolicy.freshBssid(results, ssid, since))
    }

    @Test
    fun aQuotedSsidStillMatchesButOtherNamesAndEmptyBssidsDoNot() {
        assertEquals(
            "02:77:5c:1c:15:38",
            EyevueApScanPolicy.freshBssid(listOf(result(ssid = "\"$ssid\"", bssid = "02:77:5c:1c:15:38")), ssid, since),
        )
        assertNull(EyevueApScanPolicy.freshBssid(listOf(result(ssid = "$ssid-x", bssid = "02:77:5c:1c:15:38")), ssid, since))
        assertNull(EyevueApScanPolicy.freshBssid(listOf(result(bssid = "00:00:00:00:00:00")), ssid, since))
    }
}
