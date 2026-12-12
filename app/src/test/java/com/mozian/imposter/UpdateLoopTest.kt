package com.mozian.imposter

import com.mozian.imposter.ui.UPDATE_CHECK_INTERVAL_MS
import com.mozian.imposter.ui.updateCheckLoop
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** The update check really is one look every five minutes, shown on a clock we control. */
class UpdateLoopTest {
    private class Stop : RuntimeException()

    @Test
    fun looksOnceEveryFiveMinutes() = runBlocking {
        assertEquals(300000L, UPDATE_CHECK_INTERVAL_MS)
        var clock = 0L
        val looked = mutableListOf<Long>()
        var checks = 0
        try {
            updateCheckLoop(sleep = { ms -> clock += ms }, check = {
                checks++
                looked += clock
                if (checks == 6) throw Stop()
            })
        } catch (_: Stop) {
        }
        assertEquals(6, checks)
        assertEquals(listOf(300000L, 600000L, 900000L, 1200000L, 1500000L, 1800000L), looked)
    }
}
