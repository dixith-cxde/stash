package app.stash.bookmarks.domain.feed

import app.stash.bookmarks.data.model.StashModel

/** What a feed card's text is, for "Copy note" / "Note copied". */
enum class CopyNoun(val label: String) {
    NOTE("Note"),
    HIGHLIGHT("Highlight"),
    TEXT("Text"),
}

enum class CopyPrimary {
    LINK,
    TEXT,
}

data class CopyTargets(
    /** Web URL to copy or share (http/https only: never a local file path). */
    val link: String? = null,
    /** Text body to copy (note Markdown, highlight text, text file contents). */
    val text: String? = null,
    /** Names `text`. Set exactly when `text` is. */
    val noun: CopyNoun? = null,
    /** What the card's copy button copies; null: the card shows no button. */
    val primary: CopyPrimary? = null,
    /** Sheet title. */
    val title: String,
)

object FeedCopy {
    private val HTTP_RE = Regex("""^https?://""", RegexOption.IGNORE_CASE)

    private fun webUrl(u: String?): String? {
        val t = u?.trim() ?: return null
        return if (HTTP_RE.containsMatchIn(t)) t else null
    }

    private fun nonEmpty(s: String?): String? =
        if (!s.isNullOrBlank()) s else null

    /** What can be copied or shared from a feed card (card button and long-press sheet). */
    fun copyTargets(f: StashModel.StashFeedItem): CopyTargets = when (f) {
        is StashModel.StashFeedItem.FolderEntry -> CopyTargets(title = f.dir.name)
        is StashModel.StashFeedItem.HighlightEntry -> {
            val h = f.highlight
            val text = nonEmpty(h.text)
            CopyTargets(
                link = webUrl(h.sourceUrl),
                text = text,
                noun = if (text != null) CopyNoun.HIGHLIGHT else null,
                primary = if (text != null) CopyPrimary.TEXT else null,
                title = h.sourceTitle?.takeIf { it.isNotEmpty() }
                    ?: h.bookmarkTitle?.takeIf { it.isNotEmpty() }
                    ?: "Highlight",
            )
        }
        is StashModel.StashFeedItem.BookmarkEntry -> {
            val b = f.item
            val link = webUrl(b.url)
            val kind = StashModel.cardKind(b)
            val noun = when (kind) {
                StashModel.CardKind.NOTE -> CopyNoun.NOTE
                StashModel.CardKind.MARKDOWN, StashModel.CardKind.TEXTFILE -> CopyNoun.TEXT
                else -> null
            }
            val text = if (noun != null) nonEmpty(b.content) else null
            val title = b.title.ifEmpty { if (kind == StashModel.CardKind.NOTE) "Untitled note" else "Untitled" }
            if (text != null && noun != null) {
                CopyTargets(link = link, text = text, noun = noun, primary = CopyPrimary.TEXT, title = title)
            } else {
                val primary = if (link != null && (kind == StashModel.CardKind.LINK || kind == StashModel.CardKind.VIDEO)) {
                    CopyPrimary.LINK
                } else {
                    null
                }
                CopyTargets(link = link, primary = primary, title = title)
            }
        }
    }

    /** Snackbar message after copying. */
    fun copiedMessage(t: CopyTargets, what: CopyPrimary): String =
        if (what == CopyPrimary.LINK) "Link copied" else "${t.noun?.label ?: "Text"} copied"
}
