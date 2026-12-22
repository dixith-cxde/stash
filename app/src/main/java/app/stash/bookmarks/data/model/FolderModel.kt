package app.stash.bookmarks.data.model

import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure helpers for Folders (`dirs`).
 * Port of `src/features/folders/model.ts`.
 */
object FolderModel {
    /** A folder's seed hue: its own color, else one picked from its id. */
    fun dirSeed(d: Dir): String = d.color ?: StashModel.seedFor("dir:${d.id}")

    fun dirIcon(d: Dir): String = d.icon ?: "folder"

    /** "4 items · 2 folders" */
    fun dirSummary(d: DirNode): String {
        val parts = mutableListOf(plural(d.itemCount, "item"))
        if (d.childCount > 0) parts.add(plural(d.childCount, "folder"))
        return parts.joinToString(" · ")
    }

    /** Name for a folder made from a batch of files saved together. */
    fun batchFolderName(names: List<String>, nowMs: Long = System.currentTimeMillis()): String {
        val stems = names.map { it.replace(EXTENSION_RE, "").trim() }.filter { it.isNotEmpty() }
        var prefix = stems.firstOrNull().orEmpty()
        for (s in stems.drop(1)) {
            var i = 0
            while (i < prefix.length && i < s.length && prefix[i].lowercaseChar() == s[i].lowercaseChar()) {
                i++
            }
            prefix = prefix.substring(0, i)
        }
        prefix = prefix.replace(TRAILING_SEP_RE, "").trim()
        if (prefix.length >= 3) return prefix.take(60)
        val day = SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(nowMs))
        return "Files · $day"
    }

    private fun plural(n: Int, one: String, many: String = "${one}s"): String =
        "$n ${if (n == 1) one else many}"

    private val EXTENSION_RE = Regex("""\.[^.]+$""")
    private val TRAILING_SEP_RE = Regex("""[\s._\-–—(#\d]+$""")
}
