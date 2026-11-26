package io.github.kuploadfile

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.kuploadfile.configuration.KUploadBody
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.configuration.KUploadMethod
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class UploadFileJvmTest {
    /** What the server last received. */
    private class Received(val method: String, val contentType: String?, val contentLength: String?, val body: ByteArray)

    private lateinit var server: HttpServer
    @Volatile
    private var received: Received? = null
    private val requests = AtomicInteger()
    private val baseUrl get() = "http://127.0.0.1:${server.address.port}"
    private val bigFile = ByteArray(300 * 1024) { (it * 31).toByte() }

    @BeforeTest
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/upload") { exchange -> answer(exchange, 201, """{"id":7}""") }
            createContext("/missing") { exchange -> answer(exchange, 404, "Not found") }
            createContext("/broken") { exchange -> answer(exchange, 500, "Boom") }
            start()
        }
    }

    private fun answer(exchange: HttpExchange, status: Int, text: String) {
        requests.incrementAndGet()
        received = Received(
            method = exchange.requestMethod,
            contentType = exchange.requestHeaders.getFirst("Content-Type"),
            contentLength = exchange.requestHeaders.getFirst("Content-Length"),
            body = exchange.requestBody.readBytes(),
        )
        val bytes = text.toByteArray()
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    @AfterTest
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun rawUploadSendsTheExactBytes() = runBlocking {
        val response = uploadFile(
            "$baseUrl/upload",
            bigFile,
            "photo.jpg",
            KUploadFileConfiguration(method = KUploadMethod.PUT, body = KUploadBody.Raw),
        ).getOrThrow()

        assertEquals(KUploadResponse(201, """{"id":7}"""), response)
        val got = received!!
        assertEquals("PUT", got.method)
        assertEquals("image/jpeg", got.contentType)
        assertEquals(bigFile.size.toString(), got.contentLength)
        assertContentEquals(bigFile, got.body)
        assertEquals(1, requests.get())
    }

    @Test
    fun multipartUploadHasTheFileAndTheFormFields() = runBlocking {
        uploadFile(
            "$baseUrl/upload",
            bigFile,
            "report.pdf",
            KUploadFileConfiguration(
                body = KUploadBody.Multipart(fieldName = "document", formFields = mapOf("userId" to "42")),
            ),
        ).getOrThrow()

        val got = received!!
        assertEquals("POST", got.method)
        val boundary = got.contentType!!.substringAfter("multipart/form-data; boundary=")
        val text = got.body.decodeToString()
        assertTrue(text.contains("Content-Disposition: form-data; name=\"userId\"\r\n\r\n42\r\n"))
        assertTrue(text.contains("Content-Disposition: form-data; name=\"document\"; filename=\"report.pdf\"\r\nContent-Type: application/pdf\r\n\r\n"))
        assertTrue(text.endsWith("\r\n--$boundary--\r\n"))
        assertEquals(got.body.size.toString(), got.contentLength)

        // The file's bytes sit untouched between the part headers and the closing boundary.
        val prefix = text.substringBefore("Content-Type: application/pdf\r\n\r\n") + "Content-Type: application/pdf\r\n\r\n"
        val start = prefix.encodeToByteArray().size
        assertContentEquals(bigFile, got.body.copyOfRange(start, start + bigFile.size))
    }

    @Test
    fun progressReaches100PercentOnTheCallersThread() = runBlocking {
        val callerThread = Thread.currentThread()
        val seen = mutableListOf<KUploadProgress>()
        uploadFile("$baseUrl/upload", bigFile, "big.bin", onProgress = { progress ->
            assertEquals(callerThread, Thread.currentThread())
            seen += progress
        }).getOrThrow()

        val total = received!!.body.size.toLong()
        assertEquals(KUploadProgress(total, total), seen.last())
        assertEquals(100, seen.last().percent)
        assertEquals(seen.map { it.bytesSent }.sorted(), seen.map { it.bytesSent })
    }

    @Test
    fun uploadsAFileFromItsPath() = runBlocking {
        val file = Files.createTempFile("kuploadfile", ".png").toFile()
        try {
            file.writeBytes(bigFile)
            uploadFileFromPath(
                "$baseUrl/upload",
                file.absolutePath,
                configuration = KUploadFileConfiguration(body = KUploadBody.Raw),
            ).getOrThrow()

            assertEquals("image/png", received!!.contentType)
            assertContentEquals(bigFile, received!!.body)
        } finally {
            file.delete()
        }
    }

    @Test
    fun missingFileIsAnError() = runBlocking {
        val error = uploadFileFromPath("$baseUrl/upload", File("does-not-exist.bin").absolutePath).exceptionOrNull()

        assertIs<KUploadFileException>(error)
        assertEquals(0, requests.get())
    }

    @Test
    fun notFoundComesBackAsHttpException() = runBlocking {
        val error = uploadFile("$baseUrl/missing", bigFile, "a.bin").exceptionOrNull()

        assertIs<KUploadFileHttpException>(error)
        assertEquals(404, error.statusCode)
        assertEquals("Not found", error.body)
        assertEquals(1, requests.get())
    }

    @Test
    fun serverErrorComesBackAsHttpException() = runBlocking {
        val error = uploadFile("$baseUrl/broken", bigFile, "a.bin").exceptionOrNull()

        assertIs<KUploadFileHttpException>(error)
        assertEquals(500, error.statusCode)
        assertEquals("Boom", error.body)
    }

    @Test
    fun unreachableServerIsNoInternet(): Unit = runBlocking {
        val closedPort = ServerSocket(0).use { it.localPort }

        val error = uploadFile("http://127.0.0.1:$closedPort/upload", bigFile, "a.bin").exceptionOrNull()

        assertIs<KUploadFileNoInternetException>(error)
    }
}
