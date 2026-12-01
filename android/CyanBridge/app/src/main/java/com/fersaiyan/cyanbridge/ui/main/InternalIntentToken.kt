package com.fersaiyan.cyanbridge.ui.main

import android.content.Context
import android.content.Intent
import com.fersaiyan.cyanbridge.MainActivity
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Marks intents that CyanBridge sends to MainActivity itself, so commands that drive the glasses
 * (record, video, camera, AI photo) only run when they came from inside the app.
 *
 * MainActivity is exported (launcher alias, Meta AI return, deep-link trampolines that copy extras),
 * so any installed app or a browsable link could otherwise set the command extras. The token is a
 * random per-process secret that never leaves the app: other apps cannot read intents sent to us.
 */
internal object InternalIntentToken {
    const val EXTRA_TOKEN = "com.fersaiyan.cyanbridge.extra.INTERNAL_INTENT_TOKEN"

    private val token: String by lazy {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        bytes.joinToString("") { "%02x".format(it) }
    }

    /** Adds the token to an intent this app sends to its own MainActivity. */
    fun stamp(intent: Intent): Intent = intent.putExtra(EXTRA_TOKEN, token)

    /** True only when the intent carries this process's token. */
    fun isTrusted(intent: Intent?): Boolean {
        val presented = intent?.getStringExtra(EXTRA_TOKEN) ?: return false
        return MessageDigest.isEqual(presented.toByteArray(), token.toByteArray())
    }

    /** Drops the token after use so a re-delivered intent (recreation, history) cannot replay it. */
    fun consume(intent: Intent?) {
        intent?.removeExtra(EXTRA_TOKEN)
    }
}

/** Intents for MainActivity that only the app itself can build (see [InternalIntentToken]). */
internal object MainActivityIntents {
    /** Runs a legacy HeyCyan control command (see TaskerCommandHandler). */
    fun taskerCommand(context: Context, command: String): Intent =
        InternalIntentToken.stamp(
            Intent(context, MainActivity::class.java).apply {
                action = MainActivity.actionTaskerCommand(context.packageName)
                putExtra(MainActivity.EXTRA_TASKER_COMMAND, command)
            },
        )

    /** Opens the glasses screen and starts a Meta image question. */
    fun metaImageQuestion(context: Context): Intent =
        InternalIntentToken.stamp(
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_START_META_IMAGE_QUESTION, true),
        )
}
