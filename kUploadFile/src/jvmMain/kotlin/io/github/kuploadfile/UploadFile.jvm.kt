package io.github.kuploadfile

import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.internal.OpenedSource
import io.github.kuploadfile.internal.ProgressReporter
import io.github.kuploadfile.internal.UploadSource
import io.github.kuploadfile.internal.uploadWithUrlConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal actual suspend fun platformUploadFile(
    url: String,
    source: UploadSource,
    configuration: KUploadFileConfiguration,
    headers: Map<String, String>,
    progress: ProgressReporter,
): KUploadResponse = withContext(Dispatchers.IO) {
    val opened = when (source) {
        is UploadSource.Bytes ->
            OpenedSource(source.bytes.inputStream(), source.bytes.size.toLong(), source.fileName)

        is UploadSource.FilePath -> {
            val file = File(source.path)
            if (!file.isFile) throw KUploadFileException("File not found: ${source.path}")
            OpenedSource(file.inputStream(), file.length(), source.fileName ?: file.name)
        }

        else -> throw KUploadFileException("Unsupported upload source")
    }
    opened.input.use { uploadWithUrlConnection(url, opened, configuration, headers, progress) }
}
