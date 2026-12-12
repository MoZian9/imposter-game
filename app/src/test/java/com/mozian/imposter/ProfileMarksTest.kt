package com.mozian.imposter

import com.mozian.imposter.ui.IdentityGate
import com.mozian.imposter.ui.ProfileBoot
import com.mozian.imposter.ui.ProfileFailure
import com.mozian.imposter.ui.SessionGen
import com.mozian.imposter.ui.ProfileMarks
import com.mozian.imposter.ui.RewardNoticeRule
import com.mozian.imposter.ui.RoomRefusal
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

/**
 * The startup regression he described on 12 December: the correct name on the screen while the
 * panel and the badge are gone. The gate must not open on a cached name, and an answer from an old
 * session must never be written onto a new one.
 */
class IdentityGateTest {

    @Test
    fun aCachedNameAloneDoesNotOpenTheGame() {
        // the phone knows the name, the server has not answered yet: stay on the launch screen
        assertTrue(IdentityGate.mustWait(answered = false, cachedName = "Zian"))
    }

    @Test
    fun aCachedNameWithNoNameAtAllStillWaits() {
        assertTrue(IdentityGate.mustWait(answered = false, cachedName = null))
    }

    @Test
    fun aConfirmedAnswerOpensIt() {
        assertFalse(IdentityGate.mustWait(answered = true, cachedName = "Zian"))
        assertFalse(IdentityGate.mustWait(answered = true, cachedName = null))
    }

    @Test
    fun anOldAnswerIsDroppedAfterAnAccountSwitch() {
        val sessions = SessionGen()
        val genForAccountA = sessions.current
        sessions.next()                                  // sign out, sign in as B
        assertFalse(sessions.accepts(genForAccountA, signedIn = true))
        assertTrue(sessions.accepts(sessions.current, signedIn = true))
    }

    @Test
    fun aSignedOutAppAcceptsNothing() {
        val sessions = SessionGen()
        assertFalse(sessions.accepts(sessions.current, signedIn = false))
    }

    @Test
    fun aDeadSessionIsNotRetriedAndANetworkMomentIs() {
        assertTrue(ProfileBoot.failureFor(401, "not_authenticated") == ProfileFailure.Session)
        assertTrue(ProfileBoot.failureFor(401, "http_401") == ProfileFailure.Session)
        assertTrue(ProfileBoot.failureFor(200, "not_authenticated") == ProfileFailure.Session)
        assertTrue(ProfileBoot.failureFor(500, "server_error") == ProfileFailure.Network)
        assertTrue(ProfileBoot.failureFor(0, "") == ProfileFailure.Network)
    }
}

/**
 * The update reward's message, including the case the server proved on 12 December: the credit
 * lands, the answer is lost, and the next launch hears "already paid".
 */
class RewardNoticeRuleTest {

    @Test
    fun aPaidRewardSpeaksOnce() {
        assertTrue(RewardNoticeRule.announce(paid = true, alreadyPaid = false, coins = 40, shownForThisVersion = false))
    }

    @Test
    fun aCreditWhoseAnswerWasLostStillSpeaksOnTheNextLaunch() {
        // the coins are already in the balance; the phone never announced this version
        assertTrue(RewardNoticeRule.announce(paid = false, alreadyPaid = true, coins = 40, shownForThisVersion = false))
    }

    @Test
    fun theSameVersionIsNeverAnnouncedTwice() {
        assertFalse(RewardNoticeRule.announce(paid = false, alreadyPaid = true, coins = 40, shownForThisVersion = true))
    }

    @Test
    fun aZeroAmountIsNeverAnnounced() {
        assertFalse(RewardNoticeRule.announce(paid = true, alreadyPaid = false, coins = 0, shownForThisVersion = false))
    }
}

/** A refused room entry is its own thing, not a network error. */
class RoomRefusalTest {
    @Test
    fun onlyUpdateRequiredOpensTheVersionScreen() {
        assertTrue(RoomRefusal.isUpdateRequired("update_required"))
        assertFalse(RoomRefusal.isUpdateRequired("room_full"))
        assertFalse(RoomRefusal.isUpdateRequired("bad_password"))
        assertFalse(RoomRefusal.isUpdateRequired(""))
    }
}
