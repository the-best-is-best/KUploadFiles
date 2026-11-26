package io.github.kuploadfile.internal

import io.github.kuploadfile.configuration.KUploadBody
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import kotlin.random.Random

/**
 * The request body around the file: [prefix] + file content + [suffix], sent with [contentType].
 * For a raw upload both are empty; for multipart they hold the form fields and the boundaries.
 * Because their sizes are known, the whole body size is known before sending, so the platforms
 * can send `Content-Length` and report a percentage.
 */
internal class BodyFrame(
    val contentType: String,
    val prefix: ByteArray,
    val suffix: ByteArray,
) {
    fun totalLength(fileLength: Long): Long = prefix.size + fileLength + suffix.size
}

internal fun bodyFrame(
    fileName: String,
    configuration: KUploadFileConfiguration,
    boundary: String = newBoundary(),
): BodyFrame {
    val mimeType = configuration.mimeType ?: mimeTypeOf(fileName)
    return when (val body = configuration.body) {
        KUploadBody.Raw -> BodyFrame(mimeType, ByteArray(0), ByteArray(0))
        is KUploadBody.Multipart -> {
            val prefix = buildString {
                body.formFields.forEach { (name, value) ->
                    append("--$boundary\r\n")
                    append("Content-Disposition: form-data; name=\"${escape(name)}\"\r\n\r\n")
                    append(value).append("\r\n")
                }
                append("--$boundary\r\n")
                append("Content-Disposition: form-data; name=\"${escape(body.fieldName)}\"; filename=\"${escape(fileName)}\"\r\n")
                append("Content-Type: $mimeType\r\n\r\n")
            }
            BodyFrame(
                contentType = "multipart/form-data; boundary=$boundary",
                prefix = prefix.encodeToByteArray(),
                suffix = "\r\n--$boundary--\r\n".encodeToByteArray(),
            )
        }
    }
}

/** Quotes, CR and LF escaped the way browsers do in multipart names and file names. */
private fun escape(value: String) =
    value.replace("\"", "%22").replace("\r", "%0D").replace("\n", "%0A")

private fun newBoundary(): String =
    "KUploadFile" + (1..24).map { "0123456789abcdef"[Random.nextInt(16)] }.joinToString("")
