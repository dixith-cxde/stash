package app.stash.bookmarks.domain.format

data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"
}

data class NextVersionResult(
    val version: String,
    val code: Int,
    val skip: Boolean,
)

object ReleaseVersion {
    private val SEMVER = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""")
    private val SKIP_RE = Regex("""\[skip release]""", RegexOption.IGNORE_CASE)
    private val MAJOR_RE = Regex("""\[major]""", RegexOption.IGNORE_CASE)

    /** "v1.2.3" / "1.2.3" -> SemVer(1, 2, 3), or null. */
    fun parse(v: String?): SemVer? {
        val m = SEMVER.matchEntire((v ?: "").trim()) ?: return null
        return SemVer(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }

    fun compare(a: SemVer, b: SemVer): Int = a.compareTo(b)

    /** The newest `vX.Y.Z` tag among `tags`, or null. */
    fun latestTag(tags: List<String>): String? {
        var bestTag: String? = null
        var bestVer: SemVer? = null
        for (t in tags) {
            val trimmed = t.trim()
            val v = parse(trimmed)
            if (v != null && trimmed.startsWith("v") && (bestVer == null || v > bestVer)) {
                bestTag = trimmed
                bestVer = v
            }
        }
        return bestTag
    }

    fun versionCode(v: SemVer): Int =
        v.major * 1_000_000 + v.minor * 1_000 + v.patch

    fun nextVersion(
        latest: String?,
        appVersion: String,
        messages: List<String> = emptyList(),
        bump: String = "minor",
    ): NextVersionResult {
        val text = messages.joinToString("\n")
        val skip = SKIP_RE.containsMatchIn(text)
        val app = parse(appVersion)
        val last = parse(latest)
        val next = when {
            last == null -> app ?: SemVer(1, 0, 0)
            app != null && app > last -> app
            bump == "major" || MAJOR_RE.containsMatchIn(text) -> SemVer(last.major + 1, 0, 0)
            else -> SemVer(last.major, last.minor + 1, 0)
        }
        return NextVersionResult(
            version = next.toString(),
            code = versionCode(next),
            skip = skip,
        )
    }
}
