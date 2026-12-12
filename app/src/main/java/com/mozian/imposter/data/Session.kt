package com.mozian.imposter.data

/**
 * How long a closed app may stay closed before the session is dropped. The rule is one pure
 * function so it can be tested without a phone: while the game is on screen nothing expires, and a
 * quarter of an hour in the background - or with the app closed - is enough to ask for the password
 * (or the fingerprint) again. Agreed with the owner on 12 December 00:02 and shipped in 0.1.77:
 * the same rule applies whether he is in a room or not; there is no room exception.
 */
object Session {
    const val LIMIT_MS: Long = 15 * 60 * 1000L

    /** [stopAt] is when the app went to the background, 0 when it never did. */
    fun expired(stopAt: Long, now: Long, limitMs: Long = LIMIT_MS): Boolean =
        stopAt > 0L && now - stopAt >= limitMs
}
