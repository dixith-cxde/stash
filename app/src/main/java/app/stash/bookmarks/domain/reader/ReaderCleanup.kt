package app.stash.bookmarks.domain.reader

import app.stash.bookmarks.domain.feeds.feedHtmlToMarkdown
import java.util.Locale

/**
 * Tidies a reader article's Markdown before it is shown: drops the byline, dates and "Share"
 * scraps the metadata card already shows, promo images, empty section headings and repeated
 * blocks. Also turns HTML that reached the reader unconverted into Markdown. Pure: no Android/UI.
 */

data class CleanedArticle(
    val body: String,
    val byline: String?,
)

/** Headings of page-chrome sections near the top ("Story by:", "Published Date", "Share This:"). */
private val META_HEADING = Regex(
    "^(story by|written by|posted by|published by|by|byline|authors?|about the author|published( (date|on|at))?|date( published)?|posted( on| at)?|updated( on| at)?|last updated|share( this( (article|story|post|page))?)?|share on|follow us|article content|in this article|listen to (this )?article|reading time|read time)$",
    RegexOption.IGNORE_CASE,
)

/** Headings that are chrome wherever they are (a share bar left as a heading). */
private val ANYWHERE_HEADING = Regex(
    "^(share( this( (article|story|post|page))?)?|share on|follow us|article content|advertisement|sponsored)$",
    RegexOption.IGNORE_CASE,
)
private val PROMO_ALT = Regex(
    "\\b(support|subscribe|donate|donation|newsletter|advert|advertisement|sponsor|sign up|download (our|the) app)\\b",
    RegexOption.IGNORE_CASE,
)

private const val MONTH = "(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?"
private const val DAY = "\\d{1,2}(st|nd|rd|th)?"
private val DATE_ONLY = Regex(
    "^(((mon|tues|wednes|thurs|fri|satur|sun)day),?\\s+)?(($MONTH\\s+$DAY,?\\s+\\d{4})|($DAY\\s+$MONTH,?\\s+\\d{4})|(\\d{4}-\\d{2}-\\d{2})|(\\d{1,2}[/.]\\d{1,2}[/.]\\d{2,4}))(\\s*(at\\s+)?\\d{1,2}:\\d{2}(\\s*[ap]\\.?m\\.?)?)?(\\s*\\w{2,4})?$",
    RegexOption.IGNORE_CASE,
)
private val RELATIVE = Regex(
    "^(updated|published|posted)?:?\\s*(\\d+|an?)\\s+(sec|second|min|minute|hour|hr|day|week|month)s?\\s+ago$",
    RegexOption.IGNORE_CASE,
)

/** "By Jane Doe", "By Jane Doe and John Roe" (a byline, not a sentence starting with "By"). */
private val BY_NAME = Regex(
    "^[Bb]y\\s+(\\p{Lu}[\\p{L}.'’-]*)(\\s+(\\p{Lu}[\\p{L}.'’-]*|and|&|de|van|von|da|del|le)){0,5}$",
)
private val TIME_ONLY = Regex("^(today|yesterday|updated|published|posted)?,?\\s*\\d{1,2}:\\d{2}(\\s*[ap]\\.?m\\.?)?$", RegexOption.IGNORE_CASE)

/** "Discuss (37 Comments)", "12 comments", "5 min read", "Share". */
private val SCRAP = Regex(
    "^((discuss|comments?|join the discussion)\\s*\\(?\\d*\\s*(comments?)?\\)?|\\d+\\s+comments?|\\d+\\s*min(ute)?s?\\s+read|share|tweet|email|print|copy link)$",
    RegexOption.IGNORE_CASE,
)

private val HEADING_RE = Regex("^#{1,6}\\s")
private val LEVEL_RE = Regex("^(#{1,6})\\s")
private val TRAILING_COLON_RE = Regex("[:：]\\s*$")
private val IMAGE_ONLY_RE = Regex("^\\s*(!\\[[^\\]]*\\]\\([^)]*\\)\\s*)+$")
private val NON_ALNUM_RE = Regex("[^\\p{L}\\p{N}]+")

private val LIST_PREFIX_RE = Regex("^\\s*[-*+]\\s+")
private val SEP_SPLIT_RE = Regex("\\s+[|·•]\\s+|\\s{2,}")
private val EMAIL_TAIL_RE = Regex("\\s+-\\s+\\S+@\\S+$")
private val TRAILING_PUNCT_RE = Regex("[.,;:]+$")
private val BY_LEAD_RE = Regex("^by:?\\s*", RegexOption.IGNORE_CASE)
private val TIME_THEN_SCRAP_RE = Regex("^((today|yesterday),?\\s*)?\\d{1,2}:\\d{2}(\\s*[ap]\\.?m\\.?)?\\s+(.+)$", RegexOption.IGNORE_CASE)

private fun isHeading(b: String): Boolean = HEADING_RE.containsMatchIn(b.trim())
private fun level(b: String): Int = LEVEL_RE.find(b.trim())?.groupValues?.get(1)?.length ?: 0
private fun cleanHeadingText(b: String): String = plainText(b).replaceFirst(TRAILING_COLON_RE, "").trim()
private fun imageOnly(b: String): Boolean = IMAGE_ONLY_RE.matches(b)
private fun norm(s: String): String = s.lowercase(Locale.ROOT).replace(NON_ALNUM_RE, " ").trim()

/** True when a block is only scraps: dates, times, "by", author names, comment counts. */
private fun isScrap(b: String, names: List<String>): Boolean {
    if (b.length > 240 || imageOnly(b)) return false
    val lines = b.split('\n')
        .map { it.replaceFirst(LIST_PREFIX_RE, "") }
        .flatMap { plainText(it).split(SEP_SPLIT_RE) }
        .map { it.replaceFirst(EMAIL_TAIL_RE, "").trim() }
        .filter { it.isNotEmpty() }
    if (lines.isEmpty()) return false
    return lines.all { l ->
        if (BY_NAME.matches(l.replaceFirst(TRAILING_PUNCT_RE, "").trim())) return@all true
        val t = l.replaceFirst(BY_LEAD_RE, "").replaceFirst(TRAILING_PUNCT_RE, "").trim()
        if (t.isEmpty()) return@all true
        if (DATE_ONLY.matches(t) || TIME_ONLY.matches(t) || RELATIVE.matches(t) || SCRAP.matches(t)) return@all true
        // "Today, 04:01 Discuss (37 Comments)": a time followed by a scrap.
        val m = TIME_THEN_SCRAP_RE.matchEntire(t)
        if (m != null && SCRAP.matches(m.groupValues[4])) return@all true
        val n = norm(t)
        names.any { it == n }
    }
}

private val HTML_TAG_DETECT_RE = Regex(
    "</?(p|div|br|span|a|img|h[1-6]|ul|ol|li|figure|section|article|strong|em|blockquote)\\b[^>]*>",
    RegexOption.IGNORE_CASE,
)

/** Markup that is HTML rather than Markdown (a feed or page that skipped conversion). */
fun looksLikeHtml(s: String): Boolean {
    val count = HTML_TAG_DETECT_RE.findAll(s).count()
    return count >= 4 && count * 40 > s.length / 20.0
}

/** HTML is converted to Markdown; Markdown passes through. */
fun asMarkdown(s: String, base: String?): String {
    if (!looksLikeHtml(s)) return s
    return feedHtmlToMarkdown(s, base)?.markdown ?: s
}

/**
 * Cleans an article body. `names` are author names the metadata card already shows; lines
 * that only repeat them (or a date, or "by") near the top are dropped.
 */
fun cleanArticle(md: String, names: List<String?> = emptyList()): String =
    cleanArticleWithByline(md, names).body

private val BYLINE_HEADING = Regex("^(story by|written by|posted by|published by|by|byline|authors?)$", RegexOption.IGNORE_CASE)
private val BYLINE_SPLIT_RE = Regex("\\s+[-–—|·]\\s+|,\\s*")
private val MULTI_WS_RE = Regex("\\s+")
private val BY_CAPTURE_RE = Regex("^by\\s+([^|·•\\n]+)", RegexOption.IGNORE_CASE)

/** Like cleanArticle, and also returns the writer named in a dropped "Story by:" section. */
fun cleanArticleWithByline(md: String, names: List<String?> = emptyList()): CleanedArticle {
    var byline: String? = null
    val who = names.filterNotNull().filter { it.trim().length > 1 }.map(::norm)
    var blocks = mdBlocks(md)

    // 1. The top: chrome sections and scraps, until the first real paragraph.
    val out = mutableListOf<String>()
    var top = true
    var i = 0
    while (i < blocks.size) {
        val b = blocks[i]
        if (top) {
            if (isHeading(b) && META_HEADING.matches(cleanHeadingText(b))) {
                // Its content too, when that is short (a name, a date, an empty share bar).
                val next = blocks.getOrNull(i + 1)
                if (next != null && !isHeading(next) && (next.length <= 240 || isScrap(next, who))) {
                    if (byline == null && BYLINE_HEADING.matches(cleanHeadingText(b))) {
                        val firstLine = next.substringBefore('\n').replaceFirst(LIST_PREFIX_RE, "")
                        val name = plainText(firstLine).split(BYLINE_SPLIT_RE)[0].trim()
                        if (name.isNotEmpty() && name.length <= 60 && name.split(MULTI_WS_RE).size <= 6) {
                            byline = name
                        }
                    }
                    i++
                }
                i++
                continue
            }
            if (isScrap(b, who)) {
                val by = BY_CAPTURE_RE.find(plainText(b.substringBefore('\n')))
                if (byline == null && by != null && BY_NAME.matches("By ${by.groupValues[1].trim()}")) {
                    byline = by.groupValues[1].trim()
                }
                i++
                continue
            }
            if (imageOnly(b) && PROMO_ALT.containsMatchIn(b)) {
                i++
                continue
            }
            if (!isHeading(b) && !imageOnly(b) && plainText(b).length >= 160) top = false
        } else if (imageOnly(b) && PROMO_ALT.containsMatchIn(b)) {
            i++
            continue
        }
        out.add(b)
        i++
    }
    blocks = out

    // 2. Anywhere: share-bar headings, and headings with nothing under them.
    blocks = blocks.filterIndexed { idx, b ->
        if (!isHeading(b)) return@filterIndexed true
        if (ANYWHERE_HEADING.matches(cleanHeadingText(b))) return@filterIndexed false
        val next = blocks.getOrNull(idx + 1)
        next != null && (!isHeading(next) || level(next) > level(b))
    }

    // 3. The same block twice in a row (pages that print the byline or a caption twice).
    blocks = blocks.filterIndexed { idx, b ->
        if (idx == 0) return@filterIndexed true
        val prev = blocks[idx - 1]
        if (imageOnly(b) || imageOnly(prev)) b.trim() != prev.trim()
        else norm(plainText(b)) != norm(plainText(prev))
    }

    return CleanedArticle(body = blocks.joinToString("\n\n"), byline = byline)
}
