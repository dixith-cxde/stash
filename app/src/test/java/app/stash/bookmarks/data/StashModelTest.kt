package app.stash.bookmarks.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Port of `src/__tests__/model.test.ts`.
 */
class StashModelTest {
    private val note = """# Plan
- [x] One
- [ ] Two
* [X] Three
- not a task
Demo [[Saved Article]] and [[Other]]"""

    @Test
    fun `finds tasks with their source lines`() {
        assertEquals(
            listOf(
                StashModel.Task(line = 1, done = true, text = "One"),
                StashModel.Task(line = 2, done = false, text = "Two"),
                StashModel.Task(line = 3, done = true, text = "Three"),
            ),
            StashModel.tasksIn(note),
        )
        assertEquals(StashModel.TaskStats(total = 3, done = 2), StashModel.taskStats(note))
    }

    @Test
    fun `toggles exactly one checkbox and leaves the rest untouched`() {
        val next = StashModel.toggleTask(note, 2)
        assertEquals("- [x] Two", next.split('\n')[2])
        assertEquals(note, StashModel.toggleTask(next, 2))
        assertEquals(
            note.split('\n').filterIndexed { i, _ -> i != 2 },
            next.split('\n').filterIndexed { i, _ -> i != 2 },
        )
    }

    @Test
    fun `extracts wiki links and counts words without markup`() {
        assertEquals(listOf("Saved Article", "Other"), StashModel.wikiLinks(note))
        assertEquals(3, StashModel.wordCount("**Hello** _world_ `code`"))
    }

    @Test
    fun `formats durations and reading time`() {
        assertEquals("18:42", StashModel.formatDuration(1122))
        assertEquals("1:02:05", StashModel.formatDuration(3725))
        assertNull(StashModel.formatDuration(null))
        assertEquals(7, StashModel.readingMinutes(1600))
    }

    @Test
    fun `balances masonry columns by height`() {
        val (a, b) = StashModel.masonry(listOf(300, 100, 100, 100)) { it }
        assertEquals(listOf(300), a)
        assertEquals(listOf(100, 100, 100), b)
    }

    @Test
    fun `filters highlights only into Quotes`() {
        val h = StashModel.StashFeedItem.HighlightEntry(
            key = "h",
            at = 0L,
            highlight = HighlightWithTags(
                highlight = Highlight(id = "h", text = "q", createdAt = 0L, updatedAt = 0L),
                tags = emptyList(),
                bookmarkTitle = null,
            ),
        )
        assertTrue(StashModel.matchesFilter(h, StashModel.FeedFilter.QUOTES))
        assertFalse(StashModel.matchesFilter(h, StashModel.FeedFilter.LINKS))
        assertTrue(StashModel.matchesFilter(h, StashModel.FeedFilter.ALL))
    }
}
