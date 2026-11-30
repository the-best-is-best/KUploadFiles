package io.github.kuploadfile

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class UploadEventsJvmTest {
    private lateinit var server: HttpServer
    private val baseUrl get() = "http://127.0.0.1:${server.address.port}"
    private val body = ByteArray(300 * 1024) { it.toByte() }
    private val events = CopyOnWriteArrayList<KUploadEvent>()
    private var registration: KUploadListenerRegistration? = null
    private val slowRequestArrived = CountDownLatch(1)
    private val releaseSlowRequest = CountDownLatch(1)

    @BeforeTest
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/upload") { exchange ->
                exchange.requestBody.readBytes()
                val answer = "ok".toByteArray()
                exchange.sendResponseHeaders(201, answer.size.toLong())
                exchange.responseBody.use { it.write(answer) }
            }
            createContext("/missing") { exchange ->
                exchange.requestBody.readBytes()
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
            }
            createContext("/slow") { exchange ->
                slowRequestArrived.countDown()
                releaseSlowRequest.await(10, TimeUnit.SECONDS)
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
            }
            executor = java.util.concurrent.Executors.newCachedThreadPool()
            start()
        }
    }

    @AfterTest
    fun tearDown() {
        registration?.remove()
        releaseSlowRequest.countDown()
        server.stop(0)
    }

    private fun listen() {
        registration = KUploadEvents.addListener { events += it }
    }

    @Test
    fun listenerSeesAnUploadStartedElsewhere() = runBlocking<Unit> {
        listen()
        uploadFile("$baseUrl/upload", body, "avatar.jpg", id = "avatar-1").getOrThrow()

        assertTrue(events.all { it.id == "avatar-1" && it.fileName == "avatar.jpg" && it.url == "$baseUrl/upload" })
        assertIs<KUploadEvent.Started>(events.first())
        assertTrue(events.any { it is KUploadEvent.Progress })
        val last = assertIs<KUploadEvent.Succeeded>(events.last())
        assertEquals(KUploadResponse(201, "ok"), last.response)
        val lastProgress = events.filterIsInstance<KUploadEvent.Progress>().last()
        assertEquals(100, lastProgress.progress.percent)
    }

    @Test
    fun listenerSeesTheFailureWithItsStatusCode() = runBlocking<Unit> {
        listen()
        uploadFile("$baseUrl/missing", body, "a.bin")

        val failed = assertIs<KUploadEvent.Failed>(events.last())
        assertEquals(404, assertIs<KUploadFileHttpException>(failed.error).statusCode)
        assertTrue(failed.id.isNotEmpty()) // generated when none was given
    }

    @Test
    fun onProgressStillWorksNextToTheListener() = runBlocking<Unit> {
        listen()
        var lastPercent: Int? = null
        uploadFile("$baseUrl/upload", body, "a.bin", onProgress = { lastPercent = it.percent }).getOrThrow()

        assertEquals(100, lastPercent)
        assertTrue(events.count { it is KUploadEvent.Progress } > 0)
    }

    @Test
    fun removedListenerGetsNothing() = runBlocking<Unit> {
        listen()
        registration!!.remove()
        uploadFile("$baseUrl/upload", body, "a.bin").getOrThrow()

        assertTrue(events.isEmpty())
    }

    @Test
    fun cancelledUploadEndsWithFailed() = runBlocking<Unit> {
        listen()
        val upload = async { uploadFile("$baseUrl/slow", body, "a.bin", id = "slow-1") }
        while (!slowRequestArrived.await(10, TimeUnit.MILLISECONDS)) yield()
        upload.cancel()
        releaseSlowRequest.countDown()
        runCatching { upload.await() }

        val failed = assertIs<KUploadEvent.Failed>(events.last())
        assertEquals("slow-1", failed.id)
        assertIs<CancellationException>(failed.error)
    }
}
