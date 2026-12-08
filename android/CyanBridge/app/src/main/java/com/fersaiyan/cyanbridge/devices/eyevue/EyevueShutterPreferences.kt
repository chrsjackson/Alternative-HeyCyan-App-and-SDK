package com.fersaiyan.cyanbridge.devices.eyevue

import android.content.Context
import com.fersaiyan.cyanbridge.shared.prefs.AssistantPrefs
import com.fersaiyan.cyanbridge.shared.prefs.get
import com.fersaiyan.cyanbridge.shared.prefs.set

/** Whether Eyevue's vendor SYSTEM sound channel (shutter click, UI beeps) is muted. */
object EyevueShutterPreferences {
    fun isMuted(context: Context): Boolean = AssistantPrefs.Eyevue.shutterMuted[context]

    fun setMuted(context: Context, muted: Boolean) {
        AssistantPrefs.Eyevue.shutterMuted[context] = muted
    }

    /** The SYSTEM volume read just before the last mute, to restore on unmute. */
    fun volumeBeforeMute(context: Context): Int? =
        AssistantPrefs.Eyevue.volumeBeforeMute[context].takeIf { it >= 0 }

    fun saveVolumeBeforeMute(context: Context, level: Int) {
        AssistantPrefs.Eyevue.volumeBeforeMute[context] = level
    }
}
