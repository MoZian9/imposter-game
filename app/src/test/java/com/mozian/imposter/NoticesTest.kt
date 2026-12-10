package com.mozian.imposter

import com.mozian.imposter.data.Notices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The update notice is the only notification in the app: newer build, once, exact words. */
class NoticesTest {

    @Test
    fun aNewerBuildIsAnnouncedOnce() {
        assertTrue(Notices.shouldAnnounce(foundVersion = 54, currentVersion = 53, alreadyAnnounced = false))
        // the same build is never announced a second time
        assertFalse(Notices.shouldAnnounce(foundVersion = 54, currentVersion = 53, alreadyAnnounced = true))
    }

    @Test
    fun nothingIsAnnouncedWithoutANewerBuild() {
        assertFalse(Notices.shouldAnnounce(foundVersion = 53, currentVersion = 53, alreadyAnnounced = false))
        assertFalse(Notices.shouldAnnounce(foundVersion = 52, currentVersion = 53, alreadyAnnounced = false))
        assertFalse(Notices.shouldAnnounce(foundVersion = 0, currentVersion = 53, alreadyAnnounced = false))
    }

    @Test
    fun thePayloadIsExactlyTheseWords() {
        val (title, text) = Notices.updatePayload()
        assertEquals("فيه تحديث جديد", title)
        assertEquals("ادخل جرّبه وخد كوينز مكافأة", text)
        println("title codepoints: " + title.codePoints().toArray().joinToString(" "))
        println("text codepoints:  " + text.codePoints().toArray().joinToString(" "))
        println("text chars: ${text.length}")
    }

    @Test
    fun theStoreKeyIsPerVersion() {
        assertEquals("update:54", Notices.key(54))
        assertTrue(Notices.key(54) != Notices.key(55))
    }

    /** The gift notice: his exact words, and an id that can never overwrite an update notice. */
    @Test
    fun theGiftWordsAreExactlyThese() {
        assertEquals("هدية مستنياك", Notices.GIFT_TITLE)
        val (title, body) = Notices.giftPayload("", "أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤")
        assertEquals("هدية مستنياك", title)
        assertEquals("أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤", body)
    }

    @Test
    fun aGiftNeverTakesAnUpdateNoticeSlot() {
        // update notices live at 1000 + version code; the gift ids start above 2000
        val updateIds = (1..999).map { 1000 + it }
        val giftIds = (0..99).map { Notices.GIFT_ID + it }
        assertTrue(updateIds.intersect(giftIds.toSet()).isEmpty())
        assertTrue(Notices.GIFT_ID > 1000 + 999)
    }
}
