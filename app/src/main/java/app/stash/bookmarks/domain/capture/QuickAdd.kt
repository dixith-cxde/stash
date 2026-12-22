package app.stash.bookmarks.domain.capture

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.state.CaptureDraftItem
import app.stash.bookmarks.state.CaptureDraftStore
import app.stash.bookmarks.state.IncomingSharePayload

data class PickedAsset(
    val uri: String,
    val fileName: String? = null,
    val mimeType: String? = null,
    val size: Long? = null,
)

object QuickAdd {
    private val PDF_EXT_RE = Regex("""\.pdf$""", RegexOption.IGNORE_CASE)
    private val ANY_EXT_RE = Regex("""\.[a-z0-9]+$""", RegexOption.IGNORE_CASE)

    fun CaptureDraft.toDraftItem(): CaptureDraftItem = when (this) {
        is CaptureDraft.BookmarkDraft -> CaptureDraftItem.Bookmark(
            type = type.wire,
            title = title,
            url = url,
            content = content,
            file = file?.let {
                app.stash.bookmarks.state.IncomingFile(
                    path = it.path,
                    mimeType = it.mimeType,
                    fileName = it.fileName,
                    size = it.size,
                )
            },
            sourceApp = sourceApp,
        )
        is CaptureDraft.HighlightDraft -> CaptureDraftItem.Highlight(
            text = text,
            sourceUrl = sourceUrl,
            sourceApp = sourceApp,
        )
    }

    fun CaptureDraftItem.toCaptureDraft(): CaptureDraft = when (this) {
        is CaptureDraftItem.Bookmark -> CaptureDraft.BookmarkDraft(
            type = BookmarkType.fromWire(type),
            title = title,
            url = url,
            content = content,
            file = file?.let {
                IncomingFile(
                    path = it.path,
                    mimeType = it.mimeType,
                    fileName = it.fileName,
                    size = it.size,
                )
            },
            sourceApp = sourceApp,
        )
        is CaptureDraftItem.Highlight -> CaptureDraft.HighlightDraft(
            text = text,
            sourceUrl = sourceUrl,
            sourceApp = sourceApp,
        )
    }

    fun IncomingSharePayload.toIncomingShare(): IncomingShare = IncomingShare(
        text = text,
        webUrl = webUrl,
        files = files.map {
            IncomingFile(
                path = it.path,
                mimeType = it.mimeType,
                fileName = it.fileName,
                size = it.size,
            )
        },
        processText = processText,
        sourceApp = sourceApp,
    )

    /** Clipboard -> capture store (links become link drafts, anything else a note). */
    fun captureFromClipboard(context: Context, captureDraftStore: CaptureDraftStore): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val clip = cm.primaryClip ?: return false
        if (clip.itemCount == 0) return false
        val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return false
        val drafts = ShareNormalizer.normalizeShare(IncomingShare(text = text)).map { it.toDraftItem() }
        captureDraftStore.setDrafts(drafts, external = false)
        return true
    }

    fun inspectPickedUri(context: Context, uri: Uri): PickedAsset {
        val mime = context.contentResolver.getType(uri)
        var name: String? = null
        var size: Long? = null
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nIdx >= 0) name = c.getString(nIdx)
                        val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
                    }
                }
            }
        } else if (uri.scheme == "file") {
            name = uri.lastPathSegment
        }
        return PickedAsset(uri = uri.toString(), fileName = name, mimeType = mime, size = size)
    }

    suspend fun savePickedPdfs(
        assets: List<PickedAsset>,
        saveEngine: SaveEngine,
        opts: SaveOptions = SaveOptions(),
    ): Int {
        if (assets.isEmpty()) return 0
        for (a in assets) {
            val fileName = a.fileName ?: "document.pdf"
            saveEngine.saveDraft(
                CaptureDraft.BookmarkDraft(
                    type = BookmarkType.PDF,
                    title = fileName.replace(PDF_EXT_RE, ""),
                    file = IncomingFile(
                        path = a.uri,
                        fileName = fileName,
                        mimeType = a.mimeType ?: "application/pdf",
                        size = a.size,
                    ),
                ),
                opts,
            )
        }
        return assets.size
    }

    suspend fun savePickedImages(
        assets: List<PickedAsset>,
        saveEngine: SaveEngine,
        opts: SaveOptions = SaveOptions(),
    ): Int {
        if (assets.isEmpty()) return 0
        for (a in assets) {
            saveEngine.saveDraft(
                CaptureDraft.BookmarkDraft(
                    type = BookmarkType.IMAGE,
                    title = a.fileName?.replace(ANY_EXT_RE, "") ?: "Image",
                    file = IncomingFile(
                        path = a.uri,
                        fileName = a.fileName,
                        mimeType = a.mimeType ?: "image/jpeg",
                        size = a.size,
                    ),
                ),
                opts,
            )
        }
        return assets.size
    }
}
