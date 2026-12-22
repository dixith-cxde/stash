package app.stash.bookmarks.domain

import app.stash.bookmarks.domain.reader.ArticleAuthor
import app.stash.bookmarks.domain.reader.CleanedArticle
import app.stash.bookmarks.domain.reader.cleanArticle
import app.stash.bookmarks.domain.reader.cleanArticleWithByline
import app.stash.bookmarks.domain.reader.looksLikeHtml
import app.stash.bookmarks.domain.reader.splitEndMatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderCleanupTest {
    private val para =
        "Following the departure of the CEO, a new report has emerged alleging that the company inflated the shortage by investing in startups that would buy its GPUs and build data centers."

    @Test
    fun `drops a byline and dateline the meta card shows`() {
        val md = listOf(
            "Saturday, November 14th 2026",
            "by",
            "[Cpt.Jank](https://example.com/forums/members/cpt-jank.1/)",
            "Today, 04:01 [Discuss (37 Comments)](https://example.com/a#comments)",
            para,
        ).joinToString("\n\n")
        assertEquals(para, cleanArticle(md, listOf("Cpt.Jank")))
    }

    @Test
    fun `drops story-by, published, share sections and promo images at the top`() {
        val md = listOf(
            "A subtitle for the story",
            "## Story by:",
            "- [Mario Aguilera](https://x.edu/author/m) - m@x.edu",
            "![Help us turn curiosity into progress: Support Research](https://x.edu/img/bug.jpg)",
            "## Published Date",
            "November 12, 2026",
            "## Share This:",
            "## Article Content",
            "### Key Takeaways",
            "- One",
            para,
            "## Share This:",
            "## You May Also Like",
            "### [First story](https://x.edu/story/1)",
            "[Science](https://x.edu/research/science)",
            "### Second story",
            "[Business](https://x.edu/research/business)",
        ).joinToString("\n\n")
        val out = cleanArticle(md, listOf("Mario Aguilera"))
        assertFalse(Regex("Story by|Published Date|Share This|Support Research|Article Content|November 12").containsMatchIn(out))
        assertTrue(Regex("^A subtitle for the story\\n\\n### Key Takeaways").containsMatchIn(out))
        assertEquals("Mario Aguilera", cleanArticleWithByline(md).byline)

        val end = splitEndMatter(out)
        assertEquals("You May Also Like", end.related?.title)
        assertNotNull(end.related?.links)
        assertEquals(2, end.related!!.links.size)
        assertEquals("First story", end.related!!.links[0].title)
        assertEquals("https://x.edu/story/1", end.related!!.links[0].url)
        assertEquals("Science", end.related!!.links[0].blurb)
        assertEquals("Second story", end.related!!.links[1].title)
        assertNullOrEqual(null, end.related!!.links[1].url)
        assertEquals("Business", end.related!!.links[1].blurb)
        assertFalse(end.body.contains("You May Also Like"))
    }

    private fun assertNullOrEqual(expected: String?, actual: String?) {
        assertEquals(expected, actual)
    }

    @Test
    fun `keeps the article when nothing is chrome`() {
        val md = "## Intro\n\n$para\n\n## Details\n\n$para"
        assertEquals(md, cleanArticle(md, emptyList()))
    }

    @Test
    fun `drops the repeated name heading under Written by and keeps the bio`() {
        val md = "$para\n\nWritten by [Jane Doe](https://x.com/jane)\n\n## Jane Doe\n\nJane Doe covers chips and data centers."
        val end = splitEndMatter(md)
        assertEquals(
            ArticleAuthor(name = "Jane Doe", url = "https://x.com/jane", bio = "Jane Doe covers chips and data centers."),
            end.author,
        )
        assertEquals(para, end.body)
    }

    @Test
    fun `looksLikeHtml tells HTML from Markdown`() {
        assertTrue(looksLikeHtml("<p>One</p><p>Two <a href=\"x\">link</a></p><div>Three</div>"))
        assertFalse(looksLikeHtml("# Title\n\n$para"))
    }

    @Test
    fun `bylines drops By Name line and keeps sentence starting with By`() {
        val md = "By Jane Doe · 3 hours ago\n\n$para"
        assertEquals(CleanedArticle(body = para, byline = "Jane Doe"), cleanArticleWithByline(md))

        val prose = "By the end of the year, prices had doubled.\n\n$para"
        assertEquals(prose, cleanArticle(prose))
    }
}
