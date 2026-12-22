package app.stash.bookmarks.domain

import app.stash.bookmarks.data.model.Bookmark
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.Highlight
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.domain.links.LinkChecker
import app.stash.bookmarks.domain.links.LinkHealth
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId

class QueueExportTest {
    private var seq = 0

    private fun bm(
        type: BookmarkType = BookmarkType.LINK,
        url: String? = null,
        readAt: Long? = null,
        pageCount: Int? = null,
        lastPage: Int? = null,
        sourceApp: String? = null,
    ): BookmarkWithTags {
        seq++
        val ts = seq * 86_400_000L
        return BookmarkWithTags(
            bookmark = Bookmark(
                id = "b$seq",
                type = type,
                title = "t",
                url = url,
                isArchived = false,
                readAt = readAt,
                pageCount = pageCount,
                lastPage = lastPage,
                sourceApp = sourceApp,
                createdAt = ts,
                updatedAt = ts,
            ),
            tags = emptyList(),
        )
    }

    @Test
    fun `readingQueue puts part-read PDFs first then unread reading and skips apps and finished items`() {
        val now = System.currentTimeMillis()
        val pdf = bm(type = BookmarkType.PDF, pageCount = 20, lastPage = 5, readAt = now)
        val done = bm(type = BookmarkType.PDF, pageCount = 20, lastPage = 20, readAt = now)
        val article = bm(url = "https://example.com/a", sourceApp = "Feeds")
        val app = bm(url = "https://play.google.com/store/apps/details?id=x")
        val unreadPdf = bm(type = BookmarkType.PDF, pageCount = 3)
        val q = StashModel.readingQueue(listOf(pdf, done, article, app, unreadPdf))
        assertEquals(listOf(pdf.id, unreadPdf.id, article.id), q.map { it.item.id })
        assertEquals(0.25, q[0].progress!!, 1e-9)
    }

    @Test
    fun `highlightsMarkdown writes quotes with pages`() {
        val md = StashModel.highlightsMarkdown(
            Bookmark(id = "b", type = BookmarkType.PDF, title = "Doc", url = null, createdAt = 0L, updatedAt = 0L),
            listOf(
                HighlightWithTags(
                    highlight = Highlight(id = "h", text = "Line one", page = 2, note = null, createdAt = 0L, updatedAt = 0L),
                    tags = emptyList(),
                    bookmarkTitle = null,
                ),
            ),
        )
        assertEquals("# Doc\n\n> Line one\n>\n> — p. 2\n", md)
    }

    @Test
    fun `savedOn names nearby days and dates`() {
        val zone = ZoneId.of("UTC")
        fun millis(y: Int, m: Int, d: Int, h: Int = 0): Long =
            LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()

        val now = millis(2026, 11, 14, 12)
        assertEquals("today", Formatters.savedOn(millis(2026, 11, 14, 1), now, zone))
        assertEquals("yesterday", Formatters.savedOn(millis(2026, 11, 13, 23), now, zone))
        assertEquals("on Nov 2", Formatters.savedOn(millis(2026, 11, 2), now, zone))
        assertEquals("on Jan 5, 2025", Formatters.savedOn(millis(2025, 1, 5), now, zone))
    }

    @Test
    fun `link check maps statuses handles errors and runs pool`() = runTest {
        assertEquals(LinkHealth.OK, LinkChecker.healthFromStatus(200))
        assertEquals(LinkHealth.BROKEN, LinkChecker.healthFromStatus(404))
        assertEquals(LinkHealth.UNSURE, LinkChecker.healthFromStatus(403))

        val broken = LinkChecker.checkLink("https://gone.invalid") {
            throw IOException("Network request failed")
        }
        assertEquals(LinkHealth.BROKEN, broken)

        val seen = mutableListOf<Int>()
        LinkChecker.runPool(
            items = listOf(1, 2, 3, 4, 5),
            limit = 2,
            work = { it * 2 },
            onResult = { _, r -> synchronized(seen) { seen.add(r) } },
        )
        assertEquals(listOf(2, 4, 6, 8, 10), seen.sorted())
    }
}
