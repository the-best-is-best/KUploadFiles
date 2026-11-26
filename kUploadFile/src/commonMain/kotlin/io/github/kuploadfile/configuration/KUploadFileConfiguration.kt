package io.github.kuploadfile.configuration

/**
 * How [io.github.kuploadfile.uploadFile] sends the file.
 *
 * ```kotlin
 * // A form upload with extra fields (the default body type):
 * KUploadFileConfiguration(body = KUploadBody.Multipart(fieldName = "avatar", formFields = mapOf("userId" to "42")))
 *
 * // The file as the whole body, for example to a pre-signed S3 URL:
 * KUploadFileConfiguration(method = KUploadMethod.PUT, body = KUploadBody.Raw)
 * ```
 *
 * @property method the HTTP method.
 * @property body multipart form (default) or the raw file as the body.
 * @property mimeType the file's content type, for example `image/jpeg`; null guesses it from the
 *   file name's extension, falling back to `application/octet-stream`.
 */
data class KUploadFileConfiguration(
    val method: KUploadMethod = KUploadMethod.POST,
    val body: KUploadBody = KUploadBody.Multipart(),
    val mimeType: String? = null,
)

/** The HTTP method of the upload request. */
enum class KUploadMethod { POST, PUT }

/** What the request body looks like. */
sealed interface KUploadBody {
    /**
     * `multipart/form-data`, like an HTML form with `<input type="file">`.
     *
     * @property fieldName the name of the file field the server reads (for example
     *   `upload.single("file")` in multer, `IFormFile file` in ASP.NET, `@RequestParam("file")` in Spring).
     * @property formFields extra text fields, sent before the file.
     */
    data class Multipart(
        val fieldName: String = "file",
        val formFields: Map<String, String> = emptyMap(),
    ) : KUploadBody

    /** The file is the whole body, with `Content-Type` set to its MIME type. */
    data object Raw : KUploadBody
}
