package com.fersaiyan.cyanbridge.ui.main

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class InternalIntentTokenTest {
    @Test
    fun intentWithoutTokenIsNotTrusted() {
        val intent = Intent("com.fersaiyan.cyanbridge.ACTION_TASKER_COMMAND")
            .putExtra("tasker_command", "video_start")
        assertFalse(InternalIntentToken.isTrusted(intent))
        assertFalse(InternalIntentToken.isTrusted(null))
    }

    @Test
    fun forgedTokenIsNotTrusted() {
        val intent = Intent().putExtra(InternalIntentToken.EXTRA_TOKEN, "00".repeat(32))
        assertFalse(InternalIntentToken.isTrusted(intent))
    }

    @Test
    fun stampedIntentIsTrustedUntilConsumed() {
        val intent = InternalIntentToken.stamp(Intent().putExtra("tasker_command", "data_download"))
        assertTrue(InternalIntentToken.isTrusted(intent))

        InternalIntentToken.consume(intent)
        assertFalse(InternalIntentToken.isTrusted(intent))
    }

    @Test
    fun extrasCopiedFromAnotherIntentKeepNoTokenUnlessStamped() {
        // The deep-link trampolines copy incoming extras into the MainActivity intent.
        val incoming = Intent().putExtra("tasker_command", "record_start")
        val forwarded = Intent().apply { incoming.extras?.let(::putExtras) }
        assertFalse(InternalIntentToken.isTrusted(forwarded))
    }
}
