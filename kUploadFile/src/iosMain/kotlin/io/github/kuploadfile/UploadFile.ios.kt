package io.github.kuploadfile

import io.github.kuploadfile.configuration.KUploadBody
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.internal.ProgressReporter
import io.github.kuploadfile.internal.UploadSource
import io.github.kuploadfile.internal.UrlSessionBody
import io.github.kuploadfile.internal.bodyFrame
import io.github.kuploadfile.internal.fileNameOf
import io.github.kuploadfile.internal.localPath
import io.github.kuploadfile.internal.toNSData
import io.github.kuploadfile.internal.uploadWithUrlSession
import io.github.kuploadfile.internal.writeBodyFile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL

/**
 * One `NSURLSession` upload task. Bytes are sent from memory; a file is sent from disk (for
 * multipart, a temporary file with the form around the file is written first, then removed).
 */
@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun platformUploadFile(
    url: String,
    source: UploadSource,
    configuration: KUploadFileConfiguration,
    headers: Map<String, String>,
    progress: ProgressReporter,
): KUploadResponse = withContext(Dispatchers.Default) {
    when (source) {
        is UploadSource.Bytes -> {
            val frame = bodyFrame(source.fileName, configuration)
            val body = frame.prefix + source.bytes + frame.suffix
            uploadWithUrlSession(url, UrlSessionBody.Data(body.toNSData()), frame.contentType, configuration, headers, progress)
        }

        is UploadSource.FilePath -> {
            val path = localPath(source.path)
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) {
                throw KUploadFileException("File not found: ${source.path}")
            }
            val frame = bodyFrame(source.fileName ?: fileNameOf(path), configuration)
            if (configuration.body is KUploadBody.Raw) {
                val file = UrlSessionBody.File(NSURL.fileURLWithPath(path))
                uploadWithUrlSession(url, file, frame.contentType, configuration, headers, progress)
            } else {
                val bodyFile = writeBodyFile(frame, path)
                try {
                    uploadWithUrlSession(url, UrlSessionBody.File(bodyFile), frame.contentType, configuration, headers, progress)
                } finally {
                    NSFileManager.defaultManager.removeItemAtURL(bodyFile, null)
                }
            }
        }

        else -> throw KUploadFileException("Unsupported upload source")
    }
}
