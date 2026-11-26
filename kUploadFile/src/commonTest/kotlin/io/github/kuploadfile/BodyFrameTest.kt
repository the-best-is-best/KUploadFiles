package io.github.kuploadfile

import io.github.kuploadfile.configuration.KUploadBody
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.internal.bodyFrame
import io.github.kuploadfile.internal.fileNameOf
import kotlin.test.Test
import kotlin.test.assertEquals

class BodyFrameTest {
    @Test
    fun rawBodyIsJustTheFile() {
        val frame = bodyFrame("photo.JPG", KUploadFileConfiguration(body = KUploadBody.Raw))
        assertEquals("image/jpeg", frame.contentType)
        assertEquals(10L, frame.totalLength(10))
    }

    @Test
    fun multipartBodyHasFieldsThenFile() {
        val frame = bodyFrame(
            "a\"b.txt",
            KUploadFileConfiguration(body = KUploadBody.Multipart("doc", mapOf("id" to "1"))),
            boundary = "XYZ",
        )
        assertEquals("multipart/form-data; boundary=XYZ", frame.contentType)
        assertEquals(
            "--XYZ\r\nContent-Disposition: form-data; name=\"id\"\r\n\r\n1\r\n" +
                "--XYZ\r\nContent-Disposition: form-data; name=\"doc\"; filename=\"a%22b.txt\"\r\n" +
                "Content-Type: text/plain\r\n\r\n",
            frame.prefix.decodeToString(),
        )
        assertEquals("\r\n--XYZ--\r\n", frame.suffix.decodeToString())
    }

    @Test
    fun mimeTypeCanBeGiven() {
        val frame = bodyFrame("data", KUploadFileConfiguration(body = KUploadBody.Raw, mimeType = "text/csv"))
        assertEquals("text/csv", frame.contentType)
    }

    @Test
    fun fileNameFromPaths() {
        assertEquals("photo.jpg", fileNameOf("/a/b/photo.jpg"))
        assertEquals("photo.jpg", fileNameOf("C:\\a\\photo.jpg"))
        assertEquals("file", fileNameOf(""))
    }
}
