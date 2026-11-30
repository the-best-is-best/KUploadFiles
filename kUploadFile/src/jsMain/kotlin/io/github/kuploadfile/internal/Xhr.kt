package io.github.kuploadfile.internal

import io.github.kuploadfile.KUploadFileException
import io.github.kuploadfile.KUploadFileHttpException
import io.github.kuploadfile.KUploadFileNoInternetException
import io.github.kuploadfile.KUploadResponse
import kotlinx.browser.window
import kotlinx.coroutines.suspendCancellableCoroutine
import org.w3c.files.Blob
import org.w3c.xhr.XMLHttpRequest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A browser `Blob` or `File` (from `<input type="file">`), sent without reading it into memory. */
internal class BrowserFile(val blob: Blob, val fileName: String) : UploadSource() {
    override val displayName get() = fileName
}

/**
 * Sends [body] with one `XMLHttpRequest`, reporting `upload.onprogress` to [progress].
 * Resumes with the 2xx answer, or throws a [KUploadFileException].
 */
internal suspend fun sendWithXhr(
    url: String,
    method: String,
    headers: Map<String, String>,
    body: dynamic,
    progress: ProgressReporter,
): KUploadResponse = suspendCancellableCoroutine { continuation ->
    val xhr = XMLHttpRequest()
    xhr.open(method, url)
    headers.forEach { (key, value) -> xhr.setRequestHeader(key, value) }

    // Listening before send() is what makes the browser report upload progress.
    xhr.upload.onprogress = { event ->
        val total = if (event.lengthComputable) event.total.toLong() else null
        progress.report(event.loaded.toLong(), total)
    }
    xhr.onload = {
        val status = xhr.status.toInt()
        val text = xhr.responseText
        if (status in 200..299) continuation.resume(KUploadResponse(status, text))
        else continuation.resumeWithException(KUploadFileHttpException(status, text))
    }
    // onerror only fires when no answer arrived (offline, DNS, refused, CORS).
    xhr.onerror = {
        continuation.resumeWithException(
            if (!window.navigator.onLine) KUploadFileNoInternetException()
            else KUploadFileException("Could not reach the server (offline, or blocked by CORS)")
        )
    }
    xhr.ontimeout = { continuation.resumeWithException(KUploadFileNoInternetException()) }
    continuation.invokeOnCancellation { xhr.abort() }

    xhr.send(body)
}
