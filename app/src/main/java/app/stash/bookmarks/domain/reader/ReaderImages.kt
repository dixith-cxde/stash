package app.stash.bookmarks.domain.reader

import app.stash.bookmarks.domain.feeds.resolveUrl
import java.util.Locale

/** Image helpers for the article reader. Pure, no Android/UI. */

data class DisplayRatio(val ratio: Double, val clamped: Boolean)

/** Tracking pixels, analytics beacons and spacer images: never worth a request. */
private val TRACKER = Regex(
    "(^|[/._-])(pixel|tracking|tracker|beacon|spacer|blank)([/._?-]|$)|1x1|/b\\.gif|doubleclick\\.net|google-analytics\\.com|facebook\\.com/tr|feedburner\\.com/~r|feeds\\.feedburner|stats\\.wp\\.com|pixel\\.wp\\.com|/count\\.gif|quantserve|scorecardresearch",
    RegexOption.IGNORE_CASE,
)

/** Small decorations that render as noise at full width: emoji, smileys, share icons, avatars. */
private val ICON = Regex(
    "/(emoji|emojis|smilies|smileys|icons?|avatars?|gravatar|badges?)/|gravatar\\.com/avatar|s\\.w\\.org/images/core/emoji|\\.ico(\\?|$)",
    RegexOption.IGNORE_CASE,
)

/** A size hint in the URL ("?w=32", "-24x24.png", "/s16/") below this is an icon. */
private const val MIN_SIDE = 80

private val QUERY_SIZE_RE = Regex("[?&](?:w|width|h|height|size|s)=(\\d+)(?:&|$)", RegexOption.IGNORE_CASE)
private val DIM_SIZE_RE = Regex("[-_/](\\d{1,4})x(\\d{1,4})(?:[._/-]|$)")
private val DATA_URI_RE = Regex("^data:", RegexOption.IGNORE_CASE)
private val HTTP_URL_RE = Regex("^https?://", RegexOption.IGNORE_CASE)

private fun tinyBySize(url: String): Boolean {
    QUERY_SIZE_RE.find(url)?.let { q ->
        if (q.groupValues[1].toInt() < MIN_SIDE) return true
    }
    DIM_SIZE_RE.find(url)?.let { d ->
        if (d.groupValues[1].toInt() < MIN_SIDE || d.groupValues[2].toInt() < MIN_SIDE) return true
    }
    return false
}

/**
 * The absolute http(s) URL to show for a Markdown image, resolved against the article URL, or
 * null for data URIs, trackers and tiny icons.
 */
fun readerImageUrl(src: String?, base: String?): String? {
    val raw = (src ?: "").trim().replace(" ", "%20")
    if (raw.isEmpty() || DATA_URI_RE.containsMatchIn(raw)) return null
    val abs = if (HTTP_URL_RE.containsMatchIn(raw)) raw else resolveUrl(raw, base)
    if (abs == null || !HTTP_URL_RE.containsMatchIn(abs)) return null
    if (TRACKER.containsMatchIn(abs) || ICON.containsMatchIn(abs) || tinyBySize(abs)) return null
    return abs
}

/** Natural size below which a loaded image is treated as an icon and hidden. */
fun isTinyImage(w: Int, h: Int): Boolean = w > 0 && h > 0 && w < 64 && h < 64

/** Display aspect ratio for an image, kept within a readable band (very tall images letterbox). */
fun displayRatio(w: Int, h: Int): DisplayRatio {
    if (!(w > 0 && h > 0)) return DisplayRatio(ratio = 16.0 / 9.0, clamped = false)
    val r = w.toDouble() / h.toDouble()
    val ratio = maxOf(0.6, minOf(r, 3.0))
    return DisplayRatio(ratio = ratio, clamped = ratio != r)
}

private val PROTO_WWW_RE = Regex("^https?://(www\\.)?", RegexOption.IGNORE_CASE)
private val QUERY_HASH_RE = Regex("[?#][\\s\\S]*$")
private val RESIZE_SUFFIX_RE = Regex("([-_](\\d{2,4}x\\d{2,4}|thm|thumb|small|medium|large))(?=\\.\\w+$)", RegexOption.IGNORE_CASE)

/** Same image? Ignores protocol, query strings and common resize suffixes. */
fun sameImage(a: String?, b: String?): Boolean {
    if (a.isNullOrEmpty() || b.isNullOrEmpty()) return false
    fun key(u: String): String =
        u.replaceFirst(PROTO_WWW_RE, "")
            .replaceFirst(QUERY_HASH_RE, "")
            .replaceFirst(RESIZE_SUFFIX_RE, "")
            .lowercase(Locale.ROOT)
    return key(a) == key(b)
}
