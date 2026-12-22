package app.stash.bookmarks.domain.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTableTest {
    @Test
    fun `tableColumnWidths sizes columns within bounds and protects longest word`() {
        val w = NoteTable.tableColumnWidths(
            listOf(
                listOf("Id", "Description"),
                listOf("1", "A fairly long description that should hit the maximum width cap for a column"),
            ),
        )
        assertEquals(64, w[0])
        assertEquals(240, w[1])

        val single = NoteTable.tableColumnWidths(
            listOf(listOf("supercalifragilisticexpialidocious")),
            ColumnOptions(max = 100),
        )
        assertTrue(single[0] >= 100)

        assertEquals(2, NoteTable.tableColumnWidths(listOf(listOf("a"), listOf("b", "c"))).size)
        assertEquals(emptyList<Int>(), NoteTable.tableColumnWidths(emptyList()))
    }

    @Test
    fun `fitColumns stretches narrow tables and leaves wide tables`() {
        assertEquals(listOf(150, 150), NoteTable.fitColumns(listOf(100, 100), 300))
        assertEquals(listOf(300, 300), NoteTable.fitColumns(listOf(300, 300), 360))
    }
}
