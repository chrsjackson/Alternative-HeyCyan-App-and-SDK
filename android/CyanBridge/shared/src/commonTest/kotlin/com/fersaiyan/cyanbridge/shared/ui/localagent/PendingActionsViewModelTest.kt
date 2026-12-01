package com.fersaiyan.cyanbridge.shared.ui.localagent

import com.fersaiyan.cyanbridge.data.local.entity.PendingAction
import com.fersaiyan.cyanbridge.shared.ui.UiMessage
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PendingActionsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class FakePlatform(var queue: List<PendingAction>) : PendingActionsPlatform {
        val replies = mutableListOf<Pair<Boolean, Long>>()
        val messages = mutableListOf<String>()
        override suspend fun pendingActions() = queue
        override suspend fun reply(approve: Boolean, actionId: Long): PendingActionReply {
            replies += approve to actionId
            return PendingActionReply(actionId, executed = approve)
        }
        override fun formatTimestamp(ms: Long) = ms.toString()
        override fun prettyJson(json: String) = json
        override fun showMessage(message: UiMessage) { messages += message.text }
    }

    private fun pending(id: Long, ts: Long) =
        PendingAction(id = id, ts = ts, source = "tasker_agent", actionJson = "{}", status = "pending")

    @Test
    fun approveAppliesToTheActionOnScreen() = runTest(dispatcher) {
        val platform = FakePlatform(listOf(pending(id = 7, ts = 1), pending(id = 12, ts = 2)))
        val vm = PendingActionsViewModel(platform)

        vm.approve()
        vm.reject()

        assertEquals(listOf(true to 7L, false to 7L), platform.replies)
    }

    @Test
    fun emptyQueueSendsNoReply() = runTest(dispatcher) {
        val platform = FakePlatform(emptyList())
        val vm = PendingActionsViewModel(platform)

        vm.approve()

        assertTrue(platform.replies.isEmpty())
        assertEquals(1, platform.messages.size)
    }
}
