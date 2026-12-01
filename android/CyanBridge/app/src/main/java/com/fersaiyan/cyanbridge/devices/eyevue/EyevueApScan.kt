package com.fersaiyan.cyanbridge.devices.eyevue

/** One scan result, reduced to what [EyevueApScanPolicy] needs. */
internal data class EyevueApScanCandidate(
    val ssid: String,
    val bssid: String,
    val level: Int,
    /** ScanResult.timestamp: microseconds since boot. */
    val timestampMicros: Long,
)

/**
 * The official EyeVue app (com.eyevue.glassapp, WifiApConnector.connectAfterTargetScanResult) does not
 * request the glasses' SoftAP straight after the BLE SSID reply. It scans up to 20 times until a fresh
 * scan result shows the SSID, then pins that BSSID on the WifiNetworkSpecifier. The glasses restart their
 * AP for every start command (a new channel each time), and requesting it before it beacons ended in
 * handshake timeouts and "wrong password" failures on a Pixel 8 Pro, while the official app joined.
 */
internal object EyevueApScanPolicy {
    const val MAX_SCANS = 20
    const val SCAN_INTERVAL_MS = 750L

    /** The strongest BSSID for [ssid] seen at or after [sinceMicros], or null. */
    fun freshBssid(candidates: List<EyevueApScanCandidate>, ssid: String, sinceMicros: Long): String? =
        candidates
            .filter { it.ssid.removeSurrounding("\"") == ssid && it.timestampMicros >= sinceMicros }
            .filter { it.bssid.isNotBlank() && it.bssid != "00:00:00:00:00:00" }
            .maxByOrNull { it.level }
            ?.bssid
}
