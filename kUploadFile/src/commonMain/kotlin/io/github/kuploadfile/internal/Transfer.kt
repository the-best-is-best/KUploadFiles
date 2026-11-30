package io.github.kuploadfile.internal

import io.github.kuploadfile.KUploadEvent
import io.github.kuploadfile.KUploadEvents
import io.github.kuploadfile.KUploadFileException
import io.github.kuploadfile.KUploadProgress
import io.github.kuploadfile.KUploadResponse
import kotlinx.coroutines.CancellationException
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Runs one upload: reports progress to the call's own `onProgress` and to the global
 * [KUploadEvents], and turns the outcome into a [Result] (every failure a [KUploadFileException]).
 */
@OptIn(ExperimentalUuidApi::class)
internal suspend fun runTransfer(
    id: String?,
    url: String,
    fileName: String,
    onProgress: ((KUploadProgress) -> Unit)?,
    block: suspend (ProgressReporter) -> KUploadResponse,
): Result<KUploadResponse> {
    val transferId = id ?: Uuid.random().toString()
    val events = KUploadEvents.hasListeners
    if (events) KUploadEvents.emit(KUploadEvent.Started(transferId, fileName, url))

    val reportTo: ((KUploadProgress) -> Unit)? = when {
        !events -> onProgress
        else -> { progress ->
            onProgress?.invoke(progress)
            KUploadEvents.emit(KUploadEvent.Progress(transferId, fileName, url, progress))
        }
    }

    return try {
        val response = withProgress(reportTo, block)
        if (events) KUploadEvents.emit(KUploadEvent.Succeeded(transferId, fileName, url, response))
        Result.success(response)
    } catch (e: CancellationException) {
        if (events) KUploadEvents.emit(KUploadEvent.Failed(transferId, fileName, url, e))
        throw e
    } catch (e: Throwable) {
        val error = e as? KUploadFileException ?: KUploadFileException(e.message ?: e.toString(), e)
        if (events) KUploadEvents.emit(KUploadEvent.Failed(transferId, fileName, url, error))
        Result.failure(error)
    }
}
