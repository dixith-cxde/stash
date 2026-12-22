package app.stash.bookmarks.domain.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotesFormatTest {
    private fun caret(n: Int) = Selection(n, n)

    @Test
    fun `applyFormat wraps and prefixes lines`() {
        assertEquals(
            Edit("abc****", Selection(5, 5)),
            NoteFormat.applyFormat("abc", Selection(3, 3), MdFormat(wrap = "**" to "**")),
        )
        assertEquals(
            Edit("say _hi_ now", Selection(5, 7)),
            NoteFormat.applyFormat("say hi now", Selection(4, 6), MdFormat(wrap = "_" to "_")),
        )
        assertEquals(
            Edit("one\n## two", Selection(9, 9)),
            NoteFormat.applyFormat("one\ntwo", Selection(6, 6), MdFormat(line = "## ")),
        )
        assertEquals(
            Edit("- \nx", Selection(2, 2)),
            NoteFormat.applyFormat("\nx", Selection(0, 0), MdFormat(line = "- ")),
        )
    }

    @Test
    fun `smartEdit handles Enter in lists quotes and checklists`() {
        assertEquals(
            Edit("- milk\n- ", caret(9)),
            NoteFormat.smartEdit("- milk", "- milk\n", caret(6)),
        )
        assertEquals(
            Edit("- [x] done\n- [ ] ", caret(17)),
            NoteFormat.smartEdit("- [x] done", "- [x] done\n", caret(10)),
        )
        assertEquals(
            Edit("  3. c\n  4. ", caret(12)),
            NoteFormat.smartEdit("  3. c", "  3. c\n", caret(6)),
        )
        assertEquals(
            Edit("> hi\n> ", caret(7)),
            NoteFormat.smartEdit("> hi", "> hi\n", caret(4)),
        )
        assertEquals(
            Edit("- a\n", caret(4)),
            NoteFormat.smartEdit("- a\n- ", "- a\n- \n", caret(6)),
        )
        assertNull(NoteFormat.smartEdit("hello", "hello\n", caret(5)))
        assertEquals(
            Edit("- a\n- b", caret(6)),
            NoteFormat.smartEdit("- ab", "- a\nb", caret(3)),
        )
    }

    @Test
    fun `smartEdit tidies pasted text and makes link over selection`() {
        assertEquals(
            Edit("x- one\n- two", caret(12)),
            NoteFormat.smartEdit("x", "x• one\r\n• two", caret(1)),
        )
        assertEquals(
            Edit("see [docs](https://a.dev) now", caret(25)),
            NoteFormat.smartEdit("see docs now", "see https://a.dev now", Selection(4, 8)),
        )
        assertNull(NoteFormat.smartEdit("a", "a b c", caret(1)))
        assertNull(NoteFormat.smartEdit("ab", "abc", caret(2)))
    }

    @Test
    fun `cleanPaste removes zero width nbsp and extra blank lines`() {
        assertEquals("a b\n\nc", NoteFormat.cleanPaste("a\u00A0b\u200B\n\n\n\nc"))
    }
}
