package app.stash.bookmarks.screens.capture

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.domain.capture.CaptureDraft
import app.stash.bookmarks.domain.capture.IncomingShare
import app.stash.bookmarks.domain.capture.QuickAdd.toDraftItem
import app.stash.bookmarks.domain.capture.QuickAdd.toIncomingShare
import app.stash.bookmarks.domain.capture.SaveEngine
import app.stash.bookmarks.domain.capture.ShareNormalizer
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.native.QuickSaveQueue
import app.stash.bookmarks.screens.settings.VaultPrompt
import app.stash.bookmarks.state.IntentEvent
import app.stash.bookmarks.ui.data.LocalStash
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException

/** One drain at a time (the widget can queue several links quickly). */
private val draining = AtomicBoolean(false)

/**
 * Events already handled. The bus replays its last few events to new collectors (so a cold
 * start doesn't lose the share), which would reopen a capture after the activity is recreated.
 * Identity, not equality: sharing the same text twice is two events.
 */
private val handled: MutableSet<IntentEvent> = Collections.newSetFromMap(IdentityHashMap())

/**
 * Saves links the widget's Paste link queued (natively, without opening the app) through the
 * normal save path: duplicate check, then the preview fetch fills title and image.
 */
private suspend fun drainQuickSaves(context: Context, saveEngine: SaveEngine) {
    if (!draining.compareAndSet(false, true)) return
    try {
        for (item in QuickSaveQueue.take(context)) {
            try {
                saveEngine.saveDraft(
                    CaptureDraft.BookmarkDraft(
                        type = BookmarkType.LINK,
                        url = item.url,
                        title = ShareNormalizer.hostOf(item.url),
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // One bad link must not drop the rest.
            }
        }
    } finally {
        draining.set(false)
    }
}

/**
 * Bridges incoming shares and "Save to Stash" text selections into the capture screen, and
 * saves widget quick-saves in the background. Port of `src/features/capture/CaptureListener.tsx`.
 * Deep links are routed by AppRoot. Also hosts the one-time backup-folder prompt
 * ([VaultPrompt], port of the prompt half of `src/features/vault/VaultStarter.tsx`).
 */
@Composable
fun CaptureListener() {
    val services = LocalStash.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val app = services.app
    val saveEngine = services.domain.saveEngine

    fun openCapture(drafts: List<CaptureDraft>) {
        if (drafts.isEmpty()) return
        app.captureDraftStore.setDrafts(drafts.map { it.toDraftItem() }, external = true)
        // A share may already have routed to the capture screen; don't stack a second copy.
        if (nav.top?.route !is Route.Capture) {
            nav.push(Route.Capture(mode = null, folderId = null, dirId = null, paste = null))
        }
    }

    LaunchedEffect(Unit) {
        drainQuickSaves(context.applicationContext, saveEngine)
        app.intentEventBus.events.collect { e ->
            if (e !is IntentEvent.QuickSavePending) {
                synchronized(handled) {
                    if (!handled.add(e)) return@collect
                    if (handled.size > 32) handled.remove(handled.first())
                }
            }
            when (e) {
                is IntentEvent.Share -> openCapture(ShareNormalizer.normalizeShare(e.payload.toIncomingShare()))
                is IntentEvent.ProcessText -> openCapture(ShareNormalizer.normalizeShare(IncomingShare(processText = e.text)))
                IntentEvent.QuickSavePending -> drainQuickSaves(context.applicationContext, saveEngine)
                is IntentEvent.DeepLink -> Unit
            }
        }
    }

    VaultPrompt()
}
