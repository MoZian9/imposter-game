package com.mozian.imposter.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.mozian.imposter.MainActivity
import com.mozian.imposter.R
import org.json.JSONObject

/**
 * Notices that come from the server while the app is closed. The phone registers its Firebase
 * token with the game server; the server pushes a gift notice when one is waiting. The words come
 * from the server, and a gift push with no words falls back to the app's own wording.
 */
class ImposterMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        Push.register(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val title = data["title"] ?: message.notification?.title ?: ""
        val body = data["body"] ?: message.notification?.body ?: return
        when (data["kind"]) {
            null, "", "gift" -> Notices.announceGift(applicationContext, title, body)
            else -> Push.post(applicationContext, title, body)
        }
    }
}

object Push {
    private const val PREFS = "imposter_push"
    private const val TOKEN = "token"
    private const val SENT = "sent"

    const val CHANNEL = "imposter_news"
    const val CHANNEL_NAME = "تنبيهات اللعبة"

    /** Asks Firebase for this phone's token and hands it to the game server. Safe to call often. */
    fun syncToken(ctx: Context) {
        runCatching {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                val token = if (task.isSuccessful) task.result else null
                if (!token.isNullOrBlank()) register(ctx, token)
            }
        }
    }

    /** Stores the token on the server for the player who is signed in right now. */
    fun register(ctx: Context, token: String) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(TOKEN, token).apply()
        Thread {
            runCatching {
                val api = Api(ctx)
                if (!api.configured || !api.signedIn) return@runCatching
                api.rpc(
                    "imp_push_register",
                    JSONObject().put("p_token", token).put("p_platform", "android")
                )
                prefs.edit().putString(SENT, token).apply()
            }
        }.start()
    }

    /** A token Firebase gave us that the server has not confirmed yet, or null. */
    fun pending(ctx: Context): String? {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val token = prefs.getString(TOKEN, null) ?: return null
        return if (token == prefs.getString(SENT, null)) null else token
    }

    /** Posts a server notice that is not a gift. Returns true only when it actually posted. */
    fun post(ctx: Context, title: String, body: String): Boolean {
        if (!Notices.allowed(ctx)) return false
        if (Build.VERSION.SDK_INT >= 26) {
            val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL) == null) {
                mgr.createNotificationChannel(
                    NotificationChannel(CHANNEL, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "رسايل من اللعبة وهي مقفولة"
                    }
                )
            }
        }
        val open = PendingIntent.getActivity(
            ctx, 2,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notice_small)
            .setLargeIcon(
                android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.ic_launcher_large)
            )
            .setColor(0xFF9B4DFF.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            NotificationManagerCompat.from(ctx).notify(3001, n)
            true
        } catch (e: SecurityException) {
            android.util.Log.e("imposter", "push notice refused", e)
            false
        }
    }
}
