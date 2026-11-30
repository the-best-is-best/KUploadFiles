@file:OptIn(ExperimentalJsExport::class)

package io.github.kuploadfile

import io.github.kuploadfile.configuration.KUploadBody
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.configuration.KUploadMethod
import io.github.kuploadfile.internal.BrowserFile
import io.github.kuploadfile.internal.UploadSource
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.promise
import kotlinx.js.JsPlainObject
import org.khronos.webgl.Int8Array
import org.khronos.webgl.Uint8Array
import org.w3c.files.Blob
import kotlin.js.Promise

/*
 * The library's API for JavaScript / TypeScript (React etc.), generated into kuploadfile.d.mts:
 *
 *   import { uploadFile, UploadResult } from 'kuploadfile'
 *
 *   // file: a File from <input type="file">, or any Blob
 *   const result = await uploadFile('/api/upload', file, { onProgress: (p) => setPercent(p.percent) })
 *   if (result instanceof UploadResult.Success) console.log(result.body)
 *   else if (result instanceof UploadResult.HttpError && result.statusCode === 413) showTooLarge()
 *
 * Every call resolves (never rejects) with an UploadResult, so success and errors are handled in one place.
 */

private val scope = MainScope()

/**
 * Options of the upload functions; a plain object in TypeScript, every field optional.
 *
 * - `method`: `"POST"` (default) or `"PUT"`.
 * - `raw`: true sends the file as the whole body; by default it is a `multipart/form-data` form.
 * - `fieldName`: the form's file field, default `"file"`.
 * - `formFields`: extra form fields, for example `{ userId: '42' }`.
 * - `headers`: extra request headers, for example `{ Authorization: 'Bearer …' }`.
 * - `mimeType`: the file's type; by default the File's own type or a guess from the name.
 * - `fileName`: the name the server sees (`uploadFile` only; by default the File's name).
 * - `onProgress`: called while the body is sent.
 * - `id`: identifies this call in [addUploadListenerForJs] events (generated when left out).
 */
@JsExport
@JsPlainObject
external interface UploadOptions {
    val id: String?
    val method: String?
    val raw: Boolean?
    val fieldName: String?

    /** A plain object of field names to values, for example `{ userId: '42' }`. */
    val formFields: dynamic

    /** A plain object of header names to values, for example `{ Authorization: 'Bearer …' }`. */
    val headers: dynamic
    val mimeType: String?
    val fileName: String?
    val onProgress: ((UploadProgress) -> Unit)?
}

/** Uploads [file] (a `File` from `<input type="file">` or any `Blob`) without reading it into memory. */
@JsExport
@JsName("uploadFile")
fun uploadFileForJs(url: String, file: Blob, options: UploadOptions? = null): Promise<UploadResult> {
    val name = options?.fileName ?: file.asDynamic().name as? String ?: "file"
    return send(url, BrowserFile(file, name), options)
}

/** Uploads [bytes] as [fileName]. */
@JsExport
@JsName("uploadBytes")
fun uploadBytesForJs(
    url: String,
    bytes: Uint8Array,
    fileName: String,
    options: UploadOptions? = null,
): Promise<UploadResult> {
    // Kotlin's ByteArray is an Int8Array: same memory, no copy.
    val byteArray = Int8Array(bytes.buffer, bytes.byteOffset, bytes.length).unsafeCast<ByteArray>()
    return send(url, UploadSource.Bytes(byteArray, fileName), options)
}

/** Uploads [text] (UTF-8) as [fileName]. */
@JsExport
@JsName("uploadText")
fun uploadTextForJs(
    url: String,
    text: String,
    fileName: String,
    options: UploadOptions? = null,
): Promise<UploadResult> = send(url, UploadSource.Bytes(text.encodeToByteArray(), fileName), options)

private fun send(url: String, source: UploadSource, options: UploadOptions?): Promise<UploadResult> =
    scope.promise {
        val configuration = try {
            options.toConfiguration()
        } catch (e: KUploadFileException) {
            return@promise UploadResult.Failed(e.message ?: "Invalid options")
        }
        upload(
            url,
            source,
            configuration,
            plainObjectToMap(options?.headers),
            options?.onProgress?.toKotlin(),
            options?.id,
        ).toJs()
    }

/**
 * Listens to every upload in the app, also the ones shared Kotlin code started (see [KUploadEvents]).
 * Returns a function that removes the listener, so it fits `useEffect` directly:
 *
 * ```ts
 * useEffect(() => addUploadListener((event) => {
 *   if (event instanceof UploadEvent.Progress) setPercent(event.progress.percent)
 *   else if (event instanceof UploadEvent.Finished) setResult(event.result)
 * }), [])
 * ```
 */
@JsExport
@JsName("addUploadListener")
fun addUploadListenerForJs(listener: (UploadEvent) -> Unit): () -> Unit {
    val registration = KUploadEvents.addListener { event -> listener(event.toJs()) }
    return { registration.remove() }
}

/** An event of [addUploadListenerForJs]; check it with `instanceof`. */
@JsExport
sealed class UploadEvent {
    abstract val id: String
    abstract val fileName: String
    abstract val url: String

    class Started internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
    ) : UploadEvent()

    class Progress internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
        val progress: UploadProgress,
    ) : UploadEvent()

    class Finished internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
        val result: UploadResult,
    ) : UploadEvent()
}

private fun KUploadEvent.toJs(): UploadEvent = when (this) {
    is KUploadEvent.Started -> UploadEvent.Started(id, fileName, url)
    is KUploadEvent.Progress -> UploadEvent.Progress(id, fileName, url, progress.toJs())
    is KUploadEvent.Succeeded ->
        UploadEvent.Finished(id, fileName, url, UploadResult.Success(response.statusCode, response.body))
    is KUploadEvent.Failed -> UploadEvent.Finished(id, fileName, url, error.toJs())
}

private fun UploadOptions?.toConfiguration(): KUploadFileConfiguration {
    val method = this?.method?.let { name ->
        KUploadMethod.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: throw KUploadFileException("Unsupported method \"$name\": use POST or PUT")
    } ?: KUploadMethod.POST
    val body = if (this?.raw == true) KUploadBody.Raw
    else KUploadBody.Multipart(
        fieldName = this?.fieldName ?: "file",
        formFields = plainObjectToMap(this?.formFields),
    )
    return KUploadFileConfiguration(method = method, body = body, mimeType = this?.mimeType)
}

private fun plainObjectToMap(value: dynamic): Map<String, String> =
    if (value == null || value == undefined) emptyMap()
    else js("Object.keys")(value).unsafeCast<Array<String>>()
        .associateWith { key -> value[key].toString() }

/**
 * Progress of an upload, with plain `number`s for TypeScript.
 * [totalBytes] and [percent] are null while the size is unknown.
 */
@JsExport
class UploadProgress internal constructor(
    val bytesSent: Double,
    val totalBytes: Double?,
    val percent: Int?,
)

/** Outcome of a call; check it with `instanceof`. */
@JsExport
sealed class UploadResult {
    /** The server answered 2xx; [body] is its response text (for example JSON). */
    class Success internal constructor(val statusCode: Int, val body: String) : UploadResult()

    /** The server answered with [statusCode], for example 404 or 413; [body] is its response text. */
    class HttpError internal constructor(val statusCode: Int, val body: String) : UploadResult()

    /** The server could not be reached. */
    class NoInternet internal constructor() : UploadResult()

    /** Anything else (for example blocked by CORS); [message] says what. */
    class Failed internal constructor(val message: String) : UploadResult()
}

private fun ((UploadProgress) -> Unit).toKotlin(): (KUploadProgress) -> Unit = { progress ->
    this(progress.toJs())
}

private fun KUploadProgress.toJs() = UploadProgress(bytesSent.toDouble(), totalBytes?.toDouble(), percent)

private fun Result<KUploadResponse>.toJs(): UploadResult = fold(
    onSuccess = { response -> UploadResult.Success(response.statusCode, response.body) },
    onFailure = { error -> error.toJs() },
)

private fun Throwable.toJs(): UploadResult = when (this) {
    is KUploadFileHttpException -> UploadResult.HttpError(statusCode, body)
    is KUploadFileNoInternetException -> UploadResult.NoInternet()
    else -> UploadResult.Failed(message ?: toString())
}
