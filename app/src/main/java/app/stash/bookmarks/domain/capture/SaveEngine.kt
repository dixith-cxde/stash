package app.stash.bookmarks.domain.capture

import app.stash.bookmarks.data.files.FileStorage
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.FetchStatus
import app.stash.bookmarks.data.model.NewBookmarkInput
import app.stash.bookmarks.data.model.NewHighlightInput
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.domain.preview.PreviewEngine

data class SaveOptions(
    val folderId: Patch<String?> = Patch.Keep,
    val dirId: String? = null,
    val tagIds: List<String>? = null,
    val note: String? = null,
)

enum class SaveResultKind {
    BOOKMARK,
    HIGHLIGHT,
}

/** `duplicate`: the link was already saved (`savedAt`); that item was reused, nothing new was created. */
data class SaveResult(
    val kind: SaveResultKind,
    val id: String,
    val duplicate: Boolean = false,
    val savedAt: Long? = null,
)

class SaveEngine(
    private val repo: StashRepository,
    private val fileStorage: FileStorage,
    private val previewEngine: PreviewEngine,
) {
    /** Persist one capture draft (copying files and kicking off preview fetching). */
    suspend fun saveDraft(draft: CaptureDraft, opts: SaveOptions = SaveOptions()): SaveResult {
        if (draft is CaptureDraft.HighlightDraft) {
            val id = repo.createHighlight(
                NewHighlightInput(
                    text = draft.text,
                    sourceApp = draft.sourceApp,
                    sourceUrl = draft.sourceUrl,
                    note = opts.note,
                    tagIds = opts.tagIds,
                ),
            )
            return SaveResult(kind = SaveResultKind.HIGHLIGHT, id = id)
        }

        val bm = draft as CaptureDraft.BookmarkDraft
        if (bm.type == BookmarkType.LINK && !bm.url.isNullOrEmpty()) {
            val existing = repo.findDuplicate(bm.url)
            if (existing != null) {
                repo.updateBookmark(
                    existing.id,
                    BookmarkPatch(
                        isArchived = false,
                        folderId = opts.folderId,
                        dirId = if (opts.dirId != null) Patch.Set(opts.dirId) else Patch.Keep,
                    ),
                )
                return SaveResult(
                    kind = SaveResultKind.BOOKMARK,
                    id = existing.id,
                    duplicate = true,
                    savedAt = existing.createdAt,
                )
            }
        }

        val id = repo.newId()
        var filePath: String? = null
        var fileSize: Long? = null
        var thumbPath: String? = null
        var pageCount: Int? = null
        var content = bm.content

        val file = bm.file
        if (file != null) {
            val copied = fileStorage.importFile(file.path, id, file.fileName, file.mimeType)
            filePath = copied.uri
            fileSize = copied.size?.takeIf { it > 0L } ?: file.size?.takeIf { it > 0L }
            if (bm.type == BookmarkType.PDF) {
                val thumb = fileStorage.makePdfThumbnail(copied.uri, id)
                thumbPath = thumb?.uri
                pageCount = thumb?.pageCount
            }
            if (bm.type == BookmarkType.IMAGE) thumbPath = copied.uri
            // Markdown / text files: keep the opening as an excerpt for cards, previews and search.
            if (content == null && ShareNormalizer.textKindForFile(file) != null) {
                content = fileStorage.readTextExcerpt(copied.uri)
            }
        }

        val folderId = when (opts.folderId) {
            is Patch.Set -> opts.folderId.value
            Patch.Keep -> null
        }

        repo.createBookmark(
            NewBookmarkInput(
                type = bm.type,
                title = bm.title,
                url = bm.url,
                content = content,
                note = opts.note,
                filePath = filePath,
                fileSize = fileSize,
                thumbPath = thumbPath,
                pageCount = pageCount,
                mimeType = bm.file?.mimeType,
                sourceApp = bm.sourceApp,
                folderId = folderId,
                dirId = opts.dirId,
                fetchStatus = if (bm.type == BookmarkType.LINK) FetchStatus.PENDING else FetchStatus.DONE,
                tagIds = opts.tagIds,
                idOverride = id,
            ),
        )

        if (bm.type == BookmarkType.LINK) previewEngine.enqueuePreviewQueue()
        return SaveResult(kind = SaveResultKind.BOOKMARK, id = id)
    }
}
