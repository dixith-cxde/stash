package app.stash.bookmarks.data.backup

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import app.stash.bookmarks.data.files.FileStorage
import app.stash.bookmarks.data.model.Bookmark
import app.stash.bookmarks.data.model.BookmarkList
import app.stash.bookmarks.data.model.BookmarkTag
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.Dir
import app.stash.bookmarks.data.model.Feed
import app.stash.bookmarks.data.model.FetchStatus
import app.stash.bookmarks.data.model.Folder
import app.stash.bookmarks.data.model.Highlight
import app.stash.bookmarks.data.model.HighlightColor
import app.stash.bookmarks.data.model.HighlightTag
import app.stash.bookmarks.data.model.ListItem
import app.stash.bookmarks.data.model.ListKind
import app.stash.bookmarks.data.model.NewBookmarkInput
import app.stash.bookmarks.data.model.NewFolderInput
import app.stash.bookmarks.data.model.SmartFilter
import app.stash.bookmarks.data.model.Tag
import app.stash.bookmarks.data.repo.StashRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * JSON and Netscape HTML backup export/import.
 * Port of `src/features/backup/backup.ts`.
 */
class BackupManager(
    private val repo: StashRepository,
    private val fileStorage: FileStorage,
    private val onHtmlBookmarksImported: (suspend () -> Unit)? = null,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    data class BackupDump(
        val app: String = "stash",
        val version: Int = BACKUP_VERSION,
        val exportedAt: String,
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

    suspend fun dumpTables(): BackupDump {
        val tables = repo.dumpAllTables()
        return BackupDump(
            app = "stash",
            version = BACKUP_VERSION,
            exportedAt = Instant.now().toString(),
            folders = tables.folders,
            dirs = tables.dirs,
            bookmarks = tables.bookmarks,
            tags = tables.tags,
            bookmarkTags = tables.bookmarkTags,
            lists = tables.lists,
            listItems = tables.listItems,
            highlights = tables.highlights,
            highlightTags = tables.highlightTags,
            feeds = tables.feeds,
        )
    }

    suspend fun exportJsonString(): String =
        json.encodeToString(BackupDump.serializer(), dumpTables())

    suspend fun exportHtmlString(): String {
        val tree = repo.folderTree()
        val names = tree.associate { it.id to it.path }
        val items = repo.queryBookmarks(limit = 100_000).filter { !it.url.isNullOrEmpty() }
        return NetscapeBookmarks.toNetscapeHtml(
            items.map { b ->
                NetscapeBookmarks.ExportItem(
                    url = b.url!!,
                    title = b.title,
                    createdAt = b.createdAt,
                    tags = b.tags.map { it.name },
                    folder = b.folderId?.let { names[it] },
                    description = b.note ?: b.description,
                )
            },
        )
    }

    suspend fun exportJson(context: Context, authority: String = "${context.packageName}.updates") {
        val name = "stash-backup-${stamp()}.json"
        shareTextFile(context, authority, name, "application/json", exportJsonString())
    }

    suspend fun exportHtml(context: Context, authority: String = "${context.packageName}.updates") {
        val name = "stash-bookmarks-${stamp()}.html"
        shareTextFile(context, authority, name, "text/html", exportHtmlString())
    }

    private suspend fun shareTextFile(
        context: Context,
        authority: String,
        name: String,
        mimeType: String,
        contents: String,
    ) {
        val file = withContext(Dispatchers.IO) {
            val f = File(context.cacheDir, name)
            if (f.exists()) f.delete()
            f.writeText(contents, Charsets.UTF_8)
            f
        }
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    suspend fun importText(text: String): Int =
        if (text.trimStart().startsWith("{")) importJson(text) else importHtml(text)

    suspend fun importJson(text: String): Int {
        val root = json.parseToJsonElement(text).jsonObject
        return importData(root)
    }

    /**
     * Adds a Stash backup's rows (supports both Kotlin epoch-ms dumps and RN ISO-date dumps).
     * Existing rows are kept untouched (`INSERT OR IGNORE`). Returns the number of bookmark rows
     * in the backup.
     */
    suspend fun importData(root: JsonObject): Int {
        val app = (root["app"] as? JsonPrimitive)?.contentOrNull
        if (app != "stash") throw IllegalArgumentException("Not a Stash backup")

        val now = System.currentTimeMillis()
        val folders = arrayOfObjects(root["folders"]).mapNotNull { parseFolder(it, now) }
        val dirs = arrayOfObjects(root["dirs"]).mapNotNull { parseDir(it, now) }
        val tags = arrayOfObjects(root["tags"]).mapNotNull { parseTag(it, now) }
        val lists = arrayOfObjects(root["lists"]).mapNotNull { parseList(it, now) }
        val bookmarks = arrayOfObjects(root["bookmarks"]).mapNotNull { parseAndSanitizeBookmark(it, now) }
        val bookmarkTags = arrayOfObjects(root["bookmarkTags"]).mapNotNull { obj ->
            val bid = obj.str("bookmarkId") ?: return@mapNotNull null
            val tid = obj.str("tagId") ?: return@mapNotNull null
            BookmarkTag(bid, tid)
        }
        val listItems = arrayOfObjects(root["listItems"]).mapNotNull { obj ->
            val lid = obj.str("listId") ?: return@mapNotNull null
            val bid = obj.str("bookmarkId") ?: return@mapNotNull null
            ListItem(lid, bid, obj.int("position") ?: 0, obj.epochMs("addedAt") ?: now)
        }
        val highlights = arrayOfObjects(root["highlights"]).mapNotNull { parseAndSanitizeHighlight(it, now) }
        val highlightTags = arrayOfObjects(root["highlightTags"]).mapNotNull { obj ->
            val hid = obj.str("highlightId") ?: return@mapNotNull null
            val tid = obj.str("tagId") ?: return@mapNotNull null
            HighlightTag(hid, tid)
        }
        val feeds = arrayOfObjects(root["feeds"])
            .filter { isWebUrl(it.str("url")) }
            .mapNotNull { parseFeed(it, now) }

        repo.insertBackupTables(
            StashRepository.BackupTables(
                folders = folders,
                dirs = dirs,
                bookmarks = bookmarks,
                tags = tags,
                bookmarkTags = bookmarkTags,
                lists = lists,
                listItems = listItems,
                highlights = highlights,
                highlightTags = highlightTags,
                feeds = feeds,
            ),
        )
        return bookmarks.size
    }

    suspend fun importHtml(text: String): Int {
        val items = NetscapeBookmarks.parseNetscapeBookmarks(text)
        val folderIds = HashMap<String, String>()
        suspend fun folderFor(path: List<String>): String? {
            var parentId: String? = null
            for (i in path.indices) {
                val key = path.subList(0, i + 1).joinToString("/")
                var id = folderIds[key]
                if (id == null) {
                    id = repo.createFolder(NewFolderInput(name = path[i], parentId = parentId))
                    folderIds[key] = id
                }
                parentId = id
            }
            return parentId
        }

        var added = 0
        for (it in items) {
            if (repo.findBookmarkByUrl(it.url) != null) continue
            val tagIds = it.tags.map { t -> repo.ensureTag(t) }
            repo.createBookmark(
                NewBookmarkInput(
                    type = BookmarkType.LINK,
                    url = it.url,
                    title = it.title,
                    description = it.description,
                    folderId = if (it.folderPath.isNotEmpty()) folderFor(it.folderPath) else null,
                    createdAt = it.addedAt,
                    fetchStatus = FetchStatus.PENDING,
                    tagIds = tagIds,
                ),
            )
            added++
        }
        onHtmlBookmarksImported?.invoke()
        return added
    }

    /* ---------------------------- Sanitization & Parsing ---------------------------- */

    fun sanitizeBookmark(b: Bookmark): Bookmark = b.copy(
        url = b.url?.takeIf { isWebUrl(it) },
        filePath = b.filePath?.takeIf { fileStorage.isOwnFile(it) },
        thumbPath = b.thumbPath?.takeIf { fileStorage.isOwnFile(it) },
    )

    fun sanitizeHighlight(h: Highlight): Highlight = h.copy(
        sourceUrl = h.sourceUrl?.takeIf { isWebUrl(it) },
    )

    private fun parseFolder(o: JsonObject, fallbackNow: Long): Folder? {
        val id = o.str("id") ?: return null
        val name = o.str("name") ?: return null
        return Folder(
            id = id,
            parentId = o.str("parentId"),
            name = name,
            shape = o.str("shape") ?: "cookie9Sided",
            color = o.str("color"),
            icon = o.str("icon"),
            sort = o.int("sort") ?: 0,
            pinned = o.bool("pinned") ?: false,
            createdAt = o.epochMs("createdAt") ?: fallbackNow,
            updatedAt = o.epochMs("updatedAt") ?: fallbackNow,
        )
    }

    private fun parseDir(o: JsonObject, fallbackNow: Long): Dir? {
        val id = o.str("id") ?: return null
        val name = o.str("name") ?: return null
        return Dir(
            id = id,
            parentId = o.str("parentId"),
            collectionId = o.str("collectionId"),
            name = name,
            color = o.str("color"),
            icon = o.str("icon"),
            sort = o.int("sort") ?: 0,
            pinned = o.bool("pinned") ?: false,
            createdAt = o.epochMs("createdAt") ?: fallbackNow,
            updatedAt = o.epochMs("updatedAt") ?: fallbackNow,
        )
    }

    private fun parseTag(o: JsonObject, fallbackNow: Long): Tag? {
        val id = o.str("id") ?: return null
        val name = o.str("name") ?: return null
        return Tag(
            id = id,
            name = name,
            color = o.str("color"),
            createdAt = o.epochMs("createdAt") ?: fallbackNow,
            updatedAt = o.epochMs("updatedAt") ?: fallbackNow,
        )
    }

    private fun parseList(o: JsonObject, fallbackNow: Long): BookmarkList? {
        val id = o.str("id") ?: return null
        val name = o.str("name") ?: return null
        val filterEl = o["filter"]
        val filter = when (filterEl) {
            is JsonObject -> try {
                json.decodeFromJsonElement(SmartFilter.serializer(), filterEl)
            } catch (_: Exception) {
                null
            }
            is JsonPrimitive -> filterEl.contentOrNull?.let { raw ->
                try {
                    json.decodeFromString(SmartFilter.serializer(), raw)
                } catch (_: Exception) {
                    null
                }
            }
            else -> null
        }
        return BookmarkList(
            id = id,
            name = name,
            description = o.str("description"),
            kind = ListKind.fromWire(o.str("kind")),
            filter = filter,
            shape = o.str("shape") ?: "clover4Leaf",
            color = o.str("color"),
            pinned = o.bool("pinned") ?: false,
            sort = o.int("sort") ?: 0,
            createdAt = o.epochMs("createdAt") ?: fallbackNow,
            updatedAt = o.epochMs("updatedAt") ?: fallbackNow,
        )
    }

    private fun parseAndSanitizeBookmark(o: JsonObject, fallbackNow: Long): Bookmark? {
        val id = o.str("id") ?: return null
        val raw = Bookmark(
            id = id,
            type = BookmarkType.fromWire(o.str("type")),
            title = o.str("title") ?: "",
            description = o.str("description"),
            url = o.str("url"),
            content = o.str("content"),
            note = o.str("note"),
            filePath = o.str("filePath"),
            mimeType = o.str("mimeType"),
            fileSize = o.long("fileSize"),
            thumbPath = o.str("thumbPath"),
            imageUrl = o.str("imageUrl"),
            favicon = o.str("favicon"),
            siteName = o.str("siteName"),
            sourceApp = o.str("sourceApp"),
            folderId = o.str("folderId"),
            dirId = o.str("dirId"),
            isFavorite = o.bool("isFavorite") ?: false,
            isArchived = o.bool("isArchived") ?: false,
            readAt = o.epochMs("readAt"),
            pageCount = o.int("pageCount"),
            lastPage = o.int("lastPage"),
            wordCount = o.int("wordCount"),
            durationSec = o.int("durationSec"),
            fetchStatus = FetchStatus.fromWire(o.str("fetchStatus")),
            createdAt = o.epochMs("createdAt") ?: fallbackNow,
            updatedAt = o.epochMs("updatedAt") ?: fallbackNow,
        )
        return sanitizeBookmark(raw)
    }

    private fun parseAndSanitizeHighlight(o: JsonObject, fallbackNow: Long): Highlight? {
        val id = o.str("id") ?: return null
        val text = o.str("text") ?: return null
        return sanitizeHighlight(
            Highlight(
                id = id,
                bookmarkId = o.str("bookmarkId"),
                text = text,
                note = o.str("note"),
                color = HighlightColor.fromWire(o.str("color")),
                sourceApp = o.str("sourceApp"),
                sourceUrl = o.str("sourceUrl"),
                sourceTitle = o.str("sourceTitle"),
                page = o.int("page"),
                createdAt = o.epochMs("createdAt") ?: fallbackNow,
                updatedAt = o.epochMs("updatedAt") ?: fallbackNow,
            ),
        )
    }

    private fun parseFeed(o: JsonObject, fallbackNow: Long): Feed? {
        val id = o.str("id") ?: return null
        val url = o.str("url") ?: return null
        val title = o.str("title") ?: return null
        return Feed(
            id = id,
            url = url,
            title = title,
            siteUrl = o.str("siteUrl"),
            description = o.str("description"),
            iconUrl = o.str("iconUrl"),
            etag = null,
            lastModified = null,
            lastFetchedAt = null,
            lastError = null,
            createdAt = o.epochMs("createdAt") ?: fallbackNow,
            updatedAt = o.epochMs("updatedAt") ?: fallbackNow,
        )
    }

    companion object {
        const val BACKUP_VERSION = 1
        private val WEB_URL_RE = Regex("^https?://", RegexOption.IGNORE_CASE)
        private val DATE_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC)

        fun isWebUrl(url: String?): Boolean = url != null && WEB_URL_RE.containsMatchIn(url)

        private fun stamp(): String = DATE_STAMP.format(Instant.now())

        private fun arrayOfObjects(el: JsonElement?): List<JsonObject> =
            (el as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

        private fun JsonObject.str(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

        private fun JsonObject.int(key: String): Int? =
            (this[key] as? JsonPrimitive)?.intOrNull

        private fun JsonObject.long(key: String): Long? =
            (this[key] as? JsonPrimitive)?.longOrNull

        private fun JsonObject.bool(key: String): Boolean? {
            val p = this[key] as? JsonPrimitive ?: return null
            p.booleanOrNull?.let { return it }
            return p.intOrNull?.let { it != 0 }
        }

        private fun JsonObject.epochMs(key: String): Long? {
            val p = this[key] as? JsonPrimitive ?: return null
            p.longOrNull?.let { return it }
            val s = p.contentOrNull ?: return null
            return try {
                Instant.parse(s).toEpochMilli()
            } catch (_: Exception) {
                null
            }
        }
    }
}
