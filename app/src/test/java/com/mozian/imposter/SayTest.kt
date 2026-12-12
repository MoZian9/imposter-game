package com.mozian.imposter

import com.mozian.imposter.ui.Say
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The two voices, and that the copy follows whichever one the player picked. */
class SayTest {

    @After
    fun reset() = Say.sync(null)

    @Test
    fun masculineByDefault() {
        Say.sync(null)
        assertFalse(Say.female)
        assertEquals("اعمل", Say.g("اعمل", "اعملي"))
    }

    @Test
    fun femaleAfterSyncingFemale() {
        Say.sync("female")
        assertTrue(Say.female)
        assertEquals("اعملي", Say.g("اعمل", "اعملي"))
    }

    @Test
    fun switchingBackToMaleWorks() {
        Say.sync("female")
        Say.sync("male")
        assertEquals("اعمل", Say.g("اعمل", "اعملي"))
    }

    @Test
    fun anUnknownOrMissingGenderFallsBackToMasculine() {
        Say.sync("")
        assertEquals("اعمل", Say.g("اعمل", "اعملي"))
        Say.sync("other")
        assertEquals("اعمل", Say.g("اعمل", "اعملي"))
    }
}
