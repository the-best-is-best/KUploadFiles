package io.github.kuploadfile

import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.internal.ProgressReporter
import io.github.kuploadfile.internal.UploadSource
import io.github.kuploadfile.internal.withProgress
import kotlinx.coroutines.CancellationException

/**
 * Uploads [bytes] to [url] as [fileName] with a single request.
 *
 * By default the request is a `POST` with a `multipart/form-data` body whose file field is called
 * `file`, like an HTML form; [configuration] changes the method, the field name, adds form fields
 * or sends the bytes as the whole (raw) body.
 *
 * On failure the [Result] holds a [KUploadFileException]:
 * [KUploadFileHttpException] with the status code (for example 404) or
 * [KUploadFileNoInternetException] when the server could not be reached.
 *
 * @param headers extra request headers, for example `Authorization`.
 * @param onProgress called while the body is sent, on the caller's coroutine (so it can update
 *   the UI directly). The last update is always 100% when the upload succeeds.
 * @return the server's answer: its status code and body.
 */
suspend fun uploadFile(
    url: String,
    bytes: ByteArray,
    fileName: String,
    configuration: KUploadFileConfiguration = KUploadFileConfiguration(),
    headers: Map<String, String> = emptyMap(),
    onProgress: ((KUploadProgress) -> Unit)? = null,
): Result<KUploadResponse> =
    upload(url, UploadSource.Bytes(bytes, fileName), configuration, headers, onProgress)

/** Runs the upload and turns every failure into a [Result.failure]; used by every public entry point. */
internal suspend fun upload(
    url: String,
    source: UploadSource,
    configuration: KUploadFileConfiguration,
    headers: Map<String, String>,
    onProgress: ((KUploadProgress) -> Unit)?,
): Result<KUploadResponse> = try {
    Result.success(
        withProgress(onProgress) { progress ->
            platformUploadFile(url, source, configuration, headers, progress)
        }
    )
} catch (e: CancellationException) {
    throw e
} catch (e: KUploadFileException) {
    Result.failure(e)
} catch (e: Throwable) {
    Result.failure(KUploadFileException(e.message ?: e.toString(), e))
}

/** Sends the request; returns the 2xx answer and throws a [KUploadFileException] otherwise. */
internal expect suspend fun platformUploadFile(
    url: String,
    source: UploadSource,
    configuration: KUploadFileConfiguration,
    headers: Map<String, String>,
    progress: ProgressReporter,
): KUploadResponse
