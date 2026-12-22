package app.stash.bookmarks.screens.markdown

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.style.TextAlign
import app.stash.bookmarks.domain.feeds.decodeEntities

/*
 * A small GFM parser for the Markdown renderer (stands in for `marked`'s Lexer in
 * `src/features/notes/MarkdownView.tsx`). It produces the token kinds the renderer draws:
 * headings, paragraphs, quotes, lists (with tasks), fenced / indented code, rules, raw HTML and
 * tables; inline bold, italic, strike, code, links, images, breaks and inline HTML.
 * [[Wiki links]] stay in text runs; the renderer makes them tappable.
 */

/** A block token. */
@Immutable
internal sealed interface MdBlock

@Immutable
internal data class MdHeading(val depth: Int, val inline: List<MdInline>) : MdBlock

@Immutable
internal data class MdParagraph(val inline: List<MdInline>) : MdBlock

/** [text] is the quote's raw text (the short pull-quote check uses its length). */
@Immutable
internal data class MdQuote(val blocks: List<MdBlock>, val text: String) : MdBlock

@Immutable
internal class MdList(val ordered: Boolean, val start: Int, val items: List<MdListItem>) : MdBlock

/**
 * One list item. [taskIndex] is the task's document-order index among the note's toggleable
 * tasks (set by the renderer's layout pass; -1 when not counted).
 */
internal class MdListItem(val task: Boolean, val checked: Boolean, val blocks: List<MdBlock>) {
    var taskIndex: Int = -1
}

@Immutable
internal data class MdCode(val text: String, val lang: String?) : MdBlock

@Immutable
internal data object MdHr : MdBlock

@Immutable
internal data class MdHtml(val html: String) : MdBlock

@Immutable
internal data class MdCell(val inline: List<MdInline>, val text: String)

@Immutable
internal data class MdTable(
    val header: List<MdCell>,
    val align: List<TextAlign?>,
    val rows: List<List<MdCell>>,
) : MdBlock

/** An inline token. */
@Immutable
internal sealed interface MdInline

@Immutable
internal data class MdText(val text: String) : MdInline

@Immutable
internal data class MdStrong(val children: List<MdInline>) : MdInline

@Immutable
internal data class MdEm(val children: List<MdInline>) : MdInline

@Immutable
internal data class MdDel(val children: List<MdInline>) : MdInline

@Immutable
internal data class MdCodeSpan(val text: String) : MdInline

@Immutable
internal data class MdLink(val href: String, val children: List<MdInline>, val text: String) : MdInline

@Immutable
internal data class MdImage(val href: String, val alt: String, val title: String?) : MdInline

@Immutable
internal data object MdBr : MdInline

@Immutable
internal data class MdInlineHtml(val html: String) : MdInline

/** Plain text of inline tokens (port of `plainOf`). */
internal fun plainOf(tokens: List<MdInline>): String = buildString { appendPlain(tokens) }

private fun StringBuilder.appendPlain(tokens: List<MdInline>) {
    for (t in tokens) {
        when (t) {
            is MdText -> append(t.text)
            is MdStrong -> appendPlain(t.children)
            is MdEm -> appendPlain(t.children)
            is MdDel -> appendPlain(t.children)
            is MdCodeSpan -> append(t.text)
            is MdLink -> if (t.children.isNotEmpty()) appendPlain(t.children) else append(t.text)
            is MdImage -> append(t.alt)
            MdBr -> append('\n')
            is MdInlineHtml -> Unit
        }
    }
}

internal object MdParser {
    private val FENCE = Regex("""^ {0,3}(`{3,}|~{3,})\s*([^`\s]*)[^`]*$""")
    private val ATX = Regex("""^ {0,3}(#{1,6})(?:[ \t]+(.*?))?(?:[ \t]+#+)?[ \t]*$""")
    private val HR = Regex("""^ {0,3}(?:(?:-[ \t]*){3,}|(?:\*[ \t]*){3,}|(?:_[ \t]*){3,})$""")
    private val QUOTE = Regex("""^ {0,3}> ?""")
    private val LIST_ITEM = Regex("""^( {0,3})([-*+]|\d{1,9}[.)])([ \t]+|$)(.*)$""")
    private val SETEXT = Regex("""^ {0,3}(=+|-+)[ \t]*$""")
    private val TABLE_DELIM = Regex("""^ {0,3}\|?[ \t]*:?-+:?[ \t]*(\|[ \t]*:?-+:?[ \t]*)*\|?[ \t]*$""")
    private val REF_DEF = Regex("""^ {0,3}\[([^\]]+)]:[ \t]*<?(\S+?)>?(?:[ \t]+["'(](.*)["')])?[ \t]*$""")
    private val TASK = Regex("""^\[([ xX])][ \t]+""")
    private val HTML_COMMENT = Regex("""^ {0,3}<!--""")
    private val HTML_BLOCK_TAG = Regex(
        """^ {0,3}</?(address|article|aside|base|basefont|blockquote|body|caption|center|col|colgroup|dd|details|dialog|dir|div|dl|dt|fieldset|figcaption|figure|footer|form|frame|frameset|h[1-6]|head|header|hr|html|iframe|legend|li|link|main|menu|menuitem|nav|noframes|ol|optgroup|option|p|param|pre|script|search|section|style|summary|table|tbody|td|tfoot|th|thead|title|tr|track|ul)(\s|/?>|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val HTML_LONE_TAG = Regex("""^ {0,3}(<[a-zA-Z][a-zA-Z0-9-]*(\s+[^>]*)?/?>|</[a-zA-Z][a-zA-Z0-9-]*\s*>)[ \t]*$""")

    fun parse(markdown: String): List<MdBlock> {
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ").split('\n')
        val refs = HashMap<String, String>()
        val kept = ArrayList<String>(lines.size)
        var inFence = false
        for (l in lines) {
            if (FENCE.matches(l)) inFence = !inFence
            val m = if (!inFence) REF_DEF.matchEntire(l) else null
            if (m != null) {
                refs[m.groupValues[1].trim().lowercase()] = m.groupValues[2]
            } else {
                kept.add(l)
            }
        }
        return Block(refs).blocks(kept)
    }

    private class Block(val refs: Map<String, String>) {
        private val inline = InlineParser(refs)

        fun blocks(lines: List<String>): List<MdBlock> {
            val out = ArrayList<MdBlock>()
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                if (line.isBlank()) {
                    i++
                    continue
                }
                val fence = FENCE.matchEntire(line)
                if (fence != null) {
                    val marks = fence.groupValues[1]
                    val indent = indentOf(line)
                    val body = ArrayList<String>()
                    var j = i + 1
                    while (j < lines.size) {
                        val t = lines[j].trim()
                        if (t.startsWith(marks) && t.all { it == marks[0] }) break
                        body.add(stripIndent(lines[j], indent))
                        j++
                    }
                    out.add(MdCode(body.joinToString("\n"), fence.groupValues[2].ifEmpty { null }))
                    i = j + 1
                } else {
                    i = blockAt(lines, i, out)
                }
            }
            return out
        }

        /** Parses the non-fence block starting at [start]; returns the next line index. */
        private fun blockAt(lines: List<String>, start: Int, out: MutableList<MdBlock>): Int {
            val line = lines[start]
            ATX.matchEntire(line)?.let { m ->
                out.add(MdHeading(m.groupValues[1].length, inline.parse(m.groupValues[2].trim())))
                return start + 1
            }
            if (HR.matches(line)) {
                out.add(MdHr)
                return start + 1
            }
            if (QUOTE.containsMatchIn(line)) return quote(lines, start, out)
            if (LIST_ITEM.matchEntire(line) != null) return list(lines, start, out)
            if (indentOf(line) >= 4) {
                val body = ArrayList<String>()
                var j = start
                while (j < lines.size && (lines[j].isBlank() || indentOf(lines[j]) >= 4)) {
                    body.add(stripIndent(lines[j], 4))
                    j++
                }
                while (body.isNotEmpty() && body.last().isBlank()) body.removeAt(body.lastIndex)
                out.add(MdCode(body.joinToString("\n"), null))
                return j
            }
            if (HTML_COMMENT.containsMatchIn(line) || HTML_BLOCK_TAG.containsMatchIn(line) || HTML_LONE_TAG.matches(line)) {
                val body = ArrayList<String>()
                var j = start
                while (j < lines.size && lines[j].isNotBlank()) {
                    body.add(lines[j])
                    j++
                }
                out.add(MdHtml(body.joinToString("\n")))
                return j
            }
            if (start + 1 < lines.size && line.contains('|') && TABLE_DELIM.matches(lines[start + 1])) {
                val header = splitRow(line)
                val delim = splitRow(lines[start + 1])
                if (header.size == delim.size) return table(lines, start, header, delim, out)
            }
            return paragraph(lines, start, out)
        }

        private fun paragraph(lines: List<String>, start: Int, out: MutableList<MdBlock>): Int {
            val body = ArrayList<String>()
            var j = start
            while (j < lines.size) {
                val l = lines[j]
                if (l.isBlank()) break
                if (j > start) {
                    val setext = SETEXT.matchEntire(l)
                    if (setext != null) {
                        val depth = if (setext.groupValues[1][0] == '=') 1 else 2
                        out.add(MdHeading(depth, inline.parse(body.joinToString("\n") { it.trim() })))
                        return j + 1
                    }
                    if (interrupts(l)) break
                }
                body.add(l)
                j++
            }
            out.add(MdParagraph(inline.parse(body.joinToString("\n") { it.trimStart() }.trimEnd())))
            return j
        }

        /** A line that ends a paragraph without a blank line before it. */
        private fun interrupts(l: String): Boolean {
            if (ATX.matches(l) || HR.matches(l) || FENCE.matches(l) || QUOTE.containsMatchIn(l)) return true
            if (HTML_BLOCK_TAG.containsMatchIn(l) || HTML_COMMENT.containsMatchIn(l)) return true
            val m = LIST_ITEM.matchEntire(l) ?: return false
            if (m.groupValues[4].isBlank()) return false
            val marker = m.groupValues[2]
            return !marker[0].isDigit() || marker.dropLast(1) == "1"
        }

        private fun quote(lines: List<String>, start: Int, out: MutableList<MdBlock>): Int {
            val body = ArrayList<String>()
            var j = start
            while (j < lines.size) {
                val l = lines[j]
                val m = QUOTE.find(l)
                if (m != null && m.range.first == 0) {
                    body.add(l.substring(m.range.last + 1))
                } else if (l.isNotBlank() && body.isNotEmpty() && body.last().isNotBlank() && !interrupts(l)) {
                    // Lazy continuation of the quoted paragraph.
                    body.add(l)
                } else {
                    break
                }
                j++
            }
            val text = body.joinToString("\n").trim()
            out.add(MdQuote(blocks(body), text))
            return j
        }

        private fun list(lines: List<String>, start: Int, out: MutableList<MdBlock>): Int {
            val first = LIST_ITEM.matchEntire(lines[start])!!
            val ordered = first.groupValues[2][0].isDigit()
            val bulletChar = first.groupValues[2].last()
            val startNum = if (ordered) first.groupValues[2].dropLast(1).toIntOrNull() ?: 1 else 1
            val items = ArrayList<MdListItem>()
            var j = start
            while (j < lines.size) {
                val m = LIST_ITEM.matchEntire(lines[j]) ?: break
                val marker = m.groupValues[2]
                if (marker[0].isDigit() != ordered || marker.last() != bulletChar) break
                val markerIndent = m.groupValues[1].length
                val spaces = m.groupValues[3].length
                val contentIndent = markerIndent + marker.length + if (spaces in 1..4) spaces else 1
                val itemLines = ArrayList<String>()
                itemLines.add(m.groupValues[4])
                j++
                var lastBlank = false
                while (j < lines.size) {
                    val l = lines[j]
                    if (l.isBlank()) {
                        itemLines.add("")
                        lastBlank = true
                        j++
                        continue
                    }
                    val ind = indentOf(l)
                    if (ind >= contentIndent) {
                        itemLines.add(stripIndent(l, contentIndent))
                        lastBlank = false
                        j++
                        continue
                    }
                    if (LIST_ITEM.matchEntire(l) != null) break
                    if (lastBlank || interrupts(l)) break
                    // Lazy continuation line.
                    itemLines.add(l.trimStart())
                    j++
                }
                // Blank lines between items stay with the list; trailing ones end it.
                var trailingBlanks = 0
                while (itemLines.isNotEmpty() && itemLines.last().isBlank()) {
                    itemLines.removeAt(itemLines.lastIndex)
                    trailingBlanks++
                }
                var task = false
                var checked = false
                val head = itemLines.firstOrNull().orEmpty()
                TASK.find(head)?.let { t ->
                    task = true
                    checked = t.groupValues[1] != " "
                    itemLines[0] = head.substring(t.range.last + 1)
                }
                items.add(MdListItem(task, checked, blocks(itemLines)))
                if (trailingBlanks > 0) {
                    val next = lines.getOrNull(j)
                    val nm = next?.let { LIST_ITEM.matchEntire(it) }
                    if (nm == null) {
                        j -= trailingBlanks
                        break
                    }
                }
            }
            out.add(MdList(ordered, startNum, items))
            return maxOf(j, start + 1)
        }

        private fun table(
            lines: List<String>,
            start: Int,
            headerCells: List<String>,
            delim: List<String>,
            out: MutableList<MdBlock>,
        ): Int {
            val align = delim.map { d ->
                val c = d.trim()
                when {
                    c.startsWith(":") && c.endsWith(":") -> TextAlign.Center
                    c.endsWith(":") -> TextAlign.End
                    c.startsWith(":") -> TextAlign.Start
                    else -> null
                }
            }
            val header = headerCells.map { cell(it) }
            val rows = ArrayList<List<MdCell>>()
            var j = start + 2
            while (j < lines.size) {
                val l = lines[j]
                if (l.isBlank() || interrupts(l)) break
                val cells = splitRow(l)
                rows.add(List(header.size) { k -> cell(cells.getOrNull(k).orEmpty()) })
                j++
            }
            out.add(MdTable(header, align, rows))
            return j
        }

        private fun cell(raw: String): MdCell {
            val text = raw.trim().replace("\\|", "|")
            return MdCell(inline.parse(text), text)
        }
    }

    /** Splits a table row on unescaped pipes, without the outer ones. */
    private fun splitRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        var inCode = false
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < s.length && s[i + 1] == '|' -> {
                    cur.append("\\|")
                    i++
                }
                c == '`' -> {
                    inCode = !inCode
                    cur.append(c)
                }
                c == '|' && !inCode -> {
                    out.add(cur.toString())
                    cur.setLength(0)
                }
                else -> cur.append(c)
            }
            i++
        }
        out.add(cur.toString())
        return out
    }

    private fun indentOf(l: String): Int = l.length - l.trimStart(' ').length

    private fun stripIndent(l: String, n: Int): String {
        var k = 0
        while (k < n && k < l.length && l[k] == ' ') k++
        return l.substring(k)
    }
}

/** Inline Markdown (GFM subset). */
private class InlineParser(private val refs: Map<String, String>) {
    private val autolinkAngle = Regex("""^<((?:https?|mailto|ftp):[^\s<>]+)>""", RegexOption.IGNORE_CASE)
    private val inlineHtml = Regex("""^(<!--[\s\S]*?-->|</?[a-zA-Z][a-zA-Z0-9-]*(?:\s+[a-zA-Z_:][\w.:-]*(?:\s*=\s*(?:"[^"]*"|'[^']*'|[^\s"'=<>`]+))?)*\s*/?>)""")
    private val bareUrl = Regex("""^(?:https?://|www\.)[^\s<]*[^\s<?!.,:*_~'")\]]""", RegexOption.IGNORE_CASE)

    fun parse(src: String): List<MdInline> = Scanner(src).run()

    private inner class Scanner(val s: String) {
        val out = ArrayList<MdInline>()
        val text = StringBuilder()

        fun flush() {
            if (text.isNotEmpty()) {
                out.add(MdText(decodeEntities(text.toString())))
                text.setLength(0)
            }
        }

        fun emit(t: MdInline) {
            flush()
            out.add(t)
        }

        fun run(): List<MdInline> {
            var i = 0
            while (i < s.length) {
                i = step(i)
            }
            flush()
            return out
        }

        private fun prevChar(i: Int): Char? = if (i > 0) s[i - 1] else null

        /** Handles the token at [i]; returns the index after it. */
        private fun step(i: Int): Int {
            val c = s[i]
            when (c) {
                '\\' -> {
                    val n = s.getOrNull(i + 1)
                    if (n == '\n') {
                        emit(MdBr)
                        return i + 2
                    }
                    if (n != null && n in ESCAPABLE) {
                        text.append(n)
                        return i + 2
                    }
                }
                '\n' -> {
                    // Two trailing spaces make a hard break; a plain newline stays in the text.
                    var k = text.length
                    while (k > 0 && text[k - 1] == ' ') k--
                    val spaces = text.length - k
                    text.setLength(k)
                    if (spaces >= 2) emit(MdBr) else text.append('\n')
                    var j = i + 1
                    while (j < s.length && s[j] == ' ') j++
                    return j
                }
                '`' -> {
                    var run = 0
                    while (i + run < s.length && s[i + run] == '`') run++
                    val fence = "`".repeat(run)
                    var search = i + run
                    while (true) {
                        val close = s.indexOf(fence, search)
                        if (close < 0) break
                        val after = close + run
                        if (after < s.length && s[after] == '`') {
                            search = after
                            while (search < s.length && s[search] == '`') search++
                            continue
                        }
                        var code = s.substring(i + run, close).replace('\n', ' ')
                        if (code.length >= 2 && code.startsWith(" ") && code.endsWith(" ") && code.isNotBlank()) {
                            code = code.substring(1, code.length - 1)
                        }
                        emit(MdCodeSpan(code))
                        return after
                    }
                    text.append(fence)
                    return i + run
                }
                '!' -> if (s.getOrNull(i + 1) == '[') {
                    link(i + 1)?.let { (label, href, title, end) ->
                        emit(MdImage(href, decodeEntities(label), title))
                        return end
                    }
                }
                '[' -> {
                    if (s.startsWith("[[", i)) {
                        val close = s.indexOf("]]", i + 2)
                        if (close > i + 2 && s.substring(i + 2, close).none { it == '[' || it == ']' || it == '\n' }) {
                            text.append(s, i, close + 2)
                            return close + 2
                        }
                    }
                    link(i)?.let { (label, href, _, end) ->
                        val children = InlineParser(refs).parse(label)
                        emit(MdLink(href, children, decodeEntities(label)))
                        return end
                    }
                }
                '<' -> {
                    autolinkAngle.at(s, i)?.let { m ->
                        val url = m.substring(1, m.length - 1)
                        emit(MdLink(url, listOf(MdText(url)), url))
                        return i + m.length
                    }
                    inlineHtml.at(s, i)?.let { m ->
                        emit(MdInlineHtml(m))
                        return i + m.length
                    }
                }
                '*', '_' -> emphasis(i)?.let { return it }
                '~' -> strike(i)?.let { return it }
                'h', 'H', 'w', 'W' -> {
                    val p = prevChar(i)
                    if (p == null || !(p.isLetterOrDigit() || p == '/' || p == ':')) {
                        bareUrl.at(s, i)?.let { m ->
                            var url = m
                            // An unbalanced closing paren belongs to the text around the link.
                            while (url.endsWith(")") && url.count { it == ')' } > url.count { it == '(' }) url = url.dropLast(1)
                            val href = if (url.startsWith("www.", ignoreCase = true)) "http://$url" else url
                            emit(MdLink(href, listOf(MdText(url)), url))
                            return i + url.length
                        }
                    }
                }
            }
            text.append(c)
            return i + 1
        }

        /** `[label](href "title")` or `[label][ref]` at [open]; null when it is not a link. */
        private fun link(open: Int): LinkMatch? {
            var depth = 0
            var j = open
            var close = -1
            while (j < s.length) {
                val ch = s[j]
                if (ch == '\\') {
                    j += 2
                    continue
                }
                if (ch == '`') {
                    val end = s.indexOf('`', j + 1)
                    if (end > 0) {
                        j = end + 1
                        continue
                    }
                }
                if (ch == '[') depth++
                if (ch == ']') {
                    depth--
                    if (depth == 0) {
                        close = j
                        break
                    }
                }
                j++
            }
            if (close < 0) return null
            val label = s.substring(open + 1, close)
            val next = s.getOrNull(close + 1)
            if (next == '(') {
                var k = close + 2
                while (k < s.length && s[k] == ' ') k++
                val dest = StringBuilder()
                if (s.getOrNull(k) == '<') {
                    val end = s.indexOf('>', k)
                    if (end < 0) return null
                    dest.append(s, k + 1, end)
                    k = end + 1
                } else {
                    var parens = 0
                    while (k < s.length) {
                        val ch = s[k]
                        if (ch == ' ' || ch == '\n') break
                        if (ch == '(') parens++
                        if (ch == ')') {
                            if (parens == 0) break
                            parens--
                        }
                        if (ch == '\\' && k + 1 < s.length) {
                            dest.append(s[k + 1])
                            k += 2
                            continue
                        }
                        dest.append(ch)
                        k++
                    }
                }
                while (k < s.length && (s[k] == ' ' || s[k] == '\n')) k++
                var title: String? = null
                val q = s.getOrNull(k)
                if (q == '"' || q == '\'' || q == '(') {
                    val endQ = if (q == '(') ')' else q
                    val end = s.indexOf(endQ, k + 1)
                    if (end < 0) return null
                    title = decodeEntities(s.substring(k + 1, end))
                    k = end + 1
                    while (k < s.length && s[k] == ' ') k++
                }
                if (s.getOrNull(k) != ')') return null
                return LinkMatch(label, dest.toString(), title, k + 1)
            }
            if (next == '[') {
                val end = s.indexOf(']', close + 2)
                if (end > 0) {
                    val key = s.substring(close + 2, end).ifEmpty { label }.trim().lowercase()
                    refs[key]?.let { return LinkMatch(label, it, null, end + 1) }
                }
            }
            refs[label.trim().lowercase()]?.let { return LinkMatch(label, it, null, close + 1) }
            return null
        }

        private fun emphasis(i: Int): Int? {
            val c = s[i]
            var run = 0
            while (i + run < s.length && s[i + run] == c) run++
            val after = s.getOrNull(i + run)
            if (after == null || after.isWhitespace()) return null
            if (c == '_' && prevChar(i)?.isLetterOrDigit() == true) return null
            val sizes = when {
                run >= 3 -> listOf(3, 2, 1)
                run == 2 -> listOf(2, 1)
                else -> listOf(1)
            }
            for (n in sizes) {
                val close = findCloser(c, n, i + n) ?: continue
                val inner = s.substring(i + n, close)
                if (inner.isEmpty()) continue
                val children = InlineParser(refs).parse(inner)
                val node = when (n) {
                    3 -> MdStrong(listOf(MdEm(children)))
                    2 -> MdStrong(children)
                    else -> MdEm(children)
                }
                emit(node)
                return close + n
            }
            return null
        }

        /** The index of a closing run of exactly [n] [c] chars after [from], respecting code spans. */
        private fun findCloser(c: Char, n: Int, from: Int): Int? {
            var j = from
            while (j < s.length) {
                val ch = s[j]
                if (ch == '\\') {
                    j += 2
                    continue
                }
                if (ch == '`') {
                    val end = s.indexOf('`', j + 1)
                    if (end > 0) {
                        j = end + 1
                        continue
                    }
                }
                if (ch == '[' && s.startsWith("[[", j)) {
                    val end = s.indexOf("]]", j)
                    if (end > 0) {
                        j = end + 2
                        continue
                    }
                }
                if (ch == c) {
                    var run = 0
                    while (j + run < s.length && s[j + run] == c) run++
                    val before = s[j - 1]
                    val next = s.getOrNull(j + run)
                    val closes = !before.isWhitespace() &&
                        (c != '_' || next == null || !next.isLetterOrDigit())
                    if (closes && run >= n) {
                        // ***x*** style: take the closer at the end of the run.
                        return if (run == n) j else j + (run - n)
                    }
                    j += run
                    continue
                }
                j++
            }
            return null
        }

        private fun strike(i: Int): Int? {
            var run = 0
            while (i + run < s.length && s[i + run] == '~') run++
            if (run > 2) return null
            val after = s.getOrNull(i + run)
            if (after == null || after.isWhitespace()) return null
            val fence = "~".repeat(run)
            var j = i + run
            while (true) {
                val close = s.indexOf(fence, j)
                if (close < 0) return null
                val next = s.getOrNull(close + run)
                if (next == '~' || s[close - 1].isWhitespace()) {
                    j = close + run
                    continue
                }
                emit(MdDel(InlineParser(refs).parse(s.substring(i + run, close))))
                return close + run
            }
        }
    }

    /** The match of this pattern starting exactly at [index] of [input], without copying it. */
    private fun Regex.at(input: String, index: Int): String? {
        val m = toPattern().matcher(input)
        m.region(index, input.length)
        return if (m.lookingAt()) m.group() else null
    }

    private data class LinkMatch(val label: String, val href: String, val title: String?, val end: Int)

    companion object {
        private const val ESCAPABLE = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"
    }
}
