package io.github.kuploadfile.internal

/** The MIME type for common file extensions; `application/octet-stream` for anything else. */
internal fun mimeTypeOf(fileName: String): String =
    MIME_TYPES[fileName.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"

/** The file name at the end of a path or URL (`/a/b/photo.jpg` → `photo.jpg`). */
internal fun fileNameOf(path: String): String =
    path.substringBefore('?').trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')
        .ifEmpty { "file" }

private val MIME_TYPES = mapOf(
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "png" to "image/png",
    "gif" to "image/gif",
    "webp" to "image/webp",
    "heic" to "image/heic",
    "svg" to "image/svg+xml",
    "bmp" to "image/bmp",
    "mp4" to "video/mp4",
    "mov" to "video/quicktime",
    "webm" to "video/webm",
    "mp3" to "audio/mpeg",
    "m4a" to "audio/mp4",
    "wav" to "audio/wav",
    "ogg" to "audio/ogg",
    "pdf" to "application/pdf",
    "zip" to "application/zip",
    "json" to "application/json",
    "xml" to "application/xml",
    "txt" to "text/plain",
    "csv" to "text/csv",
    "html" to "text/html",
    "doc" to "application/msword",
    "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "xls" to "application/vnd.ms-excel",
    "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "ppt" to "application/vnd.ms-powerpoint",
    "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
)
