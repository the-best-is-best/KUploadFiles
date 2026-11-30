package io.github.kuploadfile

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * What happens to every [uploadFile] and [uploadFileFromPath] call in the app, wherever it was started.
 *
 * Use it when the code that starts an upload is not the code that shows it, for example a shared
 * ViewModel starts the upload and a SwiftUI, React or Compose screen shows its progress:
 *
 * ```kotlin
 * // shared code
 * uploadFile(url, bytes, "avatar.jpg", id = "avatar")
 *
 * // any screen
 * val registration = KUploadEvents.addListener { event ->
 *     when (event) {
 *         is KUploadEvent.Started -> showLoader(event.id)
 *         is KUploadEvent.Progress -> showPercent(event.id, event.progress.percent)
 *         is KUploadEvent.Succeeded -> showDone(event.id, event.response.body)
 *         is KUploadEvent.Failed -> showError(event.id, event.error)
 *     }
 * }
 * registration.remove() // when the screen closes
 * ```
 *
 * Events arrive on the coroutine that called [uploadFile] (the main thread when it was called from
 * the UI or a ViewModel scope).
 */
@OptIn(ExperimentalAtomicApi::class)
object KUploadEvents {
    private val listeners = AtomicReference<List<(KUploadEvent) -> Unit>>(emptyList())
    private val flow = MutableSharedFlow<KUploadEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** The same events as a Flow, for Kotlin code that prefers collecting. */
    val events: SharedFlow<KUploadEvent> = flow.asSharedFlow()

    /** Adds [listener]; call [KUploadListenerRegistration.remove] when it is no longer needed. */
    fun addListener(listener: (KUploadEvent) -> Unit): KUploadListenerRegistration {
        update { it + listener }
        return KUploadListenerRegistration { update { list -> list - listener } }
    }

    internal val hasListeners: Boolean
        get() = listeners.load().isNotEmpty() || flow.subscriptionCount.value > 0

    internal fun emit(event: KUploadEvent) {
        flow.tryEmit(event)
        listeners.load().forEach { listener ->
            // One failing listener must not break the upload or the other listeners.
            runCatching { listener(event) }
        }
    }

    private inline fun update(change: (List<(KUploadEvent) -> Unit>) -> List<(KUploadEvent) -> Unit>) {
        while (true) {
            val current = listeners.load()
            if (listeners.compareAndSet(current, change(current))) return
        }
    }
}

/** Returned by [KUploadEvents.addListener]. */
class KUploadListenerRegistration internal constructor(private val onRemove: () -> Unit) {
    fun remove() = onRemove()
}

/**
 * One event of an upload. [id] is the call's `id` (or a generated one), [fileName] the name the
 * server sees and [url] where it is sent.
 */
sealed class KUploadEvent {
    abstract val id: String
    abstract val fileName: String
    abstract val url: String

    class Started internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
    ) : KUploadEvent()

    class Progress internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
        val progress: KUploadProgress,
    ) : KUploadEvent()

    class Succeeded internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
        /** The server's 2xx answer. */
        val response: KUploadResponse,
    ) : KUploadEvent()

    class Failed internal constructor(
        override val id: String,
        override val fileName: String,
        override val url: String,
        /** Usually a [KUploadFileException] such as [KUploadFileHttpException]. */
        val error: Throwable,
    ) : KUploadEvent()
}
