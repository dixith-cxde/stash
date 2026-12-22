package app.stash.bookmarks.state

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class IncomingFile(
    val path: String,
    val mimeType: String? = null,
    val fileName: String? = null,
    val size: Long? = null,
)

data class IncomingSharePayload(
    val text: String? = null,
    val webUrl: String? = null,
    val files: List<IncomingFile> = emptyList(),
    val processText: String? = null,
    val sourceApp: String? = null,
)

sealed interface CaptureDraftItem {
    data class Bookmark(
        val type: String,
        val title: String,
        val url: String? = null,
        val content: String? = null,
        val file: IncomingFile? = null,
        val sourceApp: String? = null,
    ) : CaptureDraftItem

    data class Highlight(
        val text: String,
        val sourceUrl: String? = null,
        val sourceApp: String? = null,
    ) : CaptureDraftItem
}

data class CaptureState(
    val drafts: List<CaptureDraftItem> = emptyList(),
    /** True when another app launched Stash (share sheet / text selection): return there after saving. */
    val external: Boolean = false,
)

/** Drafts handed over from the share sheet / text-selection menu to the capture screen. */
class CaptureDraftStore {
    private val _state = MutableStateFlow(CaptureState())
    val state: StateFlow<CaptureState> = _state.asStateFlow()

    fun setDrafts(drafts: List<CaptureDraftItem>, external: Boolean = false) {
        _state.value = CaptureState(drafts = drafts, external = external)
    }

    fun clear() {
        _state.value = CaptureState()
    }
}

sealed interface IntentEvent {
    data class Share(val payload: IncomingSharePayload) : IntentEvent
    data class ProcessText(val text: String) : IntentEvent
    data class DeepLink(val uri: String) : IntentEvent
    data object QuickSavePending : IntentEvent
}

/** Shared event bus bridging Android intents (share, PROCESS_TEXT, deep link, widget) into Compose. */
class IntentEventBus {
    private val _events = MutableSharedFlow<IntentEvent>(replay = 4, extraBufferCapacity = 16)
    val events: SharedFlow<IntentEvent> = _events.asSharedFlow()

    fun emit(event: IntentEvent) {
        _events.tryEmit(event)
    }
}
