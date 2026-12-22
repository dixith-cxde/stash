package app.stash.bookmarks.domain.notes

data class Selection(val start: Int, val end: Int)

/** A formatting action: wrap the selection in markers, or prefix the current line. */
data class MdFormat(
    val wrap: Pair<String, String>? = null,
    val line: String? = null,
)

/** A change the editor makes on top of what was typed: the new text and where the caret goes. */
data class Edit(val text: String, val selection: Selection)

object NoteFormat {
    private val URL_ONLY = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)
    private val CRLF_RE = Regex("""\r\n?""")
    private val ZERO_WIDTH_RE = Regex("""[\u200B-\u200D\u2060\uFEFF]""")
    private val NBSP_RE = Regex("""[\u00A0\u202F]""")
    private val BULLET_RE = Regex("""^([ \t]*)[•◦▪▫●○■□‣⁃∙·]\s*""", RegexOption.MULTILINE)
    private val BLANK_LINES_RE = Regex("""\n{3,}""")

    /** List / quote marker at the start of a line: indent, marker as typed, and the next marker. */
    private val MARKER = Regex("""^([ \t]*)([-*+] \[[ xX]] |[-*+] |(\d{1,9})([.)]) |> ?)""")
    private val CHECKLIST_RE = Regex("""\[[ xX]]""")

    /**
     * Applies a Markdown format to `text` at `sel`. Returns the new text and where the caret
     * should go: inside the markers (around the wrapped words, if any), or after a line prefix.
     */
    fun applyFormat(text: String, sel: Selection, f: MdFormat): Edit {
        val start = maxOf(0, minOf(sel.start, sel.end, text.length))
        val end = minOf(text.length, maxOf(sel.start, sel.end))
        if (f.wrap != null) {
            val (open, close) = f.wrap
            val inner = text.substring(start, end)
            return Edit(
                text = text.substring(0, start) + open + inner + close + text.substring(end),
                selection = Selection(start + open.length, start + open.length + inner.length),
            )
        }
        if (f.line != null) {
            val lineStart = if (start == 0) 0 else text.lastIndexOf('\n', start - 1) + 1
            return Edit(
                text = text.substring(0, lineStart) + f.line + text.substring(lineStart),
                selection = Selection(start + f.line.length, end + f.line.length),
            )
        }
        return Edit(text = text, selection = Selection(start, end))
    }

    /**
     * Tidies text pasted into a note: Windows line ends, non-breaking and zero-width spaces,
     * "•"-style bullets from web pages and documents (become Markdown "- "), and runs of blank
     * lines (at most one empty line between blocks).
     */
    fun cleanPaste(s: String): String =
        s.replace(CRLF_RE, "\n")
            .replace(ZERO_WIDTH_RE, "")
            .replace(NBSP_RE, " ")
            .replace(BULLET_RE, "$1- ")
            .replace(BLANK_LINES_RE, "\n\n")

    private data class Diff(val at: Int, val removed: String, val inserted: String)

    /** Where `next` differs from `prev`: the start, what was removed and what was inserted. */
    private fun diff(prev: String, next: String, sel: Selection): Diff {
        val delta = next.length - prev.length
        val at = minOf(sel.start, sel.end)
        val to = maxOf(sel.start, sel.end)
        val insertedLen = to - at + delta
        if (
            insertedLen >= 0 &&
            at <= prev.length &&
            at + insertedLen <= next.length &&
            next.substring(0, at) == prev.substring(0, at) &&
            next.substring(at + insertedLen) == prev.substring(to)
        ) {
            return Diff(at, prev.substring(at, to), next.substring(at, at + insertedLen))
        }
        var p = 0
        val minLen = minOf(prev.length, next.length)
        while (p < minLen && prev[p] == next[p]) p++
        var s = 0
        while (s < minLen - p && prev[prev.length - 1 - s] == next[next.length - 1 - s]) s++
        return Diff(
            at = p,
            removed = prev.substring(p, prev.length - s),
            inserted = next.substring(p, next.length - s),
        )
    }

    private fun nextMarker(m: MatchResult): String {
        val indent = m.groupValues[1]
        val marker = m.groupValues[2]
        val num = m.groupValues[3]
        val delim = m.groupValues[4]
        if (num.isNotEmpty()) return "$indent${num.toInt() + 1}$delim "
        if (CHECKLIST_RE.containsMatchIn(marker)) return "$indent${marker[0]} [ ] "
        return indent + marker
    }

    /**
     * What the editor should do about a change the user made (typing, paste, autocorrect), or
     * null to keep it as typed:
     * - Enter on a list, checklist, numbered or quote line starts the next item; Enter on an
     *   empty item ends the list instead.
     * - Pasted text is tidied (`cleanPaste`); pasting a lone link over selected words makes them
     *   a Markdown link.
     */
    fun smartEdit(prev: String, next: String, sel: Selection): Edit? {
        val (at, removed, inserted) = diff(prev, next, sel)

        if (inserted == "\n" && removed.isEmpty()) {
            val lineStart = if (at == 0) 0 else prev.lastIndexOf('\n', at - 1) + 1
            val before = prev.substring(lineStart, at)
            val m = MARKER.find(before) ?: return null
            val lineEnd = prev.indexOf('\n', at)
            val after = prev.substring(at, if (lineEnd == -1) prev.length else lineEnd)
            if (before.substring(m.value.length).trim().isEmpty() && after.trim().isEmpty()) {
                // An empty item: Enter ends the list (the marker goes, the line stays empty).
                val text = prev.substring(0, lineStart) + prev.substring(at)
                return Edit(text = text, selection = Selection(lineStart, lineStart))
            }
            val marker = nextMarker(m)
            val caret = at + 1 + marker.length
            return Edit(
                text = next.substring(0, at + 1) + marker + next.substring(at + 1),
                selection = Selection(caret, caret),
            )
        }

        if (inserted.length > 1) {
            val trimmed = inserted.trim()
            if (removed.isNotEmpty() && !removed.contains('\n') && !URL_ONLY.matches(removed.trim()) && URL_ONLY.matches(trimmed)) {
                val link = "[$removed]($trimmed)"
                val caret = at + link.length
                return Edit(
                    text = next.substring(0, at) + link + next.substring(at + inserted.length),
                    selection = Selection(caret, caret),
                )
            }
            val cleaned = cleanPaste(inserted)
            if (cleaned != inserted) {
                val caret = at + cleaned.length
                return Edit(
                    text = next.substring(0, at) + cleaned + next.substring(at + inserted.length),
                    selection = Selection(caret, caret),
                )
            }
        }
        return null
    }
}
