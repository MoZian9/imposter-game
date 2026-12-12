package com.mozian.imposter.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * The background half of the update check.
 *
 * Android will not run a periodic job more often than every 15 minutes, so that is the interval;
 * the foreground loop keeps its own five minutes while somebody is looking at the app. Both ask
 * the same question through [Updater.check], so there is one comparison in the app, not two.
 */
internal const val BACKGROUND_CHECK_MINUTES = 15L
internal const val BACKGROUND_CHECK_WORK = "imp_update_check"

/** What the periodic request must be, in plain data the test can read without a device. */
internal data class BackgroundCheckSpec(val minutes: Long, val network: NetworkType)

internal val BACKGROUND_CHECK_SPEC = BackgroundCheckSpec(BACKGROUND_CHECK_MINUTES, NetworkType.CONNECTED)

internal fun backgroundUpdateRequest(): PeriodicWorkRequest =
    PeriodicWorkRequestBuilder<UpdateWorker>(BACKGROUND_CHECK_SPEC.minutes, TimeUnit.MINUTES)
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(BACKGROUND_CHECK_SPEC.network)
                .build()
        )
        .build()

/**
 * One unique periodic job for the whole app: KEEP means a second call never stacks a second job,
 * so an app opened twenty times a day still has exactly one.
 */
fun scheduleBackgroundUpdateCheck(ctx: Context) {
    runCatching {
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            BACKGROUND_CHECK_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            backgroundUpdateRequest()
        )
    }
}

/**
 * The check itself. It builds the same [Api] the screens use, which reads the saved session off
 * disk and refreshes it when needed, then asks [Updater.check] the same question the foreground
 * loop asks. A newer build gets the same notification, once per version, through
 * [Notices.announceUpdate].
 */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val api = Api(applicationContext)
        if (!api.configured || !api.signedIn) return Result.success()
        val updater = Updater(applicationContext, api)
        val found = try {
            updater.check()
        } catch (e: Exception) {
            // A network hiccup is worth another try; a bad row or a lost session is not.
            return if (e is java.io.IOException) Result.retry() else Result.success()
        } ?: return Result.success()
        runCatching { Notices.announceUpdate(applicationContext, found.versionCode, found.versionName) }
        return Result.success()
    }
}
