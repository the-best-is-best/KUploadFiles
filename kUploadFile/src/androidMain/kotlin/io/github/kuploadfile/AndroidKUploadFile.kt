package io.github.kuploadfile

import android.content.Context
import androidx.startup.Initializer

/** Holds the application context, set by androidx.startup, to open `content://` URIs. */
object AndroidKUploadFile {
    internal lateinit var appContext: Context
}

internal class ApplicationContextInitializer : Initializer<Context> {
    override fun create(context: Context): Context {
        AndroidKUploadFile.appContext = context.applicationContext
        return AndroidKUploadFile.appContext
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
