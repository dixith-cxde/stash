package app.stash.bookmarks.domain.feeds

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.floor

/** Reading speed for the estimate, in characters per minute (~230 words). */
private const val CHARS_PER_MIN = 1400

/** Shorter than this is a teaser, not an article: no read time is shown. */
private const val MIN_ARTICLE_CHARS = 900

/** "6 min read" estimate from article length, or null for teasers. */
fun readMinutes(chars: Int): Int? {
    if (chars < MIN_ARTICLE_CHARS) return null
    return maxOf(1, floor(chars / CHARS_PER_MIN.toDouble() + 0.5).toInt())
}

private val HOST_RE = Regex("^https?://(?:www\\.)?([^/?#]+)", RegexOption.IGNORE_CASE)

/** "theverge.com" from a URL, for "Read on …". */
fun hostOf(url: String?): String? {
    if (url == null) return null
    return HOST_RE.find(url)?.groupValues?.get(1)
}

/** Day bucket label for grouping the list: Today, Yesterday, then the weekday or date. */
fun dayLabel(
    epochMs: Long,
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String {
    val dDate = Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()
    val nowDate = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
    val days = ChronoUnit.DAYS.between(dDate, nowDate)
    if (days <= 0L) return "Today"
    if (days == 1L) return "Yesterday"
    if (days < 7L) return dDate.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    return DateTimeFormatter.ofPattern("MMM d", locale).format(dDate)
}

/** "Article URL: https://…", "Points: 14", "# Comments: 0": link-aggregator boilerplate. */
private val BOILERPLATE = Regex("(^|\\s)#?\\s?[A-Za-z][\\w ]{0,20}:\\s*(https?://\\S+|\\d[\\d,.]*)(?=\\s|$)")
private val PARA_SPLIT_RE = Regex("\\n{2,}")
private val HORIZ_WS_RE = Regex("[ \\t]+")

/**
 * Drops aggregator boilerplate (Hacker News, Lobsters, Reddit feeds) from a teaser or feed
 * body, whether it sits on its own lines or runs together on one. Returns null when nothing
 * readable is left, so the UI shows no summary at all.
 */
fun cleanTeaser(text: String?): String? {
    if (text.isNullOrEmpty()) return null
    val out = text
        .split(PARA_SPLIT_RE)
        .map { p -> p.replace(BOILERPLATE, " ").replace(HORIZ_WS_RE, " ").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n\n")
    return if (out.length >= 20) out else null
}

private val MD_LINK_RE = Regex("\\[([^\\]]*)\\]\\([^)]*\\)")
private val NON_ALNUM_RE = Regex("[^\\p{L}\\p{N}]+")
private val HEADING_PREFIX_RE = Regex("^#{1,6}\\s")
private val HASH_LEAD_RE = Regex("^#+\\s*")

/** Drops a heading that just repeats the article title (sites often repeat it in the body). */
fun dropTitleHeading(markdown: String, title: String): String {
    fun norm(t: String): String =
        t.replace(MD_LINK_RE) { it.groupValues[1] }
            .replace(NON_ALNUM_RE, " ")
            .trim()
            .lowercase(Locale.ROOT)

    val want = norm(title)
    return markdown
        .split('\n')
        .filter { l ->
            !(HEADING_PREFIX_RE.containsMatchIn(l) && norm(l.replaceFirst(HASH_LEAD_RE, "")) == want)
        }
        .joinToString("\n")
}

private val MONTHS = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private fun pad2(n: Int): String = n.toString().padStart(2, '0')

/** "12 Nov 2026, 14:30" in local time (24-hour clock, the same on every device). */
fun formatPublished(epochMs: Long?, zoneId: ZoneId = ZoneId.systemDefault()): String {
    if (epochMs == null) return ""
    val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
    return "${zdt.dayOfMonth} ${MONTHS[zdt.monthValue - 1]} ${zdt.year}, ${pad2(zdt.hour)}:${pad2(zdt.minute)}"
}

private val ISO_DATE_LEAD_RE = Regex("^\\d{4}-\\d{2}-\\d{2}")

private fun parseIsoTimestamp(t: String, zoneId: ZoneId): Instant? {
    try {
        return OffsetDateTime.parse(t).toInstant()
    } catch (_: Exception) {
    }
    try {
        return Instant.parse(t)
    } catch (_: Exception) {
    }
    try {
        return LocalDateTime.parse(t).atZone(zoneId).toInstant()
    } catch (_: Exception) {
    }
    return try {
        LocalDate.parse(t).atStartOfDay(ZoneOffset.UTC).toInstant()
    } catch (_: Exception) {
        null
    }
}

/** A comment's time: "14 Nov, 04:01" for ISO dates (year added when not this year), else the page's text. */
fun formatCommentTime(
    t: String?,
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String? {
    if (t.isNullOrEmpty()) return null
    if (!ISO_DATE_LEAD_RE.containsMatchIn(t)) return if (t.length > 40) null else t
    val inst = parseIsoTimestamp(t, zoneId) ?: return null
    val zdt = inst.atZone(zoneId)
    val nowYear = Instant.ofEpochMilli(nowMs).atZone(zoneId).year
    val year = if (zdt.year == nowYear) "" else " ${zdt.year}"
    return "${zdt.dayOfMonth} ${MONTHS[zdt.monthValue - 1]}$year, ${pad2(zdt.hour)}:${pad2(zdt.minute)}"
}

private val MD_IMAGE_RE = Regex("!\\[[^\\]]*\\]\\([^)]*\\)")
private val HTML_COMMENT_RE = Regex("<!--[\\s\\S]*?-->")
private val MD_PUNCT_RE = Regex("[#>*_`|-]+")
private val ANY_WS_RE = Regex("\\s+")

/** Readable characters in Markdown: link targets, images and markup removed (for read time). */
fun markdownTextLength(md: String): Int =
    md.replace(MD_IMAGE_RE, "")
        .replace(MD_LINK_RE) { it.groupValues[1] }
        .replace(HTML_COMMENT_RE, "")
        .replace(MD_PUNCT_RE, "")
        .replace(ANY_WS_RE, " ")
        .trim()
        .length
