package com.mozian.imposter

import com.mozian.imposter.ui.AdminRules
import com.mozian.imposter.ui.AnnouncementClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The panel's own checks: what may be sent, what the balance becomes, and which colour that is. */
class AdminRulesTest {

    @Test
    fun amountReadsWhatWasTyped() {
        assertEquals(50, AdminRules.amount("50"))
        assertEquals(50, AdminRules.amount("  50 "))
        assertEquals(-20, AdminRules.amount("-20"))
        assertEquals(0, AdminRules.amount(""))
        assertEquals(0, AdminRules.amount("-"))        // a lone minus is not a number
        assertEquals(0, AdminRules.amount("abc"))
    }

    @Test
    fun aZeroAmountIsNeverSent() {
        assertFalse(AdminRules.canSubmit(0, "سبب"))
        assertFalse(AdminRules.canSubmit(0, ""))
    }

    @Test
    fun theReasonIsMandatoryAndIsTrimmed() {
        assertFalse(AdminRules.canSubmit(50, ""))
        assertFalse(AdminRules.canSubmit(50, "   "))
        assertTrue(AdminRules.canSubmit(50, "مكافأة"))
        assertTrue(AdminRules.canSubmit(-20, "تصحيح"))
    }

    @Test
    fun theBalanceAfterIsTheOldOnePlusTheAmount() {
        assertEquals(1410, AdminRules.after(1360, 50))
        assertEquals(300, AdminRules.after(320, -20))
    }

    @Test
    fun aWithdrawalPastZeroIsRefused() {
        assertTrue(AdminRules.allowed(1360, -1360))    // down to exactly zero is fine
        assertFalse(AdminRules.allowed(320, -321))
        assertFalse(AdminRules.allowed(0, -1))
        assertTrue(AdminRules.allowed(0, 50))
    }

    @Test
    fun onlyTakingAwayWearsTheRed() {
        assertFalse(AdminRules.danger(50))             // giving coins is not dangerous
        assertTrue(AdminRules.danger(-50))             // taking them is
    }
}

/** The announcement card's thirty seconds. */
class AnnouncementClockTest {

    @Test
    fun theCountStartsAtThirtyAndFallsEverySecond() {
        assertEquals(30, AnnouncementClock.left(0))
        assertEquals(30, AnnouncementClock.left(999))
        assertEquals(29, AnnouncementClock.left(1_000))
        assertEquals(1, AnnouncementClock.left(29_999))
    }

    @Test
    fun itStopsAtZeroAndNeverGoesUnder() {
        assertEquals(0, AnnouncementClock.left(30_000))
        assertEquals(0, AnnouncementClock.left(30_001))
        assertEquals(0, AnnouncementClock.left(120_000))
    }
}
