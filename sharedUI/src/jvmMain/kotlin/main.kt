import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.company.app.App
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

fun main(): Unit = application {
    Window(
        title = "KUploadFile Demo",
        state = rememberWindowState(width = 600.dp, height = 500.dp),
        onCloseRequest = ::exitApplication,
    ) {
        App(pickFile = { onPicked ->
            val dialog = FileDialog(null as Frame?, "Choose a file to upload", FileDialog.LOAD)
            dialog.isVisible = true
            val name = dialog.file ?: return@App
            onPicked(File(dialog.directory, name).absolutePath)
        })
    }
}
