package com.fersaiyan.cyanbridge.localagent.actions

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The resume after an approval must not use startForegroundService: TaskerLocalAgentService only
 * calls startForeground for START and READ_SCREEN_ALOUD, so a resume that cold-starts the service
 * (approving after the agent stopped) would crash the app.
 */
class LocalAgentResumeSourceTest {
    private val coordinator =
        File("src/main/java/com/fersaiyan/cyanbridge/localagent/actions/LocalAgentApprovalCoordinator.kt").readText()
    private val service =
        File("src/main/java/com/fersaiyan/cyanbridge/localagent/TaskerLocalAgentService.kt").readText()

    @Test
    fun resumeIsAPlainServiceStart() {
        assertFalse(coordinator.contains("startForegroundService"))
        assertTrue(coordinator.contains("startService(intent)"))
    }

    @Test
    fun aResumeWithNothingRunningStopsTheService() {
        val resumeBranch = service.substringAfter("LocalAgentIntents.ACTION_RESUME_AFTER_APPROVAL ->")
            .substringBefore("LocalAgentIntents.ACTION_DEMO")
        assertTrue(resumeBranch.contains("stopSelf(startId)"))
    }
}
