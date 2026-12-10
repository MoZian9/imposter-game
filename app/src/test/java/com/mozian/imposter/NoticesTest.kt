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
        assertEquals("Imposter", title)
        assertEquals("فيه تحديث جديد\nادخل جرّبه وخد كوينز مكافأة", text)
        println("title codepoints: " + title.codePoints().toArray().joinToString(" "))
        println("text codepoints:  " + text.codePoints().toArray().joinToString(" "))
        println("text chars: ${text.length}")
    }

    @Test
    fun theStoreKeyIsPerVersion() {
        assertEquals("update:54", Notices.key(54))
        assertTrue(Notices.key(54) != Notices.key(55))
    }
}
