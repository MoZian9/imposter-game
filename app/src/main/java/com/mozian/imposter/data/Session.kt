package com.mozian.imposter.data

/**
 * How long a closed app may stay closed before the session is dropped. The rule is one pure
 * function so it can be tested without a phone: while the game is on screen nothing expires,
 * and five minutes away is enough to ask for the password (or the fingerprint) again.
 */
object Session {
    const val LIMIT_MS: Long = 15 * 60 * 1000L

    /** [stopAt] is when the app went to the background, 0 when it never did. */
    fun expired(stopAt: Long, now: Long, limitMs: Long = LIMIT_MS): Boolean =
        stopAt > 0L && now - stopAt >= limitMs
}
