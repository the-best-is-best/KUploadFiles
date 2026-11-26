package io.github.kuploadfile.internal

import android.net.Uri
import android.provider.OpenableColumns
import io.github.kuploadfile.AndroidKUploadFile
import io.github.kuploadfile.KUploadFileException

/**
 * Opens a `content://` URI (photo picker, `ACTION_OPEN_DOCUMENT`, a FileProvider…) for upload,
 * with its size and display name when the provider tells them.
 */
internal fun openContentUri(uriString: String, fileName: String?): OpenedSource {
    val resolver = AndroidKUploadFile.appContext.contentResolver
    val uri = Uri.parse(uriString)

    var displayName: String? = null
    var size: Long? = null
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameColumn >= 0 && !cursor.isNull(nameColumn)) displayName = cursor.getString(nameColumn)
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn).takeIf { it >= 0 }
            }
        }

    val input = resolver.openInputStream(uri)
        ?: throw KUploadFileException("Could not open $uriString")
    return OpenedSource(input, size, fileName ?: displayName ?: fileNameOf(uri.path ?: "file"))
}
