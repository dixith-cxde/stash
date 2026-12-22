package app.stash.bookmarks.nav

import android.net.Uri

/** The bottom tabs, left to right. Search lives behind the Home search pill. */
enum class Tab(val key: String) {
    HOME("index"),
    LIBRARY("library"),
    FEEDS("feeds");

    companion object {
        fun fromKey(key: String?): Tab? = entries.firstOrNull { it.key == key || it.name.equals(key, true) }
    }
}

/**
 * Every pushed page (`src/app/` routes of the RN app). Pages open over the tabs and run their own
 * [app.stash.bookmarks.ui.motion.TransitionScreen] animation, so the page below stays visible.
 */
sealed interface Route {
    /** Capture page; [mode] is link / note / file, [paste] pre-fills text. */
    data class Capture(
        val mode: String? = null,
        val folderId: String? = null,
        val dirId: String? = null,
        val paste: String? = null,
    ) : Route

    data class Item(val id: String) : Route

    /** Voice recorder; the note lands in [folderId] / [dirId] when given. */
    data class VoiceRecord(val folderId: String? = null, val dirId: String? = null) : Route
    data class Note(val id: String) : Route

    /** Note editor; id "new" creates a note (in [folderId] when given). */
    data class NoteEdit(val id: String, val folderId: String? = null) : Route
    data class Highlight(val id: String) : Route

    /** Keyword search page opened from the Home search pill. */
    data class Find(val query: String? = null) : Route
    data class Article(val id: String) : Route
    data class Pdf(val id: String, val page: Int? = null) : Route
    data class File(val id: String) : Route
    data class Image(val id: String) : Route
    data object Welcome : Route
    data object LinksCheck : Route

    /** A collection, or a tag page when [id] starts with `tag-`. */
    data class Collection(val id: String) : Route

    /** New collection sheet-page; with [id] it edits that collection. */
    data class CollectionNew(val id: String? = null) : Route
    data class Folder(val id: String) : Route

    /** New folder; [id] edits, [parentId] nests, [collectionId] files it under a collection. */
    data class FolderNew(
        val id: String? = null,
        val parentId: String? = null,
        val collectionId: String? = null,
    ) : Route
    data object Settings : Route
    data class SettingsSection(val section: String) : Route

    companion object {
        /**
         * Parses `stash://…` links (and the same paths without a scheme) into a route, or a tab
         * switch via [DeepLinkTarget.TabTarget]. Unknown links return null.
         */
        fun parse(link: String): DeepLinkTarget? {
            val uri = runCatching { Uri.parse(link) }.getOrNull() ?: return null
            val segments = buildList {
                if (uri.scheme == "stash" && !uri.host.isNullOrEmpty()) add(uri.host!!)
                addAll(uri.pathSegments)
            }.filter { it.isNotEmpty() }
            val q = { name: String -> uri.getQueryParameter(name)?.takeIf { it.isNotEmpty() } }
            val first = segments.getOrNull(0) ?: return DeepLinkTarget.TabTarget(Tab.HOME)
            val second = segments.getOrNull(1)
            val route: Route? = when (first) {
                "capture" -> Capture(q("mode"), q("folderId"), q("dirId"), q("paste"))
                "item" -> second?.let { Item(it) }
                "note" -> second?.let { if (segments.getOrNull(2) == "edit") NoteEdit(it, q("folderId")) else Note(it) }
                "highlight" -> second?.let { Highlight(it) }
                "find" -> Find(q("q"))
                "article" -> second?.let { Article(it) }
                "pdf" -> second?.let { Pdf(it, q("page")?.toIntOrNull()) }
                "file" -> second?.let { File(it) }
                "image" -> second?.let { Image(it) }
                "welcome" -> Welcome
                "links-check" -> LinksCheck
                "collection" -> when (second) {
                    null -> null
                    "new" -> CollectionNew(q("id"))
                    else -> Collection(second)
                }
                "folder" -> when (second) {
                    null -> null
                    "new" -> FolderNew(q("id"), q("parentId"), q("collectionId"))
                    else -> Folder(second)
                }
                "settings" -> if (second != null) SettingsSection(second) else Settings
                "search" -> Find(q("q"))
                "library", "feeds" -> return DeepLinkTarget.TabTarget(Tab.fromKey(first)!!)
                "dev" -> if (second == "tab") return Tab.fromKey(q("to"))?.let { DeepLinkTarget.TabTarget(it) } else null
                else -> null
            }
            return route?.let { DeepLinkTarget.Push(it) }
        }
    }
}

sealed interface DeepLinkTarget {
    data class Push(val route: Route) : DeepLinkTarget
    data class TabTarget(val tab: Tab) : DeepLinkTarget
}
