package io.github.kuploadfile.internal

/** What is uploaded. Open (not sealed) so the JS target can add the browser's `Blob`/`File`. */
internal abstract class UploadSource {
    /** The name shown in events (the platform may still refine it, for example from a content URI). */
    abstract val displayName: String

    /** Bytes already in memory. */
    class Bytes(val bytes: ByteArray, val fileName: String) : UploadSource() {
        override val displayName get() = fileName
    }

    /** A file on disk (or an Android `content://` URI); [fileName] null means "from the path". */
    class FilePath(val path: String, val fileName: String?) : UploadSource() {
        override val displayName get() = fileName ?: fileNameOf(path)
    }
}
