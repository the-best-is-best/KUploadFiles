package io.github.kuploadfile.internal

import io.github.kuploadfile.KUploadFileException
import io.github.kuploadfile.KUploadFileHttpException
import io.github.kuploadfile.KUploadFileNoInternetException
import io.github.kuploadfile.KUploadResponse
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpRetryException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException

/** A file opened for upload: its content, its size (null when unknown) and the name the server sees. */
internal class OpenedSource(val input: InputStream, val length: Long?, val fileName: String)

/**
 * Uploads [source] with one `HttpURLConnection` request (Android and desktop), streaming the body in
 * 64 KB chunks and reporting each one to [progress]. Blocking: call it on `Dispatchers.IO`.
 */
internal suspend fun uploadWithUrlConnection(
    url: String,
    source: OpenedSource,
    configuration: KUploadFileConfiguration,
    headers: Map<String, String>,
    progress: ProgressReporter,
): KUploadResponse {
    val frame = bodyFrame(source.fileName, configuration)
    val total = source.length?.let(frame::totalLength)

    val connection = try {
        URI(url).toURL().openConnection() as HttpURLConnection
    } catch (e: Exception) {
        throw KUploadFileException("Invalid URL: $url", e)
    }
    try {
        connection.requestMethod = configuration.method.name
        connection.doOutput = true
        connection.useCaches = false
        // A known size is sent as Content-Length; otherwise the body is sent in chunks.
        if (total != null) connection.setFixedLengthStreamingMode(total)
        else connection.setChunkedStreamingMode(UPLOAD_CHUNK_SIZE)
        connection.setRequestProperty("Content-Type", frame.contentType)
        headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }

        val status = try {
            connection.outputStream.use { output ->
                var sent = 0L
                progress.report(0, total)
                fun send(bytes: ByteArray, length: Int = bytes.size) {
                    output.write(bytes, 0, length)
                    sent += length
                    progress.report(sent, total)
                }
                send(frame.prefix)
                val buffer = ByteArray(UPLOAD_CHUNK_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.input.read(buffer)
                    if (read < 0) break
                    send(buffer, read)
                }
                send(frame.suffix)
            }
            connection.responseCode
        } catch (e: IOException) {
            throw e.toUploadException(connection)
        }

        if (status !in 200..299) throw KUploadFileHttpException(status, connection.readBody(status))
        return KUploadResponse(status, connection.readBody(status))
    } finally {
        connection.disconnect()
    }
}

private fun HttpURLConnection.readBody(status: Int): String = try {
    (if (status in 200..299) inputStream else errorStream)?.use { it.readBytes().decodeToString() } ?: ""
} catch (_: IOException) {
    ""
}

private fun IOException.toUploadException(connection: HttpURLConnection): KUploadFileException =
    when (this) {
        is ConnectException, is UnknownHostException, is NoRouteToHostException, is SocketTimeoutException ->
            KUploadFileNoInternetException(this)

        // A 401 cannot be retried while streaming, but it is still the server's answer.
        is HttpRetryException -> KUploadFileHttpException(responseCode())

        else -> {
            // The server may have answered before taking the whole body (for example 413 Too Large).
            val status = runCatching { connection.responseCode }.getOrDefault(-1)
            if (status > 0 && status !in 200..299) KUploadFileHttpException(status, connection.readBody(status))
            else KUploadFileException("Upload failed: $message", this)
        }
    }
