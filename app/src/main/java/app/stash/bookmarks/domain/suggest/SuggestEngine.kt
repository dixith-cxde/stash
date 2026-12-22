package app.stash.bookmarks.domain.suggest

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

data class TagStat(val id: String, val name: String, val count: Int)

data class SuggestInput(
    val title: String? = null,
    val description: String? = null,
    val url: String? = null,
    val content: String? = null,
)

object SuggestEngine {
    /** Query params that identify a click, not a page. */
    private val TRACKING = Regex(
        """^(utm_\w+|fbclid|gclid|dclid|gbraid|wbraid|msclkid|mc_cid|mc_eid|igshid|igsh|si|ref|ref_src|ref_url|source|spm|share|feature|_hs\w+|vero_\w+|oly_\w+|rb_clickid|s_cid|cmpid|smid|guccounter)$""",
        RegexOption.IGNORE_CASE,
    )

    private val STOP = setOf(
        "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "has", "have", "how",
        "i", "in", "into", "is", "it", "its", "of", "on", "or", "that", "the", "this", "to",
        "was", "what", "when", "where", "who", "why", "will", "with", "you", "your", "vs",
        "via", "new",
    )

    private val TOKEN_SPLIT_RE = Regex("""[^\p{L}\p{N}]+""")
    private val TRAILING_SLASH_RE = Regex("""/+$""")
    private val HOST_PREFIX_RE = Regex("""^(www|m|mobile)\.""")

    /**
     * Normalises a URL so trivially different shares of the same page compare equal:
     * https, no "www."/"m.", no fragment or tracking params, sorted query, no trailing slash,
     * youtu.be and shorts links folded into youtube.com/watch.
     */
    fun canonicalUrl(raw: String): String {
        val trimmed = raw.trim()
        val u = try {
            URI(trimmed)
        } catch (_: Exception) {
            return trimmed
        }
        val scheme = u.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return trimmed
        var host = (u.host ?: return trimmed).lowercase().replaceFirst(HOST_PREFIX_RE, "")
        var path = u.rawPath ?: ""

        val pairs = ArrayList<Pair<String, String>>()
        val q = u.rawQuery
        if (!q.isNullOrEmpty()) {
            for (part in q.split('&')) {
                if (part.isEmpty()) continue
                val idx = part.indexOf('=')
                val k = decode(if (idx >= 0) part.substring(0, idx) else part)
                val v = if (idx >= 0) decode(part.substring(idx + 1)) else ""
                pairs.add(k to v)
            }
        }

        fun setParam(key: String, value: String) {
            pairs.removeAll { it.first == key }
            pairs.add(key to value)
        }

        if (host == "youtu.be") {
            setParam("v", path.removePrefix("/"))
            host = "youtube.com"
            path = "/watch"
        } else if (host == "youtube.com" && path.startsWith("/shorts/")) {
            val seg = path.split('/').getOrNull(2) ?: ""
            setParam("v", seg)
            path = "/watch"
        }

        val kept = pairs
            .filter { (k, _) -> !TRACKING.matches(k) }
            .sortedWith(compareBy { it.first })
        if (path.length > 1) path = path.replace(TRAILING_SLASH_RE, "")
        val query = if (kept.isNotEmpty()) {
            "?" + kept.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }
        } else {
            ""
        }
        val cleanPath = if (path == "/") "" else path
        return "https://$host$cleanPath$query"
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** Lowercase word tokens with a light plural fold ("designs" -> "design"). */
    fun tokens(text: String): List<String> =
        text.lowercase()
            .split(TOKEN_SPLIT_RE)
            .filter { it.length > 1 && it !in STOP }
            .map { if (it.length > 4 && it.endsWith("s") && !it.endsWith("ss")) it.dropLast(1) else it }

    /**
     * Ranks existing tags for an item. A tag scores when all of its words appear in the item's
     * text (title counts double) and when it was used on other items from the same site.
     */
    fun suggestTags(
        input: SuggestInput,
        tags: List<TagStat>,
        siteTagCounts: Map<String, Int> = emptyMap(),
        exclude: Collection<String> = emptyList(),
        limit: Int = 5,
    ): List<TagStat> {
        val title = tokens(input.title ?: "").toHashSet()
        val restText = listOfNotNull(
            input.description,
            input.content?.take(4000),
            input.url,
        ).filter { it.isNotEmpty() }.joinToString(" ")
        val rest = tokens(restText).toHashSet()
        val skip = if (exclude is Set<String>) exclude else exclude.toHashSet()

        data class Scored(val tag: TagStat, val score: Double)

        return tags.asSequence()
            .filter { it.id !in skip }
            .map { tag ->
                val words = tokens(tag.name.replace('-', ' '))
                var score = 0.0
                if (words.isNotEmpty() && words.all { it in title }) {
                    score += 3.0
                } else if (words.isNotEmpty() && words.all { it in title || it in rest }) {
                    score += 1.5
                }
                val site = siteTagCounts[tag.id] ?: 0
                if (site > 0) score += 1.0 + minOf(site, 5) * 0.5
                // Gentle prior towards tags you actually use.
                if (score > 0.0) score += minOf(tag.count, 20) / 100.0
                Scored(tag, score)
            }
            .filter { it.score > 0.0 }
            .sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.tag.name })
            .take(limit)
            .map { it.tag }
            .toList()
    }

    /** The folder you most often file this site into, if it is a clear habit (>=2 items, >=50%). */
    fun suggestFolder(siteFolderCounts: Map<String, Int>): String? {
        var best: String? = null
        var bestN = 0
        var total = 0
        for ((id, n) in siteFolderCounts) {
            total += n
            if (n > bestN) {
                best = id
                bestN = n
            }
        }
        return if (best != null && bestN >= 2 && bestN.toDouble() / total >= 0.5) best else null
    }
}
