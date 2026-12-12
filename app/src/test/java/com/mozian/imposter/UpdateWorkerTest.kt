package com.mozian.imposter

import androidx.work.NetworkType
import com.mozian.imposter.data.BACKGROUND_CHECK_MINUTES
import com.mozian.imposter.data.BACKGROUND_CHECK_SPEC
import com.mozian.imposter.data.Updater
import com.mozian.imposter.data.backgroundUpdateRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * The background check must be the slowest thing Android allows, must only run with a network, and
 * must ask the same question the screen asks - so the comparison is tested here through the one
 * function both paths use.
 */
class UpdateWorkerTest {

    @Test
    fun theJobIsEveryFifteenMinutes() {
        assertEquals(15L, BACKGROUND_CHECK_MINUTES)
        assertEquals(15L, BACKGROUND_CHECK_SPEC.minutes)
        val req = backgroundUpdateRequest()
        assertEquals(TimeUnit.MINUTES.toMillis(15), req.workSpec.intervalDuration)
    }

    @Test
    fun theJobOnlyRunsWithANetwork() {
        assertEquals(NetworkType.CONNECTED, BACKGROUND_CHECK_SPEC.network)
        assertEquals(NetworkType.CONNECTED, backgroundUpdateRequest().workSpec.constraints.requiredNetworkType)
    }

    @Test
    fun theComparisonIsShared() {
        val newer = Updater.Release(78, "0.1.78", "https://example.invalid/a.apk", "sha", "")
        val same = Updater.Release(77, "0.1.77", "https://example.invalid/a.apk", "sha", "")
        val older = Updater.Release(76, "0.1.76", "https://example.invalid/a.apk", "sha", "")
        // current build 77: the newer row is announced, the same and the older are not
        assertNotNull(Updater.releaseIfNewer(77, newer.versionCode, newer.versionName, newer.url, newer.sha256, newer.notes))
        assertNull(Updater.releaseIfNewer(77, same.versionCode, same.versionName, same.url, same.sha256, same.notes))
        assertNull(Updater.releaseIfNewer(77, older.versionCode, older.versionName, older.url, older.sha256, older.notes))
    }
}
