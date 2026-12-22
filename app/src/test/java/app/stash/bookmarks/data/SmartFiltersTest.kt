package app.stash.bookmarks.data.repo

import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.FilterField
import app.stash.bookmarks.data.model.SmartFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Port of `src/__tests__/filters.test.ts`.
 */
class SmartFiltersTest {
    private fun render(f: SmartFilter): SqlQuery =
        SmartFilters.whereForFilter(f, nowMs = 1_000_000L)

    @Test
    fun `toFtsQuery quotes tokens as prefix terms and drops FTS syntax`() {
        assertEquals(
            "\"react\"* \"native\"* \"c\"* \"or\"* \"foo\"* \"bar\"*",
            SmartFilters.toFtsQuery("React-Native \"c++\" OR foo:bar"),
        )
    }

    @Test
    fun `toFtsQuery returns null for punctuation-only input`() {
        assertNull(SmartFilters.toFtsQuery(" ** "))
    }

    @Test
    fun `toFtsQuery keeps non-latin letters`() {
        assertEquals("\"café\"* \"東京\"*", SmartFilters.toFtsQuery("café 東京"))
    }

    @Test
    fun `whereForFilter excludes archived items by default`() {
        val q = render(SmartFilter())
        assertTrue(q.sql.contains("\"is_archived\" = ?"))
        assertEquals(listOf<Any?>(0), q.args)
    }

    @Test
    fun `whereForFilter combines types, favorites, tags and recency`() {
        val q = render(
            SmartFilter(
                types = listOf(BookmarkType.LINK, BookmarkType.PDF),
                favorite = true,
                tagIds = listOf("t1", "t2"),
                withinDays = 1,
            ),
        )
        assertTrue(q.sql.contains("\"type\" in (?, ?)"))
        val tagSubqueries = Regex("""exists \(select 1 from "bookmark_tags"""").findAll(q.sql).count()
        assertEquals(2, tagSubqueries)
        assertTrue(q.args.containsAll(listOf("link", "pdf", 1, "t1", "t2", 1_000_000L - 86_400_000L)))
    }

    @Test
    fun `whereForFilter matches root items with folderId null`() {
        val q = render(SmartFilter(folderId = FilterField.None))
        assertTrue(q.sql.contains("\"folder_id\" is null"))
    }

    @Test
    fun `whereForFilter adds an FTS subquery for text queries`() {
        val q = render(SmartFilter(query = "hello"))
        assertTrue(q.sql.contains("bookmarks_fts match ?"))
        assertTrue(q.args.contains("\"hello\"*"))
    }
}
