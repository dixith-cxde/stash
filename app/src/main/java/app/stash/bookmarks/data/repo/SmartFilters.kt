package app.stash.bookmarks.data.repo

import app.stash.bookmarks.data.model.FilterField
import app.stash.bookmarks.data.model.SmartFilter

/**
 * Parameterized SQL fragment (`sql` with `?` placeholders and `args` in order).
 */
data class SqlQuery(
    val sql: String,
    val args: List<Any?>,
)

/**
 * Builds the WHERE clause for a [SmartFilter]. Kept pure so it can be unit-tested and
 * reused by smart lists, the Home type filter and the search screen.
 * Port of `src/db/filters.ts`.
 */
object SmartFilters {
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private val TOKEN_SPLIT_RE = Regex("""[^\p{L}\p{N}]+""")

    const val NEWEST_FIRST_ORDER_BY: String = "\"bookmarks\".\"created_at\" DESC"

    fun whereForFilter(
        filter: SmartFilter,
        nowMs: Long = System.currentTimeMillis(),
        fts5Enabled: Boolean = true,
    ): SqlQuery {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<Any?>()

        val archived = filter.archived ?: false
        clauses += "\"bookmarks\".\"is_archived\" = ?"
        args += if (archived) 1 else 0

        val types = filter.types
        if (!types.isNullOrEmpty()) {
            val placeholders = types.joinToString(", ") { "?" }
            clauses += "\"bookmarks\".\"type\" in ($placeholders)"
            for (t in types) args += t.wire
        }

        if (filter.favorite == true) {
            clauses += "\"bookmarks\".\"is_favorite\" = ?"
            args += 1
        }

        when (filter.unread) {
            true -> clauses += "\"bookmarks\".\"read_at\" is null"
            false -> clauses += "\"bookmarks\".\"read_at\" is not null"
            null -> Unit
        }

        when (val f = filter.folderId) {
            FilterField.Unset -> Unit
            FilterField.None -> clauses += "\"bookmarks\".\"folder_id\" is null"
            is FilterField.Is -> {
                clauses += "\"bookmarks\".\"folder_id\" = ?"
                args += f.value
            }
        }

        when (val d = filter.dirId) {
            FilterField.Unset -> Unit
            FilterField.None -> clauses += "\"bookmarks\".\"dir_id\" is null"
            is FilterField.Is -> {
                clauses += "\"bookmarks\".\"dir_id\" = ?"
                args += d.value
            }
        }

        val withinDays = filter.withinDays
        if (withinDays != null && withinDays > 0) {
            clauses += "\"bookmarks\".\"created_at\" >= ?"
            args += (nowMs - withinDays * DAY_MS)
        }

        // Every selected tag must be present (AND semantics) — matches how people narrow down.
        for (tagId in filter.tagIds.orEmpty()) {
            clauses += "exists (select 1 from \"bookmark_tags\" where \"bookmark_tags\".\"bookmark_id\" = \"bookmarks\".\"id\" and \"bookmark_tags\".\"tag_id\" = ?)"
            args += tagId
        }

        val q = filter.query
        if (!q.isNullOrBlank()) {
            if (fts5Enabled) {
                val match = toFtsQuery(q)
                if (match != null) {
                    clauses += "\"bookmarks\".rowid in (select rowid from bookmarks_fts where bookmarks_fts match ?)"
                    args += match
                }
            } else {
                val tokens = q.lowercase()
                    .split(TOKEN_SPLIT_RE)
                    .filter { it.isNotEmpty() }
                    .take(12)
                for (tok in tokens) {
                    val pat = "%$tok%"
                    clauses += "(lower(\"bookmarks\".\"title\") like ? or lower(coalesce(\"bookmarks\".\"description\", '')) like ? or lower(coalesce(\"bookmarks\".\"content\", '')) like ? or lower(coalesce(\"bookmarks\".\"note\", '')) like ? or lower(coalesce(\"bookmarks\".\"url\", '')) like ? or lower(coalesce(\"bookmarks\".\"site_name\", '')) like ?)"
                    repeat(6) { args += pat }
                }
            }
        }

        return SqlQuery(
            sql = clauses.joinToString(" and "),
            args = args,
        )
    }

    /**
     * Converts free text into a safe FTS5 query: every token becomes a quoted prefix term,
     * so user input can never produce an FTS syntax error ("c++", "foo:bar", unbalanced quotes).
     */
    fun toFtsQuery(input: String): String? {
        val tokens = input
            .lowercase()
            .split(TOKEN_SPLIT_RE)
            .filter { it.isNotEmpty() }
            .take(12)
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "\"$it\"*" }
    }
}
