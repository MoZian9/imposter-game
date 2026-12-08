package com.mozian.imposter.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.mozian.imposter.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** In-app update: the server says which build is current, the app fetches it, checks the digest, installs it. */
class Updater(private val ctx: Context, private val api: Api) {

    data class Release(val versionCode: Int, val versionName: String, val url: String, val sha256: String, val notes: String)

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Null when this build is already the newest one. */
    fun check(): Release? {
        if (!api.configured || !api.signedIn) return null
        val o = api.rpc("imp_latest_release", JSONObject())
        val vc = o.optInt("version_code", 0)
        val url = o.optString("apk_url")
        if (vc <= BuildConfig.VERSION_CODE || url.isBlank()) return null
        return Release(vc, o.optString("version_name"), url, o.optString("sha256"), o.optString("notes"))
    }

    fun download(r: Release, onProgress: (Int) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "imposter-${r.versionCode}.apk")
        val req = Request.Builder().url(r.url).build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw ApiException(res.code, "download_failed")
            val total = res.body?.contentLength() ?: -1L
            res.body?.byteStream()?.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var read: Long = 0
                    var last = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        read += n
                        if (total > 0) {
                            val pct = ((read * 100) / total).toInt()
                            if (pct != last) { last = pct; onProgress(pct) }
                        }
                    }
                }
            }
        }
        if (r.sha256.isNotBlank()) {
            val digest = MessageDigest.getInstance("SHA-256")
            out.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = input.read(buf); if (n <= 0) break; digest.update(buf, 0, n) }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (!hex.equals(r.sha256, ignoreCase = true)) {
                out.delete()
                throw ApiException(0, "bad_download")
            }
        }
        return out
    }

    /** True when the system will let this app install packages; false means the player must allow it. */
    fun canInstall(): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))

    fun installIntent(file: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
