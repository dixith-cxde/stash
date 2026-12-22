package app.stash.bookmarks.domain

import app.stash.bookmarks.domain.feeds.extractArticle
import app.stash.bookmarks.domain.reader.ReaderComment
import app.stash.bookmarks.domain.reader.parseReaderMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderExtractTest {
    private val prose =
        "This paragraph is the article itself, long enough to count as prose for the extractor, with commas, " +
            "clauses, and the kind of detail a reader came for in the first place."

    private fun page(thread: String) = """<!doctype html><html><head>
  <title>Story title | Site</title><meta property="og:site_name" content="Site">
  <meta name="author" content="Jane Writer">
</head><body>
  <main>
    <article class="post">
      <h1>Story title</h1>
      <p>$prose</p><p>$prose</p><p>$prose</p>
      $thread
    </article>
  </main>
</body></html>"""

    @Test
    fun `lifts a WordPress-style thread with authors, times and replies`() {
        val html = page(
            """
      <div id="comments" class="comments-area">
        <h2 class="comments-title">2 thoughts on “Story title”</h2>
        <ol class="comment-list">
          <li id="comment-11" class="comment depth-1">
            <article class="comment-body">
              <footer class="comment-meta">
                <div class="comment-author vcard"><b class="fn">Ann Reader</b> <span class="says">says:</span></div>
                <div class="comment-metadata"><a href="/story#comment-11"><time datetime="2026-11-14T04:01:00+00:00">November 14</time></a></div>
              </footer>
              <div class="comment-content"><p>Great article, thanks.</p></div>
              <div class="reply"><a class="comment-reply-link" href="#">Reply</a></div>
            </article>
            <ol class="children">
              <li id="comment-12" class="comment depth-2">
                <article class="comment-body">
                  <footer class="comment-meta"><div class="comment-author"><b class="fn">Bob</b></div></footer>
                  <div class="comment-content"><p>Agreed!</p></div>
                </article>
              </li>
            </ol>
          </li>
        </ol>
      </div>""",
        )
        val r = extractArticle(html, "https://site.example.com/story")!!
        val p = parseReaderMarkdown(r.markdown)
        assertTrue(p.body.contains("This paragraph is the article itself"))
        assertFalse(p.body.contains("Great article"))
        assertEquals("Jane Writer", p.meta?.byline)
        val d = p.discussion!!
        assertEquals(2, d.count)
        assertEquals("https://site.example.com/story#comments", d.url)
        assertEquals(
            listOf(
                ReaderComment(author = "Ann Reader", time = "2026-11-14T04:01:00+00:00", depth = 0, markdown = "Great article, thanks.", permalink = null),
                ReaderComment(author = "Bob", time = null, depth = 1, markdown = "Agreed!", permalink = null),
            ),
            d.comments,
        )
    }

    @Test
    fun `lifts forum posts in article elements instead of leaking #1 #2`() {
        fun post(n: Int, who: String, text: String) = """
      <article class="message message--post" data-author="$who" data-content="post-$n">
        <div class="message-cell message-cell--user"><a class="username">$who</a></div>
        <div class="message-cell message-cell--main">
          <header class="message-attribution"><time datetime="2026-11-14T0$n:00:00Z">Today</time>
            <a href="/forums/posts/$n">#$n</a></header>
          <div class="message-content"><div class="bbWrapper">$text</div></div>
        </div>
      </article>"""
        val html = page("<section class=\"comments\"><h2>2 Comments on Story title</h2>${post(1, "alice", "First!")}${post(2, "carol", "Second <b>post</b>.")}</section>")
        val r = extractArticle(html, "https://site.example.com/story")!!
        val p = parseReaderMarkdown(r.markdown)
        assertFalse(Regex("#1|#2|First!").containsMatchIn(p.body))
        assertEquals("2 Comments", p.discussion!!.title)
        assertEquals(
            listOf(
                Triple("alice", "First!", "https://site.example.com/forums/posts/1"),
                Triple("carol", "Second **post**.", "https://site.example.com/forums/posts/2"),
            ),
            p.discussion!!.comments.map { Triple(it.author, it.markdown, it.permalink) },
        )
    }

    @Test
    fun `splits an undetected inline thread off the Markdown and keeps read time to the body`() {
        val html = page(
            """<div class="thread-wrap"><h2>3 Comments</h2>
      <div><a href="/p/1">#1</a></div><p>$prose</p>
      <div><a href="/p/2">#2</a></div><p>$prose</p></div>""",
        )
        val r = extractArticle(html, "https://site.example.com/story")!!
        val p = parseReaderMarkdown(r.markdown)
        assertFalse(p.body.contains("#1"))
        assertEquals(2, p.discussion?.comments?.size)
        assertEquals(3, p.discussion?.count)
    }

    @Test
    fun `adds nothing for a page without a thread beyond the meta block`() {
        val r = extractArticle(page(""), "https://site.example.com/story")!!
        val p = parseReaderMarkdown(r.markdown)
        assertNull(p.discussion)
        assertFalse(p.body.contains("stash:"))
    }
}
