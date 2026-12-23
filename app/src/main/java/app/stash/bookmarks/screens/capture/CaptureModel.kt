package app.stash.bookmarks.screens.capture

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.FetchStatus
import app.stash.bookmarks.data.model.FolderModel
import app.stash.bookmarks.data.model.NewBookmarkInput
import app.stash.bookmarks.data.model.NewDirInput
import app.stash.bookmarks.data.model.NewHighlightInput
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.domain.capture.CaptureDraft
import app.stash.bookmarks.domain.capture.SaveEngine
import app.stash.bookmarks.domain.capture.SaveOptions
import app.stash.bookmarks.domain.capture.ShareNormalizer
import app.stash.bookmarks.nav.Route

/** What the capture sheet saves (port of `Mode` in `src/app/capture.tsx`). */
internal enum class CaptureMode(
    val key: String,
    val label: String,
    val saveLabel: String,
    val savedHint: String,
) {
    LINK("link", "Link", "Save link", "Preview and reader copy are being prepared."),
    NOTE("note", "Note", "Save note", "Your Markdown note is ready to edit anytime."),
    QUOTE("quote", "Quote", "Save quote", "Find it under Quotes on Home and in Library."),
    FILE("file", "File", "Upload", "Saved to your device, ready to open offline."),
    ;

    companion object {
        fun fromKey(key: String?): CaptureMode? = entries.firstOrNull { it.key == key }
    }
}

/** The result of a save, for the success state and Undo. */
internal data class CaptureSaved(
    val mode: CaptureMode,
    val folderId: String?,
    /** Items this save created (Undo deletes them). A link saved before is not among them. */
    val bookmarkIds: List<String>,
    val highlightIds: List<String>,
    val viewId: String? = null,
    /** The link was already in the stash, saved at this time. */
    val alreadySavedAt: Long? = null,
    /** Folder made for a batch of files ("Put them in a new folder"); Undo removes it too. */
    val createdDirId: String? = null,
)

/**
 * Everything the capture form edits. One state holder instead of a dozen loose states, so the
 * field composables read only what they draw.
 */
@Stable
internal class CaptureFormState(
    initialMode: CaptureMode,
    url: String,
    title: String,
    noteTitle: String,
    noteBody: String,
    files: List<CaptureDraft.BookmarkDraft>,
    folderId: String?,
    val dirId: String?,
    val highlightDraft: CaptureDraft.HighlightDraft?,
) {
    var mode by mutableStateOf(initialMode)
    var url by mutableStateOf(url)
    var title by mutableStateOf(title)
    var noteTitle by mutableStateOf(noteTitle)
    var noteBody by mutableStateOf(noteBody)
    var quoteText by mutableStateOf("")
    var quoteSource by mutableStateOf("")
    var files by mutableStateOf(files)
    var folderId by mutableStateOf(folderId)
    var groupFiles by mutableStateOf(true)
    var groupName by mutableStateOf("")
    var tagIds by mutableStateOf(emptyList<String>())

    /** Titles typed for picked files, by file path. Empty or missing: the file's own name. */
    val fileTitles = mutableStateMapOf<String, String>()

    /** The draft as it is saved: with the typed title, when there is one. */
    fun titled(f: CaptureDraft.BookmarkDraft): CaptureDraft.BookmarkDraft {
        val typed = f.file?.path?.let { fileTitles[it] }?.trim().orEmpty()
        return if (typed.isEmpty()) f else f.copy(title = typed)
    }

    /** Why Save can't run yet, in words for the user; null when it can. */
    fun missing(): String? {
        if (highlightDraft != null) return null
        return when (mode) {
            CaptureMode.LINK -> when {
                url.isBlank() -> "Paste or type a link to save it."
                ShareNormalizer.extractUrl(url) != null || LOOSE_LINK_RE.matches(url.trim()) -> null
                else -> "That doesn't look like a link. Try something like example.com."
            }
            CaptureMode.NOTE ->
                if (noteTitle.isNotBlank() || noteBody.isNotBlank()) null
                else "Give the note a title or write something first."
            CaptureMode.QUOTE -> if (quoteText.isNotBlank()) null else "Type or paste the quote first."
            CaptureMode.FILE -> if (files.isNotEmpty()) null else "Pick a file, PDF or image first."
        }
    }

    companion object {
        private val LOOSE_LINK_RE = Regex("""^\S+\.\S+$""")

        /** Initial form from the route and the drafts a share handed over. */
        fun from(route: Route.Capture, drafts: List<CaptureDraft>): CaptureFormState {
            val incoming = drafts.firstOrNull()
            val bookmark = incoming as? CaptureDraft.BookmarkDraft
            val routeMode = CaptureMode.fromKey(route.mode)
            val mode = when {
                incoming == null && routeMode != null && routeMode != CaptureMode.LINK -> routeMode
                incoming == null || incoming is CaptureDraft.HighlightDraft -> CaptureMode.LINK
                bookmark?.type == BookmarkType.LINK -> CaptureMode.LINK
                bookmark?.type == BookmarkType.TEXT -> CaptureMode.NOTE
                else -> CaptureMode.FILE
            }
            return CaptureFormState(
                initialMode = mode,
                url = bookmark?.url.orEmpty(),
                title = if (bookmark?.type == BookmarkType.LINK) bookmark.title else "",
                noteTitle = if (bookmark?.type == BookmarkType.TEXT) bookmark.title else "",
                noteBody = if (bookmark?.type == BookmarkType.TEXT) bookmark.content.orEmpty() else "",
                files = drafts.filterIsInstance<CaptureDraft.BookmarkDraft>().filter { it.file != null },
                folderId = route.folderId?.takeIf { it.isNotEmpty() },
                dirId = route.dirId?.takeIf { it.isNotEmpty() },
                highlightDraft = incoming as? CaptureDraft.HighlightDraft,
            )
        }
    }
}

internal fun fileNames(files: List<CaptureDraft.BookmarkDraft>): List<String> =
    files.mapNotNull { f -> f.file?.let { it.fileName?.takeIf { n -> n.isNotEmpty() } ?: f.title } }

/** Saves the form (port of `save()` in `src/app/capture.tsx`). */
internal suspend fun saveCapture(
    form: CaptureFormState,
    repo: StashRepository,
    saveEngine: SaveEngine,
): CaptureSaved {
    val opts = SaveOptions(folderId = Patch.Set(form.folderId), dirId = form.dirId, tagIds = form.tagIds)
    val mode = form.mode
    val bookmarkIds = ArrayList<String>()
    val highlightIds = ArrayList<String>()
    var viewId: String? = null
    var alreadySavedAt: Long? = null
    var createdDirId: String? = null

    val hl = form.highlightDraft
    if (hl != null) {
        val r = saveEngine.saveDraft(hl, opts)
        highlightIds += r.id
        return CaptureSaved(mode, form.folderId, bookmarkIds, highlightIds)
    }
    when (mode) {
        CaptureMode.LINK -> {
            val link = ShareNormalizer.extractUrl(form.url) ?: form.url.trim()
            val r = saveEngine.saveDraft(
                CaptureDraft.BookmarkDraft(
                    type = BookmarkType.LINK,
                    url = link,
                    title = form.title.trim().ifEmpty { ShareNormalizer.hostOf(link) },
                ),
                opts,
            )
            // A link saved before is reused, not created: Undo must never delete it.
            if (r.duplicate) alreadySavedAt = r.savedAt else bookmarkIds += r.id
            viewId = r.id
        }
        CaptureMode.QUOTE -> {
            // A quote is a highlight with no item behind it; the source is a link or a name.
            val src = form.quoteSource.trim()
            val link = if (src.isNotEmpty()) ShareNormalizer.extractUrl(src) else null
            val id = repo.createHighlight(
                NewHighlightInput(
                    text = form.quoteText.trim(),
                    sourceUrl = link,
                    sourceTitle = if (link == null && src.isNotEmpty()) src else null,
                    tagIds = form.tagIds,
                ),
            )
            highlightIds += id
            viewId = id
        }
        CaptureMode.NOTE -> {
            val id = repo.createBookmark(
                NewBookmarkInput(
                    type = BookmarkType.TEXT,
                    title = form.noteTitle.trim().ifEmpty { "Untitled note" },
                    content = form.noteBody,
                    folderId = form.folderId,
                    dirId = form.dirId,
                    fetchStatus = FetchStatus.DONE,
                    tagIds = form.tagIds,
                ),
            )
            bookmarkIds += id
            viewId = id
        }
        CaptureMode.FILE -> {
            var fileOpts = opts
            if (form.files.size > 1 && form.groupFiles) {
                // The new folder goes inside the folder being added to, in the chosen collection.
                val dir = repo.createDir(
                    NewDirInput(
                        name = form.groupName.trim().ifEmpty { FolderModel.batchFolderName(fileNames(form.files)) },
                        parentId = form.dirId,
                        collectionId = Patch.Set(form.folderId),
                    ),
                )
                createdDirId = dir
                fileOpts = opts.copy(dirId = dir)
            }
            for (f in form.files) {
                val r = saveEngine.saveDraft(form.titled(f), fileOpts)
                bookmarkIds += r.id
                viewId = r.id
            }
        }
    }
    return CaptureSaved(
        mode = mode,
        folderId = form.folderId,
        bookmarkIds = bookmarkIds,
        highlightIds = highlightIds,
        viewId = viewId,
        alreadySavedAt = alreadySavedAt,
        createdDirId = createdDirId,
    )
}

/** Text on the clipboard ("" when empty or unreadable). */
internal fun readClipboardText(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val clip = runCatching { cm.primaryClip }.getOrNull() ?: return ""
    if (clip.itemCount == 0) return ""
    return clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
}
