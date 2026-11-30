package io.github.kuploadfile

import io.github.kuploadfile.configuration.KUploadBody
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.configuration.KUploadMethod
import io.github.kuploadfile.internal.UploadSource
import io.github.kuploadfile.internal.toByteArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSThread
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/*
 * The library's API for Swift (SwiftUI / UIKit), in the kUploadFileKit framework:
 *
 *   import kUploadFileKit
 *
 *   let options = IosUploadOptions()
 *   options.headers = ["Authorization": "Bearer …"]
 *   let result = try await KUploadFileIos.shared.uploadData(
 *       url: url, data: data, fileName: "photo.jpg", options: options,
 *       onProgress: { progress in percent = Int(progress.percent) })
 *   if let success = result as? IosUploadResult.Success { print(success.body) }
 *
 * Kotlin's Result and default arguments do not reach Swift, so this API returns an IosUploadResult
 * (never throws, except when the Swift Task is cancelled) and takes its options as an object.
 */

/** Uploads from Swift; `suspend` functions are `async` in Swift. Call them from the main actor. */
object KUploadFileIos {
    /**
     * Uploads [data] (Swift `Data`) as [fileName].
     *
     * @param onProgress called on the main thread while the body is sent.
     */
    suspend fun uploadData(
        url: String,
        data: NSData,
        fileName: String,
        options: IosUploadOptions,
        onProgress: ((IosUploadProgress) -> Unit)?,
    ): IosUploadResult = send(url, UploadSource.Bytes(data.toByteArray(), fileName), options, onProgress)

    /**
     * Uploads the file at [path] (a path or a `file://` URL), streaming it from disk.
     *
     * @param fileName the name the server sees; null takes it from the path.
     * @param onProgress called on the main thread while the body is sent.
     */
    suspend fun uploadFile(
        url: String,
        path: String,
        fileName: String?,
        options: IosUploadOptions,
        onProgress: ((IosUploadProgress) -> Unit)?,
    ): IosUploadResult = send(url, UploadSource.FilePath(path, fileName), options, onProgress)

    private suspend fun send(
        url: String,
        source: UploadSource,
        options: IosUploadOptions,
        onProgress: ((IosUploadProgress) -> Unit)?,
    ): IosUploadResult = withContext(Dispatchers.Main) {
        // Runs on the main thread, so onProgress is delivered there and SwiftUI can use it directly.
        val configuration = try {
            options.toConfiguration()
        } catch (e: KUploadFileException) {
            return@withContext IosUploadResult.Failed(e.message ?: "Invalid options")
        }
        upload(
            url,
            source,
            configuration,
            options.headers,
            onProgress?.let { callback -> { progress: KUploadProgress -> callback(progress.toIos()) } },
            options.id,
        ).toIos()
    }

    /**
     * Listens to every upload in the app, also the ones shared Kotlin code started (see
     * [KUploadEvents]). [listener] is called on the main thread. Keep the returned registration and
     * call `remove()` when the screen goes away.
     *
     * ```swift
     * let registration = KUploadFileIos.shared.addListener { event in
     *     switch event {
     *     case let p as IosUploadEvent.Progress: self.percent[p.id] = Int(p.progress.percent)
     *     case let f as IosUploadEvent.Finished: self.result[f.id] = f.result
     *     default: break
     *     }
     * }
     * ```
     */
    fun addListener(listener: (IosUploadEvent) -> Unit): KUploadListenerRegistration =
        KUploadEvents.addListener { event ->
            val iosEvent = event.toIos()
            if (NSThread.isMainThread) listener(iosEvent)
            else dispatch_async(dispatch_get_main_queue()) { listener(iosEvent) }
        }
}

/** An event of [KUploadFileIos.addListener]; check it with `as?` / `is` in Swift. */
sealed class IosUploadEvent {
    abstract val id: String
    abstract val fileName: String
    abstract val url: String

    class Started internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
    ) : IosUploadEvent()

    class Progress internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
        val progress: IosUploadProgress,
    ) : IosUploadEvent()

    class Finished internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
        val result: IosUploadResult,
    ) : IosUploadEvent()
}

private fun KUploadEvent.toIos(): IosUploadEvent = when (this) {
    is KUploadEvent.Started -> IosUploadEvent.Started(id, fileName, url)
    is KUploadEvent.Progress -> IosUploadEvent.Progress(id, fileName, url, progress.toIos())
    is KUploadEvent.Succeeded ->
        IosUploadEvent.Finished(id, fileName, url, IosUploadResult.Success(response.statusCode, response.body))
    is KUploadEvent.Failed -> IosUploadEvent.Finished(id, fileName, url, error.toIos())
}

/**
 * Options of [KUploadFileIos]. Create one with `IosUploadOptions()` and change only what you need.
 *
 * @property method `"POST"` (default) or `"PUT"`.
 * @property raw true sends the file as the whole body; by default it is a `multipart/form-data` form.
 * @property fieldName the form's file field, default `"file"`.
 * @property formFields extra form fields, for example `["userId": "42"]`.
 * @property headers extra request headers, for example `["Authorization": "Bearer …"]`.
 * @property mimeType the file's type; null guesses it from the file name.
 * @property id identifies this upload in [KUploadFileIos.addListener] events; null generates one.
 */
class IosUploadOptions {
    var id: String? = null
    var method: String = "POST"
    var raw: Boolean = false
    var fieldName: String = "file"
    var formFields: Map<String, String> = emptyMap()
    var headers: Map<String, String> = emptyMap()
    var mimeType: String? = null

    internal fun toConfiguration(): KUploadFileConfiguration {
        val uploadMethod = KUploadMethod.entries.firstOrNull { it.name.equals(method, ignoreCase = true) }
            ?: throw KUploadFileException("Unsupported method \"$method\": use POST or PUT")
        val body = if (raw) KUploadBody.Raw else KUploadBody.Multipart(fieldName, formFields)
        return KUploadFileConfiguration(uploadMethod, body, mimeType)
    }
}

/**
 * Progress of an upload, with plain values for Swift.
 *
 * @property totalBytes -1 while the size is unknown.
 * @property percent 0 to 100, or -1 while the size is unknown.
 * @property fraction 0.0 to 1.0, or -1 while the size is unknown (for `ProgressView(value:)`).
 */
class IosUploadProgress internal constructor(
    val bytesSent: Long,
    val totalBytes: Long,
    val percent: Int,
    val fraction: Double,
)

/** Outcome of an upload; check it with `as?` or `is` in Swift. */
sealed class IosUploadResult {
    /** The server answered 2xx; [body] is its response text (for example JSON). */
    class Success internal constructor(val statusCode: Int, val body: String) : IosUploadResult()

    /** The server answered with [statusCode], for example 404 or 413; [body] is its response text. */
    class HttpError internal constructor(val statusCode: Int, val body: String) : IosUploadResult()

    /** The server could not be reached. */
    class NoInternet internal constructor() : IosUploadResult()

    /** Anything else (file not found, bad URL…); [message] says what. */
    class Failed internal constructor(val message: String) : IosUploadResult()
}

private fun KUploadProgress.toIos() = IosUploadProgress(
    bytesSent = bytesSent,
    totalBytes = totalBytes ?: -1,
    percent = percent ?: -1,
    fraction = fraction?.toDouble() ?: -1.0,
)

private fun Result<KUploadResponse>.toIos(): IosUploadResult = fold(
    onSuccess = { response -> IosUploadResult.Success(response.statusCode, response.body) },
    onFailure = { error -> error.toIos() },
)

private fun Throwable.toIos(): IosUploadResult = when (this) {
    is KUploadFileHttpException -> IosUploadResult.HttpError(statusCode, body)
    is KUploadFileNoInternetException -> IosUploadResult.NoInternet()
    else -> IosUploadResult.Failed(message ?: toString())
}
