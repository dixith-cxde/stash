package app.stash.bookmarks.domain

import app.stash.bookmarks.domain.reader.ArticleAuthor
import app.stash.bookmarks.domain.reader.ArticleTag
import app.stash.bookmarks.domain.reader.RelatedLink
import app.stash.bookmarks.domain.reader.mdBlocks
import app.stash.bookmarks.domain.reader.plainText
import app.stash.bookmarks.domain.reader.splitEndMatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderEndMatterTest {
    private val p = "The article body has a paragraph of reasonably long text so it reads like prose."
    private fun body(n: Int) = (1..n).joinToString("\n\n") { i -> "$p ($i)" }

    @Test
    fun `mdBlocks keeps fenced code blocks whole and plainText strips Markdown`() {
        assertEquals(listOf("a", "```js\nx\n\ny\n```", "b"), mdBlocks("a\n\n```js\nx\n\ny\n```\n\nb"))
        assertEquals("Hi there code", plainText("**Hi** [there](https://x.com) ![img](https://x.com/a.png) `code`"))
    }

    @Test
    fun `lifts a Continue reading list into related cards`() {
        val md = "${body(5)}\n\n## Continue reading\n\n- [First story title](https://ex.com/one)\n- [![](https://ex.com/2.jpg)](https://ex.com/two) [Second story](https://ex.com/two)\n- [Third](https://other.org/three) – a short blurb about it"
        val r = splitEndMatter(md)
        assertEquals(body(5), r.body)
        assertEquals("Continue reading", r.related?.title)
        assertEquals(
            listOf(
                RelatedLink(title = "First story title", url = "https://ex.com/one", image = null, host = "ex.com", blurb = null),
                RelatedLink(title = "Second story", url = "https://ex.com/two", image = "https://ex.com/2.jpg", host = "ex.com", blurb = null),
                RelatedLink(title = "Third", url = "https://other.org/three", image = null, host = "other.org", blurb = "a short blurb about it"),
            ),
            r.related?.links,
        )
    }

    @Test
    fun `handles bold-paragraph headings, image paragraphs and date lines`() {
        val md = "${body(4)}\n\n**Related articles:**\n\n![](https://ex.com/a.jpg)\n\n[Alpha article](https://ex.com/a)\n\nNov 3, 2026\n\n[Beta article](https://ex.com/b)"
        val r = splitEndMatter(md)
        assertEquals(body(4), r.body)
        assertEquals(
            listOf(
                Triple("Alpha article", "https://ex.com/a.jpg", "Nov 3, 2026"),
                Triple("Beta article", null, null),
            ),
            r.related?.links?.map { Triple(it.title, it.image, it.blurb) },
        )
    }

    @Test
    fun `leaves prose with links alone`() {
        val md = "${body(2)}\n\n## Related work\n\nThis is a long paragraph that mentions [one paper](https://ex.com/p) in passing and keeps going with real prose that is clearly part of the article and not a list.\n\n${body(2)}"
        assertNull(splitEndMatter(md).related)
        assertEquals(md, splitEndMatter(md).body)
    }

    @Test
    fun `reads author and tag lines at the end`() {
        val md = "${body(4)}\n\n---\n\n*Written by [Jane Doe](https://ex.com/jane) on March 3, 2026*\n\n**Tags:** [Android](https://ex.com/tag/android), [Design](https://ex.com/tag/design)"
        val r = splitEndMatter(md)
        assertEquals(body(4), r.body)
        assertEquals(ArticleAuthor(name = "Jane Doe", url = "https://ex.com/jane", bio = null), r.author)
        assertEquals(
            listOf(
                ArticleTag(label = "Android", url = "https://ex.com/tag/android"),
                ArticleTag(label = "Design", url = "https://ex.com/tag/design"),
            ),
            r.tags,
        )
    }

    @Test
    fun `reads plain tag lists, tag-link rows and About the author sections`() {
        val a = splitEndMatter("${body(3)}\n\nFiled under: Phones, #Reviews · Google")
        assertEquals(listOf("Phones", "Reviews", "Google"), a.tags.map { it.label })

        val b = splitEndMatter("${body(3)}\n\n[AI](https://ex.com/topic/ai) [Policy](https://ex.com/topic/policy)")
        assertEquals(listOf("AI", "Policy"), b.tags.map { it.label })

        val c = splitEndMatter("${body(3)}\n\n## About the author\n\n**Sam Lee** writes about mobile design and has done so for ten years at several magazines.")
        assertEquals("Sam Lee", c.author?.name)
        assertTrue(c.author?.bio?.contains("writes about mobile design") == true)
        assertEquals(body(3), c.body)
    }

    @Test
    fun `does not mistake prose for an author line`() {
        val md = "${body(3)}\n\nBy the way, this is still the article."
        assertNull(splitEndMatter(md).author)
        assertEquals("Alex Kim", splitEndMatter("${body(3)}\n\nBy Alex Kim").author?.name)
    }

    @Test
    fun `stops a related list at the author and tags lines`() {
        val md = "${body(3)}\n\n## Continue reading\n\n- [One story](https://ex.com/1)\n- [Two story](https://ex.com/2)\n\n*Written by [Jane Doe](https://ex.com/jane)*\n\n**Tags:** [Android](https://ex.com/tag/android), [Phones](https://ex.com/tag/phones)"
        val r = splitEndMatter(md)
        assertEquals(2, r.related?.links?.size)
        assertEquals("Jane Doe", r.author?.name)
        assertEquals(listOf("Android", "Phones"), r.tags.map { it.label })
        assertEquals(body(3), r.body)
    }
}
