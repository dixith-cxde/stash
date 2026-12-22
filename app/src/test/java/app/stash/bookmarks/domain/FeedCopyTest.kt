package app.stash.bookmarks.domain.feed

import app.stash.bookmarks.data.model.Bookmark
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.Highlight
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.data.model.StashModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedCopyTest {
    private fun bookmark(
        type: BookmarkType = BookmarkType.LINK,
        url: String? = null,
        title: String = "Title",
        content: String? = null,
        filePath: String? = null,
    ): StashModel.StashFeedItem = StashModel.StashFeedItem.BookmarkEntry(
        key = "b",
        at = 0L,
        highlightCount = 0,
        item = BookmarkWithTags(
            bookmark = Bookmark(
                id = "b1",
                type = type,
                url = url,
                title = title,
                content = content,
                filePath = filePath,
                createdAt = 0L,
                updatedAt = 0L,
            ),
            tags = emptyList(),
        ),
    )

    private fun highlight(
        text: String = "Quoted",
        sourceUrl: String? = null,
        sourceTitle: String? = null,
        bookmarkTitle: String? = null,
    ): StashModel.StashFeedItem = StashModel.StashFeedItem.HighlightEntry(
        key = "h",
        at = 0L,
        highlight = HighlightWithTags(
            highlight = Highlight(
                id = "h1",
                text = text,
                sourceUrl = sourceUrl,
                sourceTitle = sourceTitle,
                createdAt = 0L,
                updatedAt = 0L,
            ),
            tags = emptyList(),
            bookmarkTitle = bookmarkTitle,
        ),
    )

    @Test
    fun `copies a link card URL`() {
        val t = FeedCopy.copyTargets(bookmark(url = "https://example.com/a", title = "A"))
        assertEquals(
            CopyTargets(link = "https://example.com/a", primary = CopyPrimary.LINK, title = "A"),
            t,
        )
        assertEquals("Link copied", FeedCopy.copiedMessage(t, CopyPrimary.LINK))
    }

    @Test
    fun `copies a video URL`() {
        val t = FeedCopy.copyTargets(bookmark(url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(CopyPrimary.LINK, t.primary)
        assertEquals(true, t.link?.contains("youtube.com"))
    }

    @Test
    fun `copies a note as its Markdown`() {
        val t = FeedCopy.copyTargets(bookmark(type = BookmarkType.TEXT, title = "", content = "# Plan\n- [ ] One"))
        assertEquals(
            CopyTargets(
                text = "# Plan\n- [ ] One",
                noun = CopyNoun.NOTE,
                primary = CopyPrimary.TEXT,
                title = "Untitled note",
            ),
            t,
        )
        assertEquals("Note copied", FeedCopy.copiedMessage(t, CopyPrimary.TEXT))
    }

    @Test
    fun `has no button for an empty note`() {
        assertNull(FeedCopy.copyTargets(bookmark(type = BookmarkType.TEXT, content = "  ")).primary)
    }

    @Test
    fun `copies a highlight and keeps its web source for the sheet`() {
        val t = FeedCopy.copyTargets(
            highlight(
                text = "Be brief.",
                sourceUrl = "https://x.org/p",
                sourceTitle = "Essay",
            ),
        )
        assertEquals(
            CopyTargets(
                link = "https://x.org/p",
                text = "Be brief.",
                noun = CopyNoun.HIGHLIGHT,
                primary = CopyPrimary.TEXT,
                title = "Essay",
            ),
            t,
        )
        assertEquals("Highlight copied", FeedCopy.copiedMessage(t, CopyPrimary.TEXT))
    }

    @Test
    fun `copies a text file body`() {
        val t = FeedCopy.copyTargets(
            bookmark(
                type = BookmarkType.FILE,
                title = "notes.md",
                filePath = "file:///x/notes.md",
                content = "hello",
            ),
        )
        assertEquals("hello", t.text)
        assertEquals(CopyNoun.TEXT, t.noun)
        assertEquals(CopyPrimary.TEXT, t.primary)
        assertEquals("Text copied", FeedCopy.copiedMessage(t, CopyPrimary.TEXT))
    }

    @Test
    fun `never offers a local path as a link`() {
        val t = FeedCopy.copyTargets(bookmark(type = BookmarkType.PDF, url = "file:///data/doc.pdf"))
        assertNull(t.link)
        assertNull(t.primary)
    }

    @Test
    fun `offers a PDF web URL in the sheet but shows no button`() {
        val t = FeedCopy.copyTargets(bookmark(type = BookmarkType.PDF, url = "https://x.org/doc.pdf"))
        assertEquals("https://x.org/doc.pdf", t.link)
        assertNull(t.primary)
    }
}
