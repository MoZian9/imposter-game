package com.mozian.imposter.data

import com.mozian.imposter.ui.Say

import android.app.Notification
import com.mozian.imposter.R
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Progress of the update download, held outside the screens so that leaving the screen, going to
 * another app or letting the activity be destroyed does not stop or forget the transfer.
 */
object UpdateRun {

    enum class Phase { Idle, Running, Verifying, Ready, Failed }

    data class State(
        val phase: Phase = Phase.Idle,
        val versionCode: Int = 0,
        val versionName: String = "",
        val bytes: Long = 0,
        val total: Long = -1,
        val message: String? = null,
        val file: File? = null
    ) {
        val percent: Int get() = if (total > 0) ((bytes * 100) / total).toInt().coerceIn(0, 100) else -1
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    fun publish(s: State) { _state.value = s }
    fun reset() { _state.value = State() }
}

/** Downloads the update package in a foreground service so it keeps running in the background. */
class UpdateService : Service() {

    companion object {
        const val EXTRA_VERSION_CODE = "version_code"
        const val EXTRA_VERSION_NAME = "version_name"
        const val EXTRA_URL = "url"
        const val EXTRA_SHA = "sha256"
        private const val CHANNEL = "update_download"
        private const val NOTIF_ID = 4711
        private const val NOTIF_ID_DONE = 4712
        private const val INSTALL_TITLE = "ثبت التطبيق"

        fun start(ctx: Context, r: Updater.Release) {
            val i = Intent(ctx, UpdateService::class.java)
                .putExtra(EXTRA_VERSION_CODE, r.versionCode)
                .putExtra(EXTRA_VERSION_NAME, r.versionName)
                .putExtra(EXTRA_URL, r.url)
                .putExtra(EXTRA_SHA, r.sha256)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }
    }

    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "تنزيل التحديث", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) { stopSelf(); return START_NOT_STICKY }
        val vc = intent.getIntExtra(EXTRA_VERSION_CODE, 0)
        val name = intent.getStringExtra(EXTRA_VERSION_NAME) ?: ""
        val url = intent.getStringExtra(EXTRA_URL) ?: ""
        val sha = intent.getStringExtra(EXTRA_SHA) ?: ""
        if (url.isBlank() || vc <= 0) { stopSelf(); return START_NOT_STICKY }

        val notif = buildNotification(0, 0)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        if (worker?.isAlive == true) return START_REDELIVER_INTENT

        UpdateRun.publish(
            UpdateRun.State(UpdateRun.Phase.Running, vc, name, 0, -1)
        )

        val t = Thread {
            val engine = ResumableDownload(Updater.http, Updater.partialFile(this, vc))
            try {
                val result = engine.run(url, sha) { done, total ->
                    UpdateRun.publish(UpdateRun.State(UpdateRun.Phase.Running, vc, name, done, total))
                    notifyProgress(done, total)
                }
                UpdateRun.publish(UpdateRun.State(UpdateRun.Phase.Verifying, vc, name, result.bytes, result.bytes))
                val out = Updater.apkFile(this, vc)
                if (out.exists()) out.delete()
                val ok = result.file.renameTo(out)
                if (!ok) throw java.io.IOException("move_failed")
                prefs().edit()
                    .putInt("dl_ready", vc)
                    .putString("dl_ready_name", name)
                    .putString("dl_ready_sha", sha)
                    .apply()
                UpdateRun.publish(UpdateRun.State(UpdateRun.Phase.Ready, vc, name, out.length(), out.length(), file = out))
                notifyDone(name, out)
            } catch (e: Exception) {
                UpdateRun.publish(
                    UpdateRun.State(
                        UpdateRun.Phase.Failed, vc, name, 0, -1,
                        message = if (e.message == "digest_mismatch") "الملف اللي نزل مش سليم" else "التنزيل وقف"
                    )
                )
                notifyFailed()
            } finally {
                worker = null
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
            }
        }
        worker = t
        t.start()
        return START_REDELIVER_INTENT
    }

    private fun prefs() = getSharedPreferences("imposter", Context.MODE_PRIVATE)

    private fun nm() = getSystemService(NotificationManager::class.java)

    private fun buildNotification(done: Long, total: Long): Notification {
        val b = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        val text = if (total > 0) {
            "بننزّل التحديث… ${((done * 100) / total).toInt()}%"
        } else "بننزّل التحديث…"
        return b.setContentTitle("تحديث اللعبة")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun notifyProgress(done: Long, total: Long) {
        runCatching { nm().notify(NOTIF_ID, buildNotification(done, total)) }
    }

    /**
     * The download is done: a second notification, in the same channel and with the same artwork as
     * the update notice, whose tap opens the installer for the file that just landed. It is posted
     * by the service, so it appears whether he is in the app, on another screen, or has closed it.
     */
    private fun notifyDone(name: String, file: java.io.File) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 26 && nm().getNotificationChannel(Notices.CHANNEL) == null) {
                nm().createNotificationChannel(
                    NotificationChannel(Notices.CHANNEL, Notices.CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_DEFAULT))
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.updates", file)
            val install = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                         android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val tap = android.app.PendingIntent.getActivity(
                this, 2, install,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, Notices.CHANNEL)
            else @Suppress("DEPRECATION") Notification.Builder(this)
            nm().notify(
                NOTIF_ID_DONE,
                b.setContentTitle(INSTALL_TITLE)
                    .setContentText(Say.g("التحديث نزل خلاص، دوس هنا تثبته ($name)",
                                          "التحديث نزل خلاص، دوسي هنا تثبتيه ($name)"))
                    .setSmallIcon(R.drawable.ic_notice_small)
                    .setLargeIcon(android.graphics.BitmapFactory.decodeResource(
                        resources, R.drawable.ic_launcher_large))
                    .setColor(0xFF9B4DFF.toInt())
                    .setContentIntent(tap)
                    .setAutoCancel(true)
                    .setPriority(Notification.PRIORITY_DEFAULT)
                    .build()
            )
        }
    }

    private fun notifyFailed() {
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        runCatching {
            nm().notify(
                NOTIF_ID,
                b.setContentTitle("التنزيل وقف")
                    .setContentText(Say.g("افتح اللعبة وجرّب تكمّل التنزيل", "افتحي اللعبة وجرّبي تكمّلي التنزيل"))
                    .setSmallIcon(android.R.drawable.stat_sys_warning)
                    .setAutoCancel(true)
                    .build()
            )
        }
    }
}
