package app.stash.bookmarks.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Serializable
enum class BookmarkType(val wire: String) {
    @SerialName("link")
    LINK("link"),

    @SerialName("pdf")
    PDF("pdf"),

    @SerialName("text")
    TEXT("text"),

    @SerialName("image")
    IMAGE("image"),

    @SerialName("file")
    FILE("file");

    companion object {
        fun fromWire(value: String?): BookmarkType =
            entries.firstOrNull { it.wire == value } ?: LINK
    }
}

@Serializable
enum class FetchStatus(val wire: String) {
    @SerialName("idle")
    IDLE("idle"),

    @SerialName("pending")
    PENDING("pending"),

    @SerialName("done")
    DONE("done"),

    @SerialName("failed")
    FAILED("failed");

    companion object {
        fun fromWire(value: String?): FetchStatus =
            entries.firstOrNull { it.wire == value } ?: IDLE
    }
}

@Serializable
enum class ListKind(val wire: String) {
    @SerialName("manual")
    MANUAL("manual"),

    @SerialName("smart")
    SMART("smart");

    companion object {
        fun fromWire(value: String?): ListKind =
            entries.firstOrNull { it.wire == value } ?: MANUAL
    }
}

@Serializable
enum class HighlightColor(val wire: String) {
    @SerialName("yellow")
    YELLOW("yellow"),

    @SerialName("green")
    GREEN("green"),

    @SerialName("blue")
    BLUE("blue"),

    @SerialName("pink")
    PINK("pink"),

    @SerialName("purple")
    PURPLE("purple");

    companion object {
        fun fromWire(value: String?): HighlightColor =
            entries.firstOrNull { it.wire == value } ?: YELLOW
    }
}

/**
 * Three-state optional nullable filter value matching JS `undefined` | `null` | `T`.
 * - [Unset]: field not specified (no SQL predicate added)
 * - [None]: field explicitly `null` (`col IS NULL`)
 * - [Is]: field set to a value (`col = ?`)
 */
sealed interface FilterField<out T> {
    data object Unset : FilterField<Nothing>
    data object None : FilterField<Nothing>
    data class Is<T>(val value: T) : FilterField<T>

    companion object {
        fun fromNullable(value: String?): FilterField<String> =
            if (value == null) None else Is(value)
    }
}

/**
 * Saved filter that powers a smart list. Every field is optional and AND-combined.
 * Mirrors `SmartFilter` in `src/db/schema.ts`.
 */
@Serializable(with = SmartFilterSerializer::class)
data class SmartFilter(
    val types: List<BookmarkType>? = null,
    val tagIds: List<String>? = null,
    val folderId: FilterField<String> = FilterField.Unset,
    val dirId: FilterField<String> = FilterField.Unset,
    val favorite: Boolean? = null,
    val unread: Boolean? = null,
    val archived: Boolean? = null,
    val query: String? = null,
    val withinDays: Int? = null,
)

object SmartFilterSerializer : KSerializer<SmartFilter> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("SmartFilter")

    override fun serialize(encoder: Encoder, value: SmartFilter) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("SmartFilterSerializer only supports JSON")
        val obj = buildJsonObject {
            value.types?.let { list ->
                put("types", JsonArray(list.map { JsonPrimitive(it.wire) }))
            }
            value.tagIds?.let { list ->
                put("tagIds", JsonArray(list.map { JsonPrimitive(it) }))
            }
            when (value.folderId) {
                FilterField.Unset -> Unit
                FilterField.None -> put("folderId", JsonNull)
                is FilterField.Is -> put("folderId", value.folderId.value)
            }
            when (value.dirId) {
                FilterField.Unset -> Unit
                FilterField.None -> put("dirId", JsonNull)
                is FilterField.Is -> put("dirId", value.dirId.value)
            }
            value.favorite?.let { put("favorite", it) }
            value.unread?.let { put("unread", it) }
            value.archived?.let { put("archived", it) }
            value.query?.let { put("query", it) }
            value.withinDays?.let { put("withinDays", it) }
        }
        jsonEncoder.encodeJsonElement(obj)
    }

    override fun deserialize(decoder: Decoder): SmartFilter {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("SmartFilterSerializer only supports JSON")
        val element = jsonDecoder.decodeJsonElement()
        val obj = element as? JsonObject ?: return SmartFilter()

        val types = (obj["types"] as? JsonArray)?.mapNotNull { el ->
            el.jsonPrimitive.content.let { wire -> BookmarkType.entries.firstOrNull { it.wire == wire } }
        }
        val tagIds = (obj["tagIds"] as? JsonArray)?.mapNotNull { el ->
            (el as? JsonPrimitive)?.content
        }
        val folderId = when (val f = obj["folderId"]) {
            null -> FilterField.Unset
            is JsonNull -> FilterField.None
            is JsonPrimitive -> if (f.isString) FilterField.Is(f.content) else FilterField.None
            else -> FilterField.Unset
        }
        val dirId = when (val d = obj["dirId"]) {
            null -> FilterField.Unset
            is JsonNull -> FilterField.None
            is JsonPrimitive -> if (d.isString) FilterField.Is(d.content) else FilterField.None
            else -> FilterField.Unset
        }
        val favorite = (obj["favorite"] as? JsonPrimitive)?.booleanOrNull
        val unread = (obj["unread"] as? JsonPrimitive)?.booleanOrNull
        val archived = (obj["archived"] as? JsonPrimitive)?.booleanOrNull
        val query = (obj["query"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val withinDays = (obj["withinDays"] as? JsonPrimitive)?.intOrNull

        return SmartFilter(
            types = types,
            tagIds = tagIds,
            folderId = folderId,
            dirId = dirId,
            favorite = favorite,
            unread = unread,
            archived = archived,
            query = query,
            withinDays = withinDays,
        )
    }
}

/* --------------------------------- Tables --------------------------------- */

@Serializable
data class Folder(
    val id: String,
    val parentId: String? = null,
    val name: String,
    val shape: String = "cookie9Sided",
    val color: String? = null,
    val icon: String? = null,
    val sort: Int = 0,
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class Dir(
    val id: String,
    val parentId: String? = null,
    val collectionId: String? = null,
    val name: String,
    val color: String? = null,
    val icon: String? = null,
    val sort: Int = 0,
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class Bookmark(
    val id: String,
    val type: BookmarkType,
    val title: String = "",
    val description: String? = null,
    val url: String? = null,
    val content: String? = null,
    val note: String? = null,
    val filePath: String? = null,
    val mimeType: String? = null,
    val fileSize: Long? = null,
    val thumbPath: String? = null,
    val imageUrl: String? = null,
    val favicon: String? = null,
    val siteName: String? = null,
    val sourceApp: String? = null,
    val folderId: String? = null,
    val dirId: String? = null,
    val isFavorite: Boolean = false,
    val isArchived: Boolean = false,
    val readAt: Long? = null,
    val pageCount: Int? = null,
    val lastPage: Int? = null,
    val wordCount: Int? = null,
    val durationSec: Int? = null,
    val fetchStatus: FetchStatus = FetchStatus.IDLE,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class Tag(
    val id: String,
    val name: String,
    val color: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class BookmarkTag(
    val bookmarkId: String,
    val tagId: String,
)

@Serializable
data class BookmarkList(
    val id: String,
    val name: String,
    val description: String? = null,
    val kind: ListKind = ListKind.MANUAL,
    val filter: SmartFilter? = null,
    val shape: String = "clover4Leaf",
    val color: String? = null,
    val pinned: Boolean = false,
    val sort: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class ListItem(
    val listId: String,
    val bookmarkId: String,
    val position: Int = 0,
    val addedAt: Long,
)

@Serializable
data class Highlight(
    val id: String,
    val bookmarkId: String? = null,
    val text: String,
    val note: String? = null,
    val color: HighlightColor = HighlightColor.YELLOW,
    val sourceApp: String? = null,
    val sourceUrl: String? = null,
    val sourceTitle: String? = null,
    val page: Int? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class HighlightTag(
    val highlightId: String,
    val tagId: String,
)

@Serializable
data class Feed(
    val id: String,
    val url: String,
    val title: String,
    val siteUrl: String? = null,
    val description: String? = null,
    val iconUrl: String? = null,
    val etag: String? = null,
    val lastModified: String? = null,
    val lastFetchedAt: Long? = null,
    val lastError: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class FeedItem(
    val id: String,
    val feedId: String,
    val guid: String,
    val url: String? = null,
    val title: String,
    val summary: String? = null,
    val content: String? = null,
    val author: String? = null,
    val imageUrl: String? = null,
    val publishedAt: Long? = null,
    val readAt: Long? = null,
    val hiddenAt: Long? = null,
    val article: String? = null,
    val articleChars: Int? = null,
    val bookmarkId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/* ------------------------------- Composite DTOs --------------------------- */

data class BookmarkWithTags(
    val bookmark: Bookmark,
    val tags: List<Tag>,
) {
    val id: String get() = bookmark.id
    val type: BookmarkType get() = bookmark.type
    val title: String get() = bookmark.title
    val description: String? get() = bookmark.description
    val url: String? get() = bookmark.url
    val content: String? get() = bookmark.content
    val note: String? get() = bookmark.note
    val filePath: String? get() = bookmark.filePath
    val mimeType: String? get() = bookmark.mimeType
    val fileSize: Long? get() = bookmark.fileSize
    val thumbPath: String? get() = bookmark.thumbPath
    val imageUrl: String? get() = bookmark.imageUrl
    val favicon: String? get() = bookmark.favicon
    val siteName: String? get() = bookmark.siteName
    val sourceApp: String? get() = bookmark.sourceApp
    val folderId: String? get() = bookmark.folderId
    val dirId: String? get() = bookmark.dirId
    val isFavorite: Boolean get() = bookmark.isFavorite
    val isArchived: Boolean get() = bookmark.isArchived
    val readAt: Long? get() = bookmark.readAt
    val pageCount: Int? get() = bookmark.pageCount
    val lastPage: Int? get() = bookmark.lastPage
    val wordCount: Int? get() = bookmark.wordCount
    val durationSec: Int? get() = bookmark.durationSec
    val fetchStatus: FetchStatus get() = bookmark.fetchStatus
    val createdAt: Long get() = bookmark.createdAt
    val updatedAt: Long get() = bookmark.updatedAt
}

data class TagWithCount(
    val tag: Tag,
    val count: Int,
) {
    val id: String get() = tag.id
    val name: String get() = tag.name
    val color: String? get() = tag.color
}

data class FolderNode(
    val folder: Folder,
    val depth: Int,
    val itemCount: Int,
    val path: String,
) {
    val id: String get() = folder.id
    val parentId: String? get() = folder.parentId
    val name: String get() = folder.name
    val shape: String get() = folder.shape
    val color: String? get() = folder.color
    val icon: String? get() = folder.icon
    val sort: Int get() = folder.sort
    val pinned: Boolean get() = folder.pinned
    val createdAt: Long get() = folder.createdAt
    val updatedAt: Long get() = folder.updatedAt
}

data class DirNode(
    val dir: Dir,
    val itemCount: Int,
    val childCount: Int,
    val covers: List<String>,
    val collectionName: String?,
) {
    val id: String get() = dir.id
    val parentId: String? get() = dir.parentId
    val collectionId: String? get() = dir.collectionId
    val name: String get() = dir.name
    val color: String? get() = dir.color
    val icon: String? get() = dir.icon
    val sort: Int get() = dir.sort
    val pinned: Boolean get() = dir.pinned
    val createdAt: Long get() = dir.createdAt
    val updatedAt: Long get() = dir.updatedAt
}

data class DirOption(
    val dir: Dir,
    val depth: Int,
    val path: String,
) {
    val id: String get() = dir.id
    val parentId: String? get() = dir.parentId
    val collectionId: String? get() = dir.collectionId
    val name: String get() = dir.name
    val color: String? get() = dir.color
    val icon: String? get() = dir.icon
}

data class ListWithCount(
    val list: BookmarkList,
    val itemCount: Int,
)

data class HighlightWithTags(
    val highlight: Highlight,
    val tags: List<Tag>,
    val bookmarkTitle: String?,
) {
    val id: String get() = highlight.id
    val bookmarkId: String? get() = highlight.bookmarkId
    val text: String get() = highlight.text
    val note: String? get() = highlight.note
    val color: HighlightColor get() = highlight.color
    val sourceApp: String? get() = highlight.sourceApp
    val sourceUrl: String? get() = highlight.sourceUrl
    val sourceTitle: String? get() = highlight.sourceTitle
    val page: Int? get() = highlight.page
    val createdAt: Long get() = highlight.createdAt
    val updatedAt: Long get() = highlight.updatedAt
}

data class SearchResults(
    val bookmarks: List<BookmarkWithTags>,
    val highlights: List<HighlightWithTags>,
)

data class FeedWithCounts(
    val feed: Feed,
    val unread: Int,
    val total: Int,
    val latestAt: Long?,
)

data class FeedItemWithFeed(
    val item: FeedItem,
    val feedTitle: String,
    val feedIconUrl: String?,
    val feedSiteUrl: String?,
    val chars: Int,
)

data class FeedItemCreatedInfo(
    val feedId: String,
    val feedTitle: String,
    val title: String,
    val createdAt: Long,
    val publishedAt: Long?,
)

data class SavedLinkInfo(
    val id: String,
    val title: String,
    val url: String,
    val createdAt: Long,
)

data class SiteHistory(
    val tagCounts: Map<String, Int>,
    val folderCounts: Map<String, Int>,
)

enum class SmartScope {
    ALL,
    LINKS,
    PDFS,
    NOTES,
    HIGHLIGHTS,
}

sealed interface SmartHit {
    val key: String
    val why: String?

    data class BookmarkHit(
        override val key: String,
        val bookmark: BookmarkWithTags,
        override val why: String?,
    ) : SmartHit

    data class HighlightHit(
        override val key: String,
        val highlight: HighlightWithTags,
        override val why: String?,
    ) : SmartHit
}

data class SmartResults(
    val hits: List<SmartHit>,
    val corrected: String?,
)

data class CollectionSummary(
    val node: FolderNode,
    val byType: Map<BookmarkType, Int>,
)

data class Totals(
    val all: Int = 0,
    val unread: Int = 0,
    val pdfs: Int = 0,
    val pdfsInProgress: Int = 0,
    val notes: Int = 0,
    val highlights: Int = 0,
)

sealed interface FeedFolders {
    data object Home : FeedFolders
    data class Collection(val collectionId: String) : FeedFolders
    data class Parent(val parentId: String) : FeedFolders
}

/* ------------------------------- Inputs / Patches ------------------------- */

data class NewBookmarkInput(
    val type: BookmarkType,
    val title: String = "",
    val description: String? = null,
    val url: String? = null,
    val content: String? = null,
    val note: String? = null,
    val filePath: String? = null,
    val mimeType: String? = null,
    val fileSize: Long? = null,
    val thumbPath: String? = null,
    val imageUrl: String? = null,
    val favicon: String? = null,
    val siteName: String? = null,
    val sourceApp: String? = null,
    val folderId: String? = null,
    val dirId: String? = null,
    val isFavorite: Boolean = false,
    val isArchived: Boolean = false,
    val readAt: Long? = null,
    val pageCount: Int? = null,
    val lastPage: Int? = null,
    val wordCount: Int? = null,
    val durationSec: Int? = null,
    val fetchStatus: FetchStatus = FetchStatus.IDLE,
    val createdAt: Long? = null,
    val updatedAt: Long? = null,
    val tagIds: List<String>? = null,
    val idOverride: String? = null,
)

/** Patch wrapper where `Set(null)` explicitly clears a nullable column and `Keep` leaves it unchanged. */
sealed interface Patch<out T> {
    data object Keep : Patch<Nothing>
    data class Set<T>(val value: T) : Patch<T>
}

data class BookmarkPatch(
    val type: BookmarkType? = null,
    val title: String? = null,
    val description: Patch<String?> = Patch.Keep,
    val url: Patch<String?> = Patch.Keep,
    val content: Patch<String?> = Patch.Keep,
    val note: Patch<String?> = Patch.Keep,
    val filePath: Patch<String?> = Patch.Keep,
    val mimeType: Patch<String?> = Patch.Keep,
    val fileSize: Patch<Long?> = Patch.Keep,
    val thumbPath: Patch<String?> = Patch.Keep,
    val imageUrl: Patch<String?> = Patch.Keep,
    val favicon: Patch<String?> = Patch.Keep,
    val siteName: Patch<String?> = Patch.Keep,
    val sourceApp: Patch<String?> = Patch.Keep,
    val folderId: Patch<String?> = Patch.Keep,
    val dirId: Patch<String?> = Patch.Keep,
    val isFavorite: Boolean? = null,
    val isArchived: Boolean? = null,
    val readAt: Patch<Long?> = Patch.Keep,
    val pageCount: Patch<Int?> = Patch.Keep,
    val lastPage: Patch<Int?> = Patch.Keep,
    val wordCount: Patch<Int?> = Patch.Keep,
    val durationSec: Patch<Int?> = Patch.Keep,
    val fetchStatus: FetchStatus? = null,
)

data class NewFolderInput(
    val name: String,
    val parentId: String? = null,
    val shape: String? = null,
    val color: String? = null,
    val icon: String? = null,
)

data class FolderPatch(
    val name: String? = null,
    val parentId: Patch<String?> = Patch.Keep,
    val shape: String? = null,
    val color: Patch<String?> = Patch.Keep,
    val icon: Patch<String?> = Patch.Keep,
    val pinned: Boolean? = null,
)

data class NewDirInput(
    val name: String,
    val parentId: String? = null,
    /** When `Keep`, inherits parent's collectionId if `parentId` is provided; `Set(x)` sets explicitly. */
    val collectionId: Patch<String?> = Patch.Keep,
    val color: String? = null,
    val icon: String? = null,
)

data class DirPatch(
    val name: String? = null,
    val parentId: Patch<String?> = Patch.Keep,
    val collectionId: Patch<String?> = Patch.Keep,
    val color: Patch<String?> = Patch.Keep,
    val icon: Patch<String?> = Patch.Keep,
    val pinned: Boolean? = null,
)

data class NewHighlightInput(
    val text: String,
    val bookmarkId: String? = null,
    val note: String? = null,
    val color: HighlightColor? = null,
    val sourceApp: String? = null,
    val sourceUrl: String? = null,
    val sourceTitle: String? = null,
    val page: Int? = null,
    val tagIds: List<String>? = null,
)

data class HighlightPatch(
    val text: String? = null,
    val note: Patch<String?> = Patch.Keep,
    val color: HighlightColor? = null,
)

data class NewFeedInput(
    val url: String,
    val title: String,
    val siteUrl: String? = null,
    val description: String? = null,
    val iconUrl: String? = null,
    val etag: String? = null,
    val lastModified: String? = null,
    val lastFetchedAt: Long? = null,
    val lastError: String? = null,
)

data class FeedPatch(
    val url: String? = null,
    val title: String? = null,
    val siteUrl: Patch<String?> = Patch.Keep,
    val description: Patch<String?> = Patch.Keep,
    val iconUrl: Patch<String?> = Patch.Keep,
    val etag: Patch<String?> = Patch.Keep,
    val lastModified: Patch<String?> = Patch.Keep,
    val lastFetchedAt: Patch<Long?> = Patch.Keep,
    val lastError: Patch<String?> = Patch.Keep,
)

data class NewFeedItemInput(
    val guid: String,
    val url: String? = null,
    val title: String,
    val summary: String? = null,
    val content: String? = null,
    val author: String? = null,
    val imageUrl: String? = null,
    val publishedAt: Long? = null,
    val article: String? = null,
    val articleChars: Int? = null,
)
