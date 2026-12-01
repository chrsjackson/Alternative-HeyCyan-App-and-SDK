package com.fersaiyan.cyanbridge.ai.questions

import com.fersaiyan.cyanbridge.shared.devices.DeviceClass
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassesAiAudioStopPolicyTest {
    @Test
    fun onlyHeyCyanGetsTheOudmonAiAudioStop() {
        val sent = DeviceClass.entries.filter(GlassesAiAudioStopPolicy::sendsHeyCyanStop).toSet()

        // EyeVue, TuneBuds, Meta and the rest never answer 02 01 0b; sending it held a command
        // permit that blocked their live preview and media sync.
        assertEquals(setOf(DeviceClass.HEY_CYAN, DeviceClass.UNKNOWN), sent)
    }
}
