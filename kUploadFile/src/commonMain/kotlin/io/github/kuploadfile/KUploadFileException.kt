package io.github.kuploadfile

/**
 * Base class for the errors [uploadFile] returns in its [Result], so callers can tell them apart:
 *
 * ```kotlin
 * uploadFile(url, bytes, "photo.jpg").onFailure { error ->
 *     when (error) {
 *         is KUploadFileHttpException -> if (error.statusCode == 413) showTooLarge() else showServerError()
 *         is KUploadFileNoInternetException -> showNoInternet()
 *         else -> showSomethingWentWrong()
 *     }
 * }
 * ```
 */
open class KUploadFileException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * The server answered with a status code that is not 2xx, for example 404 or 500.
 *
 * @property body the response body as text, for example the server's validation message; empty
 *   when it sent none.
 */
class KUploadFileHttpException(val statusCode: Int, val body: String = "") :
    KUploadFileException("Server answered HTTP $statusCode")

/** The server could not be reached: no connection, DNS failure or a timeout. */
class KUploadFileNoInternetException(cause: Throwable? = null) :
    KUploadFileException("No internet connection", cause)
