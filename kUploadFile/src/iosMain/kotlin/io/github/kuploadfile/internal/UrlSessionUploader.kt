package io.github.kuploadfile.internal

import io.github.kuploadfile.KUploadFileException
import io.github.kuploadfile.KUploadFileHttpException
import io.github.kuploadfile.KUploadFileNoInternetException
import io.github.kuploadfile.KUploadResponse
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorCannotConnectToHost
import platform.Foundation.NSURLErrorCannotFindHost
import platform.Foundation.NSURLErrorDNSLookupFailed
import platform.Foundation.NSURLErrorDataNotAllowed
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLErrorInternationalRoamingOff
import platform.Foundation.NSURLErrorNetworkConnectionLost
import platform.Foundation.NSURLErrorNotConnectedToInternet
import platform.Foundation.NSURLErrorTimedOut
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.Foundation.uploadTaskWithRequest

/** The whole request body: in memory, or a file on disk. */
internal sealed interface UrlSessionBody {
    class Data(val data: NSData) : UrlSessionBody
    class File(val url: NSURL) : UrlSessionBody
}

/**
 * Sends [body] with one `NSURLSession` upload task and returns the 2xx answer. The task's
 * `countOfBytesSent` / `countOfBytesExpectedToSend` are passed to [progress] a few times a second.
 */
@OptIn(ExperimentalForeignApi::class)
internal suspend fun uploadWithUrlSession(
    url: String,
    body: UrlSessionBody,
    contentType: String,
    configuration: KUploadFileConfiguration,
    headers: Map<String, String>,
    progress: ProgressReporter,
): KUploadResponse {
    val nsUrl = NSURL.URLWithString(url) ?: throw KUploadFileException("Invalid URL: $url")
    val request = NSMutableURLRequest.requestWithURL(nsUrl).apply {
        setHTTPMethod(configuration.method.name)
        setValue(contentType, forHTTPHeaderField = "Content-Type")
        headers.forEach { (key, value) -> setValue(value, forHTTPHeaderField = key) }
    }

    val outcome = CompletableDeferred<Result<KUploadResponse>>()
    val onComplete = { data: NSData?, response: NSURLResponse?, error: NSError? ->
        outcome.complete(
            if (error != null) {
                Result.failure(error.toUploadException())
            } else {
                val status = (response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
                val text = data?.toUtf8String() ?: ""
                if (status in 200..299) Result.success(KUploadResponse(status, text))
                else Result.failure(KUploadFileHttpException(status, text))
            }
        )
        Unit
    }
    val session = NSURLSession.sharedSession
    val task = when (body) {
        is UrlSessionBody.Data -> session.uploadTaskWithRequest(request, fromData = body.data, completionHandler = onComplete)
        is UrlSessionBody.File -> session.uploadTaskWithRequest(request, fromFile = body.url, completionHandler = onComplete)
    }
    task.resume()

    return try {
        coroutineScope {
            // A task with a completion handler has no progress callback, so it is asked a few times a second.
            val poller = launch {
                while (isActive) {
                    task.reportProgress(progress)
                    delay(PROGRESS_POLL_MILLIS)
                }
            }
            val response = try {
                outcome.await().getOrThrow()
            } finally {
                poller.cancel()
            }
            task.reportProgress(progress)
            response
        }
    } catch (e: CancellationException) {
        task.cancel()
        throw e
    }
}

private const val PROGRESS_POLL_MILLIS = 250L

/** The expected size is NSURLSessionTransferSizeUnknown (-1) when it is not known. */
private fun NSURLSessionTask.reportProgress(progress: ProgressReporter) {
    progress.report(countOfBytesSent.coerceAtLeast(0), countOfBytesExpectedToSend.takeIf { it > 0 })
}

@OptIn(BetaInteropApi::class)
private fun NSData.toUtf8String(): String =
    NSString.create(data = this, encoding = NSUTF8StringEncoding)?.toString() ?: ""

private fun NSError.toUploadException(): KUploadFileException {
    val offline = domain == NSURLErrorDomain && code in setOf(
        NSURLErrorNotConnectedToInternet,
        NSURLErrorNetworkConnectionLost,
        NSURLErrorCannotFindHost,
        NSURLErrorCannotConnectToHost,
        NSURLErrorDNSLookupFailed,
        NSURLErrorTimedOut,
        NSURLErrorDataNotAllowed,
        NSURLErrorInternationalRoamingOff,
    )
    return when {
        offline -> KUploadFileNoInternetException(Exception(localizedDescription))
        domain == NSURLErrorDomain && code == NSURLErrorCancelled -> KUploadFileException("Upload cancelled")
        else -> KUploadFileException(localizedDescription)
    }
}
