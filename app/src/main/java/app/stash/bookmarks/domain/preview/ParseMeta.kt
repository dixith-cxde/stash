package app.stash.bookmarks.domain.preview

import java.net.URI
import java.net.URL

data class PageMeta(
    val title: String? = null,
    val description: String? = null,
    val image: String? = null,
    val siteName: String? = null,
    val favicon: String? = null,
    /** Canonical/OG url, if the page declares one. */
    val url: String? = null,
)

object ParseMeta {
    private val ENTITIES = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "#39" to "'",
    )

    private val HEX_ENTITY_RE = Regex("""&#x([0-9a-f]+);""", RegexOption.IGNORE_CASE)
    private val DEC_ENTITY_RE = Regex("""&#(\d+);""")
    private val NAMED_ENTITY_RE = Regex("""&([a-z0-9#]+);""", RegexOption.IGNORE_CASE)
    private val ATTR_RE = Regex("""([a-zA-Z_:.-]+)\s*=\s*("([^"]*)"|'([^']*)'|([^\s"'>]+))""")
    private val META_TAG_RE = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val LINK_TAG_RE = Regex("""<link\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val TITLE_TAG_RE = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
    private val ICON_REL_RE = Regex("""\b(apple-touch-icon|icon)\b""")
    private val WS_RE = Regex("""\s+""")
    private val YOUTUBE_PATH_RE = Regex("""^/(shorts|embed|live)/([^/?#]+)""")

    fun decodeEntities(s: String): String {
        var out = HEX_ENTITY_RE.replace(s) { m ->
            val cp = m.groupValues[1].toIntOrNull(16)
            if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
        }
        out = DEC_ENTITY_RE.replace(out) { m ->
            val cp = m.groupValues[1].toIntOrNull(10)
            if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
        }
        out = NAMED_ENTITY_RE.replace(out) { m ->
            ENTITIES[m.groupValues[1].lowercase()] ?: m.value
        }
        return out
    }

    private fun attrs(tag: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (m in ATTR_RE.findAll(tag)) {
            val raw = when {
                m.groups[3] != null -> m.groupValues[3]
                m.groups[4] != null -> m.groupValues[4]
                else -> m.groupValues[5]
            }
            out[m.groupValues[1].lowercase()] = decodeEntities(raw)
        }
        return out
    }

    private fun resolve(href: String?, base: String): String? {
        if (href.isNullOrEmpty()) return null
        return try {
            URL(URL(base), href).toString()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts OpenGraph / Twitter / standard metadata from an HTML document.
     * Only looks at <head>-ish markup, so it's cheap even on large pages.
     */
    fun parseMeta(html: String, baseUrl: String): PageMeta {
        val head = if (html.length > 300_000) html.substring(0, 300_000) else html
        val meta = LinkedHashMap<String, String>()
        for (m in META_TAG_RE.findAll(head)) {
            val a = attrs(m.value)
            val key = (a["property"] ?: a["name"] ?: a["itemprop"])?.lowercase()
            val content = a["content"]
            if (!key.isNullOrEmpty() && !content.isNullOrEmpty() && !meta.containsKey(key)) {
                meta[key] = content.trim()
            }
        }

        var favicon: String? = null
        var canonical: String? = null
        for (m in LINK_TAG_RE.findAll(head)) {
            val a = attrs(m.value)
            val rel = a["rel"]?.lowercase() ?: ""
            if (favicon == null && ICON_REL_RE.containsMatchIn(rel)) favicon = a["href"]
            if (canonical == null && rel == "canonical") canonical = a["href"]
        }

        val titleTag = TITLE_TAG_RE.find(head)?.groupValues?.get(1)
        val rawTitle = meta["og:title"] ?: meta["twitter:title"] ?: titleTag?.trim()?.let { decodeEntities(it) }
        val rawDesc = meta["og:description"] ?: meta["twitter:description"] ?: meta["description"]
        val image = meta["og:image:secure_url"] ?: meta["og:image"] ?: meta["twitter:image"] ?: meta["twitter:image:src"]

        return PageMeta(
            title = rawTitle?.replace(WS_RE, " ")?.ifEmpty { null },
            description = rawDesc?.replace(WS_RE, " ")?.ifEmpty { null },
            image = resolve(image, baseUrl),
            siteName = meta["og:site_name"] ?: meta["application-name"],
            favicon = resolve(favicon ?: "/favicon.ico", baseUrl),
            url = resolve(meta["og:url"] ?: canonical, baseUrl),
        )
    }

    fun youtubeId(url: String): String? {
        return try {
            val u = URI(url)
            val rawHost = u.host?.lowercase() ?: return null
            val host = when {
                rawHost.startsWith("www.") -> rawHost.removePrefix("www.")
                rawHost.startsWith("m.") -> rawHost.removePrefix("m.")
                else -> rawHost
            }
            val path = u.rawPath ?: ""
            if (host == "youtu.be") {
                val seg = path.removePrefix("/").substringBefore('/')
                return seg.ifEmpty { null }
            }
            if (host == "youtube.com" || host == "music.youtube.com") {
                if (path == "/watch") {
                    val q = u.rawQuery ?: return null
                    for (pair in q.split('&')) {
                        val idx = pair.indexOf('=')
                        val k = if (idx >= 0) pair.substring(0, idx) else pair
                        if (k == "v") {
                            return if (idx >= 0) java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8") else ""
                        }
                    }
                    return null
                }
                val m = YOUTUBE_PATH_RE.find(path)
                if (m != null) return m.groupValues[2]
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
