package app.stash.bookmarks.data.backup

import java.time.Instant

/**
 * Netscape bookmarks HTML parser and exporter.
 * Port of `src/features/backup/netscape.ts`.
 */
object NetscapeBookmarks {
    data class ImportedBookmark(
        val url: String,
        val title: String,
        val addedAt: Long? = null,
        val tags: List<String> = emptyList(),
        val folderPath: List<String> = emptyList(),
        val description: String? = null,
    )

    data class ExportItem(
        val url: String,
        val title: String,
        val createdAt: Long,
        val tags: List<String> = emptyList(),
        val folder: String? = null,
        val description: String? = null,
    )

    private val TOKEN_RE = Regex(
        """<h3\b[^>]*>([\s\S]*?)</h3>|<dl\b[^>]*>|</dl>|<a\b([^>]*)>([\s\S]*?)</a>|<dd>([^<]*)""",
        RegexOption.IGNORE_CASE,
    )
    private val STRIP_TAGS_RE = Regex("""<[^>]+>""")
    private val HTTP_SCHEME_RE = Regex("""^https?:""", RegexOption.IGNORE_CASE)
    private val HEX_ENTITY_RE = Regex("""&#x([0-9a-f]+);""", RegexOption.IGNORE_CASE)
    private val DEC_ENTITY_RE = Regex("""&#(\d+);""")
    private val NAMED_ENTITY_RE = Regex("""&([a-z0-9#]+);""", RegexOption.IGNORE_CASE)

    private val ENTITIES = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "#39" to "'",
    )

    internal fun decodeEntities(s: String): String {
        var out = HEX_ENTITY_RE.replace(s) { m ->
            val cp = m.groupValues[1].toIntOrNull(16)
            if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
        }
        out = DEC_ENTITY_RE.replace(out) { m ->
            val cp = m.groupValues[1].toIntOrNull()
            if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
        }
        out = NAMED_ENTITY_RE.replace(out) { m ->
            ENTITIES[m.groupValues[1].lowercase()] ?: m.value
        }
        return out
    }

    fun parseNetscapeBookmarks(html: String): List<ImportedBookmark> {
        val out = mutableListOf<ImportedBookmark>()
        val folderStack = mutableListOf<String>()
        var pendingFolder: String? = null
        var last: ImportedBookmark? = null

        for (m in TOKEN_RE.findAll(html)) {
            val whole = m.value
            val folderName = m.groups[1]?.value
            val attrs = m.groups[2]?.value
            val linkText = m.groups[3]?.value
            val dd = m.groups[4]?.value
            val tag = whole.take(4).lowercase()

            when {
                folderName != null -> {
                    pendingFolder = decodeEntities(folderName.replace(STRIP_TAGS_RE, "").trim())
                }
                tag.startsWith("<dl") -> {
                    folderStack.add(pendingFolder ?: "")
                    pendingFolder = null
                }
                tag == "</dl" -> {
                    if (folderStack.isNotEmpty()) folderStack.removeAt(folderStack.lastIndex)
                }
                attrs != null -> {
                    fun attr(name: String): String? =
                        Regex("""$name\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
                            .find(attrs)?.groupValues?.get(1)

                    val href = attr("href")
                    if (href == null || !HTTP_SCHEME_RE.containsMatchIn(href)) {
                        last = null
                        continue
                    }
                    val addedRaw = attr("add_date")?.toDoubleOrNull()
                    val addedAt = if (addedRaw != null && addedRaw.isFinite() && addedRaw > 0.0) {
                        val ms = if (addedRaw > 1e11) addedRaw else addedRaw * 1000.0
                        ms.toLong()
                    } else {
                        null
                    }
                    val item = ImportedBookmark(
                        url = decodeEntities(href),
                        title = decodeEntities((linkText ?: "").replace(STRIP_TAGS_RE, "").trim()).ifEmpty { href },
                        addedAt = addedAt,
                        tags = (attr("tags") ?: "")
                            .split(',')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() },
                        folderPath = folderStack.filter { it.isNotEmpty() },
                    )
                    out.add(item)
                    last = item
                }
                dd != null && last != null -> {
                    val text = decodeEntities(dd.trim())
                    if (text.isNotEmpty()) {
                        val updated = last.copy(description = text)
                        out[out.lastIndex] = updated
                        last = updated
                    }
                }
            }
        }
        return out
    }

    private fun esc(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    fun toNetscapeHtml(items: List<ExportItem>): String {
        val byFolder = LinkedHashMap<String, MutableList<ExportItem>>()
        for (i in items) {
            val key = i.folder ?: ""
            byFolder.getOrPut(key) { mutableListOf() }.add(i)
        }
        fun link(i: ExportItem): String {
            val tagsAttr = if (i.tags.isNotEmpty()) " TAGS=\"${esc(i.tags.joinToString(","))}\"" else ""
            val descLine = if (!i.description.isNullOrEmpty()) "\n<DD>${esc(i.description)}" else ""
            return "<DT><A HREF=\"${esc(i.url)}\" ADD_DATE=\"${i.createdAt / 1000L}\"$tagsAttr>${esc(i.title)}</A>$descLine"
        }
        val lines = mutableListOf(
            "<!DOCTYPE NETSCAPE-Bookmark-file-1>",
            "<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">",
            "<TITLE>Stash bookmarks</TITLE>",
            "<H1>Stash bookmarks</H1>",
            "<DL><p>",
        )
        for ((folder, list) in byFolder) {
            if (folder.isNotEmpty()) {
                lines.add("<DT><H3>${esc(folder)}</H3>")
                lines.add("<DL><p>")
                lines.addAll(list.map(::link))
                lines.add("</DL><p>")
            } else {
                lines.addAll(list.map(::link))
            }
        }
        lines.add("</DL><p>")
        return lines.joinToString("\n")
    }
}
