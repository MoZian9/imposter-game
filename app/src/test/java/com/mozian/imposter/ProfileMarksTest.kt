package com.mozian.imposter

import com.mozian.imposter.ui.ProfileMarks
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The panel and the badge hang on two answers from the server. These cases are the ones that
 * produced the owner's report on 12 December: the panel gone after reopening the app, the badge
 * gone until he signed out and in again.
 */
class ProfileMarksTest {

    @Test
    fun beforeAnyReadBothAreOff() {
        val m = ProfileMarks()   // the cold-start case: nothing asked yet
        assertFalse(m.isAdmin)
        assertFalse(m.isVerified)
    }

    @Test
    fun aRealAnswerTurnsBothOn() {
        val m = ProfileMarks()
        m.read(admin = true, verified = true)
        assertTrue(m.isAdmin)
        assertTrue(m.isVerified)
    }

    @Test
    fun aFailedReadKeepsWhatTheServerSaidLast() {
        val m = ProfileMarks()
        m.read(admin = true, verified = true)
        m.read(admin = null, verified = null)   // the network dropped on the way in
        assertTrue(m.isAdmin)                   // the panel does not vanish on a blip
        assertTrue(m.isVerified)
    }

    @Test
    fun aReadThatCarriesOnlyOneMarkLeavesTheOtherAlone() {
        val m = ProfileMarks()
        m.read(admin = true, verified = true)
        m.read(admin = null, verified = false)
        assertTrue(m.isAdmin)
        assertFalse(m.isVerified)
    }

    @Test
    fun theServerCanTakeBothAway() {
        val m = ProfileMarks()
        m.read(admin = true, verified = true)
        m.read(admin = false, verified = false)  // removed from the admin table, mark cleared
        assertFalse(m.isAdmin)
        assertFalse(m.isVerified)
    }

    @Test
    fun signingOutForgetsThemSoTheNextAccountStartsClean() {
        val m = ProfileMarks()
        m.read(admin = true, verified = true)
        m.reset()
        assertFalse(m.isAdmin)
        assertFalse(m.isVerified)
        m.read(admin = false, verified = false)
        assertFalse(m.isAdmin)
    }
}
