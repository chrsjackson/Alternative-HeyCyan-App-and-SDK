package com.fersaiyan.cyanbridge.glasses.offlineauth

/**
 * Holds the command to resend after a gated NAK is unlocked (today: the media sync's
 * "enter transfer mode", 02 01 04).
 *
 * The retry is one-shot: running it clears the slot, and the media sync clears it when its session
 * ends. Otherwise a later refused command, such as the AI-photo shutter, would be answered by
 * resending "enter transfer mode" long after the sync finished, leaving the glasses in transfer
 * mode with nothing listening.
 */
internal class GatedRetrySlot {
    @Volatile private var retry: (suspend () -> Unit)? = null

    fun register(command: suspend () -> Unit) {
        retry = command
    }

    fun clear() {
        retry = null
    }

    /**
     * The retry registered now, wrapped so that running it empties the slot first. Null when nothing
     * is registered. A newer registration made before it runs is left in place.
     */
    fun claimable(): (suspend () -> Unit)? {
        val pending = retry ?: return null
        return suspend {
            if (retry === pending) retry = null
            pending()
        }
    }
}
