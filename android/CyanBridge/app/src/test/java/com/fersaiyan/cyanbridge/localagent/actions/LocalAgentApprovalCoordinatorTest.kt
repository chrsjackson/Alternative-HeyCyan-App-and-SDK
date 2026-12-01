package com.fersaiyan.cyanbridge.localagent.actions

import com.fersaiyan.cyanbridge.data.local.entity.PendingAction
import com.fersaiyan.cyanbridge.localagent.LocalAgentAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalAgentApprovalCoordinatorTest {
    @Test
    fun yesRepliesApprove() {
        listOf("yes", "YES", "yes!", "go ahead", "confirm", "send").forEach { reply ->
            assertEquals(
                "Expected approval for '$reply'",
                LocalAgentApprovalCoordinator.ReplyKind.APPROVE,
                LocalAgentApprovalCoordinator.classifyReply(reply),
            )
        }
    }

    @Test
    fun noRepliesReject() {
        listOf("no", "NO", "nope", "cancel", "do not send", "don't send").forEach { reply ->
            assertEquals(
                "Expected rejection for '$reply'",
                LocalAgentApprovalCoordinator.ReplyKind.REJECT,
                LocalAgentApprovalCoordinator.classifyReply(reply),
            )
        }
    }

    @Test
    fun ambiguousReplyDoesNotAuthorizeAnything() {
        listOf("maybe", "later", "what is this?", "").forEach { reply ->
            assertEquals(
                "Expected unknown approval state for '$reply'",
                LocalAgentApprovalCoordinator.ReplyKind.UNKNOWN,
                LocalAgentApprovalCoordinator.classifyReply(reply),
            )
        }
    }

    @Test
    fun sendEmailRemainsHighRisk() {
        val action = LocalAgentAction.SendEmail(
            to = "self@example.com",
            subject = "HIL",
            body = "test",
        )
        assertEquals(
            LocalAgentActionManager.Risk.HIGH,
            LocalAgentActionManager.classifyRisk(action),
        )
    }

    private fun pending(id: Long, ts: Long) =
        PendingAction(id = id, ts = ts, source = "tasker_agent", actionJson = "{}", status = "pending")

    @Test
    fun replyForANamedActionNeverFallsBackToTheOldest() {
        // A stale call left pending by a timed-out task, then the action being asked about now.
        val queue = listOf(pending(id = 7, ts = 1_000), pending(id = 12, ts = 2_000))

        assertEquals(12L, LocalAgentApprovalCoordinator.selectPending(queue, actionId = 12)?.id)
        assertNull(LocalAgentApprovalCoordinator.selectPending(queue, actionId = 99))
    }

    @Test
    fun replyWithoutAnActionUsesTheOldestPending() {
        val queue = listOf(pending(id = 7, ts = 1_000), pending(id = 12, ts = 2_000))
        assertEquals(7L, LocalAgentApprovalCoordinator.selectPending(queue, actionId = null)?.id)
        assertNull(LocalAgentApprovalCoordinator.selectPending(emptyList(), actionId = null))
    }
}
