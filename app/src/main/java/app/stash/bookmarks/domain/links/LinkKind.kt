package app.stash.bookmarks.domain.links

import app.stash.bookmarks.domain.preview.ParseMeta
import java.net.URI
import java.net.URLDecoder

sealed interface LinkKind {
    val kind: String

    data class App(val store: String, val appId: String? = null) : LinkKind {
        override val kind: String = "app"
    }

    data class Repo(val forge: String, val owner: String, val name: String) : LinkKind {
        override val kind: String = "repo"
    }

    data class Package(val registry: String, val name: String) : LinkKind {
        override val kind: String = "package"
    }

    data class Docs(val site: String) : LinkKind {
        override val kind: String = "docs"
    }

    data object Video : LinkKind {
        override val kind: String = "video"
    }

    data object Link : LinkKind {
        override val kind: String = "link"
    }
}

object LinkKindDetector {
    /** First path segments on github.com that are site pages, not users or orgs. */
    private val GITHUB_RESERVED = setOf(
        "about", "apps", "collections", "contact", "customer-stories", "enterprise", "events", "explore",
        "features", "issues", "login", "marketplace", "new", "notifications", "orgs", "organizations",
        "pricing", "pulls", "readme", "search", "security", "settings", "site", "sponsors", "team",
        "topics", "trending", "join", "signup", "codespaces", "resources", "solutions",
    )

    private val GITLAB_RESERVED = setOf("explore", "help", "users", "dashboard", "groups", "projects", "search", "admin", "-")

    /** Path prefixes that mean documentation on any site (nextjs.org/docs, react.dev/reference). */
    private val DOCS_PATH = setOf("docs", "doc", "documentation", "reference", "manual", "api-reference", "apidocs", "handbook")

    /** Hosts that are documentation as a whole. */
    private val DOCS_HOSTS = mapOf(
        "developer.mozilla.org" to "MDN",
        "learn.microsoft.com" to "Microsoft Learn",
        "docs.rs" to "docs.rs",
        "devdocs.io" to "DevDocs",
        "docs.python.org" to "Python",
        "kotlinlang.org" to "Kotlin",
        "reactnative.dev" to "React Native",
    )

    private val RTD_RE = Regex("""^([^.]+)\.readthedocs\.(io|org)$""")
    private val DOCS_PREFIX_RE = Regex("""^(docs|developer|developers|devdocs|api-docs|reference)\.""")
    private val APPLE_ID_RE = Regex("""^id\d+$""")
    private val GIT_SUFFIX_RE = Regex("""\.git$""")

    private fun parse(url: String): URI? {
        return try {
            val u = URI(url.trim())
            val scheme = u.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") u else null
        } catch (_: Exception) {
            null
        }
    }

    private fun decode(s: String): String {
        return try {
            URLDecoder.decode(s, "UTF-8")
        } catch (_: Exception) {
            s
        }
    }

    private fun segs(u: URI): List<String> =
        (u.rawPath ?: "").split('/').filter { it.isNotEmpty() }.map(::decode)

    private fun queryParam(u: URI, key: String): String? {
        val q = u.rawQuery ?: return null
        for (pair in q.split('&')) {
            val idx = pair.indexOf('=')
            val k = if (idx >= 0) decode(pair.substring(0, idx)) else decode(pair)
            if (k == key) return if (idx >= 0) decode(pair.substring(idx + 1)) else ""
        }
        return null
    }

    fun linkKind(url: String?): LinkKind {
        if (url.isNullOrEmpty()) return LinkKind.Link
        val u = parse(url) ?: return LinkKind.Link
        val rawHost = u.host?.lowercase() ?: return LinkKind.Link
        val host = when {
            rawHost.startsWith("www.") -> rawHost.removePrefix("www.")
            rawHost.startsWith("m.") -> rawHost.removePrefix("m.")
            else -> rawHost
        }
        val p = segs(u)

        if (ParseMeta.youtubeId(url) != null) return LinkKind.Video

        // --- App stores
        if (host == "play.google.com" && p.getOrNull(0) == "store" && p.getOrNull(1) == "apps") {
            return LinkKind.App(store = "Play Store", appId = queryParam(u, "id"))
        }
        if ((host == "apps.apple.com" || host == "itunes.apple.com") && p.contains("app")) {
            val id = p.firstOrNull { APPLE_ID_RE.matches(it) }
            return LinkKind.App(store = "App Store", appId = id)
        }
        if (host == "f-droid.org") {
            val i = p.indexOf("packages")
            if (i >= 0 && i + 1 < p.size) return LinkKind.App(store = "F-Droid", appId = p[i + 1])
        }
        if (host == "apps.microsoft.com" && p.contains("detail")) {
            return LinkKind.App(store = "Microsoft Store")
        }

        // --- Code forges
        if (host == "github.com" && p.size >= 2 && p[0].lowercase() !in GITHUB_RESERVED) {
            return LinkKind.Repo(forge = "GitHub", owner = p[0], name = p[1].replace(GIT_SUFFIX_RE, ""))
        }
        if (host == "gitlab.com" && p.size >= 2 && p[0] !in GITLAB_RESERVED) {
            val dash = p.indexOf("-")
            val path = if (dash >= 0) p.subList(0, dash) else p
            if (path.size >= 2) {
                return LinkKind.Repo(
                    forge = "GitLab",
                    owner = path.subList(0, path.size - 1).joinToString("/"),
                    name = path.last().replace(GIT_SUFFIX_RE, ""),
                )
            }
        }
        if (host == "codeberg.org" && p.size >= 2 && p[0] !in setOf("explore", "user", "repo", "org")) {
            return LinkKind.Repo(forge = "Codeberg", owner = p[0], name = p[1].replace(GIT_SUFFIX_RE, ""))
        }
        if (host == "bitbucket.org" && p.size >= 2) {
            return LinkKind.Repo(forge = "Bitbucket", owner = p[0], name = p[1].replace(GIT_SUFFIX_RE, ""))
        }
        if (host == "git.sr.ht" && p.size >= 2 && p[0].startsWith("~")) {
            return LinkKind.Repo(forge = "SourceHut", owner = p[0].substring(1), name = p[1])
        }

        // --- Package registries
        if (host == "npmjs.com" && p.getOrNull(0) == "package" && p.size >= 2) {
            val pkg = if (p[1].startsWith("@") && p.size >= 3) "${p[1]}/${p[2]}" else p[1]
            return LinkKind.Package(registry = "npm", name = pkg)
        }
        if (host == "pypi.org" && p.getOrNull(0) == "project" && p.size >= 2) {
            return LinkKind.Package(registry = "PyPI", name = p[1])
        }
        if (host == "crates.io" && p.getOrNull(0) == "crates" && p.size >= 2) {
            return LinkKind.Package(registry = "crates.io", name = p[1])
        }
        if (host == "pub.dev" && p.getOrNull(0) == "packages" && p.size >= 2) {
            return LinkKind.Package(registry = "pub.dev", name = p[1])
        }
        if (host == "pkg.go.dev" && p.isNotEmpty()) {
            return LinkKind.Package(registry = "Go", name = p.joinToString("/"))
        }

        // --- Documentation
        DOCS_HOSTS[host]?.let { return LinkKind.Docs(site = it) }
        RTD_RE.matchEntire(host)?.let { return LinkKind.Docs(site = it.groupValues[1]) }
        if (DOCS_PREFIX_RE.containsMatchIn(host)) {
            return LinkKind.Docs(site = host.replaceFirst(DOCS_PREFIX_RE, ""))
        }
        if (p.isNotEmpty() && p[0].lowercase() in DOCS_PATH) {
            return LinkKind.Docs(site = host)
        }

        return LinkKind.Link
    }

    /** "App · Play Store", "Repo · owner/name", "Docs · MDN"; null for videos and plain links. */
    fun linkKindLabel(k: LinkKind): String? = when (k) {
        is LinkKind.App -> "App · ${k.store}"
        is LinkKind.Repo -> "Repo · ${k.owner}/${k.name}"
        is LinkKind.Package -> "Package · ${k.name}"
        is LinkKind.Docs -> "Docs · ${k.site}"
        LinkKind.Video, LinkKind.Link -> null
    }
}
