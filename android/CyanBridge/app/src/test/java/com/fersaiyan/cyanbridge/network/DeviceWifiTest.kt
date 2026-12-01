package com.fersaiyan.cyanbridge.network

import android.content.Context
import android.net.wifi.WifiManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeviceWifiTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val wifi = context.getSystemService(Context.WIFI_SERVICE) as WifiManager

    @Suppress("DEPRECATION")
    private fun setWifiEnabled(enabled: Boolean) {
        wifi.setWifiEnabled(enabled)
    }

    @Test
    fun wifiOffIsReportedPlainlyInsteadOfAsAnUnavailableNetwork() {
        setWifiEnabled(false)
        assertEquals(DeviceWifi.WIFI_OFF_MESSAGE, DeviceWifi.unavailableMessage(context))
    }

    @Test
    fun wifiOnLetsTheGlassesLinkStart() {
        setWifiEnabled(true)
        assertNull(DeviceWifi.unavailableMessage(context))
    }
}
