package app.stash.bookmarks.domain.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import java.util.Locale
import kotlin.math.floor

/**
 * Discussion data for the article reader. Pure, no Android/UI dependencies.
 *
 * Reader-mode Markdown (`feed_items.article`) may end with a discussion block written by the
 * extractor, as HTML comments the Markdown renderer ignores:
 *
 *   <!-- stash:meta {"byline":"Jane Doe","siteName":"Example"} -->
 *   <!-- stash:discussion {"title":"37 Comments","count":37,"url":"https://…#comments"} -->
 *   <!-- stash:comment {"author":"ann","time":"2026-11-14T04:01:00Z","depth":0} -->
 *   comment body (Markdown)
 *
 * Articles cached before that format still carry the page's comment thread inline, as a
 * "37 Comments on …" heading followed by "[#1](permalink)" blocks. `parseReaderMarkdown`
 * understands both and always returns the body without the thread.
 */

data class ReaderComment(
    val author: String?,
    /** ISO date or the page's own text ("Today, 04:01"). */
    val time: String?,
    /** 0 for top-level comments, 1+ for replies. */
    val depth: Int,
    val markdown: String,
    val permalink: String?,
)

data class Discussion(
    val title: String?,
    /** The count the page states, else the number of comments found. */
    val count: Int?,
    val url: String?,
    val comments: List<ReaderComment>,
)

/** `v`: the reader format the article was extracted with (absent on articles cached before v2). */
data class ReaderMeta(
    val byline: String?,
    val siteName: String?,
    val v: Int? = null,
)

/**
 * Current reader format. Bump it when extraction changes in a way cached articles should pick
 * up (v2: Markdown tables); the reader re-extracts articles saved with an older one.
 */
const val READER_FORMAT = 2

data class ParsedArticle(
    val body: String,
    val meta: ReaderMeta?,
    val discussion: Discussion?,
)

data class InlineThread(
    val body: String,
    val discussion: Discussion?,
)

/** Caps so a huge thread never bloats the cached row or the screen. */
const val MAX_COMMENTS = 60
private const val MAX_COMMENT_CHARS = 3000
private const val MAX_DISCUSSION_CHARS = 24_000

// ---------------------------------------------------------------------------------------------
// Serialized format

private val MARKER = Regex("^<!-- stash:(meta|discussion|comment) (\\{.*\\}) -->$")
private val START_RE = Regex("^<!-- stash:(meta|discussion|comment) ", RegexOption.MULTILINE)

/** JSON that can never close the HTML comment it lives in. */
private fun escapeJsonForComment(obj: JsonObject): String =
    Json.encodeToString(JsonObject.serializer(), obj)
        .replace("-", "\\u002d")
        .replace(">", "\\u003e")

private fun str(v: JsonElement?): String? =
    (v as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }

private fun num(v: JsonElement?): Int? =
    (v as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
        ?.takeIf { it.isFinite() && it >= 0.0 }
        ?.let { floor(it).toInt() }

private fun putNullableString(builder: kotlinx.serialization.json.JsonObjectBuilder, key: String, value: String?) {
    if (value == null) builder.put(key, JsonNull) else builder.put(key, value)
}

private fun putNullableInt(builder: kotlinx.serialization.json.JsonObjectBuilder, key: String, value: Int?) {
    if (value == null) builder.put(key, JsonNull) else builder.put(key, value)
}

/** The trailing block the extractor appends to the Markdown. Empty when there is nothing to add. */
fun serializeExtras(meta: ReaderMeta?, discussion: Discussion?): String {
    val out = mutableListOf<String>()
    if (meta != null && (!meta.byline.isNullOrEmpty() || !meta.siteName.isNullOrEmpty() || (meta.v ?: 0) != 0)) {
        val metaObj = buildJsonObject {
            putNullableString(this, "byline", meta.byline)
            putNullableString(this, "siteName", meta.siteName)
            if (meta.v != null) put("v", meta.v)
        }
        out.add("<!-- stash:meta ${escapeJsonForComment(metaObj)} -->")
    }
    if (discussion != null && discussion.comments.isNotEmpty()) {
        val discObj = buildJsonObject {
            putNullableString(this, "title", discussion.title)
            putNullableInt(this, "count", discussion.count)
            putNullableString(this, "url", discussion.url)
        }
        out.add("<!-- stash:discussion ${escapeJsonForComment(discObj)} -->")
        var total = 0
        for (c in discussion.comments.take(MAX_COMMENTS)) {
            val body = clipComment(c.markdown.trim(), MAX_COMMENT_CHARS)
            if (body.isEmpty()) continue
            total += body.length
            if (total > MAX_DISCUSSION_CHARS) break
            val commentObj = buildJsonObject {
                putNullableString(this, "author", c.author)
                putNullableString(this, "time", c.time)
                put("depth", c.depth)
                putNullableString(this, "permalink", c.permalink)
            }
            out.add("<!-- stash:comment ${escapeJsonForComment(commentObj)} -->\n\n$body")
        }
    }
    return out.joinToString("\n\n")
}

private fun clipComment(s: String, max: Int): String {
    if (s.length <= max) return s
    val cut = s.lastIndexOf("\n\n", max)
    return "${s.substring(0, if (cut > max / 2) cut else max).trim()} …"
}

private fun parseSerialized(md: String): ParsedArticle? {
    val startMatch = START_RE.find(md) ?: return null
    val start = startMatch.range.first
    val body = md.substring(0, start).trim()
    var meta: ReaderMeta? = null
    var discussionTitle: String? = null
    var discussionCount: Int? = null
    var discussionUrl: String? = null
    var hasDiscussion = false
    val comments = mutableListOf<ReaderComment>()

    var curAuthor: String? = null
    var curTime: String? = null
    var curDepth = 0
    var curPermalink: String? = null
    val curMarkdown = StringBuilder()
    var hasCurrent = false

    fun finish() {
        if (hasCurrent && hasDiscussion) {
            val trimmed = curMarkdown.toString().trim()
            if (trimmed.isNotEmpty()) {
                comments.add(
                    ReaderComment(
                        author = curAuthor,
                        time = curTime,
                        depth = curDepth,
                        markdown = trimmed,
                        permalink = curPermalink,
                    ),
                )
            }
        }
        hasCurrent = false
        curMarkdown.clear()
    }

    for (line in md.substring(start).split('\n')) {
        val m = MARKER.matchEntire(line)
        if (m == null) {
            if (hasCurrent) curMarkdown.append(line).append('\n')
            continue
        }
        val data = try {
            Json.parseToJsonElement(m.groupValues[2]) as? JsonObject ?: continue
        } catch (_: Exception) {
            continue
        }
        finish()
        when (m.groupValues[1]) {
            "meta" -> {
                val v = num(data["v"])
                meta = ReaderMeta(
                    byline = str(data["byline"]),
                    siteName = str(data["siteName"]),
                    v = if (v != null && v != 0) v else null,
                )
            }
            "discussion" -> {
                hasDiscussion = true
                discussionTitle = str(data["title"])
                discussionCount = num(data["count"])
                discussionUrl = str(data["url"])
            }
            else -> {
                hasDiscussion = true
                hasCurrent = true
                curAuthor = str(data["author"])
                curTime = str(data["time"])
                curDepth = minOf(num(data["depth"]) ?: 0, 8)
                curPermalink = str(data["permalink"])
                curMarkdown.clear()
            }
        }
    }
    finish()
    val discussion = if (hasDiscussion && comments.isNotEmpty()) {
        Discussion(
            title = discussionTitle,
            count = discussionCount,
            url = discussionUrl,
            comments = comments,
        )
    } else {
        null
    }
    return ParsedArticle(body = body, meta = meta, discussion = discussion)
}

// ---------------------------------------------------------------------------------------------
// Legacy (inline thread) format

/** Heading text that opens a comment thread: "37 Comments on …", "Comments", "Discussion". */
private val COMMENTS_HEADING = Regex(
    "^(\\d[\\d,.]*\\s+(comments?|responses|replies|thoughts)\\b|(reader\\s+)?(comments?|discussion|responses|replies)(\\s*\\(\\d[\\d,]*\\))?$|join the discussion|leave a (reply|comment))",
    RegexOption.IGNORE_CASE,
)

/** A block that is only a post number or its permalink: "#1", "[#12](https://…)". */
private val POST_MARKER = Regex("^\\[?#(\\d+)\\]?(?:\\((\\S*?)\\))?$")

/** "[Discuss (37 Comments)](…#comments)" and similar jump links in the byline. */
private val JUMP_LINK = Regex(
    "\\[[^\\]\\n]*\\b(comments?|discuss(ion)?|repl(y|ies))\\b[^\\]\\n]*\\]\\([^)\\s]*#(comments?|respond|disqus_thread|discussion|replies)\\)",
    RegexOption.IGNORE_CASE,
)

private val HEADING_PREFIX_RE = Regex("^#{1,6}\\s+")
private val LINK_OR_IMG_RE = Regex("!?\\[([^\\]]*)\\]\\([^)]*\\)")
private val EMPH_RE = Regex("[*_`]")
private val FENCE_OPEN_RE = Regex("^(```|~~~)")
private val HEADING_START_RE = Regex("^#{1,6}\\s")
private val HTTP_URL_RE = Regex("^https?://", RegexOption.IGNORE_CASE)
private val COUNT_PRIMARY_RE = Regex("(\\d[\\d,.]*)\\s+(comments?|responses|replies|thoughts)\\b", RegexOption.IGNORE_CASE)
private val COUNT_PAREN_RE = Regex("\\((\\d[\\d,]*)\\)")
private val BARE_PUNCT_RE = Regex("[#*_>\\-\\s]")
private val LINK_URL_RE = Regex("\\]\\((https?://[^)\\s]+)\\)")
private val ON_TAIL_RE = Regex("\\s+on\\s+.*$", RegexOption.IGNORE_CASE)
private val TRAILING_HORIZ_WS_RE = Regex("[ \\t]+\\n")

/** Heading text without Markdown emphasis or link targets. */
fun headingText(line: String): String =
    line.replaceFirst(HEADING_PREFIX_RE, "")
        .replace(LINK_OR_IMG_RE) { it.groupValues[1] }
        .replace(EMPH_RE, "")
        .trim()

/** Splits Markdown into blocks at blank lines, keeping fenced code blocks whole. Linear. */
private fun blocks(md: String): List<String> {
    val out = mutableListOf<String>()
    val cur = mutableListOf<String>()
    var fence: String? = null
    for (line in md.split('\n')) {
        val f = FENCE_OPEN_RE.find(line)?.groupValues?.get(1)
        if (f != null) {
            fence = if (fence != null) {
                if (line.startsWith(fence)) null else fence
            } else {
                f
            }
        }
        if (fence == null && line.trim().isEmpty()) {
            if (cur.isNotEmpty()) out.add(cur.joinToString("\n"))
            cur.clear()
        } else {
            cur.add(line)
        }
    }
    if (cur.isNotEmpty()) out.add(cur.joinToString("\n"))
    return out
}

private fun countIn(s: String): Int? {
    val m = COUNT_PRIMARY_RE.find(s) ?: COUNT_PAREN_RE.find(s) ?: return null
    return m.groupValues[1].replace(",", "").replace(".", "").toIntOrNull()
}

/**
 * Finds an inline comment thread (a comments heading, then "#N" post blocks) and lifts it out
 * of the body. Returns null when there is none; a bare trailing "Leave a reply" heading is
 * dropped from the body.
 */
fun splitInlineThread(md: String): InlineThread? {
    val bs = blocks(md)
    var at = -1
    for (i in 1 until bs.size) {
        if (HEADING_START_RE.containsMatchIn(bs[i]) && '\n' !in bs[i] && COMMENTS_HEADING.containsMatchIn(headingText(bs[i]))) {
            at = i
            break
        }
    }
    if (at == -1) return null
    val heading = headingText(bs[at])
    val tail = bs.subList(at + 1, bs.size)
    val comments = mutableListOf<ReaderComment>()
    var curPermalink: String? = null
    val curMarkdown = StringBuilder()
    var hasCur = false

    fun flushCur() {
        if (hasCur && curMarkdown.isNotEmpty()) {
            comments.add(
                ReaderComment(
                    author = null,
                    time = null,
                    depth = 0,
                    markdown = curMarkdown.toString(),
                    permalink = curPermalink,
                ),
            )
        }
    }

    for (b in tail) {
        val m = POST_MARKER.matchEntire(b.trim())
        if (m != null) {
            flushCur()
            val href = m.groupValues[2]
            curPermalink = if (href.isNotEmpty() && HTTP_URL_RE.containsMatchIn(href)) href else null
            curMarkdown.clear()
            hasCur = true
            continue
        }
        if (hasCur) {
            if (curMarkdown.isNotEmpty()) curMarkdown.append("\n\n")
            curMarkdown.append(b)
        }
    }
    flushCur()

    val body = bs.subList(0, at).joinToString("\n\n")
    if (comments.isEmpty()) {
        // A form heading with nothing readable after it ("Leave a Reply"): drop it.
        val rest = tail.joinToString(" ").replace(BARE_PUNCT_RE, "")
        return if (rest.length < 40) InlineThread(body = body, discussion = null) else null
    }
    val link = LINK_URL_RE.find(bs[at])?.groupValues?.get(1)
    return InlineThread(
        body = body,
        discussion = Discussion(
            title = heading.replaceFirst(ON_TAIL_RE, "").ifEmpty { "Comments" },
            count = countIn(heading) ?: comments.size,
            url = link,
            comments = comments,
        ),
    )
}

/** Removes "Discuss (37 Comments)"-style jump links from a body. */
fun dropJumpLinks(md: String): String =
    md.replace(JUMP_LINK, "").replace(TRAILING_HORIZ_WS_RE, "\n")

private const val MONTH = "(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?"
private const val DAY = "\\d{1,2}(st|nd|rd|th)?"

/** Byline and dateline scraps the metadata card already shows ("by", "Today, 04:01", a date). */
private val CHROME_LINES = listOf(
    Regex("^by:?$", RegexOption.IGNORE_CASE),
    Regex("^(by\\s+)?\\[[^\\]\\n]{1,60}\\]\\([^)\\s]*/(members?|authors?|people|profiles?|users?|staff|writers?)/[^)\\s]*\\)$", RegexOption.IGNORE_CASE),
    Regex("^(((mon|tues|wednes|thurs|fri|satur|sun)day),?\\s+)?($MONTH\\s+$DAY,?|$DAY\\s+$MONTH)\\s+\\d{4}$", RegexOption.IGNORE_CASE),
    Regex("^(today|yesterday),?\\s+\\d{1,2}:\\d{2}(\\s*[ap]\\.?m\\.?)?$", RegexOption.IGNORE_CASE),
)
private val PARA_SPLIT_RE = Regex("\\n{2,}")

/** Drops dateline/byline scraps from the first few blocks of a body (before the first real paragraph). */
fun dropLeadingChrome(md: String): String {
    val bs = md.split(PARA_SPLIT_RE)
    var i = 0
    while (i < bs.size && i < 6) {
        val b = bs[i].trim()
        if (b.length > 80 || CHROME_LINES.none { it.containsMatchIn(b) }) break
        i++
    }
    return if (i > 0) bs.subList(i, bs.size).joinToString("\n\n") else md
}

private fun tidy(body: String): String = dropLeadingChrome(dropJumpLinks(body))

/**
 * Body, extractor metadata and discussion from reader-mode Markdown, whichever format it is in.
 * Cheap and linear; call it once per article (memoize).
 */
fun parseReaderMarkdown(md: String): ParsedArticle {
    parseSerialized(md)?.let { s ->
        return s.copy(body = tidy(s.body))
    }
    splitInlineThread(md)?.let { inline ->
        return ParsedArticle(body = tidy(inline.body), meta = null, discussion = inline.discussion)
    }
    return ParsedArticle(body = tidy(md), meta = null, discussion = null)
}

// ---------------------------------------------------------------------------------------------
// Link-aggregator feeds (Hacker News, hnrss, Lobsters-style "Comments URL" boilerplate)

data class AggregatorInfo(
    val commentsUrl: String,
    val comments: Int?,
    val points: Int?,
    /** "Hacker News" for news.ycombinator.com, else the thread's host. */
    val site: String,
)

private fun intOf(s: String?): Int? {
    if (s == null) return null
    return s.replace(",", "").replace(".", "").toIntOrNull()
}

private val COMMENTS_URL_RE = Regex("Comments URL:\\s*(https?://\\S+)", RegexOption.IGNORE_CASE)
private val HOST_RE = Regex("^https?://(?:www\\.)?([^/?#]+)", RegexOption.IGNORE_CASE)
private val COMMENTS_COUNT_RE = Regex("#\\s*Comments:\\s*(\\d[\\d,]*)", RegexOption.IGNORE_CASE)
private val POINTS_COUNT_RE = Regex("Points:\\s*(\\d[\\d,]*)", RegexOption.IGNORE_CASE)
private val HN_HOST_RE = Regex("(^|\\.)ycombinator\\.com$", RegexOption.IGNORE_CASE)
private val LOBSTERS_HOST_RE = Regex("lobste\\.rs$", RegexOption.IGNORE_CASE)

/** The discussion thread a link-aggregator item points at ("Comments URL: …"), if any. */
fun aggregatorInfo(vararg texts: String?): AggregatorInfo? {
    for (t in texts) {
        if (t.isNullOrEmpty()) continue
        val url = COMMENTS_URL_RE.find(t)?.groupValues?.get(1) ?: continue
        val host = HOST_RE.find(url)?.groupValues?.get(1) ?: ""
        val site = when {
            HN_HOST_RE.containsMatchIn(host) -> "Hacker News"
            LOBSTERS_HOST_RE.containsMatchIn(host) -> "Lobsters"
            else -> host
        }
        return AggregatorInfo(
            commentsUrl = url,
            comments = intOf(COMMENTS_COUNT_RE.find(t)?.groupValues?.get(1)),
            points = intOf(POINTS_COUNT_RE.find(t)?.groupValues?.get(1)),
            site = site,
        )
    }
    return null
}
