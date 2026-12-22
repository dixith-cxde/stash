package app.stash.bookmarks.data.model

import app.stash.bookmarks.data.files.FileKinds
import app.stash.bookmarks.data.files.FileLike
import app.stash.bookmarks.data.files.TextFileKind
import java.net.URI
import java.net.URLDecoder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure helpers shared by the Stash screens.
 * Port of `src/features/stash/model.ts` (including self-contained URL/link-kind helpers
 * matching `normalize.ts`, `parseMeta.ts#youtubeId`, and `linkKind.ts` so `data` has no
 * circular dependency on `domain`).
 */
object StashModel {
    enum class CardKind {
        LINK,
        VIDEO,
        PDF,
        NOTE,
        IMAGE,
        FILE,
        MARKDOWN,
        TEXTFILE,
        VOICE,
    }

    data class OpenAction(
        val label: String,
        val icon: String,
    )

    enum class FeedFilter {
        ALL,
        FAVORITES,
        LINKS,
        PDFS,
        NOTES,
        QUOTES,
    }

    sealed interface StashFeedItem {
        val key: String
        val at: Long

        data class BookmarkEntry(
            override val key: String,
            override val at: Long,
            val item: BookmarkWithTags,
            val highlightCount: Int,
        ) : StashFeedItem

        data class HighlightEntry(
            override val key: String,
            override val at: Long,
            val highlight: HighlightWithTags,
        ) : StashFeedItem

        data class FolderEntry(
            override val key: String,
            override val at: Long,
            val dir: DirNode,
        ) : StashFeedItem
    }

    data class Task(
        val line: Int,
        val done: Boolean,
        val text: String,
    )

    data class TaskStats(
        val total: Int,
        val done: Int,
    )

    data class QueueEntry(
        val item: BookmarkWithTags,
        val progress: Double?,
    )

    /** Seeds users can pick for a collection (purple, rose, blue, olive, green, terracotta…). */
    val COLLECTION_SEEDS: List<String> = listOf(
        "#6750A4", "#7D5260", "#2E5E8C", "#776500", "#2F6A51", "#8B4A33", "#006A6A", "#984061",
    )

    val COLLECTION_ICONS: List<String> = listOf(
        "menuBook", "bookmark", "layers", "restaurant", "locationOn", "playArrowFill",
        "folder", "palette", "autoAwesome", "stickyNote2", "public", "label",
    )

    val DECOR_SHAPES: List<String> = listOf("cookie9Sided", "clover4Leaf")

    val TYPE_COUNT_LABEL: Map<BookmarkType, Pair<String, String>> = mapOf(
        BookmarkType.LINK to ("link" to "links"),
        BookmarkType.PDF to ("PDF" to "PDFs"),
        BookmarkType.TEXT to ("note" to "notes"),
        BookmarkType.IMAGE to ("image" to "images"),
        BookmarkType.FILE to ("file" to "files"),
    )

    fun cardKind(b: BookmarkWithTags): CardKind = cardKind(b.bookmark)

    fun cardKind(b: Bookmark): CardKind = cardKind(
        type = b.type,
        url = b.url,
        mimeType = b.mimeType,
        filePath = b.filePath,
        title = b.title,
    )

    fun cardKind(
        type: BookmarkType,
        url: String? = null,
        mimeType: String? = null,
        filePath: String? = null,
        title: String? = null,
    ): CardKind {
        if (type == BookmarkType.LINK) {
            return if (url != null && youtubeId(url) != null) CardKind.VIDEO else CardKind.LINK
        }
        if (type == BookmarkType.FILE && mimeType?.startsWith("audio/") == true) return CardKind.VOICE
        if (type == BookmarkType.FILE || (type == BookmarkType.TEXT && filePath != null)) {
            val t = FileKinds.textFileKind(FileLike(mimeType = mimeType, filePath = filePath, title = title))
            if (t == TextFileKind.MARKDOWN) return CardKind.MARKDOWN
            if (t == TextFileKind.TEXT) return CardKind.TEXTFILE
            return if (type == BookmarkType.TEXT) CardKind.NOTE else CardKind.FILE
        }
        return when (type) {
            BookmarkType.TEXT -> CardKind.NOTE
            BookmarkType.PDF -> CardKind.PDF
            BookmarkType.IMAGE -> CardKind.IMAGE
            BookmarkType.LINK, BookmarkType.FILE -> CardKind.FILE
        }
    }

    fun isTextFileKind(k: CardKind): Boolean = k == CardKind.MARKDOWN || k == CardKind.TEXTFILE

    fun kindLabel(b: BookmarkWithTags): String? = kindLabel(b.bookmark)

    fun kindLabel(b: Bookmark): String? = kindLabel(b.type, b.url, b.mimeType, b.filePath, b.title)

    fun kindLabel(
        type: BookmarkType,
        url: String? = null,
        mimeType: String? = null,
        filePath: String? = null,
        title: String? = null,
    ): String? {
        val k = cardKind(type, url, mimeType, filePath, title)
        if (k == CardKind.LINK) return linkKindLabel(linkKind(url))
        if (k == CardKind.MARKDOWN || k == CardKind.TEXTFILE || k == CardKind.FILE) {
            return FileKinds.fileLabel(FileLike(mimeType = mimeType, filePath = filePath, title = title))
        }
        return null
    }

    fun openAction(b: Bookmark): OpenAction {
        val k = cardKind(b)
        if (b.sourceApp == "Feeds" && k == CardKind.LINK) return OpenAction("Read", "menuBook")
        return when (k) {
            CardKind.VIDEO -> OpenAction("Watch", "playArrowFill")
            CardKind.PDF -> OpenAction("Open PDF", "pictureAsPdf")
            CardKind.IMAGE -> OpenAction("View image", "image")
            CardKind.NOTE -> OpenAction("Open note", "stickyNote2")
            CardKind.MARKDOWN -> OpenAction("Read", "menuBook")
            CardKind.TEXTFILE -> OpenAction("Open file", "description")
            CardKind.FILE -> OpenAction("Open with app", "openInNew")
            CardKind.VOICE -> OpenAction("Play", "playArrowFill")
            CardKind.LINK -> when (linkKind(b.url)) {
                is LinkKindInfo.App -> OpenAction("Get app", "apps")
                is LinkKindInfo.Repo -> OpenAction("Open repo", "code")
                is LinkKindInfo.Pkg -> OpenAction("Open package", "category")
                is LinkKindInfo.Docs -> OpenAction("Open docs", "menuBook")
                is LinkKindInfo.Video -> OpenAction("Watch", "playArrowFill")
                is LinkKindInfo.Link -> if ((b.wordCount ?: 0) > 0) OpenAction("Read", "menuBook") else OpenAction("Open", "openInNew")
            }
        }
    }

    fun kindIcon(b: Bookmark): String? = kindIcon(b.type, b.url, b.mimeType, b.filePath, b.title)

    fun kindIcon(
        type: BookmarkType,
        url: String? = null,
        mimeType: String? = null,
        filePath: String? = null,
        title: String? = null,
    ): String? {
        val k = cardKind(type, url, mimeType, filePath, title)
        if (k == CardKind.LINK) {
            return when (linkKind(url)) {
                is LinkKindInfo.App -> "apps"
                is LinkKindInfo.Repo -> "code"
                is LinkKindInfo.Pkg -> "category"
                is LinkKindInfo.Docs -> "menuBook"
                else -> null
            }
        }
        if (k == CardKind.MARKDOWN) return "markdown"
        if (k == CardKind.VOICE) return "mic"
        if (k == CardKind.TEXTFILE) {
            val label = FileKinds.fileLabel(FileLike(mimeType = mimeType, filePath = filePath, title = title))
            if (label == ".csv" || label == ".tsv") return "tableChart"
            if (label == "Text" || label == ".log") return "textSnippet"
            return "dataObject"
        }
        if (k == CardKind.FILE) return "description"
        return null
    }

    fun filePreview(b: Bookmark, lines: Int = 4): String {
        val text = b.content.orEmpty()
        if (text.isEmpty()) return ""
        return if (cardKind(b) == CardKind.MARKDOWN) {
            FileKinds.markdownPlain(text, lines * 60)
        } else {
            FileKinds.headLines(text, lines, 80)
        }
    }

    /**
     * Starred items first, then folders (like a file manager), then bookmarks and highlights
     * interleaved, newest first.
     */
    fun mergeFeed(
        items: List<BookmarkWithTags>,
        highlights: List<HighlightWithTags>,
        counts: Map<String, Int>,
        dirs: List<DirNode> = emptyList(),
    ): List<StashFeedItem> {
        val out = ArrayList<StashFeedItem>(items.size + highlights.size)
        for (item in items) {
            out.add(
                StashFeedItem.BookmarkEntry(
                    key = "b:${item.id}",
                    at = item.createdAt,
                    item = item,
                    highlightCount = counts[item.id] ?: 0,
                ),
            )
        }
        for (hl in highlights) {
            out.add(
                StashFeedItem.HighlightEntry(
                    key = "h:${hl.id}",
                    at = hl.createdAt,
                    highlight = hl,
                ),
            )
        }
        out.sortByDescending { it.at }
        // Starred items lead the feed, newest first among themselves.
        val (starred, rest) = out.partition { it is StashFeedItem.BookmarkEntry && it.item.isFavorite }
        val folderEntries = dirs.map { dir ->
            StashFeedItem.FolderEntry(
                key = "d:${dir.id}",
                at = dir.updatedAt,
                dir = dir,
            )
        }
        return starred + folderEntries + rest
    }

    fun matchesFilter(f: StashFeedItem, filter: FeedFilter): Boolean {
        if (filter == FeedFilter.ALL) return true
        if (f is StashFeedItem.FolderEntry) return false
        if (f is StashFeedItem.HighlightEntry) return filter == FeedFilter.QUOTES
        val b = (f as StashFeedItem.BookmarkEntry).item
        if (filter == FeedFilter.FAVORITES) return b.isFavorite
        val k = cardKind(b)
        return when (filter) {
            FeedFilter.LINKS -> k == CardKind.LINK || k == CardKind.VIDEO
            FeedFilter.PDFS -> k == CardKind.PDF
            FeedFilter.NOTES -> k == CardKind.NOTE || k == CardKind.VOICE
            FeedFilter.ALL, FeedFilter.QUOTES, FeedFilter.FAVORITES -> false
        }
    }

    fun estimateHeight(f: StashFeedItem): Int = when (f) {
        is StashFeedItem.FolderEntry ->
            136 + (if (f.dir.covers.isNotEmpty()) 66 else 0) + (if (f.dir.name.length > 18) 22 else 0)
        is StashFeedItem.HighlightEntry ->
            110 + min(4, kotlin.math.ceil(f.highlight.text.length / 32.0).toInt()) * 24
        is StashFeedItem.BookmarkEntry -> when (cardKind(f.item)) {
            CardKind.PDF -> 176 + 100
            CardKind.VIDEO -> 112 + 84
            CardKind.NOTE -> {
                val tasks = taskStats(f.item.content.orEmpty()).total
                100 + min(3, tasks) * 24 + 30
            }
            CardKind.IMAGE -> 160 + 70
            CardKind.VOICE -> 120 + min(3, (f.item.content?.length ?: 0) / 32 + 1) * 22
            CardKind.MARKDOWN, CardKind.TEXTFILE -> 74 + 4 * 18 + 40
            else -> 132 + 110 + (if (kindLabel(f.item) != null) 24 else 0)
        }
    }

    /** Splits items into two columns, each item going to the currently shorter one. */
    fun <T> masonry(items: List<T>, height: (T) -> Int): Pair<List<T>, List<T>> {
        val left = mutableListOf<T>()
        val right = mutableListOf<T>()
        var h0 = 0
        var h1 = 0
        for (it in items) {
            if (h0 <= h1) {
                left.add(it)
                h0 += height(it) + 8
            } else {
                right.add(it)
                h1 += height(it) + 8
            }
        }
        return left to right
    }

    private fun fnv1a32(s: String): Long {
        var h = 2166136261L
        for (i in s.indices) {
            h = h xor s[i].code.toLong()
            h = (h * 16777619L) and 0xFFFFFFFFL
        }
        return h
    }

    fun seedFor(key: String): String =
        COLLECTION_SEEDS[(fnv1a32(key) % COLLECTION_SEEDS.size).toInt()]

    fun folderSeed(f: Folder): String = f.color ?: seedFor(f.id)

    fun hostSeed(url: String?): String = seedFor(if (!url.isNullOrEmpty()) hostOf(url) else "note")

    fun folderIcon(f: Folder): String =
        if (f.icon != null && f.icon in COLLECTION_ICONS) f.icon else "folder"

    fun sourceLabel(b: Bookmark): String {
        if (!b.url.isNullOrEmpty()) {
            return if (youtubeId(b.url) != null) "YouTube" else hostOf(b.url)
        }
        if (b.type == BookmarkType.PDF) return "PDF"
        val k = cardKind(b)
        if (k == CardKind.MARKDOWN || k == CardKind.TEXTFILE) {
            return FileKinds.fileLabel(FileLike(mimeType = b.mimeType, filePath = b.filePath, title = b.title))
        }
        if (b.type == BookmarkType.TEXT) return "Note"
        if (k == CardKind.VOICE) return "Voice note"
        return b.sourceApp ?: FileKinds.fileLabel(FileLike(mimeType = b.mimeType, filePath = b.filePath, title = b.title))
    }

    fun glyphFor(b: Bookmark): String {
        if (b.type == BookmarkType.PDF) return "PDF"
        val k = cardKind(b)
        if (k == CardKind.MARKDOWN || k == CardKind.TEXTFILE || k == CardKind.FILE) {
            return FileKinds.fileGlyph(FileLike(mimeType = b.mimeType, filePath = b.filePath))
        }
        if (b.type == BookmarkType.TEXT) return "MD"
        val name = b.siteName?.takeIf { it.isNotEmpty() }
            ?: b.url?.takeIf { it.isNotEmpty() }?.let { hostOf(it) }
            ?: b.title.takeIf { it.isNotEmpty() }
            ?: "?"
        return name.replace(LEADING_THE_RE, "").firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }

    fun readingMinutes(words: Int?): Int? {
        if (words == null || words == 0) return null
        return max(1, (words / 230.0).roundToInt())
    }

    fun formatDuration(sec: Int?): String? {
        if (sec == null || sec == 0) return null
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        val mm = if (h > 0) m.toString().padStart(2, '0') else m.toString()
        val ss = s.toString().padStart(2, '0')
        return if (h > 0) "$h:$mm:$ss" else "$mm:$ss"
    }

    private val TASK_RE = Regex("""^\s*[-*+]\s+\[([ xX])\]\s+(.*)$""")
    private val CHECKBOX_RE = Regex("""\[([ xX])\]""")
    private val FENCE_CODE_RE = Regex("""```[\s\S]*?```""")
    private val MD_SYMBOLS_RE = Regex("""[#>*_`\[\]()-]""")
    private val WIKI_LINK_RE = Regex("""\[\[([^\]]+)\]\]""")
    private val LEADING_THE_RE = Regex("""^the\s+""", RegexOption.IGNORE_CASE)

    fun tasksIn(md: String): List<Task> {
        val out = mutableListOf<Task>()
        md.split('\n').forEachIndexed { line, text ->
            val m = TASK_RE.find(text)
            if (m != null) {
                out.add(Task(line = line, done = m.groupValues[1] != " ", text = m.groupValues[2].trim()))
            }
        }
        return out
    }

    fun taskStats(md: String): TaskStats {
        val t = tasksIn(md)
        return TaskStats(total = t.size, done = t.count { it.done })
    }

    /** Flips the checkbox on one source line, keeping everything else byte-for-byte. */
    fun toggleTask(md: String, line: Int): String {
        val lines = md.split('\n').toMutableList()
        if (line in lines.indices) {
            val match = CHECKBOX_RE.find(lines[line])
            if (match != null) {
                val next = if (match.groupValues[1] == " ") "[x]" else "[ ]"
                lines[line] = lines[line].replaceRange(match.range, next)
            }
        }
        return lines.joinToString("\n")
    }

    fun wordCount(md: String): Int {
        val plain = md.replace(FENCE_CODE_RE, " ").replace(MD_SYMBOLS_RE, " ")
        return plain.trim().split(Regex("""\s+""")).count { it.isNotEmpty() }
    }

    fun wikiLinks(md: String): List<String> =
        WIKI_LINK_RE.findAll(md).map { it.groupValues[1].trim() }.toList()

    fun readingQueue(items: List<BookmarkWithTags>, max: Int = 8): List<QueueEntry> {
        val live = items.filter { !it.isArchived }
        val started = live
            .filter {
                it.type == BookmarkType.PDF &&
                    (it.pageCount ?: 0) > 0 &&
                    (it.lastPage ?: 0) > 1 &&
                    it.lastPage!! < it.pageCount!!
            }
            .sortedByDescending { it.updatedAt }
            .map { QueueEntry(item = it, progress = it.lastPage!!.toDouble() / it.pageCount!!.toDouble()) }
        val seen = started.map { it.item.id }.toHashSet()
        val unread = live
            .filter { it.id !in seen && it.readAt == null }
            .filter {
                val k = cardKind(it)
                when {
                    k == CardKind.PDF || k == CardKind.MARKDOWN -> true
                    k != CardKind.LINK -> false
                    else -> it.sourceApp == "Feeds" || (it.wordCount ?: 0) > 0 || linkKind(it.url) is LinkKindInfo.Docs
                }
            }
            .sortedByDescending { it.createdAt }
            .map { QueueEntry(item = it, progress = null) }
        return (started + unread).take(max)
    }

    fun highlightsMarkdown(b: Bookmark, hls: List<HighlightWithTags>): String {
        val unit = if (b.type == BookmarkType.PDF) "p." else "¶"
        val out = mutableListOf("# ${b.title.ifEmpty { "Highlights" }}")
        if (!b.url.isNullOrEmpty()) out.add(b.url)
        for (h in hls) {
            val quote = h.text.trim().split('\n').joinToString("\n") { l -> "> $l" }
            out.add(if (h.page != null && h.page != 0) "$quote\n>\n> — $unit ${h.page}" else quote)
            if (!h.note.isNullOrEmpty()) out.add("Note: ${h.note}")
        }
        return "${out.joinToString("\n\n")}\n"
    }

    /* --------------- Internal pure URL/LinkKind helpers for parity --------------- */

    internal fun hostOf(url: String): String = try {
        val host = URI(url).host ?: return url
        host.removePrefix("www.")
    } catch (_: Exception) {
        url
    }

    internal fun youtubeId(url: String): String? = try {
        val u = URI(url)
        val host = (u.host ?: return null).lowercase().replace(Regex("""^(www|m)\."""), "")
        val path = u.rawPath ?: ""
        when {
            host == "youtu.be" -> path.removePrefix("/").substringBefore('/').takeIf { it.isNotEmpty() }
            host == "youtube.com" || host == "music.youtube.com" -> {
                if (path == "/watch") {
                    parseQueryParam(u.rawQuery, "v")
                } else {
                    Regex("""^/(shorts|embed|live)/([^/?#]+)""").find(path)?.groupValues?.get(2)
                }
            }
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    private fun parseQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrEmpty()) return null
        for (pair in rawQuery.split('&')) {
            val idx = pair.indexOf('=')
            val k = if (idx >= 0) pair.substring(0, idx) else pair
            if (decodeComponent(k) == key) {
                return if (idx >= 0) decodeComponent(pair.substring(idx + 1)) else ""
            }
        }
        return null
    }

    private fun decodeComponent(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        s
    }

    private sealed interface LinkKindInfo {
        data class App(val store: String) : LinkKindInfo
        data class Repo(val owner: String, val name: String) : LinkKindInfo
        data class Pkg(val name: String) : LinkKindInfo
        data class Docs(val site: String) : LinkKindInfo
        data object Video : LinkKindInfo
        data object Link : LinkKindInfo
    }

    private val GITHUB_RESERVED = setOf(
        "about", "apps", "collections", "contact", "customer-stories", "enterprise", "events", "explore",
        "features", "issues", "login", "marketplace", "new", "notifications", "orgs", "organizations",
        "pricing", "pulls", "readme", "search", "security", "settings", "site", "sponsors", "team",
        "topics", "trending", "join", "signup", "codespaces", "resources", "solutions",
    )
    private val GITLAB_RESERVED = setOf("explore", "help", "users", "dashboard", "groups", "projects", "search", "admin", "-")
    private val DOCS_PATH = setOf("docs", "doc", "documentation", "reference", "manual", "api-reference", "apidocs", "handbook")
    private val DOCS_HOSTS = mapOf(
        "developer.mozilla.org" to "MDN",
        "learn.microsoft.com" to "Microsoft Learn",
        "docs.rs" to "docs.rs",
        "devdocs.io" to "DevDocs",
        "docs.python.org" to "Python",
        "kotlinlang.org" to "Kotlin",
        "reactnative.dev" to "React Native",
    )

    private fun linkKind(url: String?): LinkKindInfo {
        if (url.isNullOrBlank()) return LinkKindInfo.Link
        val u = try {
            val parsed = URI(url.trim())
            val scheme = parsed.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") parsed else return LinkKindInfo.Link
        } catch (_: Exception) {
            return LinkKindInfo.Link
        }
        val host = (u.host ?: return LinkKindInfo.Link).lowercase().replace(Regex("""^(www|m)\."""), "")
        val p = (u.rawPath ?: "").split('/').filter { it.isNotEmpty() }.map { decodeComponent(it) }

        if (youtubeId(url) != null) return LinkKindInfo.Video

        if (host == "play.google.com" && p.getOrNull(0) == "store" && p.getOrNull(1) == "apps") {
            return LinkKindInfo.App("Play Store")
        }
        if ((host == "apps.apple.com" || host == "itunes.apple.com") && "app" in p) {
            return LinkKindInfo.App("App Store")
        }
        if (host == "f-droid.org") {
            val idx = p.indexOf("packages")
            if (idx >= 0 && p.getOrNull(idx + 1) != null) return LinkKindInfo.App("F-Droid")
        }
        if (host == "apps.microsoft.com" && "detail" in p) {
            return LinkKindInfo.App("Microsoft Store")
        }

        if (host == "github.com" && p.size >= 2 && p[0].lowercase() !in GITHUB_RESERVED) {
            return LinkKindInfo.Repo(p[0], p[1].removeSuffix(".git"))
        }
        if (host == "gitlab.com" && p.size >= 2 && p[0] !in GITLAB_RESERVED) {
            val dash = p.indexOf("-")
            val path = if (dash >= 0) p.subList(0, dash) else p
            if (path.size >= 2) {
                return LinkKindInfo.Repo(path.dropLast(1).joinToString("/"), path.last().removeSuffix(".git"))
            }
        }
        if (host == "codeberg.org" && p.size >= 2 && p[0] !in setOf("explore", "user", "repo", "org")) {
            return LinkKindInfo.Repo(p[0], p[1].removeSuffix(".git"))
        }
        if (host == "bitbucket.org" && p.size >= 2) {
            return LinkKindInfo.Repo(p[0], p[1].removeSuffix(".git"))
        }
        if (host == "git.sr.ht" && p.size >= 2 && p[0].startsWith("~")) {
            return LinkKindInfo.Repo(p[0].drop(1), p[1])
        }

        if (host == "npmjs.com" && p.getOrNull(0) == "package" && p.getOrNull(1) != null) {
            val name = if (p[1].startsWith("@") && p.getOrNull(2) != null) "${p[1]}/${p[2]}" else p[1]
            return LinkKindInfo.Pkg(name)
        }
        if (host == "pypi.org" && p.getOrNull(0) == "project" && p.getOrNull(1) != null) {
            return LinkKindInfo.Pkg(p[1])
        }
        if (host == "crates.io" && p.getOrNull(0) == "crates" && p.getOrNull(1) != null) {
            return LinkKindInfo.Pkg(p[1])
        }
        if (host == "pub.dev" && p.getOrNull(0) == "packages" && p.getOrNull(1) != null) {
            return LinkKindInfo.Pkg(p[1])
        }
        if (host == "pkg.go.dev" && p.isNotEmpty()) {
            return LinkKindInfo.Pkg(p.joinToString("/"))
        }

        DOCS_HOSTS[host]?.let { return LinkKindInfo.Docs(it) }
        val rtd = Regex("""^([^.]+)\.readthedocs\.(io|org)$""").find(host)
        if (rtd != null) return LinkKindInfo.Docs(rtd.groupValues[1])
        val docsSub = Regex("""^(docs|developer|developers|devdocs|api-docs|reference)\.""")
        if (docsSub.containsMatchIn(host)) {
            return LinkKindInfo.Docs(host.replace(docsSub, ""))
        }
        if (p.isNotEmpty() && p[0].lowercase() in DOCS_PATH) {
            return LinkKindInfo.Docs(host)
        }

        return LinkKindInfo.Link
    }

    private fun linkKindLabel(k: LinkKindInfo): String? = when (k) {
        is LinkKindInfo.App -> "App · ${k.store}"
        is LinkKindInfo.Repo -> "Repo · ${k.owner}/${k.name}"
        is LinkKindInfo.Pkg -> "Package · ${k.name}"
        is LinkKindInfo.Docs -> "Docs · ${k.site}"
        LinkKindInfo.Video, LinkKindInfo.Link -> null
    }
}
