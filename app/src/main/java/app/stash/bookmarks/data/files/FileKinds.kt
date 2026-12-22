package app.stash.bookmarks.data.files

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure helpers for files saved into Stash: which ones we can show as text, labels, a small
 * UTF-8 decoder and the chunking the viewer uses.
 * Port of `src/features/files/kinds.ts`.
 */
enum class TextFileKind {
    MARKDOWN,
    TEXT,
}

data class FileLike(
    val mimeType: String? = null,
    val fileName: String? = null,
    val filePath: String? = null,
    val title: String? = null,
)

object FileKinds {
    private val MARKDOWN_EXT = setOf("md", "markdown", "mdown", "mkd", "mkdn", "mdx")

    private val TEXT_EXT = setOf(
        "txt", "text", "log", "csv", "tsv", "json", "jsonl", "ndjson", "xml", "yaml", "yml", "toml", "ini",
        "cfg", "conf", "env", "properties", "srt", "vtt", "rst", "adoc", "org", "tex", "bib", "diff", "patch",
        "sql", "sh", "bash", "zsh", "fish", "ps1", "bat", "js", "mjs", "cjs", "jsx", "ts", "tsx", "py", "rb",
        "go", "rs", "java", "kt", "kts", "swift", "c", "h", "cc", "cpp", "hpp", "cs", "php", "lua", "dart",
        "css", "scss", "gradle", "gitignore", "dockerfile", "makefile",
    )

    private val TEXT_MIME = setOf(
        "application/json", "application/ld+json", "application/xml", "application/x-yaml", "application/yaml",
        "application/toml", "application/x-sh", "application/x-subrip", "application/javascript",
        "application/x-javascript", "application/sql", "application/x-ndjson",
    )

    private val KNOWN_MIME_EXT = mapOf(
        "application/pdf" to "pdf",
        "text/markdown" to "md",
        "text/x-markdown" to "md",
        "text/plain" to "txt",
        "text/csv" to "csv",
        "text/tab-separated-values" to "tsv",
        "application/json" to "json",
        "application/xml" to "xml",
        "text/xml" to "xml",
        "application/x-yaml" to "yaml",
        "application/yaml" to "yaml",
    )

    private val PROSE_EXT = setOf("txt", "text", "rst", "adoc", "org", "srt", "vtt")

    private val EXT_RE = Regex("""\.([a-z0-9+_-]{1,12})$""", RegexOption.IGNORE_CASE)
    private val FENCE_RE = Regex("""^\s{0,3}(`{3,}|~{3,})""")
    private val MD_FENCE_BLOCK_RE = Regex("""```[\s\S]*?(```|$)""")
    private val MD_IMAGE_RE = Regex("""!\[[^\]]*\]\([^)]*\)""")
    private val MD_LINK_RE = Regex("""\[([^\]]*)\]\([^)]*\)""")
    private val MD_HEADING_LIST_RE = Regex("""^\s{0,3}(#{1,6}|>|[-*+]|\d+\.)\s+""", RegexOption.MULTILINE)
    private val MD_INLINE_RE = Regex("""[*_`~]""")
    private val MULTI_WS_RE = Regex("""\s+""")

    /** Lower-case extension of a file name or path ("notes.MD" -> "md"), or "" when there is none. */
    fun fileExt(name: String?): String {
        if (name.isNullOrEmpty()) return ""
        val base = name.split('/', '\\').lastOrNull() ?: ""
        val m = EXT_RE.find(base)
        if (m != null) return m.groupValues[1].lowercase()
        val lower = base.lowercase()
        return if (lower == "dockerfile" || lower == "makefile") lower else ""
    }

    private fun extOf(f: FileLike): String {
        val fromPath = fileExt(f.filePath)
        if (fromPath.isNotEmpty() && fromPath != "bin") return fromPath
        return fileExt(f.fileName).ifEmpty { fileExt(f.title) }
    }

    /**
     * Markdown / plain text, or null for anything else (PDFs, images, archives, HTML).
     * The extension wins over the mime type: Android often shares `.md` files as text/plain.
     */
    fun textFileKind(f: FileLike): TextFileKind? {
        val ext = extOf(f)
        val mime = f.mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
        if (ext in MARKDOWN_EXT || mime == "text/markdown" || mime == "text/x-markdown") return TextFileKind.MARKDOWN
        if (ext == "pdf" || ext == "html" || ext == "htm" || mime.contains("html")) return null
        if (ext in TEXT_EXT || mime in TEXT_MIME) return TextFileKind.TEXT
        if (mime.startsWith("text/")) return TextFileKind.TEXT
        return null
    }

    /** Extension to store a copied file under when the name has none (mime -> ext). */
    fun extForMime(mime: String?): String? {
        val m = mime?.lowercase()?.substringBefore(';')?.trim() ?: return null
        KNOWN_MIME_EXT[m]?.let { return it }
        if (m.startsWith("image/")) {
            return m.removePrefix("image/").replace("jpeg", "jpg").replace(Regex("""\+.*$"""), "")
        }
        return null
    }

    /** "Markdown", "Text", or the extension for anything more specific (".csv", ".json"). */
    fun fileLabel(f: FileLike): String {
        val kind = textFileKind(f)
        if (kind == TextFileKind.MARKDOWN) return "Markdown"
        val ext = extOf(f)
        if (kind == TextFileKind.TEXT) {
            return if (ext.isEmpty() || ext == "txt" || ext == "text") "Text" else ".$ext"
        }
        if (ext == "pdf") return "PDF"
        return if (ext.isNotEmpty() && ext != "bin") ".$ext" else "File"
    }

    /** Short glyph for an art tile: "MD", "TXT", "CSV". */
    fun fileGlyph(f: FileLike): String {
        if (textFileKind(f) == TextFileKind.MARKDOWN) return "MD"
        val ext = extOf(f)
        return if (ext.isNotEmpty() && ext != "bin") ext.take(4).uppercase() else "FILE"
    }

    /** Code-ish and tabular text reads best in monospace; prose (.txt, .log) in the body font. */
    fun prefersMonospace(f: FileLike): Boolean {
        val ext = extOf(f)
        return ext.isNotEmpty() && ext !in PROSE_EXT
    }

    /**
     * UTF-8 -> String. A multi-byte sequence cut off at the end (we read capped chunks) is dropped
     * instead of becoming garbage; invalid bytes become U+FFFD. A leading BOM is removed.
     */
    fun decodeUtf8(bytes: ByteArray): String {
        var end = bytes.size
        var i = 1
        while (i <= 3 && end - i >= 0) {
            val b = bytes[end - i].toInt() and 0xFF
            if ((b and 0xC0) == 0x80) {
                i++
                continue
            }
            val need = when {
                b >= 0xF0 -> 4
                b >= 0xE0 -> 3
                b >= 0xC0 -> 2
                else -> 1
            }
            if (need > i) end -= i
            break
        }
        val start = if (end >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB &&
            (bytes[2].toInt() and 0xFF) == 0xBF
        ) {
            3
        } else {
            0
        }

        val sb = StringBuilder(end - start)
        var idx = start
        while (idx < end) {
            val b0 = bytes[idx].toInt() and 0xFF
            var cp = 0xFFFD
            var len = 1
            when {
                b0 < 0x80 -> cp = b0
                b0 in 0xC2..0xDF && idx + 1 < end -> {
                    val b1 = bytes[idx + 1].toInt() and 0xFF
                    if ((b1 and 0xC0) == 0x80) {
                        cp = ((b0 and 0x1F) shl 6) or (b1 and 0x3F)
                        len = 2
                    }
                }
                b0 in 0xE0..0xEF && idx + 2 < end -> {
                    val b1 = bytes[idx + 1].toInt() and 0xFF
                    val b2 = bytes[idx + 2].toInt() and 0xFF
                    if ((b1 and 0xC0) == 0x80 && (b2 and 0xC0) == 0x80) {
                        val candidate = ((b0 and 0x0F) shl 12) or ((b1 and 0x3F) shl 6) or (b2 and 0x3F)
                        if (candidate >= 0x0800 && candidate !in 0xD800..0xDFFF) {
                            cp = candidate
                            len = 3
                        }
                    }
                }
                b0 in 0xF0..0xF4 && idx + 3 < end -> {
                    val b1 = bytes[idx + 1].toInt() and 0xFF
                    val b2 = bytes[idx + 2].toInt() and 0xFF
                    val b3 = bytes[idx + 3].toInt() and 0xFF
                    if ((b1 and 0xC0) == 0x80 && (b2 and 0xC0) == 0x80 && (b3 and 0xC0) == 0x80) {
                        val candidate = ((b0 and 0x07) shl 18) or ((b1 and 0x3F) shl 12) or ((b2 and 0x3F) shl 6) or (b3 and 0x3F)
                        if (candidate in 0x10000..0x10FFFF) {
                            cp = candidate
                            len = 4
                        }
                    }
                }
            }
            if (cp > 0xFFFF) {
                sb.append(Character.toChars(cp))
            } else {
                sb.append(cp.toChar())
            }
            idx += len
        }
        return sb.toString()
    }

    /** True when the bytes look binary (NUL bytes in the first KB): don't show those as text. */
    fun looksBinary(bytes: ByteArray): Boolean {
        val n = min(bytes.size, 1024)
        for (i in 0 until n) {
            if (bytes[i].toInt() == 0) return true
        }
        return false
    }

    /** First `maxLines` lines (each capped) of a text, for card and item-page previews. */
    fun headLines(text: String, maxLines: Int, maxChars: Int = 160): String {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        return normalized
            .split('\n')
            .take(maxLines)
            .joinToString("\n") { l -> if (l.length > maxChars) "${l.take(maxChars - 1)}…" else l }
            .trimEnd()
    }

    /** A one-paragraph plain-text preview of Markdown (no markup), for compact cards. */
    fun markdownPlain(md: String, max: Int = 220): String {
        val plain = md
            .replace(MD_FENCE_BLOCK_RE, " ")
            .replace(MD_IMAGE_RE, " ")
            .replace(MD_LINK_RE, "$1")
            .replace(MD_HEADING_LIST_RE, "")
            .replace(MD_INLINE_RE, "")
            .replace(MULTI_WS_RE, " ")
            .trim()
        return if (plain.length > max) "${plain.take(max - 1)}…" else plain
    }

    /**
     * Splits plain text into list rows of about `lines` lines each, so a long file renders as a
     * virtualized list instead of one huge Text.
     */
    fun chunkText(text: String, lines: Int = 60): List<String> {
        val all = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        if (all.isEmpty()) return listOf("")
        val out = ArrayList<String>((all.size + lines - 1) / lines)
        var i = 0
        while (i < all.size) {
            out.add(all.subList(i, min(i + lines, all.size)).joinToString("\n"))
            i += lines
        }
        return if (out.isEmpty()) listOf("") else out
    }

    /**
     * Splits Markdown into blocks of roughly `target` characters, cutting only at blank lines
     * outside fenced code blocks so each chunk still parses on its own.
     */
    fun chunkMarkdown(md: String, target: Int = 3000): List<String> {
        val lines = md.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = mutableListOf<String>()
        val cur = mutableListOf<String>()
        var size = 0
        var fence: Char? = null
        for (line in lines) {
            val f = FENCE_RE.find(line)
            if (f != null) {
                val ch = f.groupValues[1][0]
                if (fence == null) fence = ch else if (ch == fence) fence = null
            }
            cur.add(line)
            size += line.length + 1
            if (fence == null && line.trim().isEmpty() && size >= target) {
                out.add(cur.joinToString("\n").trim())
                cur.clear()
                size = 0
            }
        }
        val rest = cur.joinToString("\n").trim()
        if (rest.isNotEmpty() || out.isEmpty()) out.add(rest)
        return out.filterIndexed { i, c -> c.isNotEmpty() || i == 0 }
    }

    fun formatBytes(n: Long?): String? {
        if (n == null) return null
        if (n < 1024L) return "$n B"
        if (n < 1024L * 1024L) return "${(n / 1024.0).roundToInt()} KB"
        return String.format(java.util.Locale.US, "%.1f MB", n / (1024.0 * 1024.0))
    }
}
