package app.stash.bookmarks.domain

import app.stash.bookmarks.domain.reader.DisplayRatio
import app.stash.bookmarks.domain.reader.displayRatio
import app.stash.bookmarks.domain.reader.isTinyImage
import app.stash.bookmarks.domain.reader.readerImageUrl
import app.stash.bookmarks.domain.reader.sameImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderImagesTest {
    private val base = "https://news.example.com/2026/11/story.html"

    @Test
    fun `resolves relative URLs against the article URL`() {
        assertEquals("https://news.example.com/media/a.jpg", readerImageUrl("/media/a.jpg", base))
        assertEquals("https://news.example.com/2026/11/img/b.png", readerImageUrl("img/b.png", base))
        assertEquals("https://news.example.com/2026/c.webp", readerImageUrl("../c.webp", base))
        assertEquals("https://cdn.example.com/d.jpg", readerImageUrl("//cdn.example.com/d.jpg", base))
        assertEquals("https://cdn.example.com/e.jpg", readerImageUrl("https://cdn.example.com/e.jpg", null))
        assertEquals("https://news.example.com/2026/11/a%20b.jpg", readerImageUrl("a b.jpg", base))
    }

    @Test
    fun `skips data URIs, trackers and icons`() {
        assertNull(readerImageUrl("data:image/gif;base64,R0lGOD", base))
        assertNull(readerImageUrl("https://t.example.com/pixel.gif?u=1", base))
        assertNull(readerImageUrl("https://feeds.feedburner.com/~r/x/~4/abc", base))
        assertNull(readerImageUrl("https://s.w.org/images/core/emoji/15.0/72x72/1f600.png", base))
        assertNull(readerImageUrl("https://x.example.com/img/logo-32x32.png", base))
        assertNull(readerImageUrl("https://x.example.com/img/photo.jpg?w=40", base))
        assertEquals("https://x.example.com/img/photo-1200x628.jpg", readerImageUrl("https://x.example.com/img/photo-1200x628.jpg", base))
        assertNull(readerImageUrl("", base))
        assertNull(readerImageUrl("relative.jpg", null))
    }

    @Test
    fun `image sizing and sameImage matching`() {
        assertEquals(DisplayRatio(ratio = 2.0, clamped = false), displayRatio(1200, 600))
        assertEquals(DisplayRatio(ratio = 0.6, clamped = true), displayRatio(400, 2000))
        assertEquals(DisplayRatio(ratio = 16.0 / 9.0, clamped = false), displayRatio(0, 0))

        assertTrue(isTinyImage(32, 32))
        assertFalse(isTinyImage(32, 400))

        assertTrue(sameImage("https://tpucdn.com/img/abc.jpg", "http://tpucdn.com/img/abc_thm.jpg"))
        assertTrue(sameImage("https://x.com/a.jpg?w=800", "https://www.x.com/a.jpg"))
        assertFalse(sameImage("https://x.com/a.jpg", "https://x.com/b.jpg"))
    }
}
