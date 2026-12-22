package app.stash.bookmarks.data.backup

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Port of `src/__tests__/netscape.test.ts`.
 */
class NetscapeBookmarksTest {
    private val sampleFile = """<!DOCTYPE NETSCAPE-Bookmark-file-1>
<TITLE>Bookmarks</TITLE><H1>Bookmarks</H1>
<DL><p>
  <DT><A HREF="https://root.com" ADD_DATE="1700000000">Root link</A>
  <DT><H3 ADD_DATE="1">Work</H3>
  <DL><p>
    <DT><A HREF="https://a.com" TAGS="rn,expo">A &amp; B</A>
    <DD>Description here
    <DT><H3>Deep</H3>
    <DL><p>
      <DT><A HREF="https://deep.com">Deep</A>
    </DL><p>
  </DL><p>
  <DT><A HREF="javascript:alert(1)">Bookmarklet</A>
</DL><p>"""

    @Test
    fun `reads links with folders, tags, dates and descriptions`() {
        val items = NetscapeBookmarks.parseNetscapeBookmarks(sampleFile)
        assertEquals(3, items.size)

        assertEquals("https://root.com", items[0].url)
        assertEquals(emptyList<String>(), items[0].folderPath)
        assertEquals("Root link", items[0].title)
        assertEquals(1700000000L * 1000L, items[0].addedAt)

        assertEquals("https://a.com", items[1].url)
        assertEquals("A & B", items[1].title)
        assertEquals(listOf("rn", "expo"), items[1].tags)
        assertEquals(listOf("Work"), items[1].folderPath)
        assertEquals("Description here", items[1].description)

        assertEquals("https://deep.com", items[2].url)
        assertEquals(listOf("Work", "Deep"), items[2].folderPath)
    }

    @Test
    fun `round-trips through the exporter`() {
        val html = NetscapeBookmarks.toNetscapeHtml(
            listOf(
                NetscapeBookmarks.ExportItem(
                    url = "https://x.com/?a=1&b=2",
                    title = "X <y>",
                    createdAt = 1_000_000_000_000L,
                    tags = listOf("t1"),
                    folder = "F",
                ),
            ),
        )
        val parsed = NetscapeBookmarks.parseNetscapeBookmarks(html)
        assertEquals(1, parsed.size)
        assertEquals("https://x.com/?a=1&b=2", parsed[0].url)
        assertEquals("X <y>", parsed[0].title)
        assertEquals(listOf("t1"), parsed[0].tags)
        assertEquals(listOf("F"), parsed[0].folderPath)
    }
}
