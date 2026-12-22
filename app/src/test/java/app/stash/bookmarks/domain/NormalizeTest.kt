package app.stash.bookmarks.domain.capture

import app.stash.bookmarks.data.model.BookmarkType
import org.junit.Assert.assertEquals
import org.junit.Test

class NormalizeTest {
    @Test
    fun `treats PROCESS_TEXT selections as highlights`() {
        assertEquals(
            listOf(CaptureDraft.HighlightDraft(text = "a quote", sourceApp = null)),
            ShareNormalizer.normalizeShare(IncomingShare(processText = "  a quote  ", text = "https://x.com")),
        )
    }

    @Test
    fun `turns a bare URL into a link titled by host`() {
        val d = ShareNormalizer.normalizeShare(IncomingShare(text = "https://www.example.com/post/1")).single()
            as CaptureDraft.BookmarkDraft
        assertEquals(BookmarkType.LINK, d.type)
        assertEquals("https://www.example.com/post/1", d.url)
        assertEquals("example.com", d.title)
    }

    @Test
    fun `uses surrounding text as the title for Title plus URL shares`() {
        val d = ShareNormalizer.normalizeShare(
            IncomingShare(text = "Great article about RN https://blog.dev/a?b=1"),
        ).single() as CaptureDraft.BookmarkDraft
        assertEquals(BookmarkType.LINK, d.type)
        assertEquals("https://blog.dev/a?b=1", d.url)
        assertEquals("Great article about RN", d.title)
    }

    @Test
    fun `prefers webUrl when provided`() {
        val d = ShareNormalizer.normalizeShare(
            IncomingShare(text = "Some page", webUrl = "https://a.io"),
        ).single() as CaptureDraft.BookmarkDraft
        assertEquals(BookmarkType.LINK, d.type)
        assertEquals("https://a.io", d.url)
        assertEquals("Some page", d.title)
    }

    @Test
    fun `keeps plain text as a note`() {
        val d = ShareNormalizer.normalizeShare(
            IncomingShare(text = "first line\nsecond line"),
        ).single() as CaptureDraft.BookmarkDraft
        assertEquals(BookmarkType.TEXT, d.type)
        assertEquals("first line", d.title)
        assertEquals("first line\nsecond line", d.content)
    }

    @Test
    fun `creates one bookmark per shared file`() {
        val drafts = ShareNormalizer.normalizeShare(
            IncomingShare(
                files = listOf(
                    IncomingFile(path = "content://a", mimeType = "application/pdf", fileName = "paper.pdf"),
                    IncomingFile(path = "content://b", mimeType = "image/png", fileName = "shot.png"),
                ),
            ),
        )
        assertEquals(
            listOf(BookmarkType.PDF, BookmarkType.IMAGE),
            drafts.map { (it as CaptureDraft.BookmarkDraft).type },
        )
    }

    @Test
    fun `returns nothing for empty shares`() {
        assertEquals(emptyList<CaptureDraft>(), ShareNormalizer.normalizeShare(IncomingShare(text = "   ")))
    }

    @Test
    fun `helpers strip trailing punctuation and detect file types`() {
        assertEquals("https://a.com/x", ShareNormalizer.extractUrl("see (https://a.com/x)."))
        assertEquals(BookmarkType.PDF, ShareNormalizer.typeForFile(IncomingFile(path = "/x/Doc.PDF")))
        assertEquals(
            BookmarkType.FILE,
            ShareNormalizer.typeForFile(IncomingFile(path = "/x/a.zip", mimeType = "application/zip")),
        )
        assertEquals(
            BookmarkType.FILE,
            ShareNormalizer.typeForFile(IncomingFile(path = "/x/n.txt", mimeType = "text/plain")),
        )
    }
}
