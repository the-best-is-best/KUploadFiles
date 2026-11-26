package org.company.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.kuploadfile.KUploadFileHttpException
import io.github.kuploadfile.KUploadFileNoInternetException
import io.github.kuploadfile.KUploadProgress
import io.github.kuploadfile.KUploadResponse
import io.github.kuploadfile.configuration.KUploadBody
import io.github.kuploadfile.configuration.KUploadFileConfiguration
import io.github.kuploadfile.configuration.KUploadMethod
import io.github.kuploadfile.uploadFile
import io.github.kuploadfile.uploadFileFromPath
import kotlinx.coroutines.launch

/** httpbin echoes what it receives, so any upload succeeds; /status/<code> answers with that code. */
private const val UPLOAD_URL = "https://httpbin.org/anything/upload"
private const val NOT_FOUND_URL = "https://httpbin.org/status/404"
private const val SERVER_ERROR_URL = "https://httpbin.org/status/500"
private const val TEST_SIZE = 2 * 1024 * 1024

/** Buttons to try uploads with progress, and the HTTP errors. */
@Composable
fun UploadDemo(pickFile: (((String) -> Unit) -> Unit)?, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<KUploadProgress?>(null) }
    var message by remember { mutableStateOf("") }

    fun run(label: String, action: suspend ((KUploadProgress) -> Unit) -> Result<KUploadResponse>) {
        scope.launch {
            working = true
            progress = null
            message = "$label…"
            message = action { progress = it }.fold(
                onSuccess = { response -> "$label done: HTTP ${response.statusCode}, ${response.body.length} characters back" },
                onFailure = { error -> "$label failed: ${error.describe()}" },
            )
            working = false
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !working, onClick = {
                run("Upload") { onProgress ->
                    uploadFile(
                        UPLOAD_URL,
                        ByteArray(TEST_SIZE) { it.toByte() },
                        "test.bin",
                        KUploadFileConfiguration(body = KUploadBody.Multipart(formFields = mapOf("note" to "sample"))),
                        onProgress = onProgress,
                    )
                }
            }) { Text("Upload 2 MB") }

            Button(enabled = !working, onClick = {
                run("PUT raw") { onProgress ->
                    uploadFile(
                        UPLOAD_URL,
                        ByteArray(TEST_SIZE),
                        "raw.bin",
                        KUploadFileConfiguration(method = KUploadMethod.PUT, body = KUploadBody.Raw),
                        onProgress = onProgress,
                    )
                }
            }) { Text("PUT 2 MB raw") }

            if (pickFile != null) {
                Button(enabled = !working, onClick = {
                    pickFile { path ->
                        run("Picked file") { onProgress ->
                            uploadFileFromPath(UPLOAD_URL, path, onProgress = onProgress)
                        }
                    }
                }) { Text("Pick a file") }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !working, onClick = {
                run("404 test") { uploadFile(NOT_FOUND_URL, ByteArray(1024), "a.bin", onProgress = it) }
            }) { Text("404") }
            OutlinedButton(enabled = !working, onClick = {
                run("500 test") { uploadFile(SERVER_ERROR_URL, ByteArray(1024), "a.bin", onProgress = it) }
            }) { Text("500") }
        }

        ProgressView(working, progress)

        if (message.isNotEmpty()) {
            Text(message, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProgressView(working: Boolean, progress: KUploadProgress?) {
    val percent = progress?.percent
    when {
        // Size not known yet: spinner without a number.
        working && percent == null -> CircularProgressIndicator()

        percent != null -> Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LinearProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Text("$percent%  (${progress.bytesSent.toMegabytes()} / ${progress.totalBytes?.toMegabytes()} MB)")
        }
    }
}

private fun Long.toMegabytes(): String {
    val tenths = this * 10 / (1024 * 1024)
    return "${tenths / 10}.${tenths % 10}"
}

private fun Throwable.describe(): String = when (this) {
    is KUploadFileHttpException -> "server answered $statusCode"
    is KUploadFileNoInternetException -> "no internet connection"
    else -> message ?: toString()
}
