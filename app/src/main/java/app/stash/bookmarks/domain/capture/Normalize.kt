package app.stash.bookmarks.domain.capture

import app.stash.bookmarks.data.files.FileKinds
import app.stash.bookmarks.data.files.FileLike
import app.stash.bookmarks.data.files.TextFileKind
import app.stash.bookmarks.data.model.BookmarkType
import java.net.URI

/** Platform-agnostic shape of whatever another app handed us. */
data class IncomingShare(
    val text: String? = null,
    val webUrl: String? = null,
    val files: List<IncomingFile>? = null,
    /** Text from Android's "PROCESS_TEXT" selection menu. */
    val processText: String? = null,
    val sourceApp: String? = null,
)

data class IncomingFile(
    val path: String,
    val mimeType: String? = null,
    val fileName: String? = null,
    val size: Long? = null,
)

sealed interface CaptureDraft {
    data class BookmarkDraft(
        val type: BookmarkType,
        val title: String,
        val url: String? = null,
        val content: String? = null,
        val file: IncomingFile? = null,
        val sourceApp: String? = null,
    ) : CaptureDraft

    data class HighlightDraft(
        val text: String,
        val sourceUrl: String? = null,
        val sourceApp: String? = null,
    ) : CaptureDraft
}

object ShareNormalizer {
    private val URL_RE = Regex("""\bhttps?://[^\s<>"'`]+[^\s<>"'`.,;:!?)\]}]""", RegexOption.IGNORE_CASE)
    private val PROB_URL_RE = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)
    private val IMAGE_EXT_RE = Regex("""\.(png|jpe?g|gif|webp|heic|avif)$""")
    private val LINE_SPLIT_RE = Regex("""\r?\n""")

    fun extractUrl(text: String?): String? {
        if (text.isNullOrEmpty()) return null
        return URL_RE.find(text)?.value
    }

    fun isProbablyUrl(text: String): Boolean =
        PROB_URL_RE.matches(text.trim())

    fun typeForFile(file: IncomingFile): BookmarkType {
        val mime = file.mimeType?.lowercase() ?: ""
        val name = (file.fileName ?: file.path).lowercase()
        if (mime == "application/pdf" || name.endsWith(".pdf")) return BookmarkType.PDF
        if (mime.startsWith("image/") || IMAGE_EXT_RE.containsMatchIn(name)) return BookmarkType.IMAGE
        return BookmarkType.FILE
    }

    /**
     * Markdown or plain-text file (kept as type "file"; the card kind comes from mime/extension),
     * or null. Text files are files, not notes: they open in the file viewer, read-only.
     */
    fun textKindForFile(file: IncomingFile): TextFileKind? =
        FileKinds.textFileKind(FileLike(mimeType = file.mimeType, fileName = file.fileName ?: file.path))

    fun hostOf(url: String): String {
        return try {
            val host = URI(url).host
            if (!host.isNullOrEmpty()) host.removePrefix("www.") else url
        } catch (_: Exception) {
            url
        }
    }

    private fun firstLine(text: String, max: Int = 80): String {
        val line = text.trim().split(LINE_SPLIT_RE).firstOrNull() ?: ""
        return if (line.length > max) "${line.substring(0, max - 1)}…" else line
    }

    /**
     * Turn a raw share payload into one or more drafts.
     *
     * Rules:
     * - PROCESS_TEXT (text selected in another app) is always a highlight.
     * - Every file becomes its own bookmark.
     * - A message that is just a URL becomes a link; a message that contains a URL plus
     *   other text becomes a link whose title is the surrounding text (common for apps that
     *   share "Article title https://…").
     * - Any other text becomes a text snippet.
     */
    fun normalizeShare(share: IncomingShare): List<CaptureDraft> {
        val sourceApp = share.sourceApp

        val proc = share.processText?.trim()
        if (!proc.isNullOrEmpty()) {
            return listOf(CaptureDraft.HighlightDraft(text = proc, sourceApp = sourceApp))
        }

        val drafts = ArrayList<CaptureDraft>()

        for (file in share.files.orEmpty()) {
            val type = typeForFile(file)
            val title = file.fileName ?: when {
                type == BookmarkType.PDF -> "Untitled PDF"
                textKindForFile(file) != null -> "Untitled text file"
                else -> "Untitled file"
            }
            drafts.add(
                CaptureDraft.BookmarkDraft(
                    type = type,
                    title = title,
                    file = file,
                    sourceApp = sourceApp,
                ),
            )
        }

        val text = share.text?.trim() ?: ""
        val url = share.webUrl ?: extractUrl(text)

        if (!url.isNullOrEmpty()) {
            val rest = text.replaceFirst(url, "").trim()
            drafts.add(
                CaptureDraft.BookmarkDraft(
                    type = BookmarkType.LINK,
                    url = url,
                    title = if (rest.isNotEmpty()) firstLine(rest, 120) else hostOf(url),
                    sourceApp = sourceApp,
                ),
            )
        } else if (text.isNotEmpty()) {
            drafts.add(
                CaptureDraft.BookmarkDraft(
                    type = BookmarkType.TEXT,
                    title = firstLine(text),
                    content = text,
                    sourceApp = sourceApp,
                ),
            )
        }

        return drafts
    }
}
