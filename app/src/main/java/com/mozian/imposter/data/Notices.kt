package com.mozian.imposter.data

import com.mozian.imposter.ui.Say

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mozian.imposter.BuildConfig
import com.mozian.imposter.MainActivity
import com.mozian.imposter.R

/**
 * Local notifications only. Nothing is pushed from a server: the app posts this itself the moment
 * its own update check finds a newer build, and that check only runs while the app is open.
 */
object Notices {
    const val CHANNEL = "imposter_updates"
    const val CHANNEL_NAME = "تنبيهات التحديث"
    const val TITLE = "فيه تحديث جديد"
    val UPDATE_TEXT: String get() = Say.g("ادخل جرّبه وخد كوينز مكافأة", "ادخلي جرّبيه وخدي كوينز مكافأة")

    private const val PREFS = "imposter_notices"

    /** The whole decision, kept pure so a test can hold it: a newer build is announced once. */
    fun shouldAnnounce(foundVersion: Int, currentVersion: Int, alreadyAnnounced: Boolean): Boolean =
        foundVersion > currentVersion && !alreadyAnnounced

    fun key(versionCode: Int) = "update:$versionCode"

    fun alreadyAnnounced(ctx: Context, versionCode: Int): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key(versionCode), false)

    fun markAnnounced(ctx: Context, versionCode: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(key(versionCode), true).apply()
    }

    /** Android 13 and up shows nothing at all until the player allows notifications. */
    fun allowed(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** Opens this app's notification settings, where a refused permission is turned back on. */
    fun openSettings(ctx: Context) {
        val intent = if (Build.VERSION.SDK_INT >= 26)
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        else
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", ctx.packageName, null))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }

    /** The permission was asked once already, whatever the answer was. */
    fun asked(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("asked", false)

    /** Whether the app already explained, in its own words, why it wants notifications. */
    fun explained(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("explained", false)

    fun markExplained(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("explained", true).apply()
    }

    fun markAsked(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("asked", true).apply()
    }

    /** Title and body of the update notice, in one place, so the exact words can be checked. */
    fun updatePayload(): Pair<String, String> = TITLE to UPDATE_TEXT

    /** Posts the update notice once per version. Returns true only when it actually posted. */
    fun announceUpdate(ctx: Context, versionCode: Int, versionName: String): Boolean {
        if (!shouldAnnounce(versionCode, BuildConfig.VERSION_CODE, alreadyAnnounced(ctx, versionCode))) return false
        if (!allowed(ctx)) return false
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_UPDATE, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val (title, text) = updatePayload()
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notice_small)
            // the app's own artwork in colour, and the violet accent for the shade
            // the exact artwork he sees as the app icon on his phone, as a bitmap: the mipmap entry is
            // an adaptive-icon XML on API 26+, which BitmapFactory cannot decode
            .setLargeIcon(
                android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.ic_launcher_large)
            )
            .setColor(0xFF9B4DFF.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            NotificationManagerCompat.from(ctx).notify(1000 + versionCode, n)
            markAnnounced(ctx, versionCode)
            true
        } catch (e: SecurityException) {
            android.util.Log.e("imposter", "update notice refused", e)
            false
        }
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mgr.getNotificationChannel(CHANNEL) != null) return
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "لما تنزل نسخة جديدة من اللعبة"
            }
        )
    }

    // ---------------------------------------------------------------------------------------
    // A gift sent from outside the game. The words are the server's, the tap goes straight to the
    // gift itself, and the notification sits in its own channel so he can mute gifts without
    // muting update notices.
    // ---------------------------------------------------------------------------------------

    const val GIFT_CHANNEL = "imposter_gifts"
    const val GIFT_CHANNEL_NAME = "تنبيهات الهدايا"

    /** Notification id range for gifts, kept away from the update ids (1000 + version code). */
    const val GIFT_ID = 2001

    /** The words he asked for, used when the push carries no title of its own. */
    const val GIFT_TITLE = "هدية مستنياك"

    /** The gift notice as one place, so the exact words can be checked before a build ships. */
    fun giftPayload(title: String, body: String): Pair<String, String> =
        title.ifBlank { GIFT_TITLE } to body

    /**
     * Posts a gift notice. Returns true only when it actually posted. Nothing is pushed here: the
     * caller decides that a gift is waiting, this only makes it visible in the shade.
     */
    fun announceGift(ctx: Context, title: String, body: String, messageId: Long = 0L): Boolean {
        if (!allowed(ctx)) return false
        ensureGiftChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 1,
            Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_GIFT, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val (t, b) = giftPayload(title, body)
        val n = NotificationCompat.Builder(ctx, GIFT_CHANNEL)
            .setSmallIcon(R.drawable.ic_notice_small)
            .setLargeIcon(
                android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.ic_launcher_large)
            )
            .setColor(0xFF9B4DFF.toInt())
            .setContentTitle(t)
            .setContentText(b)
            .setStyle(NotificationCompat.BigTextStyle().bigText(b))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        return try {
            NotificationManagerCompat.from(ctx).notify((GIFT_ID + messageId % 100).toInt(), n)
            true
        } catch (e: SecurityException) {
            android.util.Log.e("imposter", "gift notice refused", e)
            false
        }
    }

    private fun ensureGiftChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mgr.getNotificationChannel(GIFT_CHANNEL) != null) return
        mgr.createNotificationChannel(
            NotificationChannel(GIFT_CHANNEL, GIFT_CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = "لما يوصلك كوينز أو هدية من حد"
            }
        )
    }
}
