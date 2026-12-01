package com.fersaiyan.cyanbridge.audio

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MeetingCaptureService is started with startForegroundService, so it must call startForeground
 * before any path that stops it: a busy microphone, or Stop pressed while Bluetooth routing connects.
 */
class MeetingCaptureServiceSourceTest {
    private val source = File("src/main/java/com/fersaiyan/cyanbridge/audio/MeetingCaptureService.kt").readText()

    @Test
    fun goesForegroundBeforeRoutingOrRecording() {
        val startCapture = source.substringAfter("private fun startCapture(").substringBefore("private fun stopCapture(")
        val foreground = startCapture.indexOf("startForeground(")
        val routing = startCapture.indexOf("connectRoute(")
        val recorder = startCapture.indexOf("MediaRecorder()")
        assertTrue("startForeground must come first", foreground in 0 until routing && foreground < recorder)
    }

    @Test
    fun stopDuringStartupCancelsItAndResumesAutoAudio() {
        val earlyStop = source.substringAfter("private fun stopCapture(").substringBefore("serviceScope.launch")
        assertTrue(earlyStop.contains("startup.cancel()"))
        assertTrue(earlyStop.contains("setPausedForMeeting(applicationContext, false)"))
    }
}
