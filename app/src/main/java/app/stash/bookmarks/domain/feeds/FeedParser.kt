package app.stash.bookmarks.domain.feeds

import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Self-contained RSS 2.0 / RSS 1.0 (RDF) / Atom parser (no DOM, no dependencies).
 *
 * A lenient single-pass XML scanner builds a small element tree (CDATA, comments, PIs, DOCTYPE,
 * self-closing tags, either attribute quote style, unbalanced end tags). Element and attribute names
 * are lower-cased and keep their namespace prefix (`content:encoded`, `dc:creator`, `media:*`).
 */

data class ParsedItem(
    /** Stable id: <guid>/<id>, else link, else title+date. */
    val guid: String,
    val url: String?,
    val title: String,
    val summary: String?,
    val content: String?,
    val author: String?,
    val imageUrl: String?,
    /** UTC epoch milliseconds, or null when unparseable / absent. */
    val publishedAt: Long?,
    /** The item's own HTML body, kept only when it carries a whole article (FULL_TEXT_CHARS). */
    val bodyHtml: String? = null,
    /** URL that relative links in `bodyHtml` resolve against. */
    val base: String? = null,
)

/** Text length from which a feed item's body counts as the whole article, not a teaser. */
const val FULL_TEXT_CHARS = 1500

data class ParsedFeed(
    val title: String,
    val siteUrl: String?,
    val description: String?,
    val iconUrl: String?,
    val items: List<ParsedItem>,
)

private const val MAX_ITEMS = 100
private const val SUMMARY_MAX = 400

// ---------------------------------------------------------------------------------------------
// Entities

private val NAMED: Map<String, String> = buildMap {
    put("amp", "&")
    put("lt", "<")
    put("gt", ">")
    put("quot", "\"")
    put("apos", "'")

    // HTML 4 Latin-1 names, code points 160..255 in order.
    val latin1 =
        "nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 sup3 " +
            "acute micro para middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest Agrave Aacute Acirc Atilde " +
            "Auml Aring AElig Ccedil Egrave Eacute Ecirc Euml Igrave Iacute Icirc Iuml ETH Ntilde Ograve Oacute Ocirc " +
            "Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig agrave aacute acirc atilde auml " +
            "aring aelig ccedil egrave eacute ecirc euml igrave iacute icirc iuml eth ntilde ograve oacute ocirc " +
            "otilde ouml divide oslash ugrave uacute ucirc uuml yacute thorn yuml"
    latin1.split(' ').forEachIndexed { i, name ->
        put(name, (160 + i).toChar().toString())
    }

    val extra = listOf(
        "OElig" to 338, "oelig" to 339, "Scaron" to 352, "scaron" to 353, "Yuml" to 376, "fnof" to 402,
        "circ" to 710, "tilde" to 732, "ensp" to 8194, "emsp" to 8195, "thinsp" to 8201, "zwnj" to 8204,
        "zwj" to 8205, "lrm" to 8206, "rlm" to 8207, "ndash" to 8211, "mdash" to 8212, "horbar" to 8213,
        "lsquo" to 8216, "rsquo" to 8217, "sbquo" to 8218, "ldquo" to 8220, "rdquo" to 8221, "bdquo" to 8222,
        "dagger" to 8224, "Dagger" to 8225, "bull" to 8226, "hellip" to 8230, "permil" to 8240, "prime" to 8242,
        "Prime" to 8243, "lsaquo" to 8249, "rsaquo" to 8250, "euro" to 8364, "trade" to 8482, "larr" to 8592,
        "uarr" to 8593, "rarr" to 8594, "darr" to 8595, "harr" to 8596, "rArr" to 8658, "minus" to 8722,
        "infin" to 8734, "asymp" to 8776, "ne" to 8800, "le" to 8804, "ge" to 8805, "loz" to 9674,
        "hearts" to 9829, "check" to 10003, "alpha" to 945, "beta" to 946, "gamma" to 947, "delta" to 948,
        "epsilon" to 949, "lambda" to 955, "mu" to 956, "pi" to 960, "sigma" to 963, "omega" to 969,
        "Delta" to 916, "Omega" to 937,
    )
    for ((name, cp) in extra) {
        put(name, cp.toChar().toString())
    }
}

/** Entities that are commonly written without the trailing ';' in the wild. */
private val LOOSE = setOf("amp", "lt", "gt", "quot", "nbsp")

private val ENTITY_RE = Regex("&(#[xX][0-9a-fA-F]+|#[0-9]+|[A-Za-z][A-Za-z0-9]*)(;?)")

fun decodeEntities(s: String): String {
    if ('&' !in s) return s
    return ENTITY_RE.replace(s) { m ->
        val body = m.groupValues[1]
        val semi = m.groupValues[2]
        if (body[0] == '#') {
            val cp = if (body.length > 1 && (body[1] == 'x' || body[1] == 'X')) {
                body.substring(2).toLongOrNull(16)
            } else {
                body.substring(1).toLongOrNull(10)
            }
            if (cp == null || cp <= 0L || cp > 0x10ffffL || cp in 0xd800L..0xdfffL) {
                "\uFFFD"
            } else {
                String(Character.toChars(cp.toInt()))
            }
        } else {
            val v = NAMED[body]
            if (v == null || (semi.isEmpty() && body !in LOOSE)) m.value else v
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Lenient XML scanner

private sealed interface XNode
private class XText(val text: String) : XNode
private class XEl(
    val name: String,
    val attrs: Map<String, String>,
    val children: MutableList<XNode>,
    val innerStart: Int,
    var innerEnd: Int,
    val src: String,
) : XNode

private val ATTR_RE = Regex("""([^\s=/>"']+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>"']+)))?""")

private fun parseAttrs(s: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (m in ATTR_RE.findAll(s)) {
        val key = m.groupValues[1].lowercase(Locale.ROOT)
        if (key in out) continue
        val raw = (m.groups[2] ?: m.groups[3] ?: m.groups[4])?.value ?: ""
        out[key] = decodeEntities(raw)
    }
    return out
}

private fun parseXml(src: String): XEl {
    val n = src.length
    val doc = XEl("#doc", emptyMap(), mutableListOf(), 0, n, src)
    val stack = mutableListOf(doc)
    var i = 0

    fun pushText(raw: String) {
        if (raw.isNotEmpty()) stack.last().children.add(XText(decodeEntities(raw)))
    }

    while (i < n) {
        val lt = src.indexOf('<', i)
        if (lt == -1) {
            pushText(src.substring(i))
            break
        }
        if (lt > i) pushText(src.substring(i, lt))
        if (lt + 1 >= n) {
            pushText("<")
            i = lt + 1
            continue
        }
        val c1 = src[lt + 1].code

        if (c1 == 33 /* ! */) {
            if (src.startsWith("<!--", lt)) {
                val e = src.indexOf("-->", lt + 4)
                i = if (e == -1) n else e + 3
            } else if (src.startsWith("<![CDATA[", lt)) {
                val e = src.indexOf("]]>", lt + 9)
                val end = if (e == -1) n else e
                stack.last().children.add(XText(src.substring(lt + 9, end)))
                i = if (e == -1) n else e + 3
            } else {
                // DOCTYPE (possibly with an internal subset)
                val gt = src.indexOf('>', lt)
                val br = src.indexOf('[', lt)
                if (br != -1 && gt != -1 && br < gt) {
                    val e = src.indexOf("]>", br)
                    i = if (e == -1) n else e + 2
                } else {
                    i = if (gt == -1) n else gt + 1
                }
            }
            continue
        }
        if (c1 == 63 /* ? */) {
            val e = src.indexOf("?>", lt + 2)
            i = if (e == -1) n else e + 2
            continue
        }
        if (c1 == 47 /* / */) {
            val gt = src.indexOf('>', lt + 2)
            val end = if (gt == -1) n else gt
            val start = minOf(lt + 2, n)
            val name = src.substring(start, end).trim().lowercase(Locale.ROOT)
            for (k in stack.size - 1 downTo 1) {
                if (stack[k].name == name) {
                    for (m in stack.size - 1 downTo k) stack[m].innerEnd = lt
                    while (stack.size > k) stack.removeAt(stack.size - 1)
                    break
                }
            }
            i = if (gt == -1) n else gt + 1
            continue
        }
        // Start tag must begin with a name character, otherwise it's a stray '<'.
        val isNameStart = (c1 in 65..90) || (c1 in 97..122) || c1 == 95 || c1 == 58 || c1 > 127
        if (!isNameStart) {
            pushText("<")
            i = lt + 1
            continue
        }
        // Find the closing '>' outside quotes.
        var j = lt + 1
        var q = 0
        while (j < n) {
            val c = src[j].code
            if (q != 0) {
                if (c == q) q = 0
            } else if (c == 34 || c == 39) {
                q = c
            } else if (c == 62) {
                break
            }
            j++
        }
        var body = src.substring(lt + 1, j)
        val selfClosing = body.endsWith("/")
        if (selfClosing) body = body.dropLast(1)
        var k = 0
        while (k < body.length && !body[k].isWhitespace() && body[k] != '/') k++
        val name = body.substring(0, k).lowercase(Locale.ROOT)
        val el = XEl(
            name = name,
            attrs = if (k < body.length) parseAttrs(body.substring(k)) else emptyMap(),
            children = mutableListOf(),
            innerStart = minOf(j + 1, n),
            innerEnd = minOf(j + 1, n),
            src = src,
        )
        stack.last().children.add(el)
        if (!selfClosing) {
            el.innerEnd = n
            stack.add(el)
        }
        i = minOf(j + 1, n)
    }
    return doc
}

private fun elements(el: XEl?): List<XEl> =
    el?.children?.filterIsInstance<XEl>() ?: emptyList()

private fun child(el: XEl?, vararg names: String): XEl? {
    if (el == null) return null
    for (name in names) {
        for (c in el.children) {
            if (c is XEl && c.name == name) return c
        }
    }
    return null
}

private fun childrenNamed(el: XEl?, name: String): List<XEl> =
    elements(el).filter { it.name == name }

private fun textOf(el: XEl?): String {
    if (el == null) return ""
    val sb = StringBuilder()
    for (c in el.children) {
        when (c) {
            is XText -> sb.append(c.text)
            is XEl -> sb.append(textOf(c))
        }
    }
    return sb.toString()
}

private fun hasElementChildren(el: XEl): Boolean =
    el.children.any { it is XEl }

private val CDATA_RE = Regex("<!\\[CDATA\\[([\\s\\S]*?)\\]\\]>")

/** Raw inner markup with CDATA wrappers removed (for unescaped HTML / Atom xhtml). */
private fun rawInner(el: XEl): String =
    el.src.substring(el.innerStart, el.innerEnd).replace(CDATA_RE) { it.groupValues[1] }

private fun localName(name: String): String {
    val idx = name.indexOf(':')
    return if (idx == -1) name else name.substring(idx + 1)
}

// ---------------------------------------------------------------------------------------------
// URLs

private val ABS_RE = Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE)
private val UNSAFE_SCHEME_RE = Regex("^(javascript|data|vbscript):", RegexOption.IGNORE_CASE)
private val BASE_RE = Regex("^([a-z][a-z0-9+.-]*:)//([^/?#]*)([^?#]*)(\\?[^#]*)?(#.*)?$", RegexOption.IGNORE_CASE)
private val PATH_SPLIT_RE = Regex("^([^?#]*)(.*)$")

private fun removeDotSegments(path: String): String {
    val out = mutableListOf<String>()
    val segs = path.split('/')
    for (i in segs.indices) {
        val s = segs[i]
        when (s) {
            "." -> if (i == segs.lastIndex) out.add("")
            ".." -> {
                if (out.size > 1) out.removeAt(out.size - 1)
                if (i == segs.lastIndex) out.add("")
            }
            else -> out.add(s)
        }
    }
    val joined = out.joinToString("/")
    return if (joined.startsWith('/')) joined else "/$joined"
}

fun resolveUrl(href: String?, base: String?): String? {
    val h = (href ?: "").trim()
    if (h.isEmpty()) return null
    if (ABS_RE.containsMatchIn(h)) return if (UNSAFE_SCHEME_RE.containsMatchIn(h)) null else h
    val b = base?.trim()?.let { BASE_RE.matchEntire(it) } ?: return null
    val scheme = b.groupValues[1]
    val host = b.groupValues[2]
    val rawPath = b.groupValues[3]
    val query = b.groupValues[4]
    val path = rawPath.ifEmpty { "/" }
    if (h.startsWith("//")) return scheme + h
    if (h.startsWith("/")) {
        val m = PATH_SPLIT_RE.matchEntire(h)!!
        return "$scheme//$host${removeDotSegments(m.groupValues[1])}${m.groupValues[2]}"
    }
    if (h.startsWith("?")) return "$scheme//$host$path$h"
    if (h.startsWith("#")) return "$scheme//$host$path$query$h"
    val dir = path.substring(0, path.lastIndexOf('/') + 1)
    val m = PATH_SPLIT_RE.matchEntire(h)!!
    return "$scheme//$host${removeDotSegments(dir + m.groupValues[1])}${m.groupValues[2]}"
}

// ---------------------------------------------------------------------------------------------
// Dates

private val MONTHS = mapOf(
    "jan" to 0, "feb" to 1, "mar" to 2, "apr" to 3, "may" to 4, "jun" to 5,
    "jul" to 6, "aug" to 7, "sep" to 8, "oct" to 9, "nov" to 10, "dec" to 11,
)

private val ZONES = mapOf(
    "UT" to 0, "UTC" to 0, "GMT" to 0, "Z" to 0,
    "EST" to -300, "EDT" to -240, "CST" to -360, "CDT" to -300, "MST" to -420, "MDT" to -360,
    "PST" to -480, "PDT" to -420, "CET" to 60, "CEST" to 120, "BST" to 60, "IST" to 330,
    "JST" to 540, "AEST" to 600, "AEDT" to 660,
)

private val ISO_RE = Regex(
    "^(\\d{4})-?(\\d{2})-?(\\d{2})(?:[T\\s]+(\\d{2}):?(\\d{2})(?::?(\\d{2})(?:[.,](\\d+))?)?\\s*(Z|[+-]\\d{2}(?::?\\d{2})?)?)?$",
    RegexOption.IGNORE_CASE,
)
private val RFC_RE = Regex(
    "^(?:[a-z]+,?\\s*)?(\\d{1,2})[\\s-]+([a-z]{3,})\\.?[\\s-]+(\\d{2,4})(?:,?\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?\\s*(?:([+-]\\d{2}:?\\d{2})|([a-z]{1,5}))?",
    RegexOption.IGNORE_CASE,
)
private val OFFSET_NUM_RE = Regex("^([+-])(\\d{2}):?(\\d{2})?$")

private fun offsetMinutes(tz: String?): Int {
    if (tz.isNullOrEmpty()) return 0
    if (tz.equals("z", ignoreCase = true)) return 0
    val m = OFFSET_NUM_RE.matchEntire(tz)
    if (m != null) {
        val sign = if (m.groupValues[1] == "-") -1 else 1
        val hrs = m.groupValues[2].toInt()
        val mins = m.groupValues[3].ifEmpty { "0" }.toInt()
        return sign * (hrs * 60 + mins)
    }
    return ZONES[tz.uppercase(Locale.ROOT)] ?: 0
}

private fun utcMillis(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int, ms: Int, off: Int): Long? {
    if (mo < 0 || mo > 11 || d < 1 || d > 31 || h > 24 || mi > 59 || s > 60) return null
    return try {
        val base = ZonedDateTime.of(y, mo + 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)
            .plusDays((d - 1).toLong())
            .plusHours(h.toLong())
            .plusMinutes(mi.toLong())
            .plusSeconds(s.toLong())
            .toInstant()
            .toEpochMilli()
        base + ms - off * 60_000L
    } catch (_: Exception) {
        null
    }
}

private fun parseDate(raw: String?): Long? {
    val s = (raw ?: "").trim()
    if (s.isEmpty()) return null
    ISO_RE.matchEntire(s)?.let { m ->
        val off = offsetMinutes(m.groups[8]?.value)
        val frac = m.groups[7]?.value
        val ms = if (frac != null) Math.round(("0.$frac").toDouble() * 1000.0).toInt() else 0
        return utcMillis(
            y = m.groupValues[1].toInt(),
            mo = m.groupValues[2].toInt() - 1,
            d = m.groupValues[3].toInt(),
            h = m.groups[4]?.value?.toInt() ?: 0,
            mi = m.groups[5]?.value?.toInt() ?: 0,
            s = m.groups[6]?.value?.toInt() ?: 0,
            ms = ms,
            off = off,
        )
    }
    RFC_RE.find(s)?.let { m ->
        val mo = MONTHS[m.groupValues[2].take(3).lowercase(Locale.ROOT)]
        if (mo != null) {
            val yearStr = m.groupValues[3]
            var y = yearStr.toInt()
            if (yearStr.length <= 2) y += if (y < 50) 2000 else 1900
            val off = offsetMinutes(m.groups[7]?.value ?: m.groups[8]?.value)
            return utcMillis(
                y = y,
                mo = mo,
                d = m.groupValues[1].toInt(),
                h = m.groups[4]?.value?.toInt() ?: 0,
                mi = m.groups[5]?.value?.toInt() ?: 0,
                s = m.groups[6]?.value?.toInt() ?: 0,
                ms = 0,
                off = off,
            )
        }
    }
    return try {
        Instant.parse(s).toEpochMilli()
    } catch (_: Exception) {
        try {
            ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}

private val ISO_MILLIS_FMT =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)

private fun formatIsoMillis(epochMs: Long): String = ISO_MILLIS_FMT.format(Instant.ofEpochMilli(epochMs))

// ---------------------------------------------------------------------------------------------
// HTML -> text

private const val P = "\u0001" // paragraph break marker
private const val L = "\u0002" // line break marker

private val DROP_RE = Regex(
    "<((?:[a-z0-9]+:)?(?:script|style|noscript|template|svg|iframe|head|object|select|button|math))\\b[^>]*>[\\s\\S]*?</\\1\\s*>",
    RegexOption.IGNORE_CASE,
)
private val DROP_OPEN_RE = Regex("<(?:[a-z0-9]+:)?(?:script|style)\\b[\\s\\S]*$", RegexOption.IGNORE_CASE)
private val BLOCK_RE = Regex(
    "</?(?:[a-z0-9]+:)?(?:p|div|h[1-6]|ul|ol|dl|dt|dd|blockquote|pre|section|article|header|footer|aside|nav|main|figure|figcaption|table|thead|tbody|tfoot|tr|hr|address|details|summary|center|fieldset|video|audio|body|html)\\b[^>]*>",
    RegexOption.IGNORE_CASE,
)
private val LI_RE = Regex("<(?:[a-z0-9]+:)?li\\b[^>]*>", RegexOption.IGNORE_CASE)
private val BR_RE = Regex("<(?:[a-z0-9]+:)?br\\b[^>]*>", RegexOption.IGNORE_CASE)
private val CELL_RE = Regex("<(?:[a-z0-9]+:)?t[dh]\\b[^>]*>", RegexOption.IGNORE_CASE)
private val TAG_RE = Regex("</?[a-z][^>]*>|<![^>]*>|<\\?[^>]*>", RegexOption.IGNORE_CASE)
private val COMMENT_RE = Regex("<!--[\\s\\S]*?(?:-->|$)")
private val MARKER_RE = Regex("[\u0001\u0002]")
private val WS_RE = Regex("[\\s\\u00a0\\u2028\\u2029]+")
private val RUN_RE = Regex(" *([\u0001\u0002][\u0001\u0002 ]*)")

/** HTML fragment -> readable plain text: paragraphs separated by '\n\n', list items as '• '. */
fun htmlToText(html: String): String {
    if (html.isEmpty()) return ""
    var s = html
        .replace(MARKER_RE, "")
        .replace(COMMENT_RE, "")
        .replace(CDATA_RE) { it.groupValues[1] }
        .replace(DROP_RE, "")
        .replace(DROP_OPEN_RE, "")
        .replace(BR_RE, L)
        .replace(LI_RE, "$L• ")
        .replace(BLOCK_RE, P)
        .replace(CELL_RE, " ")
        .replace(TAG_RE, "")
    s = decodeEntities(s).replace(WS_RE, " ")
    s = RUN_RE.replace(s) { m -> if ('\u0001' !in m.groupValues[1]) "\n" else "\n\n" }
    return s.trim()
}

private val HTML_TAG_RE = Regex("</?[a-z][a-z0-9]*(?::[a-z0-9]+)?(?:\\s[^>]*)?/?>", RegexOption.IGNORE_CASE)
private val ESCAPED_TAG_RE = Regex("&lt;/?[a-z][a-z0-9]*(?:\\s|/?&gt;)", RegexOption.IGNORE_CASE)
private val MULTI_WS_RE = Regex("\\s+")

private fun collapse(s: String): String = s.replace(MULTI_WS_RE, " ").trim()

/** Plain one-line text (titles, names). Strips markup if present. */
private fun inline(s: String): String = collapse(if (HTML_TAG_RE.containsMatchIn(s)) htmlToText(s) else s)

/** HTML body string of an RSS element (CDATA, entity-escaped, double-escaped or raw markup). */
private fun rssBody(el: XEl?): String {
    if (el == null) return ""
    if (hasElementChildren(el)) return rawInner(el)
    var s = textOf(el)
    if (!HTML_TAG_RE.containsMatchIn(s) && ESCAPED_TAG_RE.containsMatchIn(s)) s = decodeEntities(s)
    return s
}

/** Atom text construct (type="text|html|xhtml") -> HTML string. */
private fun atomBody(el: XEl?): String {
    if (el == null || el.attrs["src"] != null) return ""
    val type = (el.attrs["type"] ?: "text").lowercase(Locale.ROOT)
    if (type == "xhtml" || "xhtml" in type) return rawInner(el)
    if (type == "html" || "html" in type) return rssBody(el)
    if (hasElementChildren(el)) return rawInner(el)
    // Plain text: escape so htmlToText keeps it verbatim, preserving line breaks as paragraphs.
    return textOf(el)
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(Regex("\\n\\s*\\n"), "<p>")
        .replace("\n", "<br>")
}

private val TRAILING_PUNCT_RE = Regex("[\\s,.;:!?\\-–—]+$")

private fun clip(s: String, max: Int = SUMMARY_MAX): String {
    if (s.length <= max) return s
    var cut = s.substring(0, max - 1)
    val sp = cut.lastIndexOf(' ')
    if (sp > max * 0.5) cut = cut.substring(0, sp)
    return cut.replace(TRAILING_PUNCT_RE, "") + "…"
}

private fun summaryOf(html: String): String? {
    val s = clip(collapse(htmlToText(html)))
    return s.ifEmpty { null }
}

private fun contentOf(html: String): String? = htmlToText(html).ifEmpty { null }

// ---------------------------------------------------------------------------------------------
// Images & authors

private val IMG_EXT_RE = Regex("\\.(?:jpe?g|png|gif|webp|avif|bmp|svg)(?:[?#]|$)", RegexOption.IGNORE_CASE)
private val IMG_RE = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE)
private val DATA_URI_RE = Regex("^data:", RegexOption.IGNORE_CASE)
private val HTTP_OR_SLASH_RE = Regex("^https?:|^/", RegexOption.IGNORE_CASE)
private val EMAIL_NAME_RE = Regex("^\\S+@\\S+\\s*\\((.+)\\)$")
private val HTTP_URL_RE = Regex("^https?://", RegexOption.IGNORE_CASE)

private fun firstImgInHtml(html: String, base: String?): String? {
    if (html.isEmpty() || '<' !in html) return null
    for (m in IMG_RE.findAll(html)) {
        val raw = m.value
        val a = parseAttrs(raw.substring(4, raw.length - 1))
        if (a["width"] == "1" || a["height"] == "1") continue
        val src = a["src"]?.takeIf { it.isNotEmpty() } ?: a["data-src"]
        if (src.isNullOrEmpty() || DATA_URI_RE.containsMatchIn(src)) continue
        val abs = resolveUrl(src, base)
        if (abs != null) return abs
    }
    return null
}

private fun mediaImage(el: XEl, base: String?): String? {
    val els = elements(el)
    for (c in els) {
        val u = c.attrs["url"]
        if (c.name == "media:content" && !u.isNullOrEmpty()) {
            val medium = (c.attrs["medium"] ?: "").lowercase(Locale.ROOT)
            val type = (c.attrs["type"] ?: "").lowercase(Locale.ROOT)
            if (medium == "image" || type.startsWith("image/") || (medium.isEmpty() && type.isEmpty() && IMG_EXT_RE.containsMatchIn(u))) {
                return resolveUrl(u, base)
            }
        }
    }
    for (c in els) {
        val u = c.attrs["url"]
        if (c.name == "media:thumbnail" && !u.isNullOrEmpty()) return resolveUrl(u, base)
    }
    for (c in els) {
        if (c.name == "media:group") {
            val r = mediaImage(c, base)
            if (r != null) return r
        }
    }
    for (c in els) {
        val u = c.attrs["url"]
        if (c.name == "enclosure" && !u.isNullOrEmpty()) {
            val type = (c.attrs["type"] ?: "").lowercase(Locale.ROOT)
            if (type.startsWith("image/") || (type.isEmpty() && IMG_EXT_RE.containsMatchIn(u))) {
                return resolveUrl(u, base)
            }
        }
        if (c.name == "link" && c.attrs["rel"] == "enclosure" && (c.attrs["type"] ?: "").lowercase(Locale.ROOT).startsWith("image/")) {
            return resolveUrl(c.attrs["href"], base)
        }
    }
    for (c in els) {
        val href = c.attrs["href"]
        if (c.name == "itunes:image" && !href.isNullOrEmpty()) return resolveUrl(href, base)
    }
    val img = child(el, "image")
    if (img != null) {
        val u = (textOf(child(img, "url")).ifEmpty { textOf(img) }).trim()
        if (HTTP_OR_SLASH_RE.containsMatchIn(u)) return resolveUrl(u, base)
    }
    return null
}

private fun cleanAuthor(raw: String): String? {
    var s = collapse(raw)
    // RSS "email (Name)"
    EMAIL_NAME_RE.matchEntire(s)?.let { s = it.groupValues[1].trim() }
    return s.ifEmpty { null }
}

private fun atomAuthor(el: XEl?): String? {
    if (el == null) return null
    val a = child(el, "author") ?: return null
    val raw = textOf(child(a, "name")).ifEmpty { textOf(a) }
    return cleanAuthor(raw)
}

// ---------------------------------------------------------------------------------------------
// Links

private data class LinkPick(val href: String?, val rel: String, val type: String)

private fun atomLinks(el: XEl, names: Set<String>): List<LinkPick> =
    elements(el)
        .filter { it.name in names && "href" in it.attrs }
        .map { c ->
            LinkPick(
                href = c.attrs["href"],
                rel = (c.attrs["rel"]?.takeIf { it.isNotEmpty() } ?: "alternate").lowercase(Locale.ROOT),
                type = (c.attrs["type"] ?: "").lowercase(Locale.ROOT),
            )
        }

private fun alternateHref(links: List<LinkPick>): String? {
    val alts = links.filter { it.rel == "alternate" }
    val html = alts.firstOrNull { it.type.isEmpty() || "html" in it.type }
    return (html ?: alts.firstOrNull())?.href
}

// ---------------------------------------------------------------------------------------------
// Items

private fun finishItem(
    id: String,
    url: String?,
    title: String,
    summaryHtml: String,
    bodyHtml: String,
    author: String?,
    mediaImg: String?,
    base: String?,
    dateRaw: String,
): ParsedItem? {
    val publishedAt = parseDate(dateRaw)
    val content = contentOf(bodyHtml.ifEmpty { summaryHtml })
    val summary = summaryOf(summaryHtml) ?: content?.let { clip(collapse(it)) }
    val imageUrl = mediaImg ?: firstImgInHtml(bodyHtml, base) ?: firstImgInHtml(summaryHtml, base)
    var guid = id.trim().ifEmpty { url ?: "" }
    if (guid.isEmpty()) {
        val key = title.ifEmpty { summary?.take(120) ?: "" }
        val date = publishedAt?.let(::formatIsoMillis) ?: dateRaw.trim()
        if (key.isEmpty() && date.isEmpty()) return null
        guid = "$key|$date"
    }
    if (title.isEmpty() && url == null && summary == null && content == null) return null
    val keepBody = (content?.length ?: 0) >= FULL_TEXT_CHARS && bodyHtml.isNotEmpty()
    return ParsedItem(
        guid = guid,
        url = url,
        title = title,
        summary = summary,
        content = content,
        author = author,
        imageUrl = imageUrl,
        publishedAt = publishedAt,
        bodyHtml = if (keepBody) bodyHtml else null,
        base = if (keepBody) (url ?: base) else null,
    )
}

private fun rssItem(it: XEl, base: String?): ParsedItem? {
    val title = inline(textOf(child(it, "title")))
    val guidEl = child(it, "guid")
    val guidText = textOf(guidEl).trim()
    var link = textOf(child(it, "link")).trim()
    if (link.isEmpty()) link = alternateHref(atomLinks(it, setOf("atom:link", "link"))) ?: ""
    if (link.isEmpty() && guidText.isNotEmpty() && guidEl?.attrs?.get("ispermalink") != "false" && HTTP_URL_RE.containsMatchIn(guidText)) {
        link = guidText
    }
    if (link.isEmpty()) link = it.attrs["rdf:about"] ?: ""
    val url = resolveUrl(link, base)
    val descEl = child(it, "description", "summary", "itunes:summary", "dc:description")
    val bodyEl = child(it, "content:encoded", "xhtml:body", "body", "content")
    val authorEl = child(it, "dc:creator", "author", "itunes:author", "dc:contributor")
    val author = cleanAuthor(textOf(child(authorEl, "name") ?: authorEl))
    return finishItem(
        id = guidText.ifEmpty { it.attrs["rdf:about"] ?: "" },
        url = url,
        title = title,
        summaryHtml = if (descEl != null && descEl.name == "content") atomBody(descEl) else rssBody(descEl),
        bodyHtml = if (bodyEl != null && bodyEl.name == "content") atomBody(bodyEl) else rssBody(bodyEl),
        author = author,
        mediaImg = mediaImage(it, base),
        base = base,
        dateRaw = textOf(child(it, "pubdate", "dc:date", "published", "updated", "dcterms:created", "dcterms:modified")),
    )
}

private fun atomEntry(entry: XEl, feedBase: String?, feedAuthor: String?): ParsedItem? {
    val base = resolveUrl(entry.attrs["xml:base"], feedBase) ?: feedBase
    val titleEl = child(entry, "title")
    val title = if (titleEl != null) inline(atomBody(titleEl)) else ""
    val url = resolveUrl(alternateHref(atomLinks(entry, setOf("link", "atom:link"))), base)
    return finishItem(
        id = textOf(child(entry, "id", "guid")).trim(),
        url = url,
        title = title,
        summaryHtml = atomBody(child(entry, "summary", "media:description")),
        bodyHtml = atomBody(child(entry, "content")),
        author = atomAuthor(entry) ?: cleanAuthor(textOf(child(entry, "dc:creator"))) ?: feedAuthor,
        mediaImg = mediaImage(entry, base),
        base = base,
        dateRaw = textOf(child(entry, "published", "issued", "created", "updated", "modified", "dc:date")),
    )
}

private inline fun <T> collect(nodes: List<XEl>, fn: (XEl) -> T?): List<T> {
    val out = mutableListOf<T>()
    for (n in nodes) {
        if (out.size >= MAX_ITEMS) break
        try {
            val r = fn(n)
            if (r != null) out.add(r)
        } catch (_: Exception) {
            // Skip malformed items.
        }
    }
    return out
}

// ---------------------------------------------------------------------------------------------
// Feeds

private fun parseRss(channel: XEl, itemParent: List<XEl>, rootImage: XEl?, feedUrl: String): ParsedFeed {
    val linkText = textOf(child(channel, "link")).trim()
        .ifEmpty { alternateHref(atomLinks(channel, setOf("atom:link"))) ?: "" }
    val siteUrl = resolveUrl(linkText, feedUrl)
    val base = siteUrl ?: feedUrl
    val imgEl = child(channel, "image")
    val iconRaw = textOf(child(imgEl, "url")).trim()
        .ifEmpty { textOf(child(rootImage, "url")).trim() }
        .ifEmpty { imgEl?.attrs?.get("rdf:resource") ?: "" }
        .ifEmpty { child(channel, "itunes:image")?.attrs?.get("href") ?: "" }
        .ifEmpty { textOf(child(channel, "atom:icon", "atom:logo")).trim() }
    val descEl = child(channel, "description", "itunes:summary", "subtitle", "itunes:subtitle")
    val description = descEl?.let { collapse(htmlToText(rssBody(it))).ifEmpty { null } }

    var items = emptyList<XEl>()
    for (p in itemParent) {
        items = childrenNamed(p, "item")
        if (items.isNotEmpty()) break
    }
    return ParsedFeed(
        title = inline(textOf(child(channel, "title"))),
        siteUrl = siteUrl,
        description = description,
        iconUrl = resolveUrl(iconRaw, base),
        items = collect(items) { rssItem(it, base) },
    )
}

private fun parseAtom(feed: XEl, feedUrl: String): ParsedFeed {
    val feedBase = resolveUrl(feed.attrs["xml:base"], feedUrl) ?: feedUrl
    val siteUrl = resolveUrl(alternateHref(atomLinks(feed, setOf("link", "atom:link"))), feedBase)
    val base = feedBase
    val titleEl = child(feed, "title")
    val subEl = child(feed, "subtitle", "tagline")
    val iconRaw = textOf(child(feed, "icon")).trim().ifEmpty { textOf(child(feed, "logo")).trim() }
    val feedAuthor = atomAuthor(feed)
    return ParsedFeed(
        title = if (titleEl != null) inline(atomBody(titleEl)) else "",
        siteUrl = siteUrl,
        description = subEl?.let { collapse(htmlToText(atomBody(it))).ifEmpty { null } },
        iconUrl = resolveUrl(iconRaw, base),
        items = collect(childrenNamed(feed, "entry")) { atomEntry(it, base, feedAuthor) },
    )
}

/** Throws IllegalArgumentException("Not a feed") if the document is not RSS 2.0, RSS 1.0 (RDF) or Atom. */
fun parseFeed(xml: String, feedUrl: String): ParsedFeed {
    if (xml.isEmpty()) throw IllegalArgumentException("Not a feed")
    val doc = parseXml(if (xml[0] == '\uFEFF') xml.substring(1) else xml)
    val root = elements(doc).firstOrNull() ?: throw IllegalArgumentException("Not a feed")
    return when (localName(root.name)) {
        "rss" -> {
            val channel = child(root, "channel") ?: throw IllegalArgumentException("Not a feed")
            parseRss(channel, listOf(channel, root), null, feedUrl)
        }
        "rdf" -> {
            val channel = child(root, "channel", "rss:channel") ?: throw IllegalArgumentException("Not a feed")
            parseRss(channel, listOf(root, channel), child(root, "image"), feedUrl)
        }
        "feed" -> parseAtom(root, feedUrl)
        else -> throw IllegalArgumentException("Not a feed")
    }
}

// ---------------------------------------------------------------------------------------------
// Discovery & sniffing

private val FEED_TYPES = setOf("application/rss+xml", "application/atom+xml", "application/rdf+xml")
private val HTML_COMMENT_RE = Regex("<!--[\\s\\S]*?-->")
private val BASE_TAG_RE = Regex("<base\\b([^>]*)>", RegexOption.IGNORE_CASE)
private val LINK_TAG_RE = Regex("<link\\b([^>]*)>", RegexOption.IGNORE_CASE)
private val DOCTYPE_RE = Regex("^<!doctype", RegexOption.IGNORE_CASE)
private val FEED_ROOT_RE = Regex("^<(?:[a-z_][\\w.-]*:)?(?:rss|rdf|feed)[\\s>/]", RegexOption.IGNORE_CASE)
private val LEADING_WS_RE = Regex("^\\s+")

/** `<link rel="alternate" type="application/rss+xml|atom+xml">` hrefs in an HTML page, absolute, deduped, in page order. */
fun discoverFeeds(html: String, pageUrl: String): List<String> {
    if (html.isEmpty()) return emptyList()
    val src = html.replace(HTML_COMMENT_RE, "")
    var base = pageUrl
    BASE_TAG_RE.find(src)?.let { b ->
        base = resolveUrl(parseAttrs(b.groupValues[1])["href"], pageUrl) ?: pageUrl
    }
    val out = mutableListOf<String>()
    val seen = HashSet<String>()
    for (m in LINK_TAG_RE.findAll(src)) {
        val a = parseAttrs(m.groupValues[1])
        val rel = (a["rel"] ?: "").lowercase(Locale.ROOT).split(MULTI_WS_RE)
        if ("alternate" !in rel) continue
        val type = (a["type"] ?: "").lowercase(Locale.ROOT).substringBefore(';').trim()
        if (type !in FEED_TYPES) continue
        val abs = resolveUrl(a["href"], base)
        if (abs != null && seen.add(abs)) {
            out.add(abs)
        }
    }
    return out
}

/** True if the text looks like an RSS/Atom document (cheap sniff of the prolog + root tag). */
fun looksLikeFeed(text: String): Boolean {
    if (text.isEmpty()) return false
    var s = text.take(8192)
    if (s.isNotEmpty() && s[0] == '\uFEFF') s = s.substring(1)
    while (true) {
        s = s.replaceFirst(LEADING_WS_RE, "")
        val end = when {
            s.startsWith("<?") -> s.indexOf("?>").let { if (it == -1) -1 else it + 2 }
            s.startsWith("<!--") -> s.indexOf("-->").let { if (it == -1) -1 else it + 3 }
            DOCTYPE_RE.containsMatchIn(s) -> s.indexOf('>').let { if (it == -1) -1 else it + 1 }
            else -> break
        }
        if (end <= 1) return false
        s = s.substring(end)
    }
    return FEED_ROOT_RE.containsMatchIn(s.take(1024))
}
