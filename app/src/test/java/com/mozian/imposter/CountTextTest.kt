package com.mozian.imposter

import com.mozian.imposter.ui.Say
import com.mozian.imposter.ui.categoriesText
import com.mozian.imposter.ui.countText
import com.mozian.imposter.ui.messagesText
import com.mozian.imposter.ui.minutesText
import com.mozian.imposter.ui.playersNoun
import com.mozian.imposter.ui.playersText
import com.mozian.imposter.ui.secondsText
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Arabic counts: the noun follows the number. One takes the singular with واحدة/واحد, two takes the
 * dual, three to ten take the plural, and eleven and up go back to the singular. The number is only
 * written from three up.
 */
class CountTextTest {

    @Test
    fun oneTakesTheSingular() {
        assertEquals("دقيقة واحدة", minutesText(1))
        assertEquals("ثانية واحدة", secondsText(1))
        assertEquals("رسالة واحدة", messagesText(1))
        assertEquals("فئة واحدة", categoriesText(1))
    }

    @Test
    fun twoTakesTheDual() {
        assertEquals("دقيقتين", minutesText(2))
        assertEquals("ثانيتين", secondsText(2))
        assertEquals("رسالتين", messagesText(2))
        assertEquals("فئتين", categoriesText(2))
    }

    @Test
    fun threeToTenTakeThePlural() {
        assertEquals("٣ دقائق", minutesText(3))
        assertEquals("١٠ دقائق", minutesText(10))
        assertEquals("٥ ثواني", secondsText(5))
        assertEquals("٣ رسائل", messagesText(3))
        assertEquals("٣ فئات", categoriesText(3))
    }

    @Test
    fun elevenAndUpGoBackToTheSingular() {
        assertEquals("١١ دقيقة", minutesText(11))
        assertEquals("١٥ دقيقة", minutesText(15))
        assertEquals("١٢٠ دقيقة", minutesText(120))
        assertEquals("٥٨ ثانية", secondsText(58))
        assertEquals("٦٠ ثانية", secondsText(60))
        assertEquals("٢٠ رسالة", messagesText(20))
    }

    @Test
    fun playersFollowTheNumberAndTheGender() {
        // male, the default when no gender is set
        Say.sync(null)
        assertEquals("لاعب واحد", playersText(1))
        assertEquals("لاعبين", playersText(2))
        assertEquals("٣ لاعبين", playersText(3))
        assertEquals("٨ لاعبين", playersText(8))
        assertEquals("١٢ لاعب", playersText(12))
        assertEquals("لاعب", playersNoun(12))
        assertEquals("لاعبين", playersNoun(8))

        // a player who chose the female copy reads the same line in her own words
        Say.sync("female")
        assertEquals("لاعبة واحدة", playersText(1))
        assertEquals("لاعبتين", playersText(2))
        assertEquals("٣ لاعبات", playersText(3))
        assertEquals("١٢ لاعبة", playersText(12))
        assertEquals("لاعبات", playersNoun(8))
        Say.sync(null)
    }

    @Test
    fun theGeneralHelperCoversEveryRange() {
        assertEquals("واحدة", countText(1, "واحدة", "اتنين", "كذا", "كتير"))
        assertEquals("اتنين", countText(2, "واحدة", "اتنين", "كذا", "كتير"))
        assertEquals("٣ كذا", countText(3, "واحدة", "اتنين", "كذا", "كتير"))
        assertEquals("١٠ كذا", countText(10, "واحدة", "اتنين", "كذا", "كتير"))
        assertEquals("١١ كتير", countText(11, "واحدة", "اتنين", "كذا", "كتير"))
        assertEquals("٢٥ كتير", countText(25, "واحدة", "اتنين", "كذا", "كتير"))
    }
}
