package app.stash.bookmarks.domain.preview

import org.junit.Assert.assertEquals
import org.junit.Test

class ParseMetaTest {
    private val html = """
        <!doctype html><html><head>
          <title>  Fallback &amp; Title </title>
          <meta property="og:title" content="OG &quot;Title&quot;">
          <meta name="description" content="Plain description">
          <meta property='og:image' content='/img/hero.png'>
          <meta property="og:site_name" content="Example">
          <link rel="icon" href="/fav.svg">
        </head><body></body></html>
    """.trimIndent()

    @Test
    fun `prefers OpenGraph and resolves relative URLs`() {
        assertEquals(
            PageMeta(
                title = "OG \"Title\"",
                description = "Plain description",
                image = "https://example.com/img/hero.png",
                siteName = "Example",
                favicon = "https://example.com/fav.svg",
                url = null,
            ),
            ParseMeta.parseMeta(html, "https://example.com/a/b"),
        )
    }

    @Test
    fun `falls back to title and favicon ico`() {
        val m = ParseMeta.parseMeta("<title>Hi &#39;there&#39;</title>", "https://x.org/p")
        assertEquals("Hi 'there'", m.title)
        assertEquals("https://x.org/favicon.ico", m.favicon)
    }

    @Test
    fun `decodes numeric entities`() {
        assertEquals("— —", ParseMeta.decodeEntities("&#x2014; &#8212;"))
    }

    @Test
    fun `youtubeId parses supported URLs`() {
        val cases = listOf(
            "https://www.youtube.com/watch?v=abc123" to "abc123",
            "https://youtu.be/xyz?t=3" to "xyz",
            "https://m.youtube.com/shorts/s1" to "s1",
            "https://example.com/watch?v=no" to null,
        )
        for ((url, id) in cases) {
            assertEquals(id, ParseMeta.youtubeId(url))
        }
    }
}
