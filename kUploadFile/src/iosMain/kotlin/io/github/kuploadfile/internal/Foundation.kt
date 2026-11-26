package io.github.kuploadfile.internal

import io.github.kuploadfile.KUploadFileException
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.closeFile
import platform.Foundation.create
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.readDataOfLength
import platform.Foundation.writeData
import platform.posix.memcpy

/** Copies a ByteArray into NSData. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }

/** Copies NSData (Swift `Data`) into a ByteArray. */
@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toByteArray(): ByteArray {
    val result = ByteArray(length.toInt())
    if (result.isNotEmpty()) result.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
    return result
}

/** A file path from a path or a `file://` URL. */
internal fun localPath(pathOrUrl: String): String =
    if (pathOrUrl.startsWith("file://")) NSURL.URLWithString(pathOrUrl)?.path ?: pathOrUrl
    else pathOrUrl

/**
 * Writes the multipart body ([frame] around the file at [path]) to a temporary file, copying the
 * file in chunks so it is never fully in memory. The caller removes the returned file.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun writeBodyFile(frame: BodyFrame, path: String): NSURL {
    val fileManager = NSFileManager.defaultManager
    val bodyPath = NSTemporaryDirectory() + "kuploadfile-" + NSUUID().UUIDString + ".body"
    if (!fileManager.createFileAtPath(bodyPath, null, null)) {
        throw KUploadFileException("Could not create a temporary file")
    }
    val input = NSFileHandle.fileHandleForReadingAtPath(path)
        ?: throw KUploadFileException("Could not open $path")
    val output = NSFileHandle.fileHandleForWritingAtPath(bodyPath)
        ?: throw KUploadFileException("Could not open a temporary file")
    try {
        output.writeData(frame.prefix.toNSData())
        while (true) {
            val chunk = input.readDataOfLength(UPLOAD_CHUNK_SIZE.toULong())
            if (chunk.length == 0uL) break
            output.writeData(chunk)
        }
        output.writeData(frame.suffix.toNSData())
    } catch (e: Throwable) {
        fileManager.removeItemAtPath(bodyPath, null)
        throw e
    } finally {
        input.closeFile()
        output.closeFile()
    }
    return NSURL.fileURLWithPath(bodyPath)
}
