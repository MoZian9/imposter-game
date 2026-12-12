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
import java.util.concurrent.TimeUnit

/** In-app update: the server says which build is current, the app fetches it, checks the digest, installs it. */
class Updater(private val ctx: Context, private val api: Api) {

    data class Release(val versionCode: Int, val versionName: String, val url: String, val sha256: String, val notes: String)

    /**
     * Null means one thing only: this build is already the newest one. Anything that stops us
     * from knowing the answer is thrown, so the screen can say "could not check" instead of
     * telling a player on an old build that they are up to date.
     */
    fun check(): Release? {
        if (!api.configured) throw ApiException(0, "not_configured")
        if (!api.signedIn) throw ApiException(401, "not_authenticated")
        val o = api.rpc("imp_latest_release", JSONObject())
        val vc = o.optInt("version_code", 0)
        val url = o.optString("apk_url")
        if (vc <= 0 || url.isBlank()) throw ApiException(0, "bad_release_row")
        return releaseIfNewer(
            BuildConfig.VERSION_CODE, vc, o.optString("version_name"), url,
            o.optString("sha256"), o.optString("notes")
        )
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

    /** Package ready on disk from an earlier run, still matching its digest. */
    fun readyApk(versionCode: Int, sha256: String): File? {
        val f = apkFile(ctx, versionCode)
        if (!f.exists() || f.length() <= 0) return null
        if (sha256.isNotBlank() && !ResumableDownload.sha256Of(f).equals(sha256, true)) return null
        return f
    }

    companion object {
        /**
         * The one comparison in the app: the row beats this build, or it does not. The foreground
         * loop and the background worker both reach it through [check], so they never disagree.
         */
        fun releaseIfNewer(
            currentVersionCode: Int, versionCode: Int, versionName: String, url: String,
            sha256: String, notes: String
        ): Release? =
            if (versionCode <= currentVersionCode) null
            else Release(versionCode, versionName, url, sha256, notes)

        val http: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        fun dir(ctx: Context): File = File(ctx.filesDir, "updates").apply { mkdirs() }

        fun partialFile(ctx: Context, versionCode: Int): File = File(dir(ctx), "imposter-$versionCode.apk.part")

        fun apkFile(ctx: Context, versionCode: Int): File = File(dir(ctx), "imposter-$versionCode.apk")

        /** Bytes already on disk for this version, so the player can see the download will not start over. */
        fun partialBytes(ctx: Context, versionCode: Int): Long {
            val p = partialFile(ctx, versionCode)
            return if (p.exists()) p.length() else 0L
        }

        fun forgetPartial(ctx: Context, versionCode: Int) {
            partialFile(ctx, versionCode).delete()
        }
    }
}
