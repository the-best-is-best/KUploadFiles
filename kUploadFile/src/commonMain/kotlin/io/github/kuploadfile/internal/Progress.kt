package io.github.kuploadfile.internal

import io.github.kuploadfile.KUploadProgress
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * What the platform code calls as bytes are sent. Safe to call from any thread and as often as
 * wanted: only the latest value is passed on.
 */
internal fun interface ProgressReporter {
    fun report(bytesSent: Long, totalBytes: Long?)

    companion object {
        val None = ProgressReporter { _, _ -> }
    }
}

/**
 * Runs [block] and passes the progress it reports to [onProgress] on the caller's coroutine
 * (for example the main thread), so the UI can be updated directly. Fast updates are merged, and
 * once [block] succeeds the last update is always delivered as complete (100% when the size is known).
 */
internal suspend fun <T> withProgress(
    onProgress: ((KUploadProgress) -> Unit)?,
    block: suspend (ProgressReporter) -> T,
): T {
    if (onProgress == null) return block(ProgressReporter.None)

    val latest = MutableStateFlow<KUploadProgress?>(null)
    var delivered: KUploadProgress? = null
    fun deliver(progress: KUploadProgress?) {
        if (progress != null && progress != delivered) {
            delivered = progress
            onProgress(progress)
        }
    }

    return coroutineScope {
        // Launched in the caller's context, so onProgress runs where the caller runs.
        val forwarder = launch { latest.collect(::deliver) }
        val result = try {
            block { bytesSent, totalBytes ->
                latest.value = KUploadProgress(bytesSent, totalBytes)
            }
        } finally {
            forwarder.cancelAndJoin()
        }
        // The server answered 2xx, so the whole body arrived even if the last event was skipped.
        deliver(latest.value?.let { last -> last.totalBytes?.let { KUploadProgress(it, it) } ?: last })
        result
    }
}

/** Size of each write while sending, so progress moves smoothly. */
internal const val UPLOAD_CHUNK_SIZE = 64 * 1024
