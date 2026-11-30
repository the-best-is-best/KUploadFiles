package io.github.kuploadfile

import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.internal.UploadSource

/**
 * Uploads the file at [filePath] to [url], streaming it from disk so large files are never loaded
 * into memory. Everything else works like [uploadFile] with bytes.
 *
 * - Android: a file path, or a `content://` URI (for example from the photo picker or
 *   `ACTION_OPEN_DOCUMENT`) given as a string.
 * - iOS: a file path or a `file://` URL.
 * - Desktop: a file path.
 * - Web: not available, because pages cannot read paths; from JavaScript use `uploadFile(url, file)`.
 *
 * @param fileName the name the server sees; null takes it from the path (or the URI's display name).
 * @param id identifies this upload in [KUploadEvents]; null generates one.
 */
suspend fun uploadFileFromPath(
    url: String,
    filePath: String,
    fileName: String? = null,
    configuration: KUploadFileConfiguration = KUploadFileConfiguration(),
    headers: Map<String, String> = emptyMap(),
    onProgress: ((KUploadProgress) -> Unit)? = null,
    id: String? = null,
): Result<KUploadResponse> =
    upload(url, UploadSource.FilePath(filePath, fileName), configuration, headers, onProgress, id)
