package app.stash.bookmarks.domain

import app.stash.bookmarks.domain.reader.AggregatorInfo
import app.stash.bookmarks.domain.reader.Discussion
import app.stash.bookmarks.domain.reader.InlineThread
import app.stash.bookmarks.domain.reader.ParsedArticle
import app.stash.bookmarks.domain.reader.ReaderComment
import app.stash.bookmarks.domain.reader.ReaderMeta
import app.stash.bookmarks.domain.reader.aggregatorInfo
import app.stash.bookmarks.domain.reader.dropJumpLinks
import app.stash.bookmarks.domain.reader.dropLeadingChrome
import app.stash.bookmarks.domain.reader.parseReaderMarkdown
import app.stash.bookmarks.domain.reader.serializeExtras
import app.stash.bookmarks.domain.reader.splitInlineThread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderDiscussionTest {
    private val inline = listOf(
        "by",
        "[Writer](https://site.example.com/members/writer.1/)",
        "Today, 04:01 [Discuss (3 Comments)](https://site.example.com/1/story#comments)",
        "The article body paragraph with the actual news.",
        "Sources: [Paper](https://paper.example.com/x)",
        "## **3 Comments** on [The Story Title](https://site.example.com/forums/threads/story.1/)",
        "[#1](https://site.example.com/forums/posts/101)",
        "First comment text.\nSecond line.",
        "[#2](https://site.example.com/forums/posts/102)",
        "## [a heading inside a comment](https://en.example.org/wiki/x)",
        "[#3](https://site.example.com/forums/posts/103)",
        "> quoted reply",
        "My answer to that.",
    ).joinToString("\n\n")

    @Test
    fun `lifts inline #1 #2 posts out of the body into comments`() {
        val r = parseReaderMarkdown(inline)
        assertTrue(r.body.contains("The article body paragraph"))
        assertFalse(r.body.contains("#1"))
        assertFalse(r.body.contains("Comments on"))
        assertNotNull(r.discussion)
        val d = r.discussion!!
        assertEquals("3 Comments", d.title)
        assertEquals(3, d.count)
        assertEquals("https://site.example.com/forums/threads/story.1/", d.url)
        assertEquals(3, d.comments.size)
        assertEquals(
            ReaderComment(
                author = null,
                time = null,
                depth = 0,
                markdown = "First comment text.\nSecond line.",
                permalink = "https://site.example.com/forums/posts/101",
            ),
            d.comments[0],
        )
        assertEquals("> quoted reply\n\nMy answer to that.", d.comments[2].markdown)
    }

    @Test
    fun `drops Discuss jump links and leading chrome`() {
        val r = parseReaderMarkdown(inline)
        assertFalse(r.body.contains("Discuss (3 Comments)"))
        assertTrue(r.body.startsWith("The article body paragraph"))
        assertEquals("See  here", dropJumpLinks("See [12 comments](https://x.example.com/a#respond) here"))
    }

    @Test
    fun `leaves articles without a thread alone and drops bare Leave a Reply`() {
        val md = "## Intro\n\nText about comments in general.\n\n## Comments are useful\n\nMore text."
        assertNull(splitInlineThread(md))
        assertEquals(ParsedArticle(body = md, meta = null, discussion = null), parseReaderMarkdown(md))

        val reply = splitInlineThread("Body text here.\n\n## Leave a Reply")
        assertEquals(InlineThread(body = "Body text here.", discussion = null), reply)
    }

    @Test
    fun `dropLeadingChrome drops leading byline and date scraps only`() {
        val md = "Saturday, November 14th 2026\n\nby\n\n[Cpt. Writer](https://x.example.com/forums/members/w.1/)\n\nToday, 04:01\n\nReal text.\n\nNovember 12, 2026"
        assertEquals("Real text.\n\nNovember 12, 2026", dropLeadingChrome(md))
        assertEquals("Body", dropLeadingChrome("12 Nov 2026\n\nBody"))
        assertEquals("By the river we sat.\n\nBody", dropLeadingChrome("By the river we sat.\n\nBody"))
    }

    @Test
    fun `serializeExtras writes and reads byline, discussion and nested comments`() {
        val extras = serializeExtras(
            ReaderMeta(byline = "Jane -- Doe", siteName = "Example"),
            Discussion(
                title = "Comments",
                count = 12,
                url = "https://x.example.com/a#comments",
                comments = listOf(
                    ReaderComment(author = "ann", time = "2026-11-14T04:01:00Z", depth = 0, markdown = "Top level --> tricky", permalink = null),
                    ReaderComment(author = "bob", time = null, depth = 1, markdown = "A reply.\n\nWith two paragraphs.", permalink = "https://x.example.com/c/2"),
                ),
            ),
        )
        for (line in extras.split('\n').filter { it.startsWith("<!--") }) {
            assertEquals(line.length - 3, line.indexOf("-->"))
        }
        val md = "Body paragraph.\n\n$extras"
        val r = parseReaderMarkdown(md)
        assertEquals("Body paragraph.", r.body)
        assertEquals(ReaderMeta(byline = "Jane -- Doe", siteName = "Example"), r.meta)
        assertEquals(12, r.discussion!!.count)
        assertEquals(
            listOf(
                ReaderComment(author = "ann", time = "2026-11-14T04:01:00Z", depth = 0, markdown = "Top level --> tricky", permalink = null),
                ReaderComment(author = "bob", time = null, depth = 1, markdown = "A reply.\n\nWith two paragraphs.", permalink = "https://x.example.com/c/2"),
            ),
            r.discussion!!.comments,
        )

        assertEquals("", serializeExtras(null, null))
        assertEquals("", serializeExtras(ReaderMeta(byline = null, siteName = null), Discussion(title = null, count = 0, url = null, comments = emptyList())))
    }

    @Test
    fun `aggregatorInfo parses HN and Lobsters boilerplate`() {
        val hn = "Article URL: https://example.com/a\n\nComments URL: https://news.ycombinator.com/item?id=50493251\n\nPoints: 397\n\n# Comments: 201"
        assertEquals(
            AggregatorInfo(
                commentsUrl = "https://news.ycombinator.com/item?id=50493251",
                comments = 201,
                points = 397,
                site = "Hacker News",
            ),
            aggregatorInfo(null, hn),
        )

        val one = "Article URL: https://e.com/a Comments URL: https://lobste.rs/s/abc Points: 3 # Comments: 0"
        assertEquals("Lobsters", aggregatorInfo(one)?.site)
        assertEquals(0, aggregatorInfo(one)?.comments)
        assertNull(aggregatorInfo("Just a summary.", null))
    }
}
