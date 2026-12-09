package com.mozian.imposter.data

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Resumable download of the update package.
 *
 * The bytes already on disk are never thrown away: every attempt asks the server for the rest of
 * the file with a Range header and appends to the same part file. If the server ignores the range
 * and answers 200, the part file is truncated and the transfer starts clean so the result can
 * never be a half-old, half-new file.
 */
class ResumableDownload(
    private val http: OkHttpClient,
    private val part: File,
    private val maxAttempts: Int = 6,
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    private val cancelled: () -> Boolean = { false }
) {

    class Cancelled : IOException("cancelled")

    class Result(val file: File, val bytes: Long, val resumedFrom: Long)

    fun run(
        url: String,
        sha256: String,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): Result {
        // A previous run may already have finished this file.
        if (part.exists() && sha256.isNotBlank() && sha256Of(part).equals(sha256, true)) {
            return Result(part, part.length(), part.length())
        }
        var resumedFrom = -1L
        var attempt = 0
        var last: Exception? = null
        while (attempt < maxAttempts) {
            attempt++
            if (cancelled()) throw Cancelled()
            val have = if (part.exists()) part.length() else 0L
            val request = Request.Builder()
                .url(url)
                .header("Accept-Encoding", "identity")
                .apply { if (have > 0) header("Range", "bytes=$have-") }
                .build()
            try {
                http.newCall(request).execute().use { res ->
                    if (res.code != 200 && res.code != 206) throw IOException("http_${res.code}")
                    val body = res.body ?: throw IOException("no_body")
                    val appending = res.code == 206 && have > 0
                    if (appending && resumedFrom < 0) resumedFrom = have
                    val total = when {
                        res.code == 206 -> {
                            val fromRange = res.header("Content-Range")
                                ?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: -1L
                            if (fromRange > 0) fromRange else have + body.contentLength()
                        }
                        else -> body.contentLength()
                    }
                    RandomAccessFile(part, "rw").use { raf ->
                        if (appending) raf.seek(have) else raf.setLength(0)
                        var written = if (appending) have else 0L
                        body.byteStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (cancelled()) throw Cancelled()
                                val n = input.read(buf)
                                if (n <= 0) break
                                raf.write(buf, 0, n)
                                written += n
                                onProgress(written, total)
                            }
                        }
                        // A body shorter than what the server promised is a broken transfer.
                        if (total > 0 && written < total) throw IOException("short_body")
                    }
                }
                if (sha256.isNotBlank() && !sha256Of(part).equals(sha256, true)) {
                    part.delete()
                    throw IOException("digest_mismatch")
                }
                return Result(part, part.length(), if (resumedFrom < 0) 0L else resumedFrom)
            } catch (c: Cancelled) {
                throw c
            } catch (e: Exception) {
                last = e
                if (e.message == "digest_mismatch") throw e
                if (attempt < maxAttempts) sleeper(minOf(1000L * attempt, 4000L))
            }
        }
        throw last ?: IOException("download_failed")
    }

    companion object {
        fun sha256Of(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
