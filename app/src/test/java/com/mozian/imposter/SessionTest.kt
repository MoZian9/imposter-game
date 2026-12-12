package com.mozian.imposter

import com.mozian.imposter.data.Session
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The five-minute rule on its own, with no phone and no clock. */
class SessionTest {
    private val t0 = 1_000_000L

    @Test fun never_backgrounded_never_expires() {
        assertFalse(Session.expired(stopAt = 0L, now = t0 + 10 * 60_000L))
    }

    @Test fun fourteen_minutes_fifty_nine_is_still_signed_in() {
        assertFalse(Session.expired(stopAt = t0, now = t0 + 14 * 60_000L + 59_000L))
    }

    @Test fun exactly_fifteen_minutes_expires() {
        assertTrue(Session.expired(stopAt = t0, now = t0 + 15 * 60_000L))
    }

    @Test fun a_killed_process_an_hour_later_expires() {
        assertTrue(Session.expired(stopAt = t0, now = t0 + 60 * 60_000L))
    }

    /** The agreed limit itself, so a later change of the number cannot pass unnoticed. */
    @Test fun theLimitIsTheAgreedQuarterOfAnHour() {
        assertTrue(Session.LIMIT_MS == 15 * 60 * 1000L)
    }

    /** In a room or not: the rule takes no room argument, because there is no room exception. */
    @Test fun theSameRuleAppliesAtTheEdgesWhetherHeIsInARoomOrNot() {
        assertFalse(Session.expired(stopAt = t0, now = t0 + 14 * 60_000L + 59_000L))
        assertTrue(Session.expired(stopAt = t0, now = t0 + 15 * 60_000L))
    }

    /** A session that never left the screen never expires, however long the app stays open. */
    @Test fun timeOnScreenNeverExpires() {
        assertFalse(Session.expired(stopAt = 0L, now = t0 + 24 * 60 * 60_000L))
    }
}
