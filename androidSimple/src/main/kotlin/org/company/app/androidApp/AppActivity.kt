package org.company.app.androidApp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import org.company.app.App

class AppActivity : ComponentActivity() {
    private var onPicked: ((String) -> Unit)? = null

    /** The system picker returns a content:// URI, which uploadFileFromPath accepts as is. */
    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { onPicked?.invoke(it.toString()) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            App(pickFile = { callback ->
                onPicked = callback
                picker.launch("*/*")
            })
        }
    }
}
