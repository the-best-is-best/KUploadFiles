package io.github.kuploadfile

/**
 * How far an [uploadFile] has got.
 *
 * ```kotlin
 * uploadFile(url, bytes, "photo.jpg", onProgress = { progress ->
 *     percentText = progress.percent?.let { "$it%" } ?: "Uploading…"
 * })
 * ```
 *
 * @property bytesSent bytes of the request body sent so far.
 * @property totalBytes the full body size, or null when it is not known (an Android `content://`
 *   URI that does not tell its size); then show an indeterminate loader instead of a percentage.
 */
data class KUploadProgress(
    val bytesSent: Long,
    val totalBytes: Long?,
) {
    /** 0.0 to 1.0, for a progress bar; null when [totalBytes] is unknown. */
    val fraction: Float?
        get() = totalBytes?.takeIf { it > 0 }?.let { (bytesSent.toFloat() / it).coerceIn(0f, 1f) }

    /** 0 to 100; null when [totalBytes] is unknown. */
    val percent: Int?
        get() = fraction?.let { (it * 100).toInt() }
}
