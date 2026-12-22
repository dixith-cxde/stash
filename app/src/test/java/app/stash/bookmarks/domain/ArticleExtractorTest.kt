package app.stash.bookmarks.domain

import app.stash.bookmarks.domain.feeds.extractArticle
import app.stash.bookmarks.domain.feeds.feedHtmlToMarkdown
import app.stash.bookmarks.domain.reader.READER_FORMAT
import app.stash.bookmarks.domain.reader.parseReaderMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleExtractorTest {
    private val lorem =
        "Reader mode should keep the prose, which is the whole point, and drop everything around it, " +
            "including menus, share buttons, and comment threads that nobody asked for."

    private val blog = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <title>Why plain text wins | Example Blog</title>
  <meta property="og:title" content="Why plain text wins">
  <meta property="og:site_name" content="Example Blog">
  <meta property="og:image" content="/img/cover.jpg">
  <meta name="author" content="Jane Doe">
  <script>window.dataLayer = [];</script>
  <style>.x { color: red }</style>
</head>
<body>
  <header class="site-header"><a href="/">Example Blog</a><nav><a href="/about">About</a><a href="/archive">Archive</a></nav></header>
  <div class="share-bar"><a href="https://twitter.com/share">Share on Twitter</a></div>
  <article class="post">
    <h1>Why plain text wins</h1>
    <p class="byline">By Jane Doe</p>
    <p>First paragraph with <strong>bold</strong>, <em>italic</em> and a <a href="/posts/other">relative link</a>. $lorem</p>
    <h2>Section &amp; more</h2>
    <p>Second paragraph &mdash; with an entity.<br>And a line break.</p>
    <ul>
      <li>One</li>
      <li>Two with <code>code</code>
        <ol><li>Nested</li></ol>
      </li>
    </ul>
    <blockquote><p>Quoted wisdom.</p></blockquote>
    <figure>
      <img src="images/chart.png" alt="A chart" width="640" height="480">
      <figcaption>The chart</figcaption>
    </figure>
    <img src="https://tracker.example.com/pixel.gif" width="1" height="1">
    <pre><code class="language-ts">const x = 1;
if (x &lt; 2) {
  go();
}</code></pre>
    <p><a href="javascript:void(0)">Do not link</a> me.</p>
    <div class="share-buttons"><a href="#">Share this</a></div>
    <p style="display:none">Hidden text</p>
    <div class="comments"><h3>3 comments</h3><p>Great post, would read again, a thousand times over.</p></div>
  </article>
  <aside class="sidebar"><h3>Popular</h3><a href="/a">Other post</a></aside>
  <footer><p>&copy; 2026 Example</p></footer>
</body>
</html>"""

    @Test
    fun `extracts a typical blog post from an article`() {
        val r = extractArticle(blog, "https://blog.example.com/posts/plain-text")
        assertNotNull(r)
        r!!
        val md = r.markdown
        assertTrue(md.contains("First paragraph with **bold**, *italic* and a [relative link](https://blog.example.com/posts/other)."))
        assertTrue(md.contains("## Section & more"))
        assertTrue(md.contains("Second paragraph — with an entity.\nAnd a line break."))
        assertTrue(md.contains("- One\n- Two with `code`\n  1. Nested"))
        assertTrue(md.contains("> Quoted wisdom."))
        assertTrue(md.contains("![A chart](https://blog.example.com/posts/images/chart.png)\n\n*The chart*"))
        assertTrue(md.contains("```ts\nconst x = 1;\nif (x < 2) {\n  go();\n}\n```"))
        assertTrue(md.contains("Do not link me."))
        assertFalse(Regex("^## Why plain text wins", RegexOption.MULTILINE).containsMatchIn(md))
        for (junk in listOf("Archive", "Share", "Hidden text", "comments", "Great post", "Popular", "2026", "pixel", "javascript")) {
            assertFalse("Unexpected junk: $junk", md.contains(junk))
        }
        assertFalse(Regex("\\n{3,}").containsMatchIn(md))
        assertTrue(r.chars > 150)
        assertEquals("Why plain text wins", r.title)
        assertEquals("Jane Doe", r.byline)
        assertEquals("Example Blog", r.siteName)
        assertEquals("https://blog.example.com/img/cover.jpg", r.imageUrl)
    }

    @Test
    fun `scores div soup and picks the story over link lists`() {
        fun para(n: Int) =
            "<p>Paragraph $n of the story, with commas, clauses, and detail, describing what happened in the city council meeting on Tuesday night, at length.</p>"
        val links = (0 until 12).joinToString("") { i -> "<div><a href=\"/n/$i\">Trending headline number $i about something</a></div>" }
        val html = """<html><head><title>Council approves budget - The Daily</title></head><body>
          <div id="wrap">
            <div class="top-links">$links</div>
            <div class="col-left">
              <div class="story-text">${(1..5).joinToString("") { para(it) }}</div>
            </div>
            <div class="col-right"><div class="trending">$links</div></div>
          </div></body></html>"""
        val r = extractArticle(html, "https://news.example.com/2026/budget")
        assertNotNull(r)
        r!!
        assertTrue(r.markdown.contains("Paragraph 1 of the story"))
        assertTrue(r.markdown.contains("Paragraph 5 of the story"))
        assertFalse(r.markdown.contains("Trending headline"))
        assertEquals("Council approves budget - The Daily", r.title)
    }

    @Test
    fun `uses lazy image sources and skips tiny images`() {
        val html = """<html><body><article>
          <p>$lorem</p>
          <img src="data:image/gif;base64,R0lGODlhAQABAAAAACw=" data-src="/media/photo.jpg" alt="Photo">
          <img src="/static/placeholder.png" data-srcset="/media/a-800.jpg 800w, /media/a-1600.jpg 1600w" alt="Srcset">
          <img class="lazy" data-lazy-src="//cdn.example.com/b.png" alt="Protocol relative">
          <img src="/icons/avatar.png" width="40" height="40" alt="Avatar">
          <p>Another paragraph with <a href="/x"><img src="/media/inline.jpg" alt="Inline"> linked image</a> inside.</p>
        </article></body></html>"""
        val r = extractArticle(html, "https://site.example.com/a/b")!!
        assertTrue(r.markdown.contains("![Photo](https://site.example.com/media/photo.jpg)"))
        assertTrue(r.markdown.contains("![Srcset](https://site.example.com/media/a-800.jpg)"))
        assertTrue(r.markdown.contains("![Protocol relative](https://cdn.example.com/b.png)"))
        assertFalse(r.markdown.contains("avatar"))
        assertFalse(r.markdown.contains("data:"))
        assertTrue(
            r.markdown.contains("Another paragraph with [linked image](https://site.example.com/x) inside.\n\n![Inline](https://site.example.com/media/inline.jpg)"),
        )
    }

    @Test
    fun `extracts a GitHub-release-like page from main and markdown-body`() {
        val html = """<html><head>
          <meta property="og:title" content="Release v2.0.0 · acme/widget">
          <meta property="og:site_name" content="GitHub">
          <meta property="og:image" content="https://opengraph.githubassets.com/abc/acme/widget">
        </head><body>
          <header class="AppHeader"><nav><a href="/features">Features</a></nav></header>
          <main>
            <div class="Layout-sidebar"><a href="/acme/widget/releases">Releases 12</a></div>
            <h1 class="d-inline">v2.0.0</h1>
            <div class="markdown-body my-3">
              <h2>What's Changed</h2>
              <p>This release rewrites the tokenizer for speed.</p>
              <ul>
                <li>Faster parsing of large inputs by <a href="https://github.com/jdoe">@jdoe</a> in <a href="https://github.com/acme/widget/pull/42">#42</a></li>
                <li>Fix crash on empty config files by <a href="https://github.com/asmith">@asmith</a></li>
              </ul>
              <p><strong>Full Changelog</strong>: <a href="https://github.com/acme/widget/compare/v1.9.0...v2.0.0">v1.9.0...v2.0.0</a></p>
            </div>
          </main>
          <footer>© GitHub</footer>
        </body></html>"""
        val r = extractArticle(html, "https://github.com/acme/widget/releases/tag/v2.0.0")
        assertNotNull(r)
        r!!
        assertTrue(Regex("^## What's Changed").containsMatchIn(r.markdown))
        assertTrue(r.markdown.contains("- Faster parsing of large inputs by [@jdoe](https://github.com/jdoe) in [#42](https://github.com/acme/widget/pull/42)"))
        assertTrue(r.markdown.contains("**Full Changelog**: [v1.9.0...v2.0.0]"))
        assertFalse(r.markdown.contains("Releases 12"))
        assertFalse(r.markdown.contains("Features"))
        assertEquals("Release v2.0.0 · acme/widget", r.title)
        assertEquals("GitHub", r.siteName)
        assertEquals("https://opengraph.githubassets.com/abc/acme/widget", r.imageUrl)
    }

    @Test
    fun `returns null for a JS app shell, PDF, or empty`() {
        val html = """<!doctype html><html><head><title>App</title>
          <script type="module" src="/assets/index.js"></script></head>
          <body><noscript>You need to enable JavaScript to run this app. $lorem</noscript><div id="root"></div></body></html>"""
        assertNull(extractArticle(html, "https://app.example.com/"))
        assertNull(extractArticle("%PDF-1.7 binary", "https://x.example.com/a.pdf"))
        assertNull(extractArticle("", "https://x.example.com/"))
    }

    @Test
    fun `extracts metadata from meta tags, rel=author and title fallbacks`() {
        val body = "<article><p>$lorem $lorem</p></article>"
        val a = extractArticle(
            """<html><head>
              <meta name="twitter:image" content="https://cdn.example.com/card.png">
              <meta property="og:site_name" content="Daily Planet">
              <title>Big news today | Daily Planet</title>
            </head><body><a rel="author" href="/u/ck">Clark Kent</a>$body</body></html>""",
            "https://planet.example.com/news/1",
        )!!
        assertEquals("Big news today", a.title)
        assertEquals("Clark Kent", a.byline)
        assertEquals("https://cdn.example.com/card.png", a.imageUrl)
        assertEquals("Daily Planet", a.siteName)

        val b = extractArticle("<html><body><h1>Only a heading</h1>$body</body></html>", "https://x.example.com/")!!
        assertEquals("Only a heading", b.title)
        assertNull(b.byline)
        assertNull(b.imageUrl)
        assertNull(b.siteName)
    }

    @Test
    fun `renders data tables as GFM tables and caps markdown length`() {
        val table = "<table><tr><th>Name</th><th>Score</th></tr><tr><td>Ada</td><td align=\"right\">10</td></tr></table>"
        val r = extractArticle("<article><p>$lorem</p>$table</article>", "https://x.example.com/")!!
        assertTrue(r.markdown.contains("| Name | Score |\n| --- | ---: |\n| Ada | 10 |"))

        val huge = "<article>${(0 until 800).joinToString("") { "<p>$lorem</p>" }}</article>"
        assertTrue(extractArticle(huge, "https://x.example.com/")!!.markdown.length <= 60_000)
    }

    private fun tablePage(table: String): String =
        extractArticle("<article><p>$lorem</p>$table<p>$lorem</p></article>", "https://x.example.com/")!!.markdown

    @Test
    fun `keeps cell formatting, escapes pipes, pads short rows and spans`() {
        val md = tablePage(
            "<table><thead><tr><th>Key</th><th>Value</th><th>Notes</th></tr></thead><tbody>" +
                "<tr><td><code>a|b</code></td><td colspan=\"2\"><p><strong>bold</strong></p></td></tr>" +
                "<tr><td>only</td></tr></tbody></table>",
        )
        assertTrue(md.contains("| Key | Value | Notes |\n| --- | --- | --- |\n| `a\\|b` | **bold** |  |\n| only |  |  |"))
    }

    @Test
    fun `joins lists inside a cell`() {
        val md = tablePage("<table><tr><th>OS</th><th>Apps</th></tr><tr><td>Android</td><td><ul><li>Files</li><li>Mail</li></ul></td></tr></table>")
        assertTrue(md.contains("| Android | Files; Mail |"))
    }

    @Test
    fun `treats layout tables as blocks`() {
        val md = tablePage("<table role=\"presentation\"><tr><td><p>$lorem</p></td><td><p>Second column text here.</p></td></tr></table>")
        assertFalse(md.contains("|"))
        val one = tablePage("<table><tr><td>Just one column</td></tr><tr><td>Another row</td></tr></table>")
        assertFalse(one.contains("| ---"))
    }

    @Test
    fun `marks extracted articles with the reader format`() {
        val r = extractArticle("<article><p>$lorem</p></article>", "https://x.example.com/")!!
        assertEquals(READER_FORMAT, parseReaderMarkdown(r.markdown).meta?.v)
    }

    @Test
    fun `feedHtmlToMarkdown converts full-text feed body and returns null for teaser`() {
        val html = "<p>$lorem</p><blockquote><p>Quoted words.</p></blockquote><table><tr><th>A</th><th>B</th></tr><tr><td>1</td><td>2</td></tr></table><p><a href=\"/next\">Next</a></p>"
        val r = feedHtmlToMarkdown(html, "https://blog.example.com/post")!!
        val p = parseReaderMarkdown(r.markdown)
        assertTrue(p.body.contains("> Quoted words."))
        assertTrue(p.body.contains("| A | B |\n| --- | --- |\n| 1 | 2 |"))
        assertTrue(p.body.contains("[Next](https://blog.example.com/next)"))
        assertEquals(READER_FORMAT, p.meta?.v)
        assertTrue(r.chars > 150)

        assertNull(feedHtmlToMarkdown("<p>Short teaser.</p>", null))
    }
}
