package com.mozian.imposter

import com.mozian.imposter.data.ResumableDownload
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Proof for the update download: it keeps what it already fetched, asks for the rest with a Range
 * header, restarts cleanly when the server ignores the range, and refuses a bad digest.
 */
class UpdateDownloadTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var http: OkHttpClient

    private val payload: ByteArray = ByteArray(300_000) { (it * 31 % 251).toByte() }
    private val payloadSha: String = shaOf(payload)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        http = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun part(): File = File(tmp.root, "imposter-99.apk.part")

    private fun engine() = ResumableDownload(http, part(), sleeper = { })

    @Test
    fun freshDownloadWritesWholeFile() {
        server.enqueue(MockResponse().setBody(okio.Buffer().write(payload)))
        val result = engine().run(server.url("/apk").toString(), payloadSha)
        assertEquals(300_000L, result.bytes)
        assertEquals(0L, result.resumedFrom)
        assertEquals(payloadSha, shaOf(part().readBytes()))
        val first = server.takeRequest()
        assertEquals(null, first.getHeader("Range"))
    }

    @Test
    fun resumesFromBytesAlreadyOnDisk() {
        part().writeBytes(payload.copyOfRange(0, 120_000))
        val rest = okio.Buffer().write(payload.copyOfRange(120_000, payload.size))
        server.enqueue(
            MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes 120000-299999/300000")
                .setBody(rest)
        )
        val result = engine().run(server.url("/apk").toString(), payloadSha)
        val req = server.takeRequest()
        assertEquals("bytes=120000-", req.getHeader("Range"))
        assertEquals(120_000L, result.resumedFrom)
        assertEquals(300_000L, part().length())
        assertEquals(payloadSha, shaOf(part().readBytes()))
    }

    @Test
    fun restartsWhenServerIgnoresTheRange() {
        part().writeBytes(ByteArray(50_000) { 7 })
        server.enqueue(MockResponse().setBody(okio.Buffer().write(payload)))
        engine().run(server.url("/apk").toString(), payloadSha)
        assertEquals("bytes=50000-", server.takeRequest().getHeader("Range"))
        assertEquals(300_000L, part().length())
        assertEquals(payloadSha, shaOf(part().readBytes()))
    }

    @Test
    fun continuesAfterTheConnectionDropsMidTransfer() {
        server.dispatcher = object : Dispatcher() {
            var calls = 0
            var firstRange: String? = null
            var secondRange: String? = null
            override fun dispatch(request: RecordedRequest): MockResponse {
                calls++
                return if (calls == 1) {
                    firstRange = request.getHeader("Range")
                    MockResponse()
                        .setHeader("Content-Length", payload.size)
                        .setBody(okio.Buffer().write(payload))
                        .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                } else {
                    secondRange = request.getHeader("Range")
                    val from = (request.getHeader("Range") ?: "bytes=0-")
                        .removePrefix("bytes=").removeSuffix("-").toInt()
                    MockResponse().setResponseCode(206)
                        .setHeader("Content-Range", "bytes $from-${payload.size - 1}/${payload.size}")
                        .setBody(okio.Buffer().write(payload.copyOfRange(from, payload.size)))
                }
            }
        }
        val result = engine().run(server.url("/apk").toString(), payloadSha)
        assertEquals(payloadSha, shaOf(part().readBytes()))
        assertTrue("second attempt should resume, not restart", result.resumedFrom > 0)
    }

    @Test
    fun refusesABadDigestAndDropsTheFile() {
        server.enqueue(MockResponse().setBody(okio.Buffer().write(payload)))
        var failed = false
        try {
            engine().run(server.url("/apk").toString(), "00".repeat(32))
        } catch (e: IOException) {
            failed = e.message == "digest_mismatch"
        }
        assertTrue("expected digest_mismatch, got $failed", failed)
        assertTrue("part file should be gone", !part().exists())
    }

    private fun shaOf(bytes: ByteArray): String {
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return d.joinToString("") { "%02x".format(it) }
    }
}
