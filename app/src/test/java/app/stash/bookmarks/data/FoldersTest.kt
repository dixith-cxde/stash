package app.stash.bookmarks.data.model

import app.stash.bookmarks.data.repo.SmartFilters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Port of `src/__tests__/folders.test.ts`.
 */
class FoldersTest {
    @Test
    fun `whereForFilter dirId matches one folder`() {
        val q = SmartFilters.whereForFilter(SmartFilter(dirId = FilterField.Is("d1")), nowMs = 1_000_000L)
        assertTrue(q.sql.contains("\"dir_id\" = ?"))
        assertTrue("d1" in q.args)
    }

    @Test
    fun `whereForFilter dirId null means items in no folder`() {
        val q = SmartFilters.whereForFilter(SmartFilter(dirId = FilterField.None), nowMs = 1_000_000L)
        assertTrue(q.sql.contains("\"dir_id\" is null"))
    }

    @Test
    fun `whereForFilter dirId is independent of the collection filter`() {
        val q = SmartFilters.whereForFilter(
            SmartFilter(dirId = FilterField.Is("d1"), folderId = FilterField.Is("c1")),
            nowMs = 1_000_000L,
        )
        assertTrue(q.sql.contains("\"dir_id\" = ?"))
        assertTrue(q.sql.contains("\"folder_id\" = ?"))
    }

    @Test
    fun `batchFolderName uses shared start, trims separators, and falls back to dated name`() {
        val cal = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 5, 12, 0, 0) }
        val nowMs = cal.timeInMillis

        assertEquals(
            "Invoice",
            FolderModel.batchFolderName(listOf("Invoice 01.pdf", "Invoice 02.pdf", "Invoice 03.pdf"), nowMs),
        )
        assertEquals(
            "trip-photo",
            FolderModel.batchFolderName(listOf("trip-photo_1.jpg", "trip-photo_2.jpg"), nowMs),
        )
        assertTrue(
            FolderModel.batchFolderName(listOf("a.pdf", "notes.md"), nowMs).startsWith("Files · "),
        )
    }
}
