package com.fersaiyan.cyanbridge.ui.main

import android.util.Log
import android.widget.Toast
import android.content.Context
import com.fersaiyan.cyanbridge.shared.devices.GlassesFamilyProfile
import com.fersaiyan.cyanbridge.glasses.BackgroundGlassesCommandPermit
import com.fersaiyan.cyanbridge.glasses.GlassesSession
import com.fersaiyan.cyanbridge.glasses.GlassesSessionCoordinator
import com.fersaiyan.cyanbridge.glasses.GlassesSessionLease
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Main-screen access to [GlassesSessionCoordinator]: exclusive sessions and one-shot commands
 * that share the vendor SDK's BLE/P2P slots, with the user-facing messages for conflicts.
 */
internal class GlassesSessionGuard(
    /** For the conflict toasts. */
    private val context: Context,
    private val selectedProfile: () -> GlassesFamilyProfile,
    /** Must outlive the activity so timeout warnings still fire during teardown. */
    private val glassesTeardownScope: CoroutineScope,
) {
    fun acquireExclusiveGlassesSession(session: GlassesSession): GlassesSessionLease? {
        val lease = GlassesSessionCoordinator.tryAcquireLease(session)
        if (lease != null) {
            Log.i("GlassesSession", "Acquired ${session.label} session")
            return lease
        }

        val activeSession = GlassesSessionCoordinator.currentSession()
        if (activeSession == null) {
            Log.w("GlassesSession", "Could not acquire ${session.label} session; a one-shot glasses command is still active")
            Toast.makeText(
                context,
                "Waiting for the current glasses command to finish.",
                Toast.LENGTH_SHORT,
            ).show()
            return null
        }

        Log.w(
            "GlassesSession",
            "Cannot start ${session.label}; ${activeSession.label} still owns BLE/P2P",
        )
        Toast.makeText(
            context,
            "Stop ${activeSession.label} before starting ${session.label}.",
            Toast.LENGTH_LONG,
        ).show()
        return null
    }

    fun isGlassesCommandBlocked(source: String): Boolean {
        val activeSession = GlassesSessionCoordinator.currentSession() ?: return false
        if (activeSession == GlassesSession.META_CAMERA &&
            selectedProfile().voiceQueriesBypassCameraSession &&
            source == "voice-query command"
        ) {
            // Meta voice queries use Android's audio route and do not contend for the
            // HeyCyan SDK response slot owned by the DAT camera session.
            return false
        }
        Log.w(
            "GlassesSession",
            "Skipping $source; ${activeSession.label} owns the SDK BLE/P2P slots",
        )
        return true
    }

    fun acquireBackgroundGlassesCommand(source: String): BackgroundGlassesCommandPermit? {
        val permit = GlassesSessionCoordinator.tryAcquireBackgroundCommand()
        if (permit == null) {
            val owner = GlassesSessionCoordinator.currentSession()?.label ?: "another glasses command"
            Log.w("GlassesSession", "Skipping $source; $owner owns the SDK BLE/P2P slots")
        }
        return permit
    }

    /**
     * Releases [permit] if its response has not arrived after [timeoutMs].
     *
     * The vendor SDK keeps one `glassesControl` callback (respMap[65]) and every later
     * `glassesControl` call replaces it, including the many calls that hold no permit (settings
     * reads, the Wi-Fi IP poll, photo triggers). A response can therefore be delivered to another
     * caller, or never come at all, and the permit's own callback never runs. Holding the permit
     * until a Bluetooth reconnect then blocked every exclusive session: live preview, media sync
     * and firmware update answered "Waiting for the current glasses command to finish." for as
     * long as the glasses stayed connected. Releasing is idempotent, so a late response that also
     * releases is harmless (AutoAudioCaptureService does the same for its audio command).
     */
    fun warnIfBackgroundGlassesCommandTimesOut(
        permit: BackgroundGlassesCommandPermit,
        timeoutMs: Long = ONE_SHOT_BLE_COMMAND_TIMEOUT_MS,
    ) {
        glassesTeardownScope.launch {
            delay(timeoutMs)
            if (GlassesSessionCoordinator.isBackgroundCommandActive(permit)) {
                Log.w(
                    "GlassesSession",
                    "Glasses command got no response after ${timeoutMs}ms; releasing its SDK slot",
                )
                GlassesSessionCoordinator.releaseBackgroundCommand(permit)
            }
        }
    }

    companion object {
        const val ONE_SHOT_BLE_COMMAND_TIMEOUT_MS = 6_000L
    }
}
