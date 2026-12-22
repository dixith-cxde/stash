package app.stash.bookmarks.data.repo

import androidx.sqlite.db.SupportSQLiteDatabase
import app.stash.bookmarks.data.db.SqlRow
import app.stash.bookmarks.data.db.StashDatabase
import app.stash.bookmarks.data.files.FileStorage
import app.stash.bookmarks.data.model.Bookmark
import app.stash.bookmarks.data.model.BookmarkList
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkTag
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.CollectionSummary
import app.stash.bookmarks.data.model.Dir
import app.stash.bookmarks.data.model.DirNode
import app.stash.bookmarks.data.model.DirOption
import app.stash.bookmarks.data.model.DirPatch
import app.stash.bookmarks.data.model.Feed
import app.stash.bookmarks.data.model.FeedFolders
import app.stash.bookmarks.data.model.FeedItem
import app.stash.bookmarks.data.model.FeedItemCreatedInfo
import app.stash.bookmarks.data.model.FeedItemWithFeed
import app.stash.bookmarks.data.model.FeedPatch
import app.stash.bookmarks.data.model.FeedWithCounts
import app.stash.bookmarks.data.model.FetchStatus
import app.stash.bookmarks.data.model.FilterField
import app.stash.bookmarks.data.model.Folder
import app.stash.bookmarks.data.model.FolderNode
import app.stash.bookmarks.data.model.FolderPatch
import app.stash.bookmarks.data.model.Highlight
import app.stash.bookmarks.data.model.HighlightColor
import app.stash.bookmarks.data.model.HighlightPatch
import app.stash.bookmarks.data.model.HighlightTag
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.data.model.ListItem
import app.stash.bookmarks.data.model.ListKind
import app.stash.bookmarks.data.model.ListWithCount
import app.stash.bookmarks.data.model.NewBookmarkInput
import app.stash.bookmarks.data.model.NewDirInput
import app.stash.bookmarks.data.model.NewFeedInput
import app.stash.bookmarks.data.model.NewFeedItemInput
import app.stash.bookmarks.data.model.NewFolderInput
import app.stash.bookmarks.data.model.NewHighlightInput
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.SavedLinkInfo
import app.stash.bookmarks.data.model.SearchResults
import app.stash.bookmarks.data.model.SiteHistory
import app.stash.bookmarks.data.model.SmartFilter
import app.stash.bookmarks.data.model.SmartHit
import app.stash.bookmarks.data.model.SmartResults
import app.stash.bookmarks.data.model.SmartScope
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.StashModel.StashFeedItem
import app.stash.bookmarks.data.model.Tag
import app.stash.bookmarks.data.model.TagWithCount
import app.stash.bookmarks.data.model.Totals
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlin.math.min

/**
 * Single data-access repository for Stash, ported 1:1 from `src/db/repo.ts`,
 * `src/features/stash/queries.ts`, and `kv` operations.
 */
class StashRepository(
    val database: StashDatabase,
    private val fileStorage: FileStorage,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    val invalidationBus: DbInvalidationBus get() = database.invalidationBus

    suspend fun ensureMigrated() = database.ensureMigrated()

    fun newId(): String = StashDatabase.newId()

    /* ------------------------------- Bookmarks -------------------------------- */

    private fun attachTags(db: SupportSQLiteDatabase, rows: List<Bookmark>): List<BookmarkWithTags> {
        if (rows.isEmpty()) return emptyList()
        val placeholders = rows.joinToString(", ") { "?" }
        val args = rows.map { it.id }
        val links = database.queryList(
            db,
            """
            SELECT bt.bookmark_id, $TAG_COLS
            FROM bookmark_tags bt
            INNER JOIN tags t ON t.id = bt.tag_id
            WHERE bt.bookmark_id IN ($placeholders)
            ORDER BY t.name ASC
            """.trimIndent(),
            args,
        ) { row ->
            row.getString(0) to mapTag(row, offset = 1)
        }
        val byBookmark = HashMap<String, MutableList<Tag>>()
        for ((bookmarkId, tag) in links) {
            byBookmark.getOrPut(bookmarkId) { mutableListOf() }.add(tag)
        }
        return rows.map { BookmarkWithTags(it, byBookmark[it.id].orEmpty()) }
    }

    suspend fun queryBookmarks(
        filter: SmartFilter = SmartFilter(),
        limit: Int = 500,
    ): List<BookmarkWithTags> = database.read { db ->
        val where = SmartFilters.whereForFilter(
            filter = filter,
            fts5Enabled = database.capabilities.hasFts5,
        )
        val sql = """
            SELECT $BOOKMARK_COLS
            FROM bookmarks
            WHERE ${where.sql}
            ORDER BY ${SmartFilters.NEWEST_FIRST_ORDER_BY}
            LIMIT ?
        """.trimIndent()
        val rows = database.queryList(db, sql, where.args + limit) { mapBookmark(it) }
        attachTags(db, rows)
    }

    fun observeBookmarks(
        filter: SmartFilter = SmartFilter(),
        limit: Int = 500,
    ): Flow<List<BookmarkWithTags>> = invalidationBus.observe { queryBookmarks(filter, limit) }

    suspend fun getBookmark(id: String): BookmarkWithTags? = database.read { db ->
        val row = database.queryFirstOrNull(
            db,
            "SELECT $BOOKMARK_COLS FROM bookmarks WHERE id = ? LIMIT 1",
            listOf(id),
        ) { mapBookmark(it) } ?: return@read null
        attachTags(db, listOf(row)).firstOrNull()
    }

    /** File URIs of every voice note. */
    suspend fun voiceNoteFilePaths(): List<String> = database.read { db ->
        database.queryList(
            db,
            "SELECT file_path FROM bookmarks WHERE mime_type LIKE 'audio/%' AND file_path IS NOT NULL",
        ) { it.getString(0) }
    }

    /** Ids of voice notes that have no transcript yet (idle or interrupted), oldest first. */
    suspend fun voiceNotesWithoutTranscript(): List<String> = database.read { db ->
        database.queryList(
            db,
            "SELECT id FROM bookmarks WHERE type = 'file' AND mime_type LIKE 'audio/%' " +
                "AND fetch_status IN ('idle', 'pending') ORDER BY created_at",
        ) { it.getString(0) }
    }

    fun observeBookmark(id: String): Flow<BookmarkWithTags?> =
        invalidationBus.observe { getBookmark(id) }

    suspend fun createBookmark(input: NewBookmarkInput): String {
        val now = System.currentTimeMillis()
        val id = input.idOverride ?: newId()
        val createdAt = input.createdAt ?: now
        val updatedAt = input.updatedAt ?: now
        val tags = input.tagIds.orEmpty().distinct()
        val tables = if (tags.isNotEmpty()) arrayOf("bookmarks", "bookmark_tags") else arrayOf("bookmarks")
        database.writeTransaction(*tables) { db ->
            database.exec(
                db,
                """
                INSERT INTO bookmarks (
                    id, type, title, description, url, content, note,
                    file_path, mime_type, file_size, thumb_path, image_url,
                    favicon, site_name, source_app, folder_id, dir_id,
                    is_favorite, is_archived, read_at, page_count, last_page,
                    word_count, duration_sec, fetch_status, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                listOf(
                    id,
                    input.type.wire,
                    input.title,
                    input.description,
                    input.url,
                    input.content,
                    input.note,
                    input.filePath,
                    input.mimeType,
                    input.fileSize,
                    input.thumbPath,
                    input.imageUrl,
                    input.favicon,
                    input.siteName,
                    input.sourceApp,
                    input.folderId,
                    input.dirId,
                    if (input.isFavorite) 1 else 0,
                    if (input.isArchived) 1 else 0,
                    input.readAt,
                    input.pageCount,
                    input.lastPage,
                    input.wordCount,
                    input.durationSec,
                    input.fetchStatus.wire,
                    createdAt,
                    updatedAt,
                ),
            )
            for (tagId in tags) {
                database.exec(
                    db,
                    "INSERT OR IGNORE INTO bookmark_tags (bookmark_id, tag_id) VALUES (?, ?)",
                    listOf(id, tagId),
                )
            }
        }
        return id
    }

    suspend fun updateBookmark(id: String, patch: BookmarkPatch) {
        val sets = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        patch.type?.let { sets += "type = ?"; args += it.wire }
        patch.title?.let { sets += "title = ?"; args += it }
        applyPatch(sets, args, "description", patch.description)
        applyPatch(sets, args, "url", patch.url)
        applyPatch(sets, args, "content", patch.content)
        applyPatch(sets, args, "note", patch.note)
        applyPatch(sets, args, "file_path", patch.filePath)
        applyPatch(sets, args, "mime_type", patch.mimeType)
        applyPatch(sets, args, "file_size", patch.fileSize)
        applyPatch(sets, args, "thumb_path", patch.thumbPath)
        applyPatch(sets, args, "image_url", patch.imageUrl)
        applyPatch(sets, args, "favicon", patch.favicon)
        applyPatch(sets, args, "site_name", patch.siteName)
        applyPatch(sets, args, "source_app", patch.sourceApp)
        applyPatch(sets, args, "folder_id", patch.folderId)
        applyPatch(sets, args, "dir_id", patch.dirId)
        patch.isFavorite?.let { sets += "is_favorite = ?"; args += if (it) 1 else 0 }
        patch.isArchived?.let { sets += "is_archived = ?"; args += if (it) 1 else 0 }
        applyPatch(sets, args, "read_at", patch.readAt)
        applyPatch(sets, args, "page_count", patch.pageCount)
        applyPatch(sets, args, "last_page", patch.lastPage)
        applyPatch(sets, args, "word_count", patch.wordCount)
        applyPatch(sets, args, "duration_sec", patch.durationSec)
        patch.fetchStatus?.let { sets += "fetch_status = ?"; args += it.wire }
        sets += "updated_at = ?"
        args += System.currentTimeMillis()
        args += id
        database.write("bookmarks") { db ->
            database.exec(db, "UPDATE bookmarks SET ${sets.joinToString(", ")} WHERE id = ?", args)
        }
    }

    /**
     * Reads real sizes from disk for rows still at null / 0.
     * Writes only `file_size` so `updated_at` is untouched.
     */
    suspend fun repairFileSizes() {
        val candidates = database.read { db ->
            database.queryList(
                db,
                "SELECT id, file_path FROM bookmarks WHERE file_path IS NOT NULL AND (file_size IS NULL OR file_size = 0)",
            ) { it.getString(0) to it.getStringOrNull(1) }
        }
        val updates = candidates.mapNotNull { (id, path) ->
            val size = fileStorage.fileSizeOf(path)
            if (size != null && size > 0L) id to size else null
        }
        if (updates.isEmpty()) return
        database.writeTransaction("bookmarks") { db ->
            for ((id, size) in updates) {
                database.exec(db, "UPDATE bookmarks SET file_size = ? WHERE id = ?", listOf(size, id))
            }
        }
    }

    suspend fun deleteBookmarks(ids: List<String>) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(", ") { "?" }
        val localFiles = database.writeTransaction("bookmarks") { db ->
            val files = database.queryList(
                db,
                "SELECT file_path, thumb_path FROM bookmarks WHERE id IN ($placeholders)",
                ids,
            ) { listOf(it.getStringOrNull(0), it.getStringOrNull(1)) }.flatten()
            database.exec(db, "DELETE FROM bookmarks WHERE id IN ($placeholders)", ids)
            files
        }
        fileStorage.deleteLocalFiles(*localFiles.toTypedArray())
        ids.forEach { fileStorage.clearPdfCache(it) }
    }

    suspend fun moveBookmarks(ids: List<String>, folderId: String?) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(", ") { "?" }
        val now = System.currentTimeMillis()
        database.write("bookmarks") { db ->
            database.exec(
                db,
                "UPDATE bookmarks SET folder_id = ?, updated_at = ? WHERE id IN ($placeholders)",
                listOf(folderId, now) + ids,
            )
        }
    }

    suspend fun setArchived(ids: List<String>, isArchived: Boolean) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(", ") { "?" }
        val now = System.currentTimeMillis()
        database.write("bookmarks") { db ->
            database.exec(
                db,
                "UPDATE bookmarks SET is_archived = ?, updated_at = ? WHERE id IN ($placeholders)",
                listOf(if (isArchived) 1 else 0, now) + ids,
            )
        }
    }

    suspend fun setRead(ids: List<String>, read: Boolean) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(", ") { "?" }
        val now = System.currentTimeMillis()
        val readAt = if (read) now else null
        database.write("bookmarks") { db ->
            database.exec(
                db,
                "UPDATE bookmarks SET read_at = ?, updated_at = ? WHERE id IN ($placeholders)",
                listOf(readAt, now) + ids,
            )
        }
    }

    suspend fun setFavorite(ids: List<String>, isFavorite: Boolean) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(", ") { "?" }
        val now = System.currentTimeMillis()
        database.write("bookmarks") { db ->
            database.exec(
                db,
                "UPDATE bookmarks SET is_favorite = ?, updated_at = ? WHERE id IN ($placeholders)",
                listOf(if (isFavorite) 1 else 0, now) + ids,
            )
        }
    }

    /** Bookmarks whose titles match exactly (case-insensitive), for `[[wiki links]]` in notes. */
    suspend fun bookmarksByTitles(titles: List<String>): Map<String, Bookmark> {
        if (titles.isEmpty()) return emptyMap()
        val lower = titles.map { it.lowercase() }
        val placeholders = lower.joinToString(", ") { "?" }
        return database.read { db ->
            val rows = database.queryList(
                db,
                "SELECT $BOOKMARK_COLS FROM bookmarks WHERE lower(title) IN ($placeholders)",
                lower,
            ) { mapBookmark(it) }
            rows.associateBy { it.title.lowercase() }
        }
    }

    suspend fun findBookmarkByUrl(url: String): Bookmark? = database.read { db ->
        database.queryFirstOrNull(
            db,
            "SELECT $BOOKMARK_COLS FROM bookmarks WHERE url = ? LIMIT 1",
            listOf(url),
        ) { mapBookmark(it) }
    }

    suspend fun bookmarksNeedingPreview(includeFailed: Boolean): List<Bookmark> = database.read { db ->
        val sql = if (includeFailed) {
            "SELECT $BOOKMARK_COLS FROM bookmarks WHERE fetch_status IN ('pending', 'failed') LIMIT 25"
        } else {
            "SELECT $BOOKMARK_COLS FROM bookmarks WHERE fetch_status = 'pending' LIMIT 25"
        }
        database.queryList(db, sql) { mapBookmark(it) }
    }

    suspend fun countsByType(): Map<BookmarkType, Int> = database.read { db ->
        database.queryList(
            db,
            "SELECT type, count(*) FROM bookmarks WHERE is_archived = 0 GROUP BY type",
        ) { BookmarkType.fromWire(it.getString(0)) to it.getInt(1) }.toMap()
    }

    /** Not-archived items nobody has opened yet (links and PDFs: the "to read" pile). */
    suspend fun countUnread(): Int = database.read { db ->
        val where = SmartFilters.whereForFilter(
            SmartFilter(unread = true),
            fts5Enabled = database.capabilities.hasFts5,
        )
        database.queryFirstOrNull(
            db,
            "SELECT count(*) FROM bookmarks WHERE (${where.sql}) AND \"bookmarks\".\"type\" IN ('link', 'pdf')",
            where.args,
        ) { it.getInt(0) } ?: 0
    }

    /** Artwork of the newest items matching a filter, for collection tiles. */
    suspend fun recentCovers(filter: SmartFilter, n: Int = 3): List<String> = database.read { db ->
        val where = SmartFilters.whereForFilter(
            filter,
            fts5Enabled = database.capabilities.hasFts5,
        )
        database.queryList(
            db,
            """
            SELECT coalesce(thumb_path, image_url)
            FROM bookmarks
            WHERE (${where.sql}) AND coalesce(thumb_path, image_url) IS NOT NULL
            ORDER BY ${SmartFilters.NEWEST_FIRST_ORDER_BY}
            LIMIT ?
            """.trimIndent(),
            where.args + n,
        ) { it.getString(0) }
    }

    /** `bookmarkId` -> number of highlights. */
    suspend fun highlightCounts(bookmarkIds: List<String>): Map<String, Int> {
        if (bookmarkIds.isEmpty()) return emptyMap()
        val placeholders = bookmarkIds.joinToString(", ") { "?" }
        return database.read { db ->
            database.queryList(
                db,
                "SELECT bookmark_id, count(*) FROM highlights WHERE bookmark_id IN ($placeholders) GROUP BY bookmark_id",
                bookmarkIds,
            ) { it.getString(0) to it.getInt(1) }.toMap()
        }
    }

    private fun sameSiteClause(host: String): Pair<String, List<Any?>> =
        "(url LIKE ? OR url LIKE ? OR url LIKE ?)" to listOf("%//$host/%", "%.$host/%", "%//$host")

    /** An existing bookmark for the same page (ignoring tracking params, www., fragments…). */
    suspend fun findDuplicate(url: String): Bookmark? {
        findBookmarkByUrl(url)?.let { return it }
        val canonical = SmartSearchHelper.canonicalUrl(url)
        val host = SmartSearchHelper.hostOf(canonical) ?: return null
        val (clause, args) = sameSiteClause(host)
        val candidates = database.read { db ->
            database.queryList(
                db,
                "SELECT $BOOKMARK_COLS FROM bookmarks WHERE $clause LIMIT 500",
                args,
            ) { mapBookmark(it) }
        }
        return candidates.firstOrNull { !it.url.isNullOrEmpty() && SmartSearchHelper.canonicalUrl(it.url) == canonical }
    }

    /** How you organised other items from this host: tagId -> uses, folderId -> items. */
    suspend fun siteHistory(host: String, excludeId: String? = null): SiteHistory {
        val (clause, baseArgs) = sameSiteClause(host)
        val siteSql = if (excludeId != null) "$clause AND bookmarks.id != ?" else clause
        val siteArgs = if (excludeId != null) baseArgs + excludeId else baseArgs
        return database.read { db ->
            val tagRows = database.queryList(
                db,
                """
                SELECT bt.tag_id, count(*)
                FROM bookmark_tags bt
                INNER JOIN bookmarks ON bookmarks.id = bt.bookmark_id
                WHERE $siteSql
                GROUP BY bt.tag_id
                """.trimIndent(),
                siteArgs,
            ) { it.getString(0) to it.getInt(1) }.toMap()
            val folderRows = database.queryList(
                db,
                """
                SELECT bookmarks.folder_id, count(*)
                FROM bookmarks
                WHERE $siteSql AND bookmarks.folder_id IS NOT NULL
                GROUP BY bookmarks.folder_id
                """.trimIndent(),
                siteArgs,
            ) { it.getString(0) to it.getInt(1) }.toMap()
            SiteHistory(tagCounts = tagRows, folderCounts = folderRows)
        }
    }

    /* ---------------------------------- Tags ---------------------------------- */

    suspend fun listTags(): List<TagWithCount> = database.read { db ->
        database.queryList(
            db,
            """
            SELECT $TAG_COLS, count(bt.bookmark_id)
            FROM tags t
            LEFT JOIN bookmark_tags bt ON bt.tag_id = t.id
            GROUP BY t.id
            ORDER BY lower(t.name) ASC
            """.trimIndent(),
        ) { row ->
            TagWithCount(tag = mapTag(row, offset = 0), count = row.getInt(5))
        }
    }

    fun observeTags(): Flow<List<TagWithCount>> = invalidationBus.observe { listTags() }

    fun normalizeTagName(name: String): String =
        name.trim().replace(Regex("^#+"), "").replace(Regex("\\s+"), "-").lowercase()

    suspend fun ensureTag(name: String): String {
        val clean = normalizeTagName(name)
        require(clean.isNotEmpty()) { "Tag name is empty" }
        val existing = database.read { db ->
            database.queryFirstOrNull(
                db,
                "SELECT id FROM tags WHERE name = ? LIMIT 1",
                listOf(clean),
            ) { it.getString(0) }
        }
        if (existing != null) return existing
        val id = newId()
        val now = System.currentTimeMillis()
        database.write("tags") { db ->
            database.exec(
                db,
                "INSERT INTO tags (id, name, color, created_at, updated_at) VALUES (?, ?, NULL, ?, ?)",
                listOf(id, clean, now, now),
            )
        }
        return id
    }

    suspend fun setBookmarkTags(bookmarkId: String, tagIds: List<String>) {
        val unique = tagIds.distinct()
        database.writeTransaction("bookmark_tags") { db ->
            database.exec(db, "DELETE FROM bookmark_tags WHERE bookmark_id = ?", listOf(bookmarkId))
            for (tagId in unique) {
                database.exec(
                    db,
                    "INSERT INTO bookmark_tags (bookmark_id, tag_id) VALUES (?, ?)",
                    listOf(bookmarkId, tagId),
                )
            }
        }
    }

    suspend fun addTagToBookmarks(bookmarkIds: List<String>, tagId: String) {
        if (bookmarkIds.isEmpty()) return
        database.writeTransaction("bookmark_tags") { db ->
            for (bookmarkId in bookmarkIds) {
                database.exec(
                    db,
                    "INSERT OR IGNORE INTO bookmark_tags (bookmark_id, tag_id) VALUES (?, ?)",
                    listOf(bookmarkId, tagId),
                )
            }
        }
    }

    suspend fun renameTag(id: String, name: String) {
        database.write("tags") { db ->
            database.exec(db, "UPDATE tags SET name = ? WHERE id = ?", listOf(normalizeTagName(name), id))
        }
    }

    suspend fun deleteTag(id: String) {
        database.write("tags") { db ->
            database.exec(db, "DELETE FROM tags WHERE id = ?", listOf(id))
        }
    }

    /* -------------------------- Collections (folders) ------------------------- */

    suspend fun folderTree(): List<FolderNode> = database.read { db ->
        database.queryList(
            db,
            """
            WITH RECURSIVE tree(id, depth, path, sortkey) AS (
                SELECT id, 0, name, printf('%08d', sort) || name FROM folders WHERE parent_id IS NULL
                UNION ALL
                SELECT f.id, t.depth + 1, t.path || ' / ' || f.name, t.sortkey || '/' || printf('%08d', f.sort) || f.name
                FROM folders f JOIN tree t ON f.parent_id = t.id
            )
            SELECT $FOLDER_COLS, tree.depth, tree.path,
                (SELECT count(*) FROM bookmarks b WHERE b.folder_id = f.id AND b.is_archived = 0) AS item_count
            FROM tree JOIN folders f ON f.id = tree.id
            ORDER BY tree.sortkey
            """.trimIndent(),
        ) { row ->
            FolderNode(
                folder = mapFolder(row, offset = 0),
                depth = row.getInt(10),
                path = row.getString(11),
                itemCount = row.getInt(12),
            )
        }
    }

    suspend fun getFolder(id: String): Folder? = database.read { db ->
        database.queryFirstOrNull(
            db,
            "SELECT $FOLDER_COLS FROM folders f WHERE f.id = ? LIMIT 1",
            listOf(id),
        ) { mapFolder(it) }
    }

    suspend fun childFolders(parentId: String?): List<Folder> = database.read { db ->
        val (sql, args) = if (parentId != null) {
            "SELECT $FOLDER_COLS FROM folders f WHERE f.parent_id = ? ORDER BY f.sort ASC, f.name ASC" to listOf(parentId)
        } else {
            "SELECT $FOLDER_COLS FROM folders f WHERE f.parent_id IS NULL ORDER BY f.sort ASC, f.name ASC" to emptyList()
        }
        database.queryList(db, sql, args) { mapFolder(it) }
    }

    suspend fun createFolder(input: NewFolderInput): String {
        val id = newId()
        val now = System.currentTimeMillis()
        database.writeTransaction("folders") { db ->
            val maxSort = database.queryFirstOrNull(db, "SELECT max(sort) FROM folders") {
                it.getIntOrNull(0)
            } ?: 0
            database.exec(
                db,
                """
                INSERT INTO folders (id, parent_id, name, shape, color, icon, sort, pinned, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
                """.trimIndent(),
                listOf(
                    id,
                    input.parentId,
                    input.name,
                    input.shape ?: "cookie9Sided",
                    input.color,
                    input.icon,
                    maxSort + 1,
                    now,
                    now,
                ),
            )
        }
        return id
    }

    suspend fun updateFolder(id: String, patch: FolderPatch) {
        val sets = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        patch.name?.let { sets += "name = ?"; args += it }
        applyPatch(sets, args, "parent_id", patch.parentId)
        patch.shape?.let { sets += "shape = ?"; args += it }
        applyPatch(sets, args, "color", patch.color)
        applyPatch(sets, args, "icon", patch.icon)
        patch.pinned?.let { sets += "pinned = ?"; args += if (it) 1 else 0 }
        sets += "updated_at = ?"
        args += System.currentTimeMillis()
        args += id
        database.write("folders") { db ->
            database.exec(db, "UPDATE folders SET ${sets.joinToString(", ")} WHERE id = ?", args)
        }
    }

    suspend fun deleteFolder(id: String) {
        database.write("folders") { db ->
            database.exec(db, "DELETE FROM folders WHERE id = ?", listOf(id))
        }
    }

    suspend fun deleteFolders(ids: List<String>) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(", ") { "?" }
        database.write("folders") { db ->
            database.exec(db, "DELETE FROM folders WHERE id IN ($placeholders)", ids)
        }
    }

    /**
     * Merges collections into [targetId]: their items (archived ones too) and sub-collections
     * move there, then the merged collections are deleted. Returns how many items moved.
     */
    suspend fun mergeFolders(targetId: String, sourceIds: List<String>): Int {
        val ids = sourceIds.filter { it != targetId }
        if (ids.isEmpty()) return 0
        val placeholders = ids.joinToString(", ") { "?" }
        val now = System.currentTimeMillis()
        return database.writeTransaction("bookmarks", "folders") { db ->
            val movedCount = database.queryFirstOrNull(
                db,
                "SELECT count(*) FROM bookmarks WHERE folder_id IN ($placeholders)",
                ids,
            ) { it.getInt(0) } ?: 0

            database.exec(
                db,
                "UPDATE bookmarks SET folder_id = ?, updated_at = ? WHERE folder_id IN ($placeholders)",
                listOf(targetId, now) + ids,
            )
            database.exec(
                db,
                "UPDATE folders SET parent_id = ?, updated_at = ? WHERE parent_id IN ($placeholders) AND id != ?",
                listOf(targetId, now) + ids + targetId,
            )
            database.exec(
                db,
                "UPDATE folders SET parent_id = NULL WHERE id = ? AND parent_id IN ($placeholders)",
                listOf(targetId) + ids,
            )
            database.exec(db, "DELETE FROM folders WHERE id IN ($placeholders)", ids)
            database.exec(db, "UPDATE folders SET updated_at = ? WHERE id = ?", listOf(now, targetId))
            movedCount
        }
    }

    /* ----------------------------- Folders (dirs) ----------------------------- */

    private fun withDirCounts(db: SupportSQLiteDatabase, rows: List<Dir>): List<DirNode> {
        if (rows.isEmpty()) return emptyList()
        val ids = rows.map { it.id }
        val idPlaceholders = ids.joinToString(", ") { "?" }

        val itemN = database.queryList(
            db,
            "SELECT dir_id, count(*) FROM bookmarks WHERE dir_id IN ($idPlaceholders) AND is_archived = 0 GROUP BY dir_id",
            ids,
        ) { it.getString(0) to it.getInt(1) }.toMap()

        val kidN = database.queryList(
            db,
            "SELECT parent_id, count(*) FROM dirs WHERE parent_id IN ($idPlaceholders) GROUP BY parent_id",
            ids,
        ) { it.getString(0) to it.getInt(1) }.toMap()

        val collectionIds = rows.mapNotNull { it.collectionId }.distinct()
        val colName = if (collectionIds.isEmpty()) {
            emptyMap()
        } else {
            val colPlaceholders = collectionIds.joinToString(", ") { "?" }
            database.queryList(
                db,
                "SELECT id, name FROM folders WHERE id IN ($colPlaceholders)",
                collectionIds,
            ) { it.getString(0) to it.getString(1) }.toMap()
        }

        val coverMap = HashMap<String, MutableList<String>>()
        if (database.capabilities.supportsWindowFunctions) {
            val covers = database.queryList(
                db,
                """
                SELECT dir_id, coalesce(thumb_path, image_url) AS uri FROM (
                    SELECT dir_id, thumb_path, image_url,
                        row_number() OVER (PARTITION BY dir_id ORDER BY created_at DESC) AS rn
                    FROM bookmarks
                    WHERE dir_id IN ($idPlaceholders) AND is_archived = 0
                        AND (thumb_path IS NOT NULL OR image_url IS NOT NULL)
                ) WHERE rn <= 3 ORDER BY dir_id, rn
                """.trimIndent(),
                ids,
            ) { it.getString(0) to it.getString(1) }
            for ((dirId, uri) in covers) {
                coverMap.getOrPut(dirId) { mutableListOf() }.add(uri)
            }
        } else {
            val covers = database.queryList(
                db,
                """
                SELECT dir_id, coalesce(thumb_path, image_url) AS uri
                FROM bookmarks
                WHERE dir_id IN ($idPlaceholders) AND is_archived = 0
                    AND (thumb_path IS NOT NULL OR image_url IS NOT NULL)
                ORDER BY created_at DESC
                """.trimIndent(),
                ids,
            ) { it.getString(0) to it.getString(1) }
            for ((dirId, uri) in covers) {
                val list = coverMap.getOrPut(dirId) { mutableListOf() }
                if (list.size < 3) list.add(uri)
            }
        }

        return rows.map { r ->
            DirNode(
                dir = r,
                itemCount = itemN[r.id] ?: 0,
                childCount = kidN[r.id] ?: 0,
                covers = coverMap[r.id].orEmpty(),
                collectionName = r.collectionId?.let { colName[it] },
            )
        }
    }

    suspend fun listDirs(
        parentId: FilterField<String> = FilterField.Unset,
        collectionId: String? = null,
    ): List<DirNode> = database.read { db ->
        val (whereSql, args) = when {
            collectionId != null -> "WHERE d.collection_id = ? AND d.parent_id IS NULL" to listOf<Any?>(collectionId)
            parentId is FilterField.Is -> "WHERE d.parent_id = ?" to listOf<Any?>(parentId.value)
            parentId is FilterField.None -> "WHERE d.parent_id IS NULL" to emptyList()
            else -> "" to emptyList()
        }
        val rows = database.queryList(
            db,
            "SELECT $DIR_COLS FROM dirs d $whereSql ORDER BY d.pinned DESC, d.sort ASC, d.name ASC",
            args,
        ) { mapDir(it) }
        withDirCounts(db, rows)
    }

    suspend fun dirTree(): List<DirOption> = database.read { db ->
        val rows = database.queryList(
            db,
            "SELECT $DIR_COLS FROM dirs d ORDER BY d.pinned DESC, d.sort ASC, d.name ASC",
        ) { mapDir(it) }
        val present = rows.mapTo(HashSet()) { it.id }
        val children = HashMap<String?, MutableList<Dir>>()
        for (r in rows) {
            val key = if (r.parentId != null && r.parentId in present) r.parentId else null
            children.getOrPut(key) { mutableListOf() }.add(r)
        }
        val out = mutableListOf<DirOption>()
        fun walk(parent: String?, depth: Int, prefix: String) {
            for (d in children[parent].orEmpty()) {
                val path = if (prefix.isNotEmpty()) "$prefix / ${d.name}" else d.name
                out.add(DirOption(dir = d, depth = depth, path = path))
                walk(d.id, depth + 1, path)
            }
        }
        walk(null, 0, "")
        out
    }

    fun observeDirTree(): Flow<List<DirOption>> = invalidationBus.observe { dirTree() }

    suspend fun getDir(id: String): Dir? = database.read { db ->
        database.queryFirstOrNull(
            db,
            "SELECT $DIR_COLS FROM dirs d WHERE d.id = ? LIMIT 1",
            listOf(id),
        ) { mapDir(it) }
    }

    /** The folder and its ancestors, outermost first (for breadcrumbs). */
    suspend fun dirPath(id: String): List<Dir> = database.read { db ->
        val chain = database.queryList(
            db,
            """
            WITH RECURSIVE up(id, parent_id, depth) AS (
                SELECT id, parent_id, 0 FROM dirs WHERE id = ?
                UNION
                SELECT d.id, d.parent_id, up.depth + 1 FROM dirs d JOIN up ON d.id = up.parent_id WHERE up.depth < 64
            )
            SELECT id, max(depth) AS depth FROM up GROUP BY id
            """.trimIndent(),
            listOf(id),
        ) { it.getString(0) to it.getInt(1) }
        if (chain.isEmpty()) return@read emptyList()
        val depthMap = chain.toMap()
        val placeholders = chain.joinToString(", ") { "?" }
        val rows = database.queryList(
            db,
            "SELECT $DIR_COLS FROM dirs d WHERE d.id IN ($placeholders)",
            chain.map { it.first },
        ) { mapDir(it) }
        rows.sortedByDescending { depthMap[it.id] ?: 0 }
    }

    suspend fun createDir(input: NewDirInput): String {
        val id = newId()
        val now = System.currentTimeMillis()
        val resolvedCollectionId: String? = when (val c = input.collectionId) {
            is Patch.Set -> c.value
            Patch.Keep -> if (input.parentId != null) getDir(input.parentId)?.collectionId else null
        }
        database.writeTransaction("dirs") { db ->
            val maxSort = database.queryFirstOrNull(db, "SELECT max(sort) FROM dirs") {
                it.getIntOrNull(0)
            } ?: 0
            database.exec(
                db,
                """
                INSERT INTO dirs (id, parent_id, collection_id, name, color, icon, sort, pinned, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
                """.trimIndent(),
                listOf(
                    id,
                    input.parentId,
                    resolvedCollectionId,
                    input.name,
                    input.color,
                    input.icon,
                    maxSort + 1,
                    now,
                    now,
                ),
            )
        }
        return id
    }

    private fun dirAndDescendants(db: SupportSQLiteDatabase, id: String): List<String> =
        database.queryList(
            db,
            """
            WITH RECURSIVE sub(id) AS (
                SELECT ?
                UNION
                SELECT d.id FROM dirs d JOIN sub ON d.parent_id = sub.id
            )
            SELECT id FROM sub
            """.trimIndent(),
            listOf(id),
        ) { it.getString(0) }

    suspend fun updateDir(id: String, patch: DirPatch) {
        if (patch.parentId is Patch.Set && patch.parentId.value != null) {
            val targetParent = patch.parentId.value
            val blocked = database.read { db -> dirAndDescendants(db, id) }
            if (targetParent in blocked) {
                throw IllegalArgumentException("A folder can’t go inside itself")
            }
        }
        val sets = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        patch.name?.let { sets += "name = ?"; args += it }
        applyPatch(sets, args, "parent_id", patch.parentId)
        applyPatch(sets, args, "collection_id", patch.collectionId)
        applyPatch(sets, args, "color", patch.color)
        applyPatch(sets, args, "icon", patch.icon)
        patch.pinned?.let { sets += "pinned = ?"; args += if (it) 1 else 0 }
        sets += "updated_at = ?"
        args += System.currentTimeMillis()
        args += id
        database.write("dirs") { db ->
            database.exec(db, "UPDATE dirs SET ${sets.joinToString(", ")} WHERE id = ?", args)
        }
    }

    suspend fun dirMoveTargets(id: String): List<DirOption> {
        val blocked = database.read { db -> dirAndDescendants(db, id).toHashSet() }
        return dirTree().filter { it.id !in blocked }
    }

    suspend fun deleteDir(id: String) {
        val dir = getDir(id) ?: return
        val now = System.currentTimeMillis()
        database.writeTransaction("dirs", "bookmarks") { db ->
            database.exec(
                db,
                "UPDATE dirs SET parent_id = ?, updated_at = ? WHERE parent_id = ?",
                listOf(dir.parentId, now, id),
            )
            database.exec(
                db,
                "UPDATE bookmarks SET dir_id = NULL, updated_at = ? WHERE dir_id = ?",
                listOf(now, id),
            )
            database.exec(db, "DELETE FROM dirs WHERE id = ?", listOf(id))
        }
    }

    suspend fun moveToDir(ids: List<String>, dirId: String?) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(", ") { "?" }
        val now = System.currentTimeMillis()
        val tables = if (dirId != null) arrayOf("bookmarks", "dirs") else arrayOf("bookmarks")
        database.writeTransaction(*tables) { db ->
            database.exec(
                db,
                "UPDATE bookmarks SET dir_id = ?, updated_at = ? WHERE id IN ($placeholders)",
                listOf(dirId, now) + ids,
            )
            if (dirId != null) {
                database.exec(db, "UPDATE dirs SET updated_at = ? WHERE id = ?", listOf(now, dirId))
            }
        }
    }

    /* --------------------------------- Lists ---------------------------------- */

    suspend fun allLists(): List<ListWithCount> = database.read { db ->
        val rows = database.queryList(
            db,
            "SELECT $LIST_COLS FROM lists l ORDER BY l.pinned DESC, l.sort ASC, l.name ASC",
        ) { mapList(it) }
        val manualCounts = database.queryList(
            db,
            "SELECT list_id, count(*) FROM list_items GROUP BY list_id",
        ) { it.getString(0) to it.getInt(1) }.toMap()

        rows.map { l ->
            val itemCount = if (l.kind == ListKind.SMART) {
                val where = SmartFilters.whereForFilter(
                    l.filter ?: SmartFilter(),
                    fts5Enabled = database.capabilities.hasFts5,
                )
                database.queryFirstOrNull(
                    db,
                    "SELECT count(*) FROM bookmarks WHERE ${where.sql}",
                    where.args,
                ) { it.getInt(0) } ?: 0
            } else {
                manualCounts[l.id] ?: 0
            }
            ListWithCount(l, itemCount)
        }
    }

    fun observeLists(): Flow<List<ListWithCount>> = invalidationBus.observe { allLists() }

    suspend fun getList(id: String): BookmarkList? = database.read { db ->
        database.queryFirstOrNull(
            db,
            "SELECT $LIST_COLS FROM lists l WHERE l.id = ? LIMIT 1",
            listOf(id),
        ) { mapList(it) }
    }

    suspend fun listBookmarks(list: BookmarkList): List<BookmarkWithTags> {
        if (list.kind == ListKind.SMART) return queryBookmarks(list.filter ?: SmartFilter())
        return database.read { db ->
            val rows = database.queryList(
                db,
                """
                SELECT $BOOKMARK_COLS
                FROM list_items li
                INNER JOIN bookmarks b ON b.id = li.bookmark_id
                WHERE li.list_id = ?
                ORDER BY li.position ASC, li.added_at DESC
                """.trimIndent(),
                listOf(list.id),
            ) { mapBookmark(it) }
            attachTags(db, rows)
        }
    }

    suspend fun createList(
        name: String,
        kind: ListKind = ListKind.MANUAL,
        filter: SmartFilter? = null,
        shape: String = "clover4Leaf",
        description: String? = null,
    ): String {
        val id = newId()
        val now = System.currentTimeMillis()
        val filterJson = filter?.let { json.encodeToString(SmartFilter.serializer(), it) }
        database.write("lists") { db ->
            database.exec(
                db,
                """
                INSERT INTO lists (id, name, description, kind, filter, shape, color, pinned, sort, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, NULL, 0, 0, ?, ?)
                """.trimIndent(),
                listOf(id, name, description, kind.wire, filterJson, shape, now, now),
            )
        }
        return id
    }

    suspend fun updateList(
        id: String,
        name: String? = null,
        description: Patch<String?> = Patch.Keep,
        filter: Patch<SmartFilter?> = Patch.Keep,
        shape: String? = null,
        pinned: Boolean? = null,
    ) {
        val sets = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        name?.let { sets += "name = ?"; args += it }
        applyPatch(sets, args, "description", description)
        when (filter) {
            Patch.Keep -> Unit
            is Patch.Set -> {
                sets += "filter = ?"
                args += filter.value?.let { json.encodeToString(SmartFilter.serializer(), it) }
            }
        }
        shape?.let { sets += "shape = ?"; args += it }
        pinned?.let { sets += "pinned = ?"; args += if (it) 1 else 0 }
        sets += "updated_at = ?"
        args += System.currentTimeMillis()
        args += id
        database.write("lists") { db ->
            database.exec(db, "UPDATE lists SET ${sets.joinToString(", ")} WHERE id = ?", args)
        }
    }

    suspend fun deleteList(id: String) {
        database.write("lists") { db ->
            database.exec(db, "DELETE FROM lists WHERE id = ?", listOf(id))
        }
    }

    suspend fun addToList(listId: String, bookmarkIds: List<String>) {
        if (bookmarkIds.isEmpty()) return
        val now = System.currentTimeMillis()
        database.writeTransaction("list_items") { db ->
            val maxPos = database.queryFirstOrNull(
                db,
                "SELECT max(position) FROM list_items WHERE list_id = ?",
                listOf(listId),
            ) { it.getIntOrNull(0) } ?: 0
            var position = maxPos + 1
            for (bookmarkId in bookmarkIds) {
                database.exec(
                    db,
                    "INSERT OR IGNORE INTO list_items (list_id, bookmark_id, position, added_at) VALUES (?, ?, ?, ?)",
                    listOf(listId, bookmarkId, position++, now),
                )
            }
        }
    }

    suspend fun removeFromList(listId: String, bookmarkIds: List<String>) {
        if (bookmarkIds.isEmpty()) return
        val placeholders = bookmarkIds.joinToString(", ") { "?" }
        database.write("list_items") { db ->
            database.exec(
                db,
                "DELETE FROM list_items WHERE list_id = ? AND bookmark_id IN ($placeholders)",
                listOf(listId) + bookmarkIds,
            )
        }
    }

    suspend fun listsContaining(bookmarkId: String): List<String> = database.read { db ->
        database.queryList(
            db,
            "SELECT list_id FROM list_items WHERE bookmark_id = ?",
            listOf(bookmarkId),
        ) { it.getString(0) }
    }

    /* ------------------------------- Highlights ------------------------------- */

    suspend fun queryHighlights(
        bookmarkId: String? = null,
        tagId: String? = null,
        query: String? = null,
        standalone: Boolean = false,
    ): List<HighlightWithTags> = database.read { db ->
        val conditions = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        if (bookmarkId != null) {
            conditions += "h.bookmark_id = ?"
            args += bookmarkId
        }
        if (standalone) {
            conditions += "h.bookmark_id IS NULL"
        }
        if (tagId != null) {
            conditions += "exists (select 1 from highlight_tags where highlight_id = h.id and tag_id = ?)"
            args += tagId
        }
        val match = query?.let { SmartFilters.toFtsQuery(it) }
        if (match != null) {
            if (database.capabilities.hasFts5) {
                conditions += "h.rowid in (select rowid from highlights_fts where highlights_fts match ?)"
                args += match
            } else {
                val tokens = query.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }.take(12)
                for (tok in tokens) {
                    val pat = "%$tok%"
                    conditions += "(lower(h.text) like ? or lower(coalesce(h.note, '')) like ? or lower(coalesce(h.source_title, '')) like ?)"
                    repeat(3) { args += pat }
                }
            }
        }
        val whereSql = if (conditions.isEmpty()) "" else "WHERE ${conditions.joinToString(" AND ")}"
        val rows = database.queryList(
            db,
            """
            SELECT $HIGHLIGHT_COLS, b.title
            FROM highlights h
            LEFT JOIN bookmarks b ON b.id = h.bookmark_id
            $whereSql
            ORDER BY h.created_at DESC
            """.trimIndent(),
            args,
        ) { row ->
            mapHighlight(row, offset = 0) to row.getStringOrNull(11)
        }
        if (rows.isEmpty()) return@read emptyList()
        val ids = rows.map { it.first.id }
        val placeholders = ids.joinToString(", ") { "?" }
        val links = database.queryList(
            db,
            """
            SELECT ht.highlight_id, $TAG_COLS
            FROM highlight_tags ht
            INNER JOIN tags t ON t.id = ht.tag_id
            WHERE ht.highlight_id IN ($placeholders)
            """.trimIndent(),
            ids,
        ) { row -> row.getString(0) to mapTag(row, offset = 1) }
        val byId = HashMap<String, MutableList<Tag>>()
        for ((hid, tag) in links) byId.getOrPut(hid) { mutableListOf() }.add(tag)
        rows.map { (h, title) ->
            HighlightWithTags(highlight = h, tags = byId[h.id].orEmpty(), bookmarkTitle = title)
        }
    }

    fun observeHighlights(
        bookmarkId: String? = null,
        tagId: String? = null,
        query: String? = null,
        standalone: Boolean = false,
    ): Flow<List<HighlightWithTags>> =
        invalidationBus.observe { queryHighlights(bookmarkId, tagId, query, standalone) }

    suspend fun getHighlight(id: String): HighlightWithTags? = database.read { db ->
        val row = database.queryFirstOrNull(
            db,
            """
            SELECT $HIGHLIGHT_COLS, b.title
            FROM highlights h
            LEFT JOIN bookmarks b ON b.id = h.bookmark_id
            WHERE h.id = ?
            LIMIT 1
            """.trimIndent(),
            listOf(id),
        ) { mapHighlight(it, offset = 0) to it.getStringOrNull(11) } ?: return@read null
        val tags = database.queryList(
            db,
            """
            SELECT $TAG_COLS
            FROM highlight_tags ht
            INNER JOIN tags t ON t.id = ht.tag_id
            WHERE ht.highlight_id = ?
            """.trimIndent(),
            listOf(id),
        ) { mapTag(it) }
        HighlightWithTags(highlight = row.first, tags = tags, bookmarkTitle = row.second)
    }

    fun observeHighlight(id: String): Flow<HighlightWithTags?> =
        invalidationBus.observe { getHighlight(id) }

    suspend fun createHighlight(input: NewHighlightInput): String {
        val id = newId()
        val now = System.currentTimeMillis()
        val tagIds = input.tagIds.orEmpty().distinct()
        val tables = if (tagIds.isNotEmpty()) arrayOf("highlights", "highlight_tags") else arrayOf("highlights")
        database.writeTransaction(*tables) { db ->
            database.exec(
                db,
                """
                INSERT INTO highlights (
                    id, bookmark_id, text, note, color, source_app, source_url, source_title, page, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                listOf(
                    id,
                    input.bookmarkId,
                    input.text,
                    input.note,
                    (input.color ?: HighlightColor.YELLOW).wire,
                    input.sourceApp,
                    input.sourceUrl,
                    input.sourceTitle,
                    input.page,
                    now,
                    now,
                ),
            )
            for (tagId in tagIds) {
                database.exec(
                    db,
                    "INSERT INTO highlight_tags (highlight_id, tag_id) VALUES (?, ?)",
                    listOf(id, tagId),
                )
            }
        }
        return id
    }

    suspend fun updateHighlight(id: String, patch: HighlightPatch) {
        val sets = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        patch.text?.let { sets += "text = ?"; args += it }
        applyPatch(sets, args, "note", patch.note)
        patch.color?.let { sets += "color = ?"; args += it.wire }
        sets += "updated_at = ?"
        args += System.currentTimeMillis()
        args += id
        database.write("highlights") { db ->
            database.exec(db, "UPDATE highlights SET ${sets.joinToString(", ")} WHERE id = ?", args)
        }
    }

    suspend fun setHighlightTags(highlightId: String, tagIds: List<String>) {
        val unique = tagIds.distinct()
        database.writeTransaction("highlight_tags") { db ->
            database.exec(db, "DELETE FROM highlight_tags WHERE highlight_id = ?", listOf(highlightId))
            for (tagId in unique) {
                database.exec(
                    db,
                    "INSERT INTO highlight_tags (highlight_id, tag_id) VALUES (?, ?)",
                    listOf(highlightId, tagId),
                )
            }
        }
    }

    suspend fun deleteHighlight(id: String) {
        database.write("highlights") { db ->
            database.exec(db, "DELETE FROM highlights WHERE id = ?", listOf(id))
        }
    }

    suspend fun deleteHighlights(ids: List<String>) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(", ") { "?" }
        database.write("highlights") { db ->
            database.exec(db, "DELETE FROM highlights WHERE id IN ($placeholders)", ids)
        }
    }

    /* --------------------------------- Search --------------------------------- */

    suspend fun search(query: String, filter: SmartFilter = SmartFilter()): SearchResults {
        val match = SmartFilters.toFtsQuery(query) ?: return SearchResults(emptyList(), emptyList())
        val foundBookmarks = database.read { db ->
            if (database.capabilities.hasFts5) {
                val ids = database.queryList(
                    db,
                    """
                    SELECT b.id FROM bookmarks_fts f
                    JOIN bookmarks b ON b.rowid = f.rowid
                    WHERE bookmarks_fts MATCH ?
                    ORDER BY bm25(bookmarks_fts, 10.0, 4.0, 1.0, 2.0, 3.0, 2.0)
                    LIMIT 200
                    """.trimIndent(),
                    listOf(match),
                ) { it.getString(0) }
                if (ids.isEmpty()) {
                    emptyList()
                } else {
                    val placeholders = ids.joinToString(", ") { "?" }
                    val where = SmartFilters.whereForFilter(
                        filter.copy(query = null),
                        fts5Enabled = true,
                    )
                    val rows = database.queryList(
                        db,
                        "SELECT $BOOKMARK_COLS FROM bookmarks WHERE id IN ($placeholders) AND (${where.sql})",
                        ids + where.args,
                    ) { mapBookmark(it) }
                    val order = ids.withIndex().associate { it.value to it.index }
                    attachTags(db, rows.sortedBy { order[it.id] ?: Int.MAX_VALUE })
                }
            } else {
                val where = SmartFilters.whereForFilter(
                    filter.copy(query = query),
                    fts5Enabled = false,
                )
                val rows = database.queryList(
                    db,
                    "SELECT $BOOKMARK_COLS FROM bookmarks WHERE ${where.sql} ORDER BY ${SmartFilters.NEWEST_FIRST_ORDER_BY} LIMIT 200",
                    where.args,
                ) { mapBookmark(it) }
                attachTags(db, rows)
            }
        }
        return SearchResults(bookmarks = foundBookmarks, highlights = queryHighlights(query = query))
    }

    /* ---------------------------------- Feeds --------------------------------- */

    suspend fun listFeeds(): List<FeedWithCounts> = database.read { db ->
        database.queryList(
            db,
            """
            SELECT $FEED_COLS,
                count(fi.id),
                coalesce(sum(case when fi.read_at is null and fi.hidden_at is null then 1 else 0 end), 0),
                max(fi.published_at)
            FROM feeds f
            LEFT JOIN feed_items fi ON fi.feed_id = f.id
            GROUP BY f.id
            ORDER BY f.title ASC
            """.trimIndent(),
        ) { row ->
            FeedWithCounts(
                feed = mapFeed(row, offset = 0),
                total = row.getInt(12),
                unread = row.getInt(13),
                latestAt = row.getLongOrNull(14),
            )
        }
    }

    fun observeFeeds(): Flow<List<FeedWithCounts>> = invalidationBus.observe { listFeeds() }

    suspend fun getFeed(id: String): Feed? = database.read { db ->
        database.queryFirstOrNull(
            db,
            "SELECT $FEED_COLS FROM feeds f WHERE f.id = ? LIMIT 1",
            listOf(id),
        ) { mapFeed(it) }
    }

    suspend fun findFeedByUrl(url: String): Feed? = database.read { db ->
        database.queryFirstOrNull(
            db,
            "SELECT $FEED_COLS FROM feeds f WHERE f.url = ? LIMIT 1",
            listOf(url),
        ) { mapFeed(it) }
    }

    suspend fun listFeedItems(feedId: String? = null): List<FeedItemWithFeed> = database.read { db ->
        val scopeSql = if (feedId != null) "and feed_items.feed_id = ?" else ""
        val scopeArgs = if (feedId != null) listOf(feedId) else emptyList()
        val extraWhere = if (feedId != null) "AND fi.feed_id = ?" else ""
        val extraArgs = if (feedId != null) listOf(feedId) else emptyList()

        database.queryList(
            db,
            """
            SELECT
                fi.id, fi.feed_id, fi.guid, fi.url, fi.title,
                substr(fi.summary, 1, 600),
                fi.author, fi.image_url, fi.published_at, fi.read_at, fi.hidden_at,
                fi.article_chars, fi.bookmark_id, fi.created_at, fi.updated_at,
                f.title, f.icon_url, f.site_url,
                coalesce(fi.article_chars, length(coalesce(fi.content, fi.summary, '')))
            FROM feed_items fi
            INNER JOIN feeds f ON f.id = fi.feed_id
            WHERE fi.hidden_at IS NULL
                AND (
                    fi.read_at IS NULL
                    OR fi.bookmark_id IS NOT NULL
                    OR fi.id IN (
                        SELECT id FROM feed_items
                        WHERE hidden_at IS NULL $scopeSql
                        ORDER BY coalesce(published_at, created_at) DESC
                        LIMIT $ALL_TAB_LIMIT
                    )
                )
                $extraWhere
            ORDER BY coalesce(fi.published_at, fi.created_at) DESC
            LIMIT 600
            """.trimIndent(),
            scopeArgs + extraArgs,
        ) { row ->
            FeedItemWithFeed(
                item = FeedItem(
                    id = row.getString(0),
                    feedId = row.getString(1),
                    guid = row.getString(2),
                    url = row.getStringOrNull(3),
                    title = row.getString(4),
                    summary = row.getStringOrNull(5),
                    content = null,
                    author = row.getStringOrNull(6),
                    imageUrl = row.getStringOrNull(7),
                    publishedAt = row.getLongOrNull(8),
                    readAt = row.getLongOrNull(9),
                    hiddenAt = row.getLongOrNull(10),
                    article = null,
                    articleChars = row.getIntOrNull(11),
                    bookmarkId = row.getStringOrNull(12),
                    createdAt = row.getLong(13),
                    updatedAt = row.getLong(14),
                ),
                feedTitle = row.getString(15),
                feedIconUrl = row.getStringOrNull(16),
                feedSiteUrl = row.getStringOrNull(17),
                chars = row.getInt(18),
            )
        }
    }

    fun observeFeedItems(feedId: String? = null): Flow<List<FeedItemWithFeed>> =
        invalidationBus.observe { listFeedItems(feedId) }

    suspend fun feedItemsCreatedSince(sinceMs: Long): List<FeedItemCreatedInfo> = database.read { db ->
        database.queryList(
            db,
            """
            SELECT fi.feed_id, f.title, fi.title, fi.created_at, fi.published_at
            FROM feed_items fi
            INNER JOIN feeds f ON f.id = fi.feed_id
            WHERE fi.created_at > ? AND fi.read_at IS NULL AND fi.hidden_at IS NULL
            LIMIT 500
            """.trimIndent(),
            listOf(sinceMs),
        ) { row ->
            FeedItemCreatedInfo(
                feedId = row.getString(0),
                feedTitle = row.getString(1),
                title = row.getString(2),
                createdAt = row.getLong(3),
                publishedAt = row.getLongOrNull(4),
            )
        }
    }

    suspend fun getFeedItem(id: String): FeedItemWithFeed? = database.read { db ->
        database.queryFirstOrNull(
            db,
            """
            SELECT $FEED_ITEM_COLS,
                f.title, f.icon_url, f.site_url,
                coalesce(fi.article_chars, length(coalesce(fi.content, fi.summary, '')))
            FROM feed_items fi
            INNER JOIN feeds f ON f.id = fi.feed_id
            WHERE fi.id = ?
            LIMIT 1
            """.trimIndent(),
            listOf(id),
        ) { row ->
            FeedItemWithFeed(
                item = mapFeedItem(row, offset = 0),
                feedTitle = row.getString(17),
                feedIconUrl = row.getStringOrNull(18),
                feedSiteUrl = row.getStringOrNull(19),
                chars = row.getInt(20),
            )
        }
    }

    suspend fun createFeed(input: NewFeedInput): String {
        val id = newId()
        val now = System.currentTimeMillis()
        database.write("feeds") { db ->
            database.exec(
                db,
                """
                INSERT INTO feeds (
                    id, url, title, site_url, description, icon_url,
                    etag, last_modified, last_fetched_at, last_error, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                listOf(
                    id,
                    input.url,
                    input.title,
                    input.siteUrl,
                    input.description,
                    input.iconUrl,
                    input.etag,
                    input.lastModified,
                    input.lastFetchedAt,
                    input.lastError,
                    now,
                    now,
                ),
            )
        }
        return id
    }

    suspend fun updateFeed(id: String, patch: FeedPatch) {
        val sets = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        patch.url?.let { sets += "url = ?"; args += it }
        patch.title?.let { sets += "title = ?"; args += it }
        applyPatch(sets, args, "site_url", patch.siteUrl)
        applyPatch(sets, args, "description", patch.description)
        applyPatch(sets, args, "icon_url", patch.iconUrl)
        applyPatch(sets, args, "etag", patch.etag)
        applyPatch(sets, args, "last_modified", patch.lastModified)
        applyPatch(sets, args, "last_fetched_at", patch.lastFetchedAt)
        applyPatch(sets, args, "last_error", patch.lastError)
        sets += "updated_at = ?"
        args += System.currentTimeMillis()
        args += id
        database.write("feeds") { db ->
            database.exec(db, "UPDATE feeds SET ${sets.joinToString(", ")} WHERE id = ?", args)
        }
    }

    suspend fun deleteFeed(id: String) {
        database.write("feeds") { db ->
            database.exec(db, "DELETE FROM feeds WHERE id = ?", listOf(id))
        }
    }

    suspend fun upsertFeedItems(feedId: String, items: List<NewFeedItemInput>): Int {
        if (items.isEmpty()) return 0
        val now = System.currentTimeMillis()
        return database.writeTransaction("feed_items") { db ->
            val guids = items.map { it.guid }.distinct()
            val seen = HashSet<String>()
            for (chunk in guids.chunked(200)) {
                val placeholders = chunk.joinToString(", ") { "?" }
                val existing = database.queryList(
                    db,
                    "SELECT guid FROM feed_items WHERE feed_id = ? AND guid IN ($placeholders)",
                    listOf(feedId) + chunk,
                ) { it.getString(0) }
                seen.addAll(existing)
            }
            val fresh = items.filter { seen.add(it.guid) }
            for (item in fresh) {
                database.exec(
                    db,
                    """
                    INSERT INTO feed_items (
                        id, feed_id, guid, url, title, summary, content, author, image_url,
                        published_at, read_at, hidden_at, article, article_chars, bookmark_id, created_at, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, ?, ?, NULL, ?, ?)
                    """.trimIndent(),
                    listOf(
                        newId(),
                        feedId,
                        item.guid,
                        item.url,
                        item.title,
                        item.summary,
                        item.content,
                        item.author,
                        item.imageUrl,
                        item.publishedAt,
                        item.article,
                        item.articleChars,
                        now,
                        now,
                    ),
                )
            }
            database.exec(
                db,
                """
                DELETE FROM feed_items WHERE feed_id = ? AND bookmark_id IS NULL AND id NOT IN (
                    SELECT id FROM feed_items WHERE feed_id = ?
                    ORDER BY coalesce(published_at, created_at) DESC LIMIT $FEED_ITEM_CAP
                )
                """.trimIndent(),
                listOf(feedId, feedId),
            )
            fresh.size
        }
    }

    suspend fun markFeedItemRead(id: String, read: Boolean = true) {
        val readAt = if (read) System.currentTimeMillis() else null
        database.write("feed_items") { db ->
            database.exec(db, "UPDATE feed_items SET read_at = ? WHERE id = ?", listOf(readAt, id))
        }
    }

    suspend fun setFeedItemHidden(id: String, hidden: Boolean = true) {
        val hiddenAt = if (hidden) System.currentTimeMillis() else null
        database.write("feed_items") { db ->
            database.exec(db, "UPDATE feed_items SET hidden_at = ? WHERE id = ?", listOf(hiddenAt, id))
        }
    }

    suspend fun setFeedItemArticle(id: String, markdown: String, chars: Int) {
        database.write("feed_items") { db ->
            database.exec(
                db,
                "UPDATE feed_items SET article = ?, article_chars = ? WHERE id = ?",
                listOf(markdown, chars, id),
            )
        }
    }

    suspend fun markAllFeedItemsRead(feedId: String? = null) {
        val now = System.currentTimeMillis()
        database.write("feed_items") { db ->
            if (feedId != null) {
                database.exec(
                    db,
                    "UPDATE feed_items SET read_at = ? WHERE read_at IS NULL AND feed_id = ?",
                    listOf(now, feedId),
                )
            } else {
                database.exec(db, "UPDATE feed_items SET read_at = ? WHERE read_at IS NULL", listOf(now))
            }
        }
    }

    suspend fun savedLinks(): List<SavedLinkInfo> = database.read { db ->
        database.queryList(
            db,
            """
            SELECT id, title, url, created_at
            FROM bookmarks
            WHERE type = 'link' AND url IS NOT NULL AND is_archived = 0
            ORDER BY created_at DESC
            """.trimIndent(),
        ) { row ->
            SavedLinkInfo(
                id = row.getString(0),
                title = row.getString(1),
                url = row.getString(2),
                createdAt = row.getLong(3),
            )
        }.filter { HTTP_URL_RE.containsMatchIn(it.url) }
    }

    suspend fun feedItemIdForBookmark(bookmarkId: String, url: String?): String? = database.read { db ->
        val linked = database.queryFirstOrNull(
            db,
            "SELECT id FROM feed_items WHERE bookmark_id = ? LIMIT 1",
            listOf(bookmarkId),
        ) { it.getString(0) }
        if (linked != null) return@read linked
        if (url == null) return@read null
        database.queryFirstOrNull(
            db,
            "SELECT id FROM feed_items WHERE url = ? LIMIT 1",
            listOf(url),
        ) { it.getString(0) }
    }

    suspend fun linkFeedItemBookmark(id: String, bookmarkId: String?) {
        database.write("feed_items") { db ->
            database.exec(db, "UPDATE feed_items SET bookmark_id = ? WHERE id = ?", listOf(bookmarkId, id))
        }
    }

    /* ------------------------------ Smart search ------------------------------ */

    private fun smartForms(terms: List<SmartSearchHelper.QueryTerm>): List<String> =
        terms.flatMap { t -> t.variants.map { it.form } }.distinct().take(40)

    private fun nameLikeSql(col: String, form: String): Pair<String, String> =
        "(' ' || replace(lower($col), '-', ' ')) like ?" to "% $form%"

    private fun smartWordExists(db: SupportSQLiteDatabase, forms: List<String>): Boolean {
        if (forms.isEmpty()) return false
        val hasFts5 = database.capabilities.hasFts5
        val checks = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        for (f in forms) {
            if (hasFts5) {
                checks += "exists (select 1 from bookmarks_vocab where term >= ? and term < ?)"
                args += f
                args += (f + TOP_UNICODE)
                checks += "exists (select 1 from highlights_vocab where term >= ? and term < ?)"
                args += f
                args += (f + TOP_UNICODE)
            }
            val (tSql, tArg) = nameLikeSql("tags.name", f)
            checks += "exists (select 1 from tags where $tSql)"
            args += tArg
            val (fSql, fArg) = nameLikeSql("folders.name", f)
            checks += "exists (select 1 from folders where $fSql)"
            args += fArg
        }
        val ok = database.queryFirstOrNull(db, "SELECT (${checks.joinToString(" OR ")}) AS ok", args) {
            it.getInt(0)
        } ?: 0
        return ok != 0
    }

    private fun smartVocab(db: SupportSQLiteDatabase, word: String): List<SmartSearchHelper.VocabWord> {
        val max = SmartSearchHelper.maxTypoDistance(word)
        val lo = word.length - max
        val hi = word.length + max
        val a = word.firstOrNull()?.toString().orEmpty()
        val b = word.getOrNull(1)?.toString().orEmpty()
        val freq = LinkedHashMap<String, Int>()
        if (database.capabilities.hasFts5) {
            val rows = database.queryList(
                db,
                """
                SELECT term, doc AS freq FROM bookmarks_vocab
                    WHERE length(term) BETWEEN ? AND ? AND (substr(term, 1, 1) = ? OR substr(term, 2, 1) = ?)
                UNION ALL
                SELECT term, doc AS freq FROM highlights_vocab
                    WHERE length(term) BETWEEN ? AND ? AND (substr(term, 1, 1) = ? OR substr(term, 2, 1) = ?)
                ORDER BY freq DESC LIMIT 3000
                """.trimIndent(),
                listOf(lo, hi, a, b, lo, hi, a, b),
            ) { SmartSearchHelper.VocabWord(it.getString(0), it.getInt(1)) }
            for (r in rows) freq[r.term] = (freq[r.term] ?: 0) + r.freq
        }
        val tagRows = database.queryList(db, "SELECT name FROM tags") { it.getString(0) }
        for (name in tagRows) {
            for (w in name.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }) {
                freq[w] = (freq[w] ?: 0) + 5
            }
        }
        return freq.map { (term, f) -> SmartSearchHelper.VocabWord(term, f) }
    }

    private fun smartCorrections(
        db: SupportSQLiteDatabase,
        terms: List<SmartSearchHelper.QueryTerm>,
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (t in terms) {
            if (SmartSearchHelper.maxTypoDistance(t.raw) == 0 ||
                smartWordExists(db, SmartSearchHelper.ownForms(t))
            ) {
                continue
            }
            val fixed = SmartSearchHelper.pickCorrection(t.raw, smartVocab(db, t.raw))
            if (fixed != null) out[t.raw] = fixed
        }
        return out
    }

    private fun smartBookmarkDocs(
        db: SupportSQLiteDatabase,
        terms: List<SmartSearchHelper.QueryTerm>,
        scope: SmartScope,
    ): Pair<List<SmartSearchHelper.SearchDoc>, Map<String, BookmarkWithTags>> {
        val types = when (scope) {
            SmartScope.ALL, SmartScope.HIGHLIGHTS -> null
            SmartScope.LINKS -> listOf(BookmarkType.LINK)
            SmartScope.PDFS -> listOf(BookmarkType.PDF)
            SmartScope.NOTES -> listOf(BookmarkType.TEXT)
        }
        val hasFts5 = database.capabilities.hasFts5
        val filter = SmartFilters.whereForFilter(
            SmartFilter(types = types),
            fts5Enabled = hasFts5,
        )
        val ranked = LinkedHashMap<String, Pair<Double?, Boolean>>()

        if (hasFts5) {
            fun pass(match: String?, all: Boolean, limit: Int) {
                if (match == null) return
                val rows = database.queryList(
                    db,
                    """
                    SELECT bookmarks.id AS id, bm25(bookmarks_fts, 10.0, 4.0, 1.0, 2.0, 3.0, 2.0) AS score
                    FROM bookmarks_fts JOIN bookmarks ON bookmarks.rowid = bookmarks_fts.rowid
                    WHERE bookmarks_fts MATCH ? AND (${filter.sql})
                    ORDER BY score
                    LIMIT ?
                    """.trimIndent(),
                    listOf(match) + filter.args + limit,
                ) { it.getString(0) to it.getDouble(1) }
                for ((id, score) in rows) {
                    if (id !in ranked) ranked[id] = score to all
                }
            }
            pass(SmartSearchHelper.toSmartFts(terms, "and"), true, SMART_CAP)
            if (terms.size > 1) pass(SmartSearchHelper.toSmartFts(terms, "or"), false, SMART_CAP / 2)
        } else {
            // Fallback candidate retrieval on devices without FTS5
            val forms = smartForms(terms)
            if (forms.isNotEmpty()) {
                val likeParts = forms.map {
                    "(lower(bookmarks.title) like ? or lower(coalesce(bookmarks.description, '')) like ? or lower(coalesce(bookmarks.content, '')) like ? or lower(coalesce(bookmarks.note, '')) like ?)"
                }
                val likeArgs = forms.flatMap { f -> List(4) { "%$f%" } }
                val rows = database.queryList(
                    db,
                    """
                    SELECT bookmarks.id FROM bookmarks
                    WHERE (${filter.sql}) AND (${likeParts.joinToString(" OR ")})
                    ORDER BY ${SmartFilters.NEWEST_FIRST_ORDER_BY}
                    LIMIT $SMART_CAP
                    """.trimIndent(),
                    filter.args + likeArgs,
                ) { it.getString(0) }
                for (id in rows) ranked[id] = null to false
            }
        }

        val forms = smartForms(terms)
        if (forms.isNotEmpty()) {
            val tagLikeParts = mutableListOf<String>()
            val tagLikeArgs = mutableListOf<Any?>()
            val folderLikeParts = mutableListOf<String>()
            val folderLikeArgs = mutableListOf<Any?>()
            for (f in forms) {
                val (tSql, tArg) = nameLikeSql("tags.name", f)
                tagLikeParts += tSql
                tagLikeArgs += tArg
                val (fSql, fArg) = nameLikeSql("folders.name", f)
                folderLikeParts += fSql
                folderLikeArgs += fArg
            }
            val named = database.queryList(
                db,
                """
                SELECT bookmarks.id FROM bookmarks
                WHERE (${filter.sql}) AND (
                    exists (
                        select 1 from bookmark_tags join tags on tags.id = bookmark_tags.tag_id
                        where bookmark_tags.bookmark_id = bookmarks.id and (${tagLikeParts.joinToString(" or ")})
                    )
                    OR exists (
                        select 1 from folders where folders.id = bookmarks.folder_id
                        and (${folderLikeParts.joinToString(" or ")})
                    )
                )
                ORDER BY ${SmartFilters.NEWEST_FIRST_ORDER_BY}
                LIMIT ${SMART_CAP / 2}
                """.trimIndent(),
                filter.args + tagLikeArgs + folderLikeArgs,
            ) { it.getString(0) }
            for (id in named) if (id !in ranked) ranked[id] = null to false
        }

        if (ranked.isEmpty()) return emptyList<SmartSearchHelper.SearchDoc>() to emptyMap()

        val idList = ranked.keys.toList()
        val placeholders = idList.joinToString(", ") { "?" }
        val loaded = attachTags(
            db,
            database.queryList(
                db,
                """
                SELECT id, type, title, description, url, substr(content, 1, $SMART_BODY_CHARS), note,
                    file_path, mime_type, file_size, thumb_path, image_url, favicon, site_name,
                    source_app, folder_id, dir_id, is_favorite, is_archived, read_at, page_count,
                    last_page, word_count, duration_sec, fetch_status, created_at, updated_at
                FROM bookmarks WHERE id IN ($placeholders)
                """.trimIndent(),
                idList,
            ) { mapBookmark(it) },
        )
        val folderNames = database.queryList(db, "SELECT id, name FROM folders") {
            it.getString(0) to it.getString(1)
        }.toMap()

        val docs = loaded.map { b ->
            val rankMeta = ranked[b.id]!!
            SmartSearchHelper.SearchDoc(
                id = "b:${b.id}",
                bm25 = rankMeta.first,
                allTerms = rankMeta.second,
                title = b.title,
                body = listOfNotNull(b.description, b.note, b.content).joinToString(" "),
                site = b.siteName,
                url = b.url,
                tags = b.tags.map { it.name },
                folder = b.folderId?.let { folderNames[it] },
                favorite = b.isFavorite,
                unread = b.readAt == null,
                createdAt = b.createdAt,
            )
        }
        return docs to loaded.associateBy { "b:${it.id}" }
    }

    private fun smartHighlightDocs(
        db: SupportSQLiteDatabase,
        terms: List<SmartSearchHelper.QueryTerm>,
    ): Pair<List<SmartSearchHelper.SearchDoc>, Map<String, HighlightWithTags>> {
        val hasFts5 = database.capabilities.hasFts5
        val ranked = LinkedHashMap<String, Pair<Double?, Boolean>>()

        if (hasFts5) {
            fun pass(match: String?, all: Boolean) {
                if (match == null) return
                val rows = database.queryList(
                    db,
                    """
                    SELECT h.id AS id, bm25(highlights_fts, 4.0, 2.0, 1.0) AS score
                    FROM highlights_fts JOIN highlights h ON h.rowid = highlights_fts.rowid
                    WHERE highlights_fts MATCH ?
                    ORDER BY score
                    LIMIT ${SMART_CAP / 2}
                    """.trimIndent(),
                    listOf(match),
                ) { it.getString(0) to it.getDouble(1) }
                for ((id, score) in rows) if (id !in ranked) ranked[id] = score to all
            }
            pass(SmartSearchHelper.toSmartFts(terms, "and"), true)
            if (terms.size > 1) pass(SmartSearchHelper.toSmartFts(terms, "or"), false)
        } else {
            val forms = smartForms(terms)
            if (forms.isNotEmpty()) {
                val likeParts = forms.map { "(lower(text) like ? or lower(coalesce(note, '')) like ?)" }
                val likeArgs = forms.flatMap { f -> listOf("%$f%", "%$f%") }
                val rows = database.queryList(
                    db,
                    "SELECT id FROM highlights WHERE ${likeParts.joinToString(" OR ")} LIMIT ${SMART_CAP / 2}",
                    likeArgs,
                ) { it.getString(0) }
                for (id in rows) ranked[id] = null to false
            }
        }

        val forms = smartForms(terms)
        if (forms.isNotEmpty()) {
            val likeParts = mutableListOf<String>()
            val likeArgs = mutableListOf<Any?>()
            for (f in forms) {
                val (sql, arg) = nameLikeSql("tags.name", f)
                likeParts += sql
                likeArgs += arg
            }
            val named = database.queryList(
                db,
                """
                SELECT ht.highlight_id
                FROM highlight_tags ht
                INNER JOIN tags ON tags.id = ht.tag_id
                WHERE ${likeParts.joinToString(" or ")}
                LIMIT ${SMART_CAP / 4}
                """.trimIndent(),
                likeArgs,
            ) { it.getString(0) }
            for (id in named) if (id !in ranked) ranked[id] = null to false
        }

        if (ranked.isEmpty()) return emptyList<SmartSearchHelper.SearchDoc>() to emptyMap()

        val idList = ranked.keys.toList()
        val placeholders = idList.joinToString(", ") { "?" }
        val rows = database.queryList(
            db,
            """
            SELECT $HIGHLIGHT_COLS, b.title
            FROM highlights h
            LEFT JOIN bookmarks b ON b.id = h.bookmark_id
            WHERE h.id IN ($placeholders)
            """.trimIndent(),
            idList,
        ) { mapHighlight(it, offset = 0) to it.getStringOrNull(11) }

        val links = database.queryList(
            db,
            """
            SELECT ht.highlight_id, $TAG_COLS
            FROM highlight_tags ht
            INNER JOIN tags t ON t.id = ht.tag_id
            WHERE ht.highlight_id IN ($placeholders)
            """.trimIndent(),
            idList,
        ) { it.getString(0) to mapTag(it, offset = 1) }
        val byId = HashMap<String, MutableList<Tag>>()
        for ((hid, tag) in links) byId.getOrPut(hid) { mutableListOf() }.add(tag)

        val outRows = LinkedHashMap<String, HighlightWithTags>()
        val docs = rows.map { (h, bookmarkTitle) ->
            val full = HighlightWithTags(h, byId[h.id].orEmpty(), bookmarkTitle)
            outRows["h:${h.id}"] = full
            val rankMeta = ranked[h.id]!!
            SmartSearchHelper.SearchDoc(
                id = "h:${h.id}",
                bm25 = rankMeta.first,
                allTerms = rankMeta.second,
                title = h.text,
                body = listOfNotNull(h.note, bookmarkTitle ?: h.sourceTitle).joinToString(" "),
                site = null,
                url = h.sourceUrl,
                tags = full.tags.map { it.name },
                folder = null,
                favorite = false,
                unread = false,
                createdAt = h.createdAt,
            )
        }
        return docs to outRows
    }

    suspend fun smartSearch(
        input: String,
        scope: SmartScope = SmartScope.ALL,
        correct: Boolean = true,
    ): SmartResults = database.read { db ->
        var terms = SmartSearchHelper.parseQuery(input)
        if (terms.isEmpty()) return@read SmartResults(emptyList(), null)
        if (correct) {
            terms = SmartSearchHelper.applyCorrections(terms, smartCorrections(db, terms))
        }

        val (bDocs, bRows) = if (scope == SmartScope.HIGHLIGHTS) {
            emptyList<SmartSearchHelper.SearchDoc>() to emptyMap()
        } else {
            smartBookmarkDocs(db, terms, scope)
        }
        val (hDocs, hRows) = if (scope == SmartScope.ALL || scope == SmartScope.HIGHLIGHTS) {
            smartHighlightDocs(db, terms)
        } else {
            emptyList<SmartSearchHelper.SearchDoc>() to emptyMap()
        }

        val ranked = SmartSearchHelper.rankDocs(terms, bDocs + hDocs).take(SMART_SHOWN)
        val hits = ranked.mapNotNull { r ->
            val bm = bRows[r.id]
            if (bm != null) {
                SmartHit.BookmarkHit(key = r.id, bookmark = bm, why = r.why)
            } else {
                val hl = hRows[r.id]
                hl?.let { SmartHit.HighlightHit(key = r.id, highlight = it, why = r.why) }
            }
        }
        SmartResults(hits = hits, corrected = SmartSearchHelper.correctedQuery(terms))
    }

    suspend fun topTags(n: Int = 5): List<TagWithCount> =
        listTags().filter { it.count > 0 }.sortedByDescending { it.count }.take(n)

    /* ------------------------ Screen queries (queries.ts) --------------------- */

    suspend fun loadCollections(): List<CollectionSummary> {
        val tree = folderTree()
        val rows = database.read { db ->
            database.queryList(
                db,
                """
                SELECT folder_id, type, count(*)
                FROM bookmarks
                WHERE folder_id IS NOT NULL AND is_archived = 0
                GROUP BY folder_id, type
                """.trimIndent(),
            ) { Triple(it.getString(0), BookmarkType.fromWire(it.getString(1)), it.getInt(2)) }
        }
        val byFolder = HashMap<String, MutableMap<BookmarkType, Int>>()
        for ((folderId, type, n) in rows) {
            byFolder.getOrPut(folderId) { LinkedHashMap() }[type] = n
        }
        return tree.filter { it.depth == 0 }.map { node ->
            CollectionSummary(node = node, byType = byFolder[node.id].orEmpty())
        }
    }

    fun observeCollections(): Flow<List<CollectionSummary>> =
        invalidationBus.observe { loadCollections() }

    suspend fun loadTotals(): Totals = database.read { db ->
        val all = database.queryFirstOrNull(db, "SELECT count(*) FROM bookmarks WHERE is_archived = 0") { it.getInt(0) } ?: 0
        val pdfs = database.queryFirstOrNull(db, "SELECT count(*) FROM bookmarks WHERE is_archived = 0 AND type = 'pdf'") { it.getInt(0) } ?: 0
        val progress = database.queryFirstOrNull(
            db,
            "SELECT count(*) FROM bookmarks WHERE is_archived = 0 AND type = 'pdf' AND last_page > 1 AND last_page < page_count",
        ) { it.getInt(0) } ?: 0
        val notes = database.queryFirstOrNull(db, "SELECT count(*) FROM bookmarks WHERE is_archived = 0 AND type = 'text'") { it.getInt(0) } ?: 0
        val hl = database.queryFirstOrNull(db, "SELECT count(*) FROM highlights WHERE bookmark_id IS NULL") { it.getInt(0) } ?: 0
        val whereUnread = SmartFilters.whereForFilter(
            SmartFilter(unread = true),
            fts5Enabled = database.capabilities.hasFts5,
        )
        val unread = database.queryFirstOrNull(
            db,
            "SELECT count(*) FROM bookmarks WHERE (${whereUnread.sql}) AND \"bookmarks\".\"type\" IN ('link', 'pdf')",
            whereUnread.args,
        ) { it.getInt(0) } ?: 0
        Totals(
            all = all,
            unread = unread,
            pdfs = pdfs,
            pdfsInProgress = progress,
            notes = notes,
            highlights = hl,
        )
    }

    fun observeTotals(): Flow<Totals> = invalidationBus.observe { loadTotals() }

    private suspend fun subtreeIds(roots: List<DirNode>): Set<String> {
        val ids = roots.mapTo(HashSet()) { it.id }
        if (roots.isEmpty()) return ids
        val tree = dirTree()
        for (d in tree) {
            if (d.parentId != null && d.parentId in ids) ids.add(d.id)
        }
        return ids
    }

    suspend fun loadFeed(
        filter: SmartFilter,
        includeHighlights: Boolean = true,
        limit: Int = 120,
        folders: FeedFolders? = null,
    ): List<StashFeedItem> {
        val dirs = when (folders) {
            null -> emptyList()
            FeedFolders.Home -> listDirs(parentId = FilterField.None)
            is FeedFolders.Collection -> listDirs(collectionId = folders.collectionId)
            is FeedFolders.Parent -> listDirs(parentId = FilterField.Is(folders.parentId))
        }
        val scoped = if (folders == FeedFolders.Home) filter.copy(dirId = FilterField.None) else filter
        var items = queryBookmarks(scoped, limit)
        if (folders is FeedFolders.Collection && dirs.isNotEmpty()) {
            val hidden = subtreeIds(dirs)
            items = items.filter { it.dirId == null || it.dirId !in hidden }
        }
        val counts = highlightCounts(items.map { it.id })
        val hls = if (includeHighlights) queryHighlights(standalone = true).take(40) else emptyList()
        return StashModel.mergeFeed(items, hls, counts, dirs)
    }

    fun observeFeed(
        filter: SmartFilter,
        includeHighlights: Boolean = true,
        limit: Int = 120,
        folders: FeedFolders? = null,
    ): Flow<List<StashFeedItem>> =
        invalidationBus.observe { loadFeed(filter, includeHighlights, limit, folders) }

    suspend fun inboxCount(): Int = database.read { db ->
        val where = SmartFilters.whereForFilter(
            SmartFilter(),
            fts5Enabled = database.capabilities.hasFts5,
        )
        database.queryFirstOrNull(
            db,
            "SELECT count(*) FROM bookmarks WHERE \"bookmarks\".\"folder_id\" IS NULL AND (${where.sql})",
            where.args,
        ) { it.getInt(0) } ?: 0
    }

    /* -------------------------------- KV Store -------------------------------- */

    suspend fun getKv(key: String): String? = database.read { db ->
        database.queryFirstOrNull(db, "SELECT value FROM kv WHERE key = ? LIMIT 1", listOf(key)) {
            it.getStringOrNull(0)
        }
    }

    suspend fun setKv(key: String, value: String) {
        database.write("kv") { db ->
            database.exec(
                db,
                "INSERT INTO kv (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                listOf(key, value),
            )
        }
    }

    suspend fun removeKv(key: String) {
        database.write("kv") { db ->
            database.exec(db, "DELETE FROM kv WHERE key = ?", listOf(key))
        }
    }

    /* ------------------------------ Backup Dump/Load -------------------------- */

    internal suspend fun dumpAllTables(): BackupTables = database.read { db ->
        BackupTables(
            folders = database.queryList(db, "SELECT $FOLDER_COLS FROM folders f") { mapFolder(it) },
            dirs = database.queryList(db, "SELECT $DIR_COLS FROM dirs d") { mapDir(it) },
            bookmarks = database.queryList(db, "SELECT $BOOKMARK_COLS FROM bookmarks") { mapBookmark(it) },
            tags = database.queryList(db, "SELECT $TAG_COLS FROM tags t") { mapTag(it) },
            bookmarkTags = database.queryList(db, "SELECT bookmark_id, tag_id FROM bookmark_tags") {
                BookmarkTag(it.getString(0), it.getString(1))
            },
            lists = database.queryList(db, "SELECT $LIST_COLS FROM lists l") { mapList(it) },
            listItems = database.queryList(db, "SELECT list_id, bookmark_id, position, added_at FROM list_items") {
                ListItem(it.getString(0), it.getString(1), it.getInt(2), it.getLong(3))
            },
            highlights = database.queryList(db, "SELECT $HIGHLIGHT_COLS FROM highlights h") { mapHighlight(it) },
            highlightTags = database.queryList(db, "SELECT highlight_id, tag_id FROM highlight_tags") {
                HighlightTag(it.getString(0), it.getString(1))
            },
            feeds = database.queryList(db, "SELECT $FEED_COLS FROM feeds f") { mapFeed(it) },
        )
    }

    internal suspend fun insertBackupTables(tables: BackupTables) {
        database.writeTransaction(
            "folders", "dirs", "bookmarks", "tags", "bookmark_tags",
            "lists", "list_items", "highlights", "highlight_tags", "feeds",
        ) { db ->
            val sortedFolders = tables.folders.sortedBy { if (it.parentId != null) 1 else 0 }
            for (f in sortedFolders) {
                database.exec(
                    db,
                    """
                    INSERT OR IGNORE INTO folders (id, parent_id, name, shape, color, icon, sort, pinned, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        f.id, f.parentId, f.name, f.shape, f.color, f.icon,
                        f.sort, if (f.pinned) 1 else 0, f.createdAt, f.updatedAt,
                    ),
                )
            }

            val knownDirs = database.queryList(db, "SELECT id FROM dirs") { it.getString(0) }.toHashSet()
            knownDirs.addAll(tables.dirs.map { it.id })
            val knownCollections = database.queryList(db, "SELECT id FROM folders") { it.getString(0) }.toHashSet()

            val inBackup = tables.dirs.mapTo(HashSet()) { it.id }
            val placed = HashSet<String>()
            val orderedDirs = mutableListOf<Dir>()
            fun place(d: Dir, parentId: String?) {
                placed.add(d.id)
                orderedDirs.add(
                    d.copy(
                        parentId = if (parentId != null && parentId in knownDirs) parentId else null,
                        collectionId = if (d.collectionId != null && d.collectionId in knownCollections) d.collectionId else null,
                    ),
                )
            }
            var progressed = true
            while (progressed) {
                progressed = false
                for (d in tables.dirs) {
                    if (d.id in placed || (d.parentId != null && d.parentId in inBackup && d.parentId !in placed)) continue
                    place(d, d.parentId)
                    progressed = true
                }
            }
            for (d in tables.dirs) {
                if (d.id !in placed) place(d, null)
            }
            for (d in orderedDirs) {
                database.exec(
                    db,
                    """
                    INSERT OR IGNORE INTO dirs (id, parent_id, collection_id, name, color, icon, sort, pinned, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        d.id, d.parentId, d.collectionId, d.name, d.color, d.icon,
                        d.sort, if (d.pinned) 1 else 0, d.createdAt, d.updatedAt,
                    ),
                )
            }

            for (t in tables.tags) {
                database.exec(
                    db,
                    "INSERT OR IGNORE INTO tags (id, name, color, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
                    listOf(t.id, t.name, t.color, t.createdAt, t.updatedAt),
                )
            }

            for (l in tables.lists) {
                val filterJson = l.filter?.let { json.encodeToString(SmartFilter.serializer(), it) }
                database.exec(
                    db,
                    """
                    INSERT OR IGNORE INTO lists (id, name, description, kind, filter, shape, color, pinned, sort, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        l.id, l.name, l.description, l.kind.wire, filterJson,
                        l.shape, l.color, if (l.pinned) 1 else 0, l.sort, l.createdAt, l.updatedAt,
                    ),
                )
            }

            for (b in tables.bookmarks) {
                val safeDirId = if (b.dirId != null && b.dirId in knownDirs) b.dirId else null
                database.exec(
                    db,
                    """
                    INSERT OR IGNORE INTO bookmarks (
                        id, type, title, description, url, content, note,
                        file_path, mime_type, file_size, thumb_path, image_url,
                        favicon, site_name, source_app, folder_id, dir_id,
                        is_favorite, is_archived, read_at, page_count, last_page,
                        word_count, duration_sec, fetch_status, created_at, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        b.id, b.type.wire, b.title, b.description, b.url, b.content, b.note,
                        b.filePath, b.mimeType, b.fileSize, b.thumbPath, b.imageUrl,
                        b.favicon, b.siteName, b.sourceApp, b.folderId, safeDirId,
                        if (b.isFavorite) 1 else 0, if (b.isArchived) 1 else 0,
                        b.readAt, b.pageCount, b.lastPage, b.wordCount, b.durationSec,
                        b.fetchStatus.wire, b.createdAt, b.updatedAt,
                    ),
                )
            }

            for (bt in tables.bookmarkTags) {
                database.exec(
                    db,
                    "INSERT OR IGNORE INTO bookmark_tags (bookmark_id, tag_id) VALUES (?, ?)",
                    listOf(bt.bookmarkId, bt.tagId),
                )
            }

            for (li in tables.listItems) {
                database.exec(
                    db,
                    "INSERT OR IGNORE INTO list_items (list_id, bookmark_id, position, added_at) VALUES (?, ?, ?, ?)",
                    listOf(li.listId, li.bookmarkId, li.position, li.addedAt),
                )
            }

            for (h in tables.highlights) {
                database.exec(
                    db,
                    """
                    INSERT OR IGNORE INTO highlights (
                        id, bookmark_id, text, note, color, source_app, source_url, source_title, page, created_at, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        h.id, h.bookmarkId, h.text, h.note, h.color.wire,
                        h.sourceApp, h.sourceUrl, h.sourceTitle, h.page, h.createdAt, h.updatedAt,
                    ),
                )
            }

            for (ht in tables.highlightTags) {
                database.exec(
                    db,
                    "INSERT OR IGNORE INTO highlight_tags (highlight_id, tag_id) VALUES (?, ?)",
                    listOf(ht.highlightId, ht.tagId),
                )
            }

            for (f in tables.feeds) {
                database.exec(
                    db,
                    """
                    INSERT OR IGNORE INTO feeds (
                        id, url, title, site_url, description, icon_url,
                        etag, last_modified, last_fetched_at, last_error, created_at, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, NULL, NULL, NULL, NULL, ?, ?)
                    """.trimIndent(),
                    listOf(
                        f.id, f.url, f.title, f.siteUrl, f.description, f.iconUrl,
                        f.createdAt, f.updatedAt,
                    ),
                )
            }
        }
    }

    internal data class BackupTables(
        val folders: List<Folder>,
        val dirs: List<Dir>,
        val bookmarks: List<Bookmark>,
        val tags: List<Tag>,
        val bookmarkTags: List<BookmarkTag>,
        val lists: List<BookmarkList>,
        val listItems: List<ListItem>,
        val highlights: List<Highlight>,
        val highlightTags: List<HighlightTag>,
        val feeds: List<Feed>,
    )

    /* ------------------------------- Row Mappers ------------------------------ */

    private fun <T> applyPatch(sets: MutableList<String>, args: MutableList<Any?>, col: String, patch: Patch<T>) {
        when (patch) {
            Patch.Keep -> Unit
            is Patch.Set -> {
                sets += "$col = ?"
                args += patch.value
            }
        }
    }

    private fun mapBookmark(row: SqlRow, offset: Int = 0): Bookmark = Bookmark(
        id = row.getString(offset + 0),
        type = BookmarkType.fromWire(row.getString(offset + 1)),
        title = row.getString(offset + 2),
        description = row.getStringOrNull(offset + 3),
        url = row.getStringOrNull(offset + 4),
        content = row.getStringOrNull(offset + 5),
        note = row.getStringOrNull(offset + 6),
        filePath = row.getStringOrNull(offset + 7),
        mimeType = row.getStringOrNull(offset + 8),
        fileSize = row.getLongOrNull(offset + 9),
        thumbPath = row.getStringOrNull(offset + 10),
        imageUrl = row.getStringOrNull(offset + 11),
        favicon = row.getStringOrNull(offset + 12),
        siteName = row.getStringOrNull(offset + 13),
        sourceApp = row.getStringOrNull(offset + 14),
        folderId = row.getStringOrNull(offset + 15),
        dirId = row.getStringOrNull(offset + 16),
        isFavorite = row.getBoolean(offset + 17),
        isArchived = row.getBoolean(offset + 18),
        readAt = row.getLongOrNull(offset + 19),
        pageCount = row.getIntOrNull(offset + 20),
        lastPage = row.getIntOrNull(offset + 21),
        wordCount = row.getIntOrNull(offset + 22),
        durationSec = row.getIntOrNull(offset + 23),
        fetchStatus = FetchStatus.fromWire(row.getString(offset + 24)),
        createdAt = row.getLong(offset + 25),
        updatedAt = row.getLong(offset + 26),
    )

    private fun mapTag(row: SqlRow, offset: Int = 0): Tag = Tag(
        id = row.getString(offset + 0),
        name = row.getString(offset + 1),
        color = row.getStringOrNull(offset + 2),
        createdAt = row.getLong(offset + 3),
        updatedAt = row.getLong(offset + 4),
    )

    private fun mapFolder(row: SqlRow, offset: Int = 0): Folder = Folder(
        id = row.getString(offset + 0),
        parentId = row.getStringOrNull(offset + 1),
        name = row.getString(offset + 2),
        shape = row.getString(offset + 3),
        color = row.getStringOrNull(offset + 4),
        icon = row.getStringOrNull(offset + 5),
        sort = row.getInt(offset + 6),
        pinned = row.getBoolean(offset + 7),
        createdAt = row.getLong(offset + 8),
        updatedAt = row.getLong(offset + 9),
    )

    private fun mapDir(row: SqlRow, offset: Int = 0): Dir = Dir(
        id = row.getString(offset + 0),
        parentId = row.getStringOrNull(offset + 1),
        collectionId = row.getStringOrNull(offset + 2),
        name = row.getString(offset + 3),
        color = row.getStringOrNull(offset + 4),
        icon = row.getStringOrNull(offset + 5),
        sort = row.getInt(offset + 6),
        pinned = row.getBoolean(offset + 7),
        createdAt = row.getLong(offset + 8),
        updatedAt = row.getLong(offset + 9),
    )

    private fun mapList(row: SqlRow, offset: Int = 0): BookmarkList {
        val filterRaw = row.getStringOrNull(offset + 4)
        val parsedFilter = filterRaw?.let {
            try {
                json.decodeFromString(SmartFilter.serializer(), it)
            } catch (_: Exception) {
                null
            }
        }
        return BookmarkList(
            id = row.getString(offset + 0),
            name = row.getString(offset + 1),
            description = row.getStringOrNull(offset + 2),
            kind = ListKind.fromWire(row.getString(offset + 3)),
            filter = parsedFilter,
            shape = row.getString(offset + 5),
            color = row.getStringOrNull(offset + 6),
            pinned = row.getBoolean(offset + 7),
            sort = row.getInt(offset + 8),
            createdAt = row.getLong(offset + 9),
            updatedAt = row.getLong(offset + 10),
        )
    }

    private fun mapHighlight(row: SqlRow, offset: Int = 0): Highlight = Highlight(
        id = row.getString(offset + 0),
        bookmarkId = row.getStringOrNull(offset + 1),
        text = row.getString(offset + 2),
        note = row.getStringOrNull(offset + 3),
        color = HighlightColor.fromWire(row.getString(offset + 4)),
        sourceApp = row.getStringOrNull(offset + 5),
        sourceUrl = row.getStringOrNull(offset + 6),
        sourceTitle = row.getStringOrNull(offset + 7),
        page = row.getIntOrNull(offset + 8),
        createdAt = row.getLong(offset + 9),
        updatedAt = row.getLong(offset + 10),
    )

    private fun mapFeed(row: SqlRow, offset: Int = 0): Feed = Feed(
        id = row.getString(offset + 0),
        url = row.getString(offset + 1),
        title = row.getString(offset + 2),
        siteUrl = row.getStringOrNull(offset + 3),
        description = row.getStringOrNull(offset + 4),
        iconUrl = row.getStringOrNull(offset + 5),
        etag = row.getStringOrNull(offset + 6),
        lastModified = row.getStringOrNull(offset + 7),
        lastFetchedAt = row.getLongOrNull(offset + 8),
        lastError = row.getStringOrNull(offset + 9),
        createdAt = row.getLong(offset + 10),
        updatedAt = row.getLong(offset + 11),
    )

    private fun mapFeedItem(row: SqlRow, offset: Int = 0): FeedItem = FeedItem(
        id = row.getString(offset + 0),
        feedId = row.getString(offset + 1),
        guid = row.getString(offset + 2),
        url = row.getStringOrNull(offset + 3),
        title = row.getString(offset + 4),
        summary = row.getStringOrNull(offset + 5),
        content = row.getStringOrNull(offset + 6),
        author = row.getStringOrNull(offset + 7),
        imageUrl = row.getStringOrNull(offset + 8),
        publishedAt = row.getLongOrNull(offset + 9),
        readAt = row.getLongOrNull(offset + 10),
        hiddenAt = row.getLongOrNull(offset + 11),
        article = row.getStringOrNull(offset + 12),
        articleChars = row.getIntOrNull(offset + 13),
        bookmarkId = row.getStringOrNull(offset + 14),
        createdAt = row.getLong(offset + 15),
        updatedAt = row.getLong(offset + 16),
    )

    companion object {
        private const val FEED_ITEM_CAP = 200
        private const val ALL_TAB_LIMIT = 150
        private const val SMART_CAP = 200
        private const val SMART_SHOWN = 100
        private const val SMART_BODY_CHARS = 1500
        private val TOP_UNICODE = String(Character.toChars(0x10FFFF))
        private val HTTP_URL_RE = Regex("^https?://", RegexOption.IGNORE_CASE)

        private const val BOOKMARK_COLS =
            "id, type, title, description, url, content, note, file_path, mime_type, file_size, " +
                "thumb_path, image_url, favicon, site_name, source_app, folder_id, dir_id, " +
                "is_favorite, is_archived, read_at, page_count, last_page, word_count, duration_sec, " +
                "fetch_status, created_at, updated_at"

        private const val TAG_COLS = "t.id, t.name, t.color, t.created_at, t.updated_at"

        private const val FOLDER_COLS =
            "f.id, f.parent_id, f.name, f.shape, f.color, f.icon, f.sort, f.pinned, f.created_at, f.updated_at"

        private const val DIR_COLS =
            "d.id, d.parent_id, d.collection_id, d.name, d.color, d.icon, d.sort, d.pinned, d.created_at, d.updated_at"

        private const val LIST_COLS =
            "l.id, l.name, l.description, l.kind, l.filter, l.shape, l.color, l.pinned, l.sort, l.created_at, l.updated_at"

        private const val HIGHLIGHT_COLS =
            "h.id, h.bookmark_id, h.text, h.note, h.color, h.source_app, h.source_url, h.source_title, h.page, h.created_at, h.updated_at"

        private const val FEED_COLS =
            "f.id, f.url, f.title, f.site_url, f.description, f.icon_url, f.etag, f.last_modified, f.last_fetched_at, f.last_error, f.created_at, f.updated_at"

        private const val FEED_ITEM_COLS =
            "fi.id, fi.feed_id, fi.guid, fi.url, fi.title, fi.summary, fi.content, fi.author, fi.image_url, " +
                "fi.published_at, fi.read_at, fi.hidden_at, fi.article, fi.article_chars, fi.bookmark_id, fi.created_at, fi.updated_at"
    }
}
