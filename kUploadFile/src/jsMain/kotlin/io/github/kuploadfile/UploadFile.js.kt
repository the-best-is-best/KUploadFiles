package io.github.kuploadfile

import io.github.kuploadfile.configuration.KUploadBody
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.internal.BrowserFile
import io.github.kuploadfile.internal.ProgressReporter
import io.github.kuploadfile.internal.UploadSource
import io.github.kuploadfile.internal.mimeTypeOf
import io.github.kuploadfile.internal.sendWithXhr
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.xhr.FormData

/**
 * `fetch` cannot report upload progress, so the upload uses `XMLHttpRequest` and its
 * `upload.onprogress`. Multipart bodies are built by the browser with `FormData`.
 */
internal actual suspend fun platformUploadFile(
    url: String,
    source: UploadSource,
    configuration: KUploadFileConfiguration,
    headers: Map<String, String>,
    progress: ProgressReporter,
): KUploadResponse {
    val (blob, fileName) = when (source) {
        is UploadSource.Bytes -> {
            val type = configuration.mimeType ?: mimeTypeOf(source.fileName)
            Blob(arrayOf(source.bytes), BlobPropertyBag(type = type)) to source.fileName
        }

        is BrowserFile -> source.blob to source.fileName

        is UploadSource.FilePath -> throw KUploadFileException(
            "Web pages cannot read file paths: upload the bytes, or from JavaScript call uploadFile(url, file)"
        )

        else -> throw KUploadFileException("Unsupported upload source")
    }

    val requestHeaders = LinkedHashMap<String, String>()
    val body: dynamic = when (val type = configuration.body) {
        // The browser writes the multipart body and its Content-Type (with the boundary) itself.
        is KUploadBody.Multipart -> FormData().apply {
            type.formFields.forEach { (name, value) -> append(name, value) }
            append(type.fieldName, blob, fileName)
        }

        KUploadBody.Raw -> {
            requestHeaders["Content-Type"] = configuration.mimeType
                ?: blob.type.ifEmpty { mimeTypeOf(fileName) }
            blob
        }
    }
    requestHeaders.putAll(headers)

    return sendWithXhr(url, configuration.method.name, requestHeaders, body, progress)
}
