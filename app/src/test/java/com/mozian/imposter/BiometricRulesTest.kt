package com.mozian.imposter

import com.mozian.imposter.data.BiometricRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The whole fingerprint table, without a phone: three conditions, eight combinations. The sign-in
 * button may exist in exactly one of them, and a token may be stored only when the switch is on.
 */
class BiometricRulesTest {

    /** enabled, supported, hasSession -> the button is offered? */
    private val table = listOf(
        Triple(false, false, false) to false,
        Triple(false, false, true) to false,
        Triple(false, true, false) to false,
        Triple(false, true, true) to false,   // turned off inside: never on the sign-in screen
        Triple(true, false, false) to false,
        Triple(true, false, true) to false,   // no fingerprint enrolled on this phone
        Triple(true, true, false) to false,   // nothing stored to unlock
        Triple(true, true, true) to true      // the only case the button exists
    )

    @Test
    fun onlyAllThreeConditionsOfferTheButton() {
        table.forEach { (conditions, expected) ->
            val (enabled, supported, hasSession) = conditions
            assertEquals(
                "enabled=$enabled supported=$supported hasSession=$hasSession",
                expected,
                BiometricRules.canOffer(enabled, supported, hasSession)
            )
        }
    }

    @Test
    fun exactlyOneOfTheEightCombinationsOffersTheButton() {
        assertEquals(1, table.count { (_, expected) -> expected })
        assertEquals(8, table.size)
    }

    @Test
    fun aSwitchThatIsOffNeverStoresTheToken() {
        assertFalse(BiometricRules.shouldStore(enabled = false, token = "a-real-token"))
        assertFalse(BiometricRules.shouldStore(enabled = false, token = null))
        assertFalse(BiometricRules.shouldStore(enabled = false, token = ""))
        assertFalse(BiometricRules.shouldStore(enabled = false, token = "   "))
    }

    @Test
    fun anOnSwitchStillStoresNothingWithoutAToken() {
        assertFalse(BiometricRules.shouldStore(enabled = true, token = null))
        assertFalse(BiometricRules.shouldStore(enabled = true, token = ""))
        assertFalse(BiometricRules.shouldStore(enabled = true, token = "  "))
    }

    @Test
    fun anOnSwitchWithARealTokenStoresIt() {
        assertTrue(BiometricRules.shouldStore(enabled = true, token = "a-real-token"))
    }

    @Test
    fun turningTheSwitchOnOnlySticksWhenTheButtonWouldExist() {
        assertTrue(BiometricRules.switchStaysOn(requestedOn = true, offeredNow = true))
        assertFalse(BiometricRules.switchStaysOn(requestedOn = true, offeredNow = false))
        assertFalse(BiometricRules.switchStaysOn(requestedOn = false, offeredNow = true))
    }
}
