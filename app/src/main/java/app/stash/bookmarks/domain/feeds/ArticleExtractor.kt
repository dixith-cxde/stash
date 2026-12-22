package app.stash.bookmarks.domain.feeds

import app.stash.bookmarks.domain.reader.Discussion
import app.stash.bookmarks.domain.reader.MAX_COMMENTS
import app.stash.bookmarks.domain.reader.READER_FORMAT
import app.stash.bookmarks.domain.reader.ReaderComment
import app.stash.bookmarks.domain.reader.ReaderMeta
import app.stash.bookmarks.domain.reader.serializeExtras
import app.stash.bookmarks.domain.reader.splitInlineThread
import java.util.Locale
import kotlin.math.floor

/**
 * Reader-mode extractor (Readability-lite). Pure Kotlin, no DOM: a small lenient HTML
 * tokenizer builds a tree, junk is pruned, an article root is chosen (semantic tags first, then
 * Readability-style scoring) and rendered to Markdown.
 */

data class Extracted(
    /** Readable article body as Markdown: paragraphs, ## / ### headings, - and 1. lists, > quotes, **bold**, *italic*, [links](abs-url), fenced ``` code for `<pre>`, images as `![alt](abs-url)` on their own line. May end with a `<!-- stash:… -->` block (byline, comment thread): read it with `parseReaderMarkdown`. */
    val markdown: String,
    /** Plain-text length of the body (for read time). */
    val chars: Int,
    /** og:title / <title> / first h1 */
    val title: String?,
    /** meta author / [rel=author] / .byline text */
    val byline: String?,
    /** og:image / twitter:image, absolute */
    val imageUrl: String?,
    /** og:site_name */
    val siteName: String?,
)

data class FeedMarkdown(
    val markdown: String,
    val chars: Int,
)

private const val MIN_CHARS = 150
private const val MAX_MARKDOWN = 60_000

// ---------------------------------------------------------------------------------------------
// Tree

private sealed interface HtmlNode
private class HtmlText(val text: String) : HtmlNode
// Regular class (not data class) so identity equality & hashCode are preserved for Map/Set keys.
private class El(
    val tag: String,
    val attrs: Map<String, String>,
    val children: MutableList<HtmlNode>,
    var parent: El?,
) : HtmlNode

private fun words(s: String): Set<String> = s.split(' ').toSet()
private val VOID = words("area base br col embed hr img input link meta param source track wbr keygen")
private val RAW = words("script style textarea title xmp noscript iframe noembed noframes")
private val RCDATA = words("textarea title")
private val CLOSES_P = words(
    "address article aside blockquote details dialog div dl fieldset figcaption figure footer form " +
        "h1 h2 h3 h4 h5 h6 header hgroup hr main menu nav ol p pre section table ul li dd dt",
)
private val INLINE = words(
    "a abbr b bdi bdo big cite code data dfn em font i kbd label mark q s samp small span strike " +
        "strong sub sup time tt u var del ins br img wbr picture",
)
private val HEADINGS = words("h1 h2 h3 h4 h5 h6")
private const val MAX_DEPTH = 256

private val P_SET = setOf("p")
private val LI_SET = setOf("li")
private val DT_DD_SET = setOf("dt", "dd")
private val TR_SET = setOf("tr")
private val TD_TH_SET = setOf("td", "th")
private val TSECTION_SET = setOf("tbody", "thead", "tfoot")

private val LI_STOP_RE = Regex("^(ul|ol|menu|table|td|th|body|blockquote)$")
private val TR_STOP_RE = Regex("^(table|tbody|thead|tfoot)$")

private val ATTR_RE = Regex("""([^\s=/>"']+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>"']+)))?""")
private val END_TAG_NAME_RE = Regex("^[^\\s/>]*")

private fun parseAttrs(s: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (m in ATTR_RE.findAll(s)) {
        val key = m.groupValues[1].lowercase(Locale.ROOT)
        if (key !in out) {
            val raw = (m.groups[2] ?: m.groups[3] ?: m.groups[4])?.value ?: ""
            out[key] = decodeEntities(raw)
        }
    }
    return out
}

private fun parseHtml(src: String): El {
    val n = src.length
    val doc = El("#doc", emptyMap(), mutableListOf(), null)
    val stack = mutableListOf(doc)
    val rawEndRes = HashMap<String, Regex>()

    fun top(): El = stack.last()
    fun pushText(s: String) {
        if (s.isNotEmpty()) top().children.add(HtmlText(s))
    }

    /** Close the nearest open element in `names`, searching down until a `stop` element. */
    fun closeNearest(names: Set<String>, stop: (String) -> Boolean) {
        for (k in stack.size - 1 downTo 1) {
            val t = stack[k].tag
            if (t in names) {
                while (stack.size > k) stack.removeAt(stack.size - 1)
                return
            }
            if (stop(t)) return
        }
    }

    var i = 0
    while (i < n) {
        val lt = src.indexOf('<', i)
        if (lt == -1) {
            pushText(decodeEntities(src.substring(i)))
            break
        }
        if (lt > i) pushText(decodeEntities(src.substring(i, lt)))
        if (lt + 1 >= n) {
            pushText("<")
            i = lt + 1
            continue
        }
        val c1 = src[lt + 1].code

        if (c1 == 33 /* ! */ || c1 == 63 /* ? */) {
            if (src.startsWith("<!--", lt)) {
                val e = src.indexOf("-->", lt + 4)
                i = if (e == -1) n else e + 3
            } else if (src.startsWith("<![CDATA[", lt)) {
                val e = src.indexOf("]]>", lt + 9)
                pushText(src.substring(lt + 9, if (e == -1) n else e))
                i = if (e == -1) n else e + 3
            } else {
                val e = src.indexOf('>', lt)
                i = if (e == -1) n else e + 1
            }
            continue
        }
        if (c1 == 47 /* / */) {
            val gt = src.indexOf('>', lt + 2)
            val end = if (gt == -1) n else gt
            val start = minOf(lt + 2, n)
            val name = END_TAG_NAME_RE.find(src.substring(start, end))!!.value.lowercase(Locale.ROOT)
            for (k in stack.size - 1 downTo 1) {
                if (stack[k].tag == name) {
                    while (stack.size > k) stack.removeAt(stack.size - 1)
                    break
                }
            }
            i = if (gt == -1) n else gt + 1
            continue
        }
        val isNameStart = (c1 in 65..90) || (c1 in 97..122)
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
        val tag = body.substring(0, k).lowercase(Locale.ROOT)
        i = minOf(j + 1, n)

        // Implied end tags (a pragmatic subset of the HTML tree-construction rules).
        if (tag in CLOSES_P) closeNearest(P_SET) { it !in INLINE }
        if (tag == "li") closeNearest(LI_SET) { LI_STOP_RE.matches(it) }
        if (tag == "dt" || tag == "dd") closeNearest(DT_DD_SET) { it == "dl" || it == "table" }
        if (tag == "tr") closeNearest(TR_SET) { TR_STOP_RE.matches(it) }
        if (tag == "td" || tag == "th") closeNearest(TD_TH_SET) { it == "tr" || it == "table" }
        if (tag in TSECTION_SET) closeNearest(TSECTION_SET) { it == "table" }
        if (tag in HEADINGS && top().tag in HEADINGS && stack.size > 1) stack.removeAt(stack.size - 1)
        if (tag == "option" && top().tag == "option" && stack.size > 1) stack.removeAt(stack.size - 1)

        val el = El(
            tag = tag,
            attrs = if (k < body.length) parseAttrs(body.substring(k)) else emptyMap(),
            children = mutableListOf(),
            parent = top(),
        )
        top().children.add(el)

        if (tag in RAW && !selfClosing) {
            val re = rawEndRes.getOrPut(tag) { Regex("</$tag[\\s/>]", RegexOption.IGNORE_CASE) }
            val m = re.find(src, i)
            val end = m?.range?.first ?: n
            val text = src.substring(i, end)
            if (text.isNotEmpty()) {
                el.children.add(HtmlText(if (tag in RCDATA) decodeEntities(text) else text))
            }
            val gt = if (m != null) src.indexOf('>', end) else -1
            i = if (gt == -1) n else gt + 1
            continue
        }
        if (!selfClosing && tag !in VOID && stack.size < MAX_DEPTH) stack.add(el)
    }
    return doc
}

private fun textOf(n: HtmlNode): String {
    if (n is HtmlText) return n.text
    val el = n as El
    val sb = StringBuilder()
    for (c in el.children) sb.append(textOf(c))
    return sb.toString()
}

private val MULTI_WS_RE = Regex("\\s+")
private fun collapse(s: String): String = s.replace(MULTI_WS_RE, " ").trim()

private inline fun forEachEl(root: El, fn: (El) -> Unit) {
    val stack = mutableListOf(root)
    while (stack.isNotEmpty()) {
        val el = stack.removeAt(stack.size - 1)
        fn(el)
        for (k in el.children.size - 1 downTo 0) {
            val c = el.children[k]
            if (c is El) stack.add(c)
        }
    }
}

private inline fun findAll(root: El, pred: (El) -> Boolean): List<El> {
    val out = mutableListOf<El>()
    forEachEl(root) { if (pred(it)) out.add(it) }
    return out
}

private inline fun findFirst(root: El, pred: (El) -> Boolean): El? =
    findAll(root, pred).firstOrNull()

private fun remove(el: El) {
    val p = el.parent ?: return
    val idx = p.children.indexOf(el)
    if (idx != -1) p.children.removeAt(idx)
    el.parent = null
}

private fun hasToken(v: String?, token: String): Boolean =
    !v.isNullOrEmpty() && token.lowercase(Locale.ROOT) in v.lowercase(Locale.ROOT).split(MULTI_WS_RE)

// ---------------------------------------------------------------------------------------------
// Metadata

private data class PageMeta(
    val title: String?,
    val byline: String?,
    val imageUrl: String?,
    val siteName: String?,
    val docTitle: String?,
    val ogTitle: String?,
)

private val HTTP_URL_RE = Regex("^https?://", RegexOption.IGNORE_CASE)
private fun httpOnly(u: String?): String? = if (u != null && HTTP_URL_RE.containsMatchIn(u)) u else null

private val BY_PREFIX_RE = Regex("^by\\s+", RegexOption.IGNORE_CASE)
private val TITLE_SEP_RE = Regex("\\s+[|\\-–—·»:]\\s+")
private val BYLINE_CLASS_RE = Regex("\\bbyline\\b", RegexOption.IGNORE_CASE)

private fun cleanByline(s: String?): String? {
    if (s == null) return null
    val t = collapse(s).replaceFirst(BY_PREFIX_RE, "")
    if (t.isEmpty() || t.length > 100 || HTTP_URL_RE.containsMatchIn(t)) return null
    return t
}

private fun extractMeta(doc: El, base: String): PageMeta {
    val meta = HashMap<String, String>()
    forEachEl(doc) { el ->
        if (el.tag != "meta") return@forEachEl
        val key = (el.attrs["property"] ?: el.attrs["name"] ?: el.attrs["itemprop"] ?: "").lowercase(Locale.ROOT).trim()
        val content = el.attrs["content"]?.trim()
        if (key.isNotEmpty() && !content.isNullOrEmpty() && key !in meta) meta[key] = content
    }
    val titleEl = findFirst(doc) { it.tag == "title" }
    val docTitle = titleEl?.let { collapse(textOf(it)).ifEmpty { null } }
    val ogTitle = collapse(meta["og:title"] ?: meta["twitter:title"] ?: "").ifEmpty { null }
    val siteName = collapse(meta["og:site_name"] ?: "").ifEmpty { null }

    var title = ogTitle
    if (title == null && docTitle != null) {
        title = docTitle
        if (siteName != null) {
            val parts = docTitle.split(TITLE_SEP_RE)
            if (parts.size > 1) {
                val rest = parts.filter { !it.equals(siteName, ignoreCase = true) }
                if (rest.size < parts.size && rest.isNotEmpty()) title = rest.joinToString(" - ")
            }
        }
    }
    if (title == null) {
        val h1 = findFirst(doc) { it.tag == "h1" }
        title = h1?.let { collapse(textOf(it)).ifEmpty { null } }
    }

    var byline = cleanByline(meta["author"]) ?: cleanByline(meta["article:author"])
    if (byline == null) {
        val relAuthor = findFirst(doc) { hasToken(it.attrs["rel"], "author") && it.tag != "link" }
        byline = cleanByline(relAuthor?.let { textOf(it) })
    }
    if (byline == null) {
        val by = findFirst(doc) {
            BYLINE_CLASS_RE.containsMatchIn(it.attrs["class"] ?: "") || hasToken(it.attrs["itemprop"], "author")
        }
        if (by != null) {
            val name = findFirst(by) { hasToken(it.attrs["itemprop"], "name") }
            byline = cleanByline(textOf(name ?: by))
        }
    }

    val img = meta["og:image"]
        ?: meta["og:image:url"]
        ?: meta["og:image:secure_url"]
        ?: meta["twitter:image"]
        ?: meta["twitter:image:src"]
    val imageUrl = httpOnly(resolveUrl(img, base))

    return PageMeta(title, byline, imageUrl, siteName, docTitle, ogTitle)
}

// ---------------------------------------------------------------------------------------------
// Cleaning

private val JUNK_TAGS = words(
    "script style noscript svg iframe form button nav header footer aside template object embed " +
        "select input textarea canvas dialog link meta title head math",
)
private val STRONG_NEG = Regex("comment|share|social|related|promo|newsletter|subscribe|cookie|advert|popup|modal", RegexOption.IGNORE_CASE)
private val WEAK_NEG = Regex("sidebar|footer|nav|menu|banner|\\bad\\b", RegexOption.IGNORE_CASE)
private val POSITIVE = Regex("article|body|content|entry|main|post|story|text|markdown", RegexOption.IGNORE_CASE)
private val CONTENT_CLASS = Regex(
    "\\b(markdown-body|entry-content|post-content|post-body|article-body|article-content|article__body|story-body|rich-text)\\b",
    RegexOption.IGNORE_CASE,
)
private val HIDDEN_STYLE_RE = Regex("display\\s*:\\s*none|visibility\\s*:\\s*hidden", RegexOption.IGNORE_CASE)

private fun isRootCandidate(el: El): Boolean =
    el.tag == "html" ||
        el.tag == "body" ||
        el.tag == "article" ||
        el.tag == "main" ||
        el.attrs["role"] == "main" ||
        hasToken(el.attrs["itemprop"], "articleBody") ||
        CONTENT_CLASS.containsMatchIn(el.attrs["class"] ?: "")

private fun isHidden(el: El): Boolean {
    val a = el.attrs
    return "hidden" in a ||
        a["aria-hidden"] == "true" ||
        HIDDEN_STYLE_RE.containsMatchIn(a["style"] ?: "")
}

private fun clean(doc: El) {
    // Which elements are (or contain) a possible article root: those survive pattern removal.
    val protectedEls = HashSet<El>()
    fun mark(el: El): Boolean {
        var any = isRootCandidate(el)
        for (c in el.children) if (c is El && mark(c)) any = true
        if (any) protectedEls.add(el)
        return any
    }
    mark(doc)

    val doomed = mutableListOf<El>()
    fun visit(el: El) {
        for (c in el.children) {
            if (c !is El) continue
            if (isHidden(c)) {
                doomed.add(c)
                continue
            }
            if (c.tag in JUNK_TAGS) {
                // ASP.NET-style pages wrap the whole document in a <form>.
                if (!(c.tag == "form" && c in protectedEls)) {
                    doomed.add(c)
                    continue
                }
            }
            if (c !in protectedEls) {
                val sig = "${c.attrs["class"] ?: ""} ${c.attrs["id"] ?: ""}"
                if (STRONG_NEG.containsMatchIn(sig) || (WEAK_NEG.containsMatchIn(sig) && !POSITIVE.containsMatchIn(sig))) {
                    doomed.add(c)
                    continue
                }
            }
            visit(c)
        }
    }
    visit(doc)
    for (el in doomed) remove(el)
}

// ---------------------------------------------------------------------------------------------
// Root selection

private data class Stats(var text: Int, var link: Int)

private fun computeStats(root: El): Map<El, Stats> {
    val stats = HashMap<El, Stats>()
    fun go(el: El, inLink: Boolean): Stats {
        val s = Stats(0, 0)
        val link = inLink || el.tag == "a"
        for (c in el.children) {
            if (c is HtmlText) {
                val len = collapse(c.text).length
                s.text += len
                if (link) s.link += len
            } else if (c is El) {
                val cs = go(c, link)
                s.text += cs.text
                s.link += cs.link
            }
        }
        stats[el] = s
        return s
    }
    go(root, false)
    return stats
}

private fun linkDensity(st: Stats?): Double = if (st != null && st.text > 0) st.link.toDouble() / st.text.toDouble() else 0.0

private val NEG_WEIGHT = Regex(
    "hidden|banner|combx|comment|contact|foot|footnote|masthead|media|meta|outbrain|promo|related|scroll|share|shoutbox|sidebar|skyscraper|sponsor|shopping|tags|tool|widget|trending|popular",
    RegexOption.IGNORE_CASE,
)
private val POS_WEIGHT = Regex("article|body|content|entry|hentry|main|page|post|text|blog|story|markdown", RegexOption.IGNORE_CASE)
private val NEG_TAG_RE = Regex("^(address|ol|ul|dl|dd|dt|li|form)$")
private val COMMA_RE = Regex("[,，]")
private val PERIOD_END_RE = Regex("\\.( |$)")

private fun classWeight(el: El): Int {
    var w = 0
    for (s in listOf(el.attrs["class"], el.attrs["id"])) {
        if (s.isNullOrEmpty()) continue
        if (NEG_WEIGHT.containsMatchIn(s)) w -= 25
        if (POS_WEIGHT.containsMatchIn(s)) w += 25
    }
    return w
}

private fun tagBase(tag: String): Int = when {
    tag == "div" || tag == "article" || tag == "section" -> 5
    tag == "pre" || tag == "td" || tag == "blockquote" -> 3
    NEG_TAG_RE.matches(tag) -> -3
    tag in HEADINGS || tag == "th" -> -5
    else -> 0
}

private fun isParagraphLike(el: El): Boolean =
    el.tag == "p" ||
        el.tag == "pre" ||
        el.tag == "td" ||
        ((el.tag == "div" || el.tag == "section") && el.children.all { it !is El || it.tag in INLINE })

private fun scoreRoot(body: El, stats: Map<El, Stats>): El {
    val scores = LinkedHashMap<El, Double>()
    fun init(el: El) {
        if (el !in scores) scores[el] = (tagBase(el.tag) + classWeight(el)).toDouble()
    }
    forEachEl(body) { el ->
        if (!isParagraphLike(el)) return@forEachEl
        val text = collapse(textOf(el))
        if (text.length < 25) return@forEachEl
        val commaCount = COMMA_RE.findAll(text).count()
        val score = 1 + commaCount + minOf(text.length / 100, 3)
        var anc = el.parent
        var level = 0
        while (anc != null && anc.tag != "#doc" && level < 3) {
            init(anc)
            val div = when (level) {
                0 -> 1.0
                1 -> 2.0
                else -> (level * 3).toDouble()
            }
            scores[anc] = scores.getValue(anc) + score / div
            level++
            anc = anc.parent
        }
    }
    var top: El? = null
    var best = Double.NEGATIVE_INFINITY
    val finalScores = HashMap<El, Double>()
    for ((el, s) in scores) {
        val f = s * (1.0 - linkDensity(stats[el]))
        finalScores[el] = f
        if (f > best) {
            best = f
            top = el
        }
    }
    if (top == null) return body

    // Pull in siblings that look like part of the same article.
    val parent = top.parent
    if (parent == null || top === body) return top
    val threshold = maxOf(10.0, best * 0.2)
    val keep = mutableListOf<HtmlNode>()
    for (sib in parent.children) {
        if (sib !is El) continue
        if (sib === top) {
            keep.add(sib)
            continue
        }
        var s = finalScores[sib] ?: Double.NEGATIVE_INFINITY
        val topClass = top.attrs["class"]
        if (!sib.attrs["class"].isNullOrEmpty() && sib.attrs["class"] == topClass) s += best * 0.2
        val st = stats[sib]
        val ld = linkDensity(st)
        val len = st?.text ?: 0
        if (
            s >= threshold ||
            (sib.tag == "p" && ((len > 80 && ld < 0.25) || (len > 0 && ld == 0.0 && PERIOD_END_RE.containsMatchIn(textOf(sib)))))
        ) {
            keep.add(sib)
        }
    }
    if (keep.size == 1) return top
    return El("div", emptyMap(), keep, null)
}

private fun chooseRoot(body: El, stats: Map<El, Stats>): El {
    fun ok(el: El): Boolean {
        val st = stats[el]
        // Lower bar than MIN_CHARS so a short semantic root (e.g. release notes) still beats scoring;
        // the final MIN_CHARS check in extractArticle decides whether anything is returned.
        return st != null && st.text >= 80 && linkDensity(st) < 0.5
    }

    fun largest(els: List<El>): El? {
        var best: El? = null
        for (el in els) {
            if (ok(el) && (best == null || stats.getValue(el).text > stats.getValue(best).text)) best = el
        }
        return best
    }

    return largest(findAll(body) { it.tag == "article" })
        ?: largest(findAll(body) { hasToken(it.attrs["itemprop"], "articleBody") })
        ?: largest(findAll(body) { CONTENT_CLASS.containsMatchIn(it.attrs["class"] ?: "") })
        ?: largest(findAll(body) { it.tag == "main" || it.attrs["role"] == "main" })
        ?: scoreRoot(body, stats)
}

// ---------------------------------------------------------------------------------------------
// Markdown

private class Env(
    val base: String,
    val titles: Set<String>,
    var skippedTitle: Boolean,
)

private class Ctx(val env: Env) {
    val blocks = mutableListOf<String>()
    val para = StringBuilder()
    val pending = mutableListOf<String>()
    var inline = 0
    var flushes = 0
    var inLink = false
}

private fun norm(s: String): String = collapse(s).lowercase(Locale.ROOT)
private fun mdUrl(u: String): String = u.replace(" ", "%20").replace("(", "%28").replace(")", "%29")

private val FLUSH_WS_RE = Regex("[ \\t\\u000B\\f\\r\\u00a0]+")
private val FLUSH_NL_SP_RE = Regex(" *\\n *")
private val FLUSH_NL2_RE = Regex("\\n{2,}")

private fun flush(ctx: Ctx) {
    val text = ctx.para.toString()
        .replace(FLUSH_WS_RE, " ")
        .replace(FLUSH_NL_SP_RE, "\n")
        .replace(FLUSH_NL2_RE, "\n")
        .trim()
    if (text.isNotEmpty()) ctx.blocks.add(text)
    ctx.para.clear()
    ctx.blocks.addAll(ctx.pending)
    ctx.pending.clear()
    ctx.flushes++
}

private val PLACEHOLDER = Regex("^data:|blank\\.|placeholder|spacer|1x1|transparent\\.|lazy[-_.]|loading\\.(gif|svg)|gr[ae]y\\.gif", RegexOption.IGNORE_CASE)
private val TRACKER = Regex("(^|[/._-])(pixel|tracking|tracker|beacon)([/._?-]|$)|/b\\.gif|1x1|doubleclick\\.net|facebook\\.com/tr", RegexOption.IGNORE_CASE)
private val DATA_URI_RE = Regex("^data:", RegexOption.IGNORE_CASE)
private val SRCSET_SPLIT_RE = Regex("\\s*,\\s+")
private val BRACKET_RE = Regex("[\\[\\]]")

private fun firstSrcset(s: String?): String =
    if (s.isNullOrEmpty()) "" else s.trim().split(SRCSET_SPLIT_RE).firstOrNull().orEmpty().split(MULTI_WS_RE).firstOrNull().orEmpty()

private fun imageMarkdown(el: El, env: Env): String? {
    val a = el.attrs
    var src = a["src"]?.trim() ?: ""
    if (src.isEmpty() || PLACEHOLDER.containsMatchIn(src)) {
        src = a["data-src"].orEmpty()
            .ifEmpty { a["data-lazy-src"].orEmpty() }
            .ifEmpty { a["data-original"].orEmpty() }
            .ifEmpty { a["data-url"].orEmpty() }
            .ifEmpty { a["data-hi-res-src"].orEmpty() }
            .ifEmpty { firstSrcset(a["data-srcset"]) }
            .ifEmpty { firstSrcset(a["srcset"]) }
        if (src.isEmpty() && el.parent?.tag == "picture") {
            val source = el.parent?.children?.firstOrNull { it is El && it.tag == "source" } as? El
            src = firstSrcset(source?.attrs?.get("srcset") ?: source?.attrs?.get("data-srcset"))
        }
    }
    if (src.isEmpty() || DATA_URI_RE.containsMatchIn(src)) return null
    val abs = httpOnly(resolveUrl(src, env.base)) ?: return null
    if (TRACKER.containsMatchIn(abs)) return null
    val w = a["width"]?.toIntOrNull()
    val h = a["height"]?.toIntOrNull()
    if ((w != null && w < 80) || (h != null && h < 80)) return null
    val alt = collapse(a["alt"] ?: "").replace(BRACKET_RE, "")
    return "![$alt](${mdUrl(abs)})"
}

private fun inlineText(children: List<HtmlNode>, env: Env): String {
    val ctx = Ctx(env)
    ctx.inline = 1
    for (c in children) walk(c, ctx)
    return collapse(ctx.para.toString())
}

private fun blocksOf(children: List<HtmlNode>, env: Env): List<String> {
    val ctx = Ctx(env)
    for (c in children) walk(c, ctx)
    flush(ctx)
    return ctx.blocks
}

private val WRAP_EDGE_WS_RE = Regex("^(\\s*)([\\s\\S]*?)(\\s*)$")

private fun wrap(el: El, ctx: Ctx, open: String, close: String) {
    val start = ctx.para.length
    val flushes = ctx.flushes
    ctx.inline++
    for (c in el.children) walk(c, ctx)
    ctx.inline--
    if (ctx.flushes != flushes) return // a block inside the inline element broke the run
    val m = WRAP_EDGE_WS_RE.matchEntire(ctx.para.substring(start))!!
    val inner = m.groupValues[2]
    if (inner.isEmpty()) return
    ctx.para.replace(start, ctx.para.length, m.groupValues[1] + open + inner + close + m.groupValues[3])
}

private fun preText(n: HtmlNode): String {
    if (n is HtmlText) return n.text
    val el = n as El
    if (el.tag == "br") return "\n"
    val sb = StringBuilder()
    for (c in el.children) sb.append(preText(c))
    return sb.toString()
}

private val CODE_LANG_RE = Regex("(?:^|\\s)(?:lang(?:uage)?-)([\\w+#-]+)")
private val TRAILING_WS_RE = Regex("\\s+$")

private fun renderPre(el: El): String? {
    val code = el.children.firstOrNull { it is El && it.tag == "code" } as? El
    val cls = "${code?.attrs?.get("class") ?: ""} ${el.attrs["class"] ?: ""}"
    val lang = CODE_LANG_RE.find(cls)?.groupValues?.get(1) ?: ""
    val text = preText(el).removePrefix("\n").replaceFirst(TRAILING_WS_RE, "")
    if (text.trim().isEmpty()) return null
    val fence = if ("```" in text) "~~~~" else "```"
    return "$fence$lang\n$text\n$fence"
}

private fun renderList(el: El, env: Env): String? {
    val ordered = el.tag == "ol"
    var num = el.attrs["start"]?.toIntOrNull() ?: 1
    val items = mutableListOf<String>()
    for (c in el.children) {
        if (c !is El) continue
        val blocks = if (c.tag == "li") blocksOf(c.children, env) else blocksOf(listOf(c), env)
        if (blocks.isEmpty()) continue
        val marker = if (ordered) "${num++}. " else "- "
        val pad = " ".repeat(marker.length)
        val lines = blocks.joinToString("\n").split('\n')
        val rest = lines.drop(1).joinToString("") { l -> if (l.isNotEmpty()) "\n$pad$l" else "\n" }
        items.add(marker + lines[0] + rest)
    }
    return if (items.isNotEmpty()) items.joinToString("\n") else null
}

private val TSECTION_RE = Regex("^(thead|tbody|tfoot)$")

/** Rows of a table, not of tables nested in its cells. */
private fun tableRows(table: El): List<El> {
    val rows = mutableListOf<El>()
    fun visit(el: El) {
        for (c in el.children) {
            if (c !is El || c.tag == "table") continue
            if (c.tag == "tr") rows.add(c)
            else if (TSECTION_RE.matches(c.tag)) visit(c)
        }
    }
    visit(table)
    return rows
}

private fun cellsOf(row: El): List<El> =
    row.children.filterIsInstance<El>().filter { it.tag == "td" || it.tag == "th" }

/**
 * A table used for page layout, not data: marked presentational, nesting another table, one
 * column wide, or with cells that hold headings, code or long prose.
 */
private fun isLayoutTable(el: El, rows: List<El>): Boolean {
    if (el.attrs["role"] == "presentation" || el.attrs["role"] == "none") return true
    if (findFirst(el) { it !== el && it.tag == "table" } != null) return true
    val maxCols = rows.maxOfOrNull { cellsOf(it).size } ?: 0
    if (rows.isEmpty() || maxCols < 2) return true
    return rows.any { r ->
        cellsOf(r).any { c ->
            findFirst(c) { it.tag in HEADINGS || it.tag == "pre" } != null || collapse(textOf(c)).length > 400
        }
    }
}

private val LIST_ITEM_PREFIX_RE = Regex("^\\s*(?:[-*+]|\\d+\\.)\\s+")
private val IMG_MD_START_RE = Regex("^!\\[")

/** One Markdown table cell: its blocks on one line, list items joined, pipes escaped. */
private fun cellMarkdown(cell: El, env: Env): String =
    blocksOf(cell.children, env)
        .map { b ->
            b.split('\n')
                .map { l -> l.replaceFirst(LIST_ITEM_PREFIX_RE, "").trim() }
                .filter { it.isNotEmpty() }
                .joinToString("; ")
        }
        .filter { !IMG_MD_START_RE.containsMatchIn(it) }
        .joinToString(" ")
        .replace("|", "\\|")
        .trim()

private val TEXT_ALIGN_RE = Regex("text-align\\s*:\\s*(\\w+)", RegexOption.IGNORE_CASE)

private fun cellAlign(cell: El?): String {
    val a = (cell?.attrs?.get("align")
        ?: TEXT_ALIGN_RE.find(cell?.attrs?.get("style") ?: "")?.groupValues?.get(1)
        ?: "").lowercase(Locale.ROOT)
    return when (a) {
        "center" -> ":---:"
        "right" -> "---:"
        else -> "---"
    }
}

private fun renderTable(el: El, env: Env, ctx: Ctx) {
    val rows = tableRows(el)
    if (isLayoutTable(el, rows)) {
        // Layout table: treat cells as ordinary block containers.
        for (c in el.children) walk(c, ctx)
        flush(ctx)
        return
    }
    val caption = el.children.firstOrNull { it is El && it.tag == "caption" } as? El
    if (caption != null) {
        val t = inlineText(caption.children, env)
        if (t.isNotEmpty()) ctx.blocks.add("*$t*")
    }
    val grid = rows.map { cellsOf(it) }.filter { it.isNotEmpty() }
    // A header with no data rows (the page fills it in with script) says nothing on its own.
    if (grid.size < 2 || grid.drop(1).all { cells -> cells.all { collapse(textOf(it)).isEmpty() } }) return
    val width = grid.maxOf { cells ->
        cells.sumOf { c -> maxOf(1, c.attrs["colspan"]?.toIntOrNull()?.takeIf { it > 0 } ?: 1) }
    }
    val lines = grid.map { cells ->
        val out = mutableListOf<String>()
        for (c in cells) {
            out.add(cellMarkdown(c, env))
            val span = minOf(maxOf(1, c.attrs["colspan"]?.toIntOrNull()?.takeIf { it > 0 } ?: 1), width)
            for (k in 1 until span) out.add("")
        }
        while (out.size < width) out.add("")
        "| ${out.take(width).joinToString(" | ")} |"
    }
    if (lines.isEmpty()) return
    // GFM needs a header row: the first row (usually <th> cells) serves as one.
    val alignRow = cellsOf(rows[minOf(1, rows.size - 1)])
    val align = (0 until width).map { k -> cellAlign(alignRow.getOrNull(k)) }
    val tableLines = listOf(lines[0], "| ${align.joinToString(" | ")} |") + lines.drop(1)
    ctx.blocks.add(tableLines.joinToString("\n"))
}

private val SKIP = words("video audio source track canvas map area object embed input select textarea option head caption")
private val OUTER_BOLD_RE = Regex("^\\*\\*([\\s\\S]*)\\*\\*$")

private fun walk(n: HtmlNode, ctx: Ctx) {
    if (n is HtmlText) {
        ctx.para.append(n.text.replace(MULTI_WS_RE, " "))
        return
    }
    val el = n as El
    val tag = el.tag
    val env = ctx.env
    if (tag in SKIP) return

    when (tag) {
        "br" -> {
            ctx.para.append('\n')
            return
        }
        "hr" -> {
            flush(ctx)
            return
        }
        "img" -> {
            val md = imageMarkdown(el, env)
            if (md == null || md in ctx.blocks || md in ctx.pending) return
            if (ctx.inline > 0) ctx.pending.add(md)
            else {
                flush(ctx)
                ctx.blocks.add(md)
            }
            return
        }
        "strong", "b" -> {
            wrap(el, ctx, "**", "**")
            return
        }
        "em", "i" -> {
            wrap(el, ctx, "*", "*")
            return
        }
        "code", "kbd", "samp", "tt" -> {
            val t = collapse(textOf(el))
            if (t.isEmpty()) return
            val tick = if ('`' in t) "``" else "`"
            ctx.para.append(tick).append(t).append(tick)
            return
        }
        "a" -> {
            val href = httpOnly(resolveUrl(el.attrs["href"], env.base))
            if (href == null || ctx.inLink) {
                ctx.inline++
                for (c in el.children) walk(c, ctx)
                ctx.inline--
                return
            }
            ctx.inLink = true
            wrap(el, ctx, "[", "](${mdUrl(href)})")
            ctx.inLink = false
            return
        }
        "ul", "ol" -> {
            flush(ctx)
            renderList(el, env)?.let { ctx.blocks.add(it) }
            return
        }
        "blockquote" -> {
            flush(ctx)
            val inner = blocksOf(el.children, env).joinToString("\n\n")
            if (inner.isNotEmpty()) {
                ctx.blocks.add(inner.split('\n').joinToString("\n") { l -> if (l.isNotEmpty()) "> $l" else ">" })
            }
            return
        }
        "pre" -> {
            flush(ctx)
            renderPre(el)?.let { ctx.blocks.add(it) }
            return
        }
        "figcaption" -> {
            flush(ctx)
            val t = inlineText(el.children, env)
            if (t.isNotEmpty()) ctx.blocks.add("*$t*")
            return
        }
        "table" -> {
            flush(ctx)
            renderTable(el, env, ctx)
            return
        }
    }

    if (tag in HEADINGS) {
        flush(ctx)
        val rawHeading = inlineText(el.children, env)
        val t = OUTER_BOLD_RE.replace(rawHeading) { it.groupValues[1] }.trim()
        if (t.isEmpty()) return
        if (tag == "h1" && !env.skippedTitle && norm(t) in env.titles) {
            env.skippedTitle = true
            return
        }
        val prefix = if (tag == "h1" || tag == "h2") "##" else "###"
        ctx.blocks.add("$prefix $t")
        return
    }

    if (tag in INLINE) {
        ctx.inline++
        for (c in el.children) walk(c, ctx)
        ctx.inline--
        return
    }

    // Everything else is a block container (p, div, section, figure, li outside a list, ...).
    flush(ctx)
    for (c in el.children) walk(c, ctx)
    flush(ctx)
}

private val THREE_NL_RE = Regex("\\n{3,}")

private fun toMarkdown(root: El, env: Env): String =
    blocksOf(listOf(root), env)
        .joinToString("\n\n")
        .replace(THREE_NL_RE, "\n\n")
        .trim()

private fun capMarkdown(md: String, max: Int): String {
    if (md.length <= max) return md
    val cut = md.lastIndexOf("\n\n", max)
    return md.substring(0, if (cut > max / 2) cut else max).trim()
}

// ---------------------------------------------------------------------------------------------
// Comment threads
//
// Comment sections are lifted out of the page before cleaning, so they neither leak into the
// article body (forum-style posts often sit in <article> elements, which survive pruning) nor
// get lost: they become a structured discussion appended to the Markdown (DiscussionParser.kt).

private fun classTokens(el: El): List<String> =
    "${el.attrs["class"] ?: ""} ${el.attrs["id"] ?: ""}"
        .lowercase(Locale.ROOT)
        .split(MULTI_WS_RE)
        .filter { it.isNotEmpty() }

private val SECTION_TOKEN = Regex(
    "^(comments?|comment-?list|commentlist|comments?[-_](area|section|container|wrapper|thread|list|block)|discussion|disqus_thread|responses|replies|comment-?section|article-comments|post-comments)$",
)
private val SECTION_TAGS = words("div section ol ul aside footer")
private val ITEM_TOKEN = Regex("^(comment|comment-?item|message|reply|response|post|js-post|comment-?wrapper)$")
private val SCHEMA_COMMENT_RE = Regex("schema\\.org/comment$", RegexOption.IGNORE_CASE)
private val COMMENT_ID_RE = Regex("^(comment|post|reply)[-_]?\\d+$", RegexOption.IGNORE_CASE)

private fun isCommentSection(el: El): Boolean =
    el.tag in SECTION_TAGS && classTokens(el).any { SECTION_TOKEN.matches(it) }

private fun isCommentItem(el: El): Boolean =
    "data-author" in el.attrs ||
        hasToken(el.attrs["itemprop"], "comment") ||
        SCHEMA_COMMENT_RE.containsMatchIn(el.attrs["itemtype"] ?: "") ||
        COMMENT_ID_RE.matches(el.attrs["id"] ?: "") ||
        (el.tag != "a" && el.tag != "span" && classTokens(el).any { ITEM_TOKEN.matches(it) })

private val AUTHOR_SIG = Regex("(^|[\\s_-])(author|username|user-name|fn|commenter|nick|nickname|comment-author)([\\s_-]|$)", RegexOption.IGNORE_CASE)
private val BODY_SIG = Regex("(^|[\\s_-])(comment-?content|comment-?text|comment-?body|commentbody|bbwrapper|message-?content|message-?body|post-?body|post-?content|content|text|body)([\\s_-]|$)", RegexOption.IGNORE_CASE)
private val CHROME_SIG = Regex(
    "(^|[\\s_-])(meta|metadata|author|avatar|user|userinfo|user-info|actions|reply|reply-link|vote|votes|share|signature|attribution|toolbar|reactions|likes|permalink|footer|header)([\\s_-]|$)",
    RegexOption.IGNORE_CASE,
)

/** Descendants of `item` that do not belong to a nested comment. */
private inline fun ownFind(item: El, items: Set<El>, pred: (El) -> Boolean): El? {
    val stack = mutableListOf<El>()
    for (k in item.children.size - 1 downTo 0) {
        val c = item.children[k]
        if (c is El) stack.add(c)
    }
    while (stack.isNotEmpty()) {
        val el = stack.removeAt(stack.size - 1)
        if (el in items) continue
        if (pred(el)) return el
        for (k in el.children.size - 1 downTo 0) {
            val c = el.children[k]
            if (c is El) stack.add(c)
        }
    }
    return null
}

private val AUTHOR_SAID_RE = Regex("\\s+(says|said|wrote)\\s*:?$", RegexOption.IGNORE_CASE)

private fun cleanCommentAuthor(s: String): String? {
    val t = collapse(s).replaceFirst(AUTHOR_SAID_RE, "").removeSuffix(":")
    return if (t.isNotEmpty() && t.length <= 60) t else null
}

/** Prunes page chrome inside one (already detached) comment. */
private fun pruneComment(el: El) {
    val doomed = mutableListOf<El>()
    forEachEl(el) { d ->
        if (d === el) return@forEachEl
        val sig = "${d.attrs["class"] ?: ""} ${d.attrs["id"] ?: ""}"
        if (d.tag in JUNK_TAGS || isHidden(d) || (CHROME_SIG.containsMatchIn(sig) && !BODY_SIG.containsMatchIn(sig))) {
            doomed.add(d)
        }
    }
    for (d in doomed) remove(d)
}

private data class CommentRecord(
    val el: El,
    val depth: Int,
    val author: String?,
    val time: String?,
    val permalink: String?,
)

private val HEAD_ON_TAIL_RE = Regex("\\s+on\\s+.*$", RegexOption.IGNORE_CASE)
private val HEAD_COUNT_RE = Regex("(\\d[\\d,.]*)\\s+(comments?|responses|replies|thoughts)\\b", RegexOption.IGNORE_CASE)
private val HASH_ONLY_RE = Regex("^#?\\d+$")
private val POST_NUM_MD_RE = Regex("^\\[?#\\d+\\]?(?:\\(\\S*\\))?$")
private val URL_HASH_RE = Regex("#.*$")

private fun takeDiscussion(doc: El, env: Env): Discussion? {
    // Outermost comment sections only.
    val sections = mutableListOf<El>()
    fun visit(el: El) {
        for (c in el.children) {
            if (c !is El) continue
            if (isCommentSection(c) && findFirst(c) { it.tag == "h1" } == null) sections.add(c)
            else visit(c)
        }
    }
    visit(doc)
    if (sections.isEmpty()) return null

    val records = mutableListOf<CommentRecord>()
    var title: String? = null
    var count: Int? = null
    var url: String? = null
    for (section in sections) {
        val items = findAll(section) { it !== section && isCommentItem(it) }.toSet()
        if (items.isEmpty()) continue
        val heading = findFirst(section) { it.tag in HEADINGS }
        val headText = heading?.let { collapse(textOf(it)) } ?: ""
        if (title == null && headText.isNotEmpty() && headText.length < 120) {
            title = headText.replaceFirst(HEAD_ON_TAIL_RE, "")
        }
        val n = HEAD_COUNT_RE.find(headText)?.groupValues?.get(1)
        if (n != null && count == null) count = n.replace(",", "").replace(".", "").toIntOrNull()
        val secId = section.attrs["id"]
        if (url == null && !secId.isNullOrEmpty()) url = "${env.base.replaceFirst(URL_HASH_RE, "")}#$secId"

        forEachEl(section) { el ->
            if (el !in items) return@forEachEl
            var depth = 0
            var p = el.parent
            while (p != null && p !== section) {
                if (p in items) depth++
                p = p.parent
            }
            val a = el.attrs["data-author"]
            val authorEl = if (a != null) null else ownFind(el, items) { d ->
                hasToken(d.attrs["itemprop"], "author") || AUTHOR_SIG.containsMatchIn(d.attrs["class"] ?: "")
            }
            val nameEl = authorEl?.let { ae ->
                findFirst(ae) { d -> d !== ae && (hasToken(d.attrs["class"], "fn") || hasToken(d.attrs["itemprop"], "name")) } ?: ae
            }
            val timeEl = ownFind(el, items) { it.tag == "time" }
            val linkEl = ownFind(el, items) { it.tag == "a" && HASH_ONLY_RE.matches(collapse(textOf(it))) }
            records.add(
                CommentRecord(
                    el = el,
                    depth = depth,
                    author = if (a != null) cleanCommentAuthor(a) else nameEl?.let { cleanCommentAuthor(textOf(it)) },
                    time = timeEl?.let { it.attrs["datetime"]?.trim()?.takeIf { dt -> dt.isNotEmpty() } ?: collapse(textOf(it)).takeIf { dt -> dt.isNotEmpty() } },
                    permalink = linkEl?.let { httpOnly(resolveUrl(it.attrs["href"], env.base)) },
                ),
            )
        }
    }
    // Detach every section (and every comment from its parent) before rendering bodies, so a
    // comment's Markdown never includes its replies.
    for (s in sections) remove(s)
    for (k in records.size - 1 downTo 0) remove(records[k].el)

    val comments = mutableListOf<ReaderComment>()
    for (r in records) {
        if (comments.size >= MAX_COMMENTS) break
        val bodyEl = findFirst(r.el) { d ->
            if (d === r.el) return@findFirst false
            val cls = d.attrs["class"] ?: ""
            BODY_SIG.containsMatchIn(cls) && !CHROME_SIG.containsMatchIn(cls.replaceFirst(BODY_SIG, " "))
        }
        val target = bodyEl ?: r.el
        pruneComment(target)
        val md = blocksOf(target.children, env)
            .filter { !POST_NUM_MD_RE.matches(it) }
            .joinToString("\n\n")
            .trim()
        if (md.isNotEmpty()) {
            comments.add(
                ReaderComment(
                    author = r.author,
                    time = r.time,
                    depth = minOf(r.depth, 8),
                    markdown = md,
                    permalink = r.permalink,
                ),
            )
        }
    }
    if (comments.isEmpty()) return null
    return Discussion(title = title, count = count ?: comments.size, url = url, comments = comments)
}

// ---------------------------------------------------------------------------------------------
// Entry point

private val PDF_MAGIC_RE = Regex("^\\s*%PDF-")

/** Returns null when no article-like content is found (e.g. a JS-only app shell, a video page, a PDF). */
fun extractArticle(html: String, pageUrl: String): Extracted? {
    if (html.isEmpty() || PDF_MAGIC_RE.containsMatchIn(html)) return null
    val doc = parseHtml(html)

    val baseEl = findFirst(doc) { it.tag == "base" && !it.attrs["href"].isNullOrEmpty() }
    val base = (baseEl?.let { resolveUrl(it.attrs["href"], pageUrl) }) ?: pageUrl

    val meta = extractMeta(doc, base)
    val lifted = takeDiscussion(doc, Env(base = base, titles = emptySet(), skippedTitle = true))

    clean(doc)
    val body = findFirst(doc) { it.tag == "body" } ?: doc
    val stats = computeStats(doc)
    val root = chooseRoot(body, stats)

    var plain = collapse(textOf(root))
    if (plain.length < MIN_CHARS) return null

    val titles = HashSet<String>()
    for (t in listOf(meta.title, meta.ogTitle, meta.docTitle)) {
        if (t != null) titles.add(norm(t))
    }
    var markdown = toMarkdown(root, Env(base = base, titles = titles, skippedTitle = false))
    if (markdown.isEmpty()) return null

    // A thread the section detection missed ("37 Comments" heading, then "#1" posts) is split
    // off the Markdown instead.
    var discussion = lifted
    if (discussion == null) {
        val inline = splitInlineThread(markdown)
        if (inline != null) {
            val scaledLen = floor(plain.length * (inline.body.length.toDouble() / markdown.length.toDouble()) + 0.5).toInt()
            plain = plain.substring(0, scaledLen.coerceIn(0, plain.length))
            markdown = inline.body
            discussion = inline.discussion
        }
    }
    val extras = serializeExtras(
        ReaderMeta(byline = meta.byline, siteName = meta.siteName, v = READER_FORMAT),
        discussion,
    )
    markdown = capMarkdown(markdown, MAX_MARKDOWN - (if (extras.isNotEmpty()) extras.length + 2 else 0))
    if (extras.isNotEmpty()) markdown += "\n\n$extras"

    return Extracted(
        markdown = markdown,
        chars = plain.length,
        title = meta.title,
        byline = meta.byline,
        imageUrl = meta.imageUrl,
        siteName = meta.siteName,
    )
}

/**
 * An article body from a feed (`content:encoded`, Atom `content`) as reader Markdown, so
 * full-text feeds keep their tables, quotes, code and lists. Null when it has too little text.
 */
fun feedHtmlToMarkdown(html: String, base: String?): FeedMarkdown? {
    if (html.isEmpty() || html.length < 200) return null
    val doc = parseHtml(html)
    clean(doc)
    val chars = collapse(textOf(doc)).length
    if (chars < MIN_CHARS) return null
    val markdown = capMarkdown(
        toMarkdown(doc, Env(base = base ?: "", titles = emptySet(), skippedTitle = true)),
        MAX_MARKDOWN - 200,
    )
    if (markdown.isEmpty()) return null
    val extras = serializeExtras(ReaderMeta(byline = null, siteName = null, v = READER_FORMAT), null)
    return FeedMarkdown(markdown = "$markdown\n\n$extras", chars = chars)
}
