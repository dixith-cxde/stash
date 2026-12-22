package app.stash.bookmarks.domain.reader

import java.util.Locale

/**
 * The end matter of a reader article, lifted out of its Markdown so the reader can show it as
 * UI instead of loose text: "Continue reading" / "Related" link lists (shown as cards), the
 * "Written by" line (an author chip) and "Tags: a, b" lines (tag chips). Pure: no Android/UI.
 */

/** A related article; `url` is null when the page listed it without a link (shown, not tappable). */
data class RelatedLink(
    val title: String,
    val url: String?,
    val image: String?,
    val host: String?,
    val blurb: String?,
)

data class ArticleTag(
    val label: String,
    val url: String?,
)

data class ArticleAuthor(
    val name: String,
    val url: String?,
    val bio: String?,
)

data class RelatedSection(
    val title: String,
    val links: List<RelatedLink>,
)

data class EndMatter(
    val body: String,
    val related: RelatedSection?,
    val author: ArticleAuthor?,
    val tags: List<ArticleTag>,
)

private const val MAX_RELATED = 12
private const val MAX_TAGS = 20

/** Author and tag lines are looked for only among the last blocks of the body. */
private const val TAIL_BLOCKS = 10

private val RELATED_TITLE = Regex(
    "^(continue reading|keep reading|read (more|next|this next|also)|related( (articles?|posts?|stories|content|reading|links|news|coverage))?|more (from|on|in|about|stories|articles|posts|like this|to read|reading)\\b.{0,40}|you (might|may) (also )?(like|enjoy|be interested in)|recommended( (for you|reading|articles|stories|posts))?|further reading|see also|up next|what to read next|popular( (posts|articles|stories|now))?|trending( (now|stories))?|most (read|popular)|other (posts|articles|stories))$",
    RegexOption.IGNORE_CASE,
)
private val AUTHOR_HEADING = Regex("^(about the (author|writer)|written by|the author|author)$", RegexOption.IGNORE_CASE)
private val TAGS_HEADING = Regex("^(tags?|topics?|categories|filed under|tagged)$", RegexOption.IGNORE_CASE)
private val AUTHOR_LINE = Regex("^(written by|posted by|published by|words by|story by|article by|by|author)\\s*:?\\s+(.+)$", RegexOption.IGNORE_CASE)
private val TAGS_LINE = Regex("^(tags?|tagged(?: with| as| in)?|topics?|filed (?:under|in)|categories|category|posted in|labels?)\\s*:?\\s*(.+)$", RegexOption.IGNORE_CASE)
private val TAG_URL = Regex("/(tags?|topics?|category|categories|labels?|subjects?)/", RegexOption.IGNORE_CASE)

private val IMAGE_LINK = Regex("\\[!\\[([^\\]]*)\\]\\(([^)\\s]+)[^)]*\\)\\]\\(([^)\\s]+)[^)]*\\)")
private val IMAGE = Regex("!\\[([^\\]]*)\\]\\(([^)\\s]+)[^)]*\\)")
private val LINK = Regex("\\[([^\\]]+)\\]\\(([^)\\s]+)[^)]*\\)")

private val FENCE_OPEN_RE = Regex("^\\s*(```+|~~~+)")
private val EMPH_STRIP_RE = Regex("[*_`~]+")
private val MD_LINE_PREFIX_RE = Regex("^\\s*(#{1,6}|>|[-*+]|\\d+\\.)\\s+", RegexOption.MULTILINE)
private val ESCAPED_MD_RE = Regex("""\\([\\|\[\]()*_`#])""")
private val MULTI_WS_RE = Regex("\\s+")

/** Splits Markdown into blocks on blank lines, keeping fenced code blocks whole. */
fun mdBlocks(md: String): List<String> {
    val out = mutableListOf<String>()
    val cur = mutableListOf<String>()
    var fence: String? = null
    for (line in md.split('\n')) {
        val f = FENCE_OPEN_RE.find(line)?.groupValues?.get(1)
        if (fence != null) {
            cur.add(line)
            if (f != null && f[0] == fence[0] && f.length >= fence.length) fence = null
            continue
        }
        if (f != null) fence = f
        if (line.trim().isEmpty() && fence == null) {
            if (cur.isNotEmpty()) out.add(cur.joinToString("\n"))
            cur.clear()
        } else {
            cur.add(line)
        }
    }
    if (cur.isNotEmpty()) out.add(cur.joinToString("\n"))
    return out
}

/** Markdown to plain text: links keep their text, images go, emphasis and code marks go. */
fun plainText(md: String): String =
    md.replace(IMAGE_LINK, "")
        .replace(IMAGE, "")
        .replace(LINK) { it.groupValues[1] }
        .replace(EMPH_STRIP_RE, "")
        .replace(MD_LINE_PREFIX_RE, "")
        .replace(ESCAPED_MD_RE) { it.groupValues[1] }
        .replace(MULTI_WS_RE, " ")
        .trim()

private val HEADING_RE = Regex("^#{1,6}\\s")
private val HEADING_LEVEL_RE = Regex("^(#{1,6})\\s")
private val RULE_RE = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
private val FENCE_START_RE = Regex("^\\s*(```|~~~)")
private val TRAILING_COLON_RE = Regex("[:：]\\s*$")
private val BOLD_LINE_RE = Regex("^(\\*\\*|__)[^*_]+(\\*\\*|__):?$")
private val COLON_END_RE = Regex(":\\s*$")

private fun isHeading(b: String): Boolean = HEADING_RE.containsMatchIn(b)
private fun headingLevel(b: String): Int = HEADING_LEVEL_RE.find(b)?.groupValues?.get(1)?.length ?: 0
private fun isRule(b: String): Boolean = RULE_RE.matches(b)
private fun isFence(b: String): Boolean = FENCE_START_RE.containsMatchIn(b)

/** Heading text of a block that acts as a heading: a real `##` heading or a short bold/colon line. */
private fun headingOf(b: String): String? {
    if ('\n' in b && !isHeading(b)) return null
    val t = plainText(b).replaceFirst(TRAILING_COLON_RE, "").trim()
    if (t.isEmpty() || t.length > 60) return null
    val trimmed = b.trim()
    if (isHeading(b) || BOLD_LINE_RE.matches(trimmed) || COLON_END_RE.containsMatchIn(trimmed)) return t
    return null
}

private val HOST_URL_RE = Regex("^https?://([^/?#:]+)", RegexOption.IGNORE_CASE)
private val WWW_PREFIX_RE = Regex("^www\\.", RegexOption.IGNORE_CASE)

fun hostOfUrl(u: String): String? {
    val m = HOST_URL_RE.find(u) ?: return null
    return m.groupValues[1].replaceFirst(WWW_PREFIX_RE, "").lowercase(Locale.ROOT)
}

private val CLIP_TAIL_RE = Regex("\\s+\\S*$")

private fun clip(s: String, max: Int): String =
    if (s.length <= max) s else "${s.substring(0, max - 1).replaceFirst(CLIP_TAIL_RE, "")}…"

private val HTTP_URL_RE = Regex("^https?://", RegexOption.IGNORE_CASE)
private val BLURB_EDGE_RE = Regex("^[\\s\\-–—:|·•]+|[\\s\\-–—:|·•]+$")

/** One related article from a list item or paragraph: its main link, image and any blurb. */
private fun relatedOf(md: String, pendingImage: String?): RelatedLink? {
    var image: String? = null
    val links = mutableListOf<Pair<String, String>>()
    for (m in IMAGE_LINK.findAll(md)) {
        if (image == null) image = m.groupValues[2]
        links.add(plainText(m.groupValues[1]) to m.groupValues[3])
    }
    val rest = md.replace(IMAGE_LINK, " ")
    for (m in IMAGE.findAll(rest)) {
        if (image == null) image = m.groupValues[2]
    }
    for (m in LINK.findAll(rest.replace(IMAGE, " "))) {
        links.add(plainText(m.groupValues[1]) to m.groupValues[2])
    }
    val web = links.filter { HTTP_URL_RE.containsMatchIn(it.second) }
    var main: Pair<String, String>? = null
    for (l in web) {
        if (main == null || l.first.length > main.first.length) main = l
    }
    if (main == null) return null
    val title = main.first.ifEmpty { hostOfUrl(main.second) ?: main.second }
    val all = plainText(md)
    val stripped = if (title.isNotEmpty()) all.replaceFirst(title, "") else all
    val blurb = stripped.replace(BLURB_EDGE_RE, "").trim()
    return RelatedLink(
        title = clip(title, 140),
        url = main.second,
        image = image ?: pendingImage,
        host = hostOfUrl(main.second),
        blurb = if (blurb.length >= 12) clip(blurb, 160) else null,
    )
}

private val LIST_START_RE = Regex("^\\s*([-*+]|\\d+\\.)\\s")
private val LIST_LINE_START_RE = Regex("^([-*+]|\\d+\\.)\\s")
private val LIST_LINE_PREFIX_RE = Regex("^([-*+]|\\d+\\.)\\s+")

/** Items of a list block (each "- …" / "1. …" with its continuation lines). */
private fun listItems(b: String): List<String>? {
    if (!LIST_START_RE.containsMatchIn(b)) return null
    val items = mutableListOf<String>()
    for (line in b.split('\n')) {
        if (LIST_LINE_START_RE.containsMatchIn(line)) {
            items.add(line.replaceFirst(LIST_LINE_PREFIX_RE, ""))
        } else if (items.isNotEmpty()) {
            items[items.lastIndex] = "${items.last()}\n${line.trim()}"
        }
    }
    return items
}

private val UNWRAP_LEAD_1_RE = Regex("^(\\*\\*|__|\\*|_)([\\s\\S]+?)\\1(?=\\s|:|$)")
private val UNWRAP_LEAD_2_RE = Regex("^(\\*|_)([\\s\\S]+)\\1$")

/** Emphasis around a whole line's opening word: "**Tags:** …", "*Written by …*". */
private fun unwrapLead(b: String): String {
    val s1 = UNWRAP_LEAD_1_RE.replace(b.trim()) { it.groupValues[2] }
    return UNWRAP_LEAD_2_RE.replace(s1) { it.groupValues[2] }
}

/** An author or tags line, which ends a related-links section rather than joining it. */
private fun isByOrTags(b: String): Boolean {
    if ('\n' in b) return false
    val line = unwrapLead(b)
    return TAGS_LINE.containsMatchIn(line) || (AUTHOR_LINE.containsMatchIn(line) && plainText(b).length <= 120) || isTagLinkRow(b)
}

private val IMAGE_ONLY_RE = Regex("^\\s*!\\[[^\\]]*\\]\\([^)]*\\)\\s*$")
private val IMAGE_PARENS_URL_RE = Regex("\\(([^)\\s]+)")

/** Takes a related-links section (a matching heading, then link items) out of `blocks`. */
private fun takeRelated(blocks: MutableList<String>): RelatedSection? {
    for (i in 1 until blocks.size) {
        val title = headingOf(blocks[i]) ?: continue
        if (!RELATED_TITLE.matches(title)) continue
        val links = mutableListOf<RelatedLink>()
        var pending: String? = null
        // Sections whose items are sub-headings ("### [Title](url)" + a category line).
        val sectionLevel = headingLevel(blocks[i])
        var fromHeading = false
        var end = i + 1
        while (end < blocks.size) {
            val b = blocks[end]
            if (isHeading(b) && sectionLevel > 0 && headingLevel(b) > sectionLevel && '\n' !in b) {
                val t = plainText(b)
                val item = relatedOf(b, pending)
                    ?: if (t.isNotEmpty()) RelatedLink(title = clip(t, 140), url = null, image = pending, host = null, blurb = null) else null
                pending = null
                if (item != null) links.add(item)
                fromHeading = item != null
                end++
                continue
            }
            // The short line under a heading item (its section or date) is that item's blurb.
            if (fromHeading && '\n' !in b && plainText(b).length <= 80) {
                val last = links.last()
                if (last.blurb == null) links[links.lastIndex] = last.copy(blurb = plainText(b))
                fromHeading = false
                end++
                continue
            }
            fromHeading = false
            if (isHeading(b) || isFence(b) || b.startsWith('|') || isByOrTags(b)) break
            if (isRule(b)) {
                end++
                continue
            }
            if (IMAGE_ONLY_RE.matches(b)) {
                pending = IMAGE_PARENS_URL_RE.find(b)?.groupValues?.get(1)
                end++
                continue
            }
            val list = listItems(b)
            val parts = list ?: b.split('\n')
            val found = parts.mapNotNull { relatedOf(it, null) }.toMutableList()
            if (found.isEmpty()) {
                // A short line (date, source) under the last card is its blurb; prose ends the section.
                val t = plainText(b)
                if (links.isNotEmpty() && t.length <= 140 && links.last().blurb == null) {
                    val last = links.last()
                    links[links.lastIndex] = last.copy(blurb = t)
                    end++
                    continue
                }
                break
            }
            // Prose with an inline link is article text, not a list of articles.
            if (list == null && plainText(b).length > 2.5 * found.sumOf { it.title.length } + 60) break
            if (pending != null && found[0].image == null) {
                found[0] = found[0].copy(image = pending)
            }
            pending = null
            links.addAll(found)
            end++
        }
        val seen = HashSet<String>()
        val unique = mutableListOf<RelatedLink>()
        for (l in links) {
            val key = l.url ?: l.title
            if (seen.add(key)) {
                unique.add(l)
                if (unique.size >= MAX_RELATED) break
            }
        }
        val nearEnd = i >= blocks.size * 0.6
        if (unique.size >= 2 || (unique.size == 1 && nearEnd)) {
            blocks.subList(i, end).clear()
            return RelatedSection(title = title, links = unique)
        }
    }
    return null
}

private val AUTHOR_LEADING_LINK_RE = Regex("^\\s*\\[([^\\]]+)\\]\\(([^)\\s]+)[^)]*\\)")
private val AUTHOR_SPLIT_RE = Regex("\\s+(?:on|at|in|·|\\||—|–)\\s+|\\s*[|·•—–]\\s*|,\\s*(?=\\d)")
private val TRAILING_PUNCT_RE = Regex("[.,;:]+$")
private val SENTENCE_PUNCT_RE = Regex("[.!?]\\s")
private val UPPER_START_RE = Regex("^\\p{Lu}")

/** "Jane Doe", "[Jane Doe](url)", "Jane Doe on March 3, 2024", "Jane Doe | Staff writer". */
private fun authorFrom(rest: String): ArticleAuthor? {
    val link = AUTHOR_LEADING_LINK_RE.find(rest)
    var name = plainText(if (link != null) link.groupValues[1] else rest)
        .split(AUTHOR_SPLIT_RE)[0]
        .replaceFirst(TRAILING_PUNCT_RE, "")
        .trim()
    if (name.isEmpty() || name.length > 60 || name.split(MULTI_WS_RE).size > 6 || SENTENCE_PUNCT_RE.containsMatchIn(name)) {
        return null
    }
    name = name.removePrefix("@")
    // "By the way, …" is prose: a name starts with a capital letter (or is a link).
    if (link == null && !UPPER_START_RE.containsMatchIn(name)) return null
    val url = link?.groupValues?.get(2)?.takeIf { HTTP_URL_RE.containsMatchIn(it) }
    return ArticleAuthor(name = name, url = url, bio = null)
}

private val TAG_SEP_RE = Regex("\\s*[,;·•|/]\\s*|\\s{2,}")

/** Tag chips from a "Tags: …" remainder or a list / paragraph of tag links. */
private fun tagsFrom(md: String): List<ArticleTag> {
    val links = LINK.findAll(md.replace(IMAGE, " "))
        .map { m ->
            val u = m.groupValues[2]
            ArticleTag(label = plainText(m.groupValues[1]), url = if (HTTP_URL_RE.containsMatchIn(u)) u else null)
        }
        .toList()
    val raw = links.ifEmpty {
        plainText(md).split(TAG_SEP_RE).map { label -> ArticleTag(label = label, url = null) }
    }
    val seen = HashSet<String>()
    val out = mutableListOf<ArticleTag>()
    for (t in raw) {
        val label = t.label.removePrefix("#").trim()
        if (label.isNotEmpty() && label.length <= 40 && seen.add(label.lowercase(Locale.ROOT))) {
            out.add(t.copy(label = label))
            if (out.size >= MAX_TAGS) break
        }
    }
    return out
}

private val TAG_LEFTOVER_RE = Regex("[\\s,;·•|/#-]+")

/** A paragraph that is nothing but 2+ short links into tag/topic pages. */
private fun isTagLinkRow(b: String): Boolean {
    val links = LINK.findAll(b).toList()
    if (links.size < 2) return false
    val leftover = b.replace(LINK, "").replace(TAG_LEFTOVER_RE, "")
    return leftover.isEmpty() && links.all { m ->
        TAG_URL.containsMatchIn(m.groupValues[2]) && plainText(m.groupValues[1]).split(MULTI_WS_RE).size <= 4
    }
}

private val NON_ALNUM_RE = Regex("[^\\p{L}\\p{N}]+")
private val AUTHOR_ECHO_PREFIX_RE = Regex("^(about|by|written by)\\s+", RegexOption.IGNORE_CASE)

private fun sameName(a: String, b: String): Boolean {
    fun norm(s: String) = s.lowercase(Locale.ROOT).replace(NON_ALNUM_RE, " ").trim()
    return norm(a) == norm(b)
}

/**
 * After the author is lifted out, the page often still has their name as a heading ("## Jane
 * Doe"), an avatar, or a short bio paragraph near the end. Drops the name and avatar; a short
 * paragraph that names them becomes the bio.
 */
private fun dropAuthorEchoes(blocks: MutableList<String>, author: ArticleAuthor): ArticleAuthor {
    var updated = author
    val first = author.name.split(MULTI_WS_RE).firstOrNull() ?: author.name
    val start = maxOf(0, blocks.size - TAIL_BLOCKS)
    for (i in blocks.size - 1 downTo start) {
        val b = blocks[i]
        val t = plainText(b)
        if ((isHeading(b) || headingOf(b) != null) && sameName(t.replaceFirst(AUTHOR_ECHO_PREFIX_RE, ""), updated.name)) {
            blocks.removeAt(i)
            // Its avatar and bio usually sit right after it.
            if (i < blocks.size && IMAGE_ONLY_RE.matches(blocks[i])) blocks.removeAt(i)
            if (i < blocks.size) {
                val next = blocks[i]
                val nextPlain = plainText(next)
                if (updated.bio == null && !isHeading(next) && nextPlain.length <= 500 && first in nextPlain) {
                    updated = updated.copy(bio = clip(nextPlain, 400))
                    blocks.removeAt(i)
                }
            }
        }
    }
    return updated
}

private val AUTHOR_SECTION_NAMED_RE = Regex("\\*\\*([^*]+)\\*\\*|\\[([^\\]]+)\\]\\(([^)\\s]+)")

/** Splits the end matter off an article's Markdown body. */
fun splitEndMatter(md: String): EndMatter {
    val blocks = mdBlocks(md).toMutableList()
    val related = takeRelated(blocks)
    var author: ArticleAuthor? = null
    var tags: List<ArticleTag> = emptyList()

    val start = maxOf(1, blocks.size - TAIL_BLOCKS)
    for (i in blocks.size - 1 downTo start) {
        if (i >= blocks.size) continue
        val b = blocks[i]
        if (isFence(b) || b.startsWith('|')) continue
        val heading = headingOf(b)
        if (heading != null && TAGS_HEADING.matches(heading) && i + 1 < blocks.size && tags.isEmpty()) {
            val items = listItems(blocks[i + 1])
            val found = tagsFrom(items?.joinToString(", ") ?: blocks[i + 1])
            if (found.isNotEmpty()) {
                tags = found
                blocks.subList(i, i + 2).clear()
                continue
            }
        }
        if (heading != null && AUTHOR_HEADING.matches(heading) && i + 1 < blocks.size && author == null) {
            val next = blocks[i + 1]
            val named = AUTHOR_SECTION_NAMED_RE.find(next)
            val plain = plainText(next)
            val name = if (named != null) {
                plainText(named.groups[1]?.value ?: named.groups[2]?.value ?: "")
            } else if (plain.length <= 60) {
                plain
            } else {
                null
            }
            if (!name.isNullOrEmpty()) {
                val url = named?.groups?.get(3)?.value?.takeIf { HTTP_URL_RE.containsMatchIn(it) }
                author = ArticleAuthor(
                    name = name,
                    url = url,
                    bio = if (plain.length > name.length + 20) clip(plain, 400) else null,
                )
                blocks.subList(i, i + 2).clear()
                continue
            }
        }
        if ("\n\n" in b) continue
        val line = unwrapLead(b)
        val tagLine = TAGS_LINE.matchEntire(line)
        if (tagLine != null && tags.isEmpty()) {
            val found = tagsFrom(tagLine.groupValues[2])
            if (found.isNotEmpty()) {
                tags = found
                blocks.removeAt(i)
                continue
            }
        }
        if (tags.isEmpty() && isTagLinkRow(b)) {
            tags = tagsFrom(b)
            blocks.removeAt(i)
            continue
        }
        val authorLine = AUTHOR_LINE.matchEntire(line)
        if (authorLine != null && author == null && plainText(b).length <= 120) {
            val found = authorFrom(authorLine.groupValues[2])
            if (found != null) {
                author = found
                blocks.removeAt(i)
            }
        }
    }

    if (author != null) author = dropAuthorEchoes(blocks, author)
    while (blocks.isNotEmpty() && isRule(blocks.last())) blocks.removeAt(blocks.lastIndex)
    return EndMatter(body = blocks.joinToString("\n\n"), related = related, author = author, tags = tags)
}
