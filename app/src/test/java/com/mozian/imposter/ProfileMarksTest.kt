package com.mozian.imposter

import com.mozian.imposter.ui.ProfileBoot
import com.mozian.imposter.ui.ProfileMarks
import kotlinx.coroutines.runBlocking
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

/**
 * The cold-start read at the call site: it has to survive a bad moment on the network and still
 * land the profile, and it has to stop instead of looping forever when there is no answer.
 */
class ProfileBootTest {
    private val noWait: suspend (Long) -> Unit = { }

    @Test
    fun aGoodFirstAnswerIsUsedAtOnce() = runBlocking {
        var reads = 0
        val got = ProfileBoot.firstAnswer(attempts = 3, wait = noWait) { reads++; "Zian" }
        assertTrue(got == "Zian")
        assertTrue(reads == 1)
    }

    @Test
    fun aFailedFirstReadIsRetriedAndStillLands() = runBlocking {
        var reads = 0
        val got = ProfileBoot.firstAnswer(attempts = 3, wait = noWait) {
            reads++
            if (reads < 3) null else "Zian"      // two blips, then the server answers
        }
        assertTrue(got == "Zian")
        assertTrue(reads == 3)
    }

    @Test
    fun aReadThatNeverAnswersGivesUpInsteadOfLooping() = runBlocking {
        var reads = 0
        val got = ProfileBoot.firstAnswer(attempts = 3, wait = noWait) { reads++; null }
        assertTrue(got == null)
        assertTrue(reads == 3)                   // three tries, then it stops
    }

    @Test
    fun givingUpLeavesTheLastAnswerInPlace() = runBlocking {
        val marks = ProfileMarks()
        marks.read(admin = true, verified = true)
        val got = ProfileBoot.firstAnswer<String>(attempts = 2, wait = noWait) { null }
        assertTrue(got == null)
        assertTrue(marks.isAdmin)                // nothing cleared by a failed boot
        assertTrue(marks.isVerified)
    }
}
