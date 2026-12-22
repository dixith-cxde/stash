package app.stash.bookmarks.domain

import app.stash.bookmarks.domain.feeds.cleanTeaser
import app.stash.bookmarks.domain.feeds.dropTitleHeading
import app.stash.bookmarks.domain.feeds.formatCommentTime
import app.stash.bookmarks.domain.feeds.formatPublished
import app.stash.bookmarks.domain.feeds.markdownTextLength
import app.stash.bookmarks.domain.feeds.readMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class FeedFormatTest {
    @Test
    fun `cleanTeaser drops HN boilerplate and keeps real text`() {
        val hn = "Article URL: https://example.com/a Comments URL: https://news.ycombinator.com/item?id=1 Points: 117 # Comments: 21"
        assertNull(cleanTeaser(hn))

        assertEquals(
            "A real summary of the article that matters.",
            cleanTeaser("A real summary of the article that matters.\n\nPoints: 3"),
        )
        assertEquals(
            "Note: this sentence keeps its colon and its words.",
            cleanTeaser("Note: this sentence keeps its colon and its words."),
        )
    }

    @Test
    fun `dropTitleHeading drops a heading that repeats the title, even as a link`() {
        val md = "## [NVIDIA Allegedly Engineered Scarcity](https://x.y/1)\n\nBody text."
        assertEquals("\nBody text.", dropTitleHeading(md, "NVIDIA allegedly engineered scarcity"))
    }

    @Test
    fun `readMinutes estimates read time only for real articles`() {
        assertNull(readMinutes(300))
        assertEquals(5, readMinutes(7000))
    }

    @Test
    fun `formats the published date in local time`() {
        val zone = ZoneId.of("UTC")
        assertEquals(
            "12 Nov 2026, 14:30",
            formatPublished(ZonedDateTime.of(2026, 11, 12, 14, 30, 0, 0, zone).toInstant().toEpochMilli(), zone),
        )
        assertEquals(
            "5 Jan 2026, 09:07",
            formatPublished(ZonedDateTime.of(2026, 1, 5, 9, 7, 0, 0, zone).toInstant().toEpochMilli(), zone),
        )
        assertEquals("", formatPublished(null, zone))
    }

    @Test
    fun `formats comment times, keeping the page text when it is not a date`() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 11, 14, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val sameYearIso = ZonedDateTime.of(2026, 11, 14, 4, 1, 0, 0, zone).toInstant().toString()
        val otherYearIso = ZonedDateTime.of(2025, 3, 1, 18, 45, 0, 0, zone).toInstant().toString()

        assertEquals("14 Nov, 04:01", formatCommentTime(sameYearIso, now, zone))
        assertEquals("1 Mar 2025, 18:45", formatCommentTime(otherYearIso, now, zone))
        assertEquals("Today, 04:01", formatCommentTime("Today, 04:01", now, zone))
        assertNull(formatCommentTime(null, now, zone))
    }

    @Test
    fun `counts readable characters only`() {
        assertEquals(
            "Hi link text".length,
            markdownTextLength("## Hi\n\n[link text](https://very.long.example.com/path) ![img](https://x.y/z.jpg)"),
        )
    }
}
