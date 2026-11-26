package io.github.kuploadfile

/**
 * The server's answer to a successful (2xx) upload.
 *
 * @property statusCode for example 200 or 201.
 * @property body the response body as text (UTF-8), for example the JSON the server sends back.
 */
data class KUploadResponse(
    val statusCode: Int,
    val body: String,
)
