package app.stash.bookmarks.data.repo

import java.net.URI
import java.net.URLDecoder
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/**
 * Pure local smart-search helpers (synonyms, stemming, FTS5 expansion, Damerau-Levenshtein typo
 * correction, BM25 + field-weighted re-ranking) and URL canonicalization used by [StashRepository].
 *
 * Mirrors `src/features/search/synonyms.ts`, `src/features/search/smart.ts`, and
 * `src/features/suggest/suggest.ts#canonicalUrl` 1:1 so `data/` has zero circular dependencies
 * on `domain/`.
 */
internal object SmartSearchHelper {
    enum class MatchKind(val weight: Double) {
        LITERAL(1.0),
        STEM(0.7),
        SYNONYM(0.45),
    }

    enum class Field(val weight: Double) {
        TITLE(3.0),
        TAG(3.0),
        FOLDER(2.5),
        SITE(2.0),
        BODY(1.0),
    }

    data class Variant(val form: String, val kind: MatchKind, val prefix: Boolean)

    data class QueryTerm(
        val raw: String,
        val word: String,
        val corrected: Boolean,
        val variants: List<Variant>,
    )

    data class VocabWord(val term: String, val freq: Int)

    data class SearchDoc(
        val id: String,
        val bm25: Double?,
        val allTerms: Boolean = false,
        val title: String,
        val body: String,
        val site: String?,
        val url: String?,
        val tags: List<String>,
        val folder: String?,
        val favorite: Boolean,
        val unread: Boolean,
        val createdAt: Long,
    )

    data class RankedDoc(val id: String, val score: Double, val why: String?)

    private data class Hit(
        val score: Double,
        val field: Field,
        val kind: MatchKind,
        val form: String,
        val label: String,
    )

    private data class PreparedField(val field: Field, val label: String, val tokens: List<String>)

    private const val TYPO_FACTOR = 0.4
    private const val MAX_TERMS = 8
    private const val MAX_SYNONYMS = 6
    private const val DAY_MS = 86_400_000.0

    private val STOPWORDS = setOf(
        "a", "an", "and", "the", "of", "for", "to", "in", "on", "at", "by", "with", "from", "or", "is", "it", "my", "about",
    )

    private val COMBINING_MARKS_RE = Regex("""\p{M}+""")
    private val NON_ALNUM_RE = Regex("""[^\p{L}\p{N}]+""")
    private val DIGITS_RE = Regex("""^\d+$""")
    private val DOUBLE_CONSONANT_RE = Regex("""([^aeiouslz])\1$""")
    private val CONS_Y_RE = Regex("""[^aeiou]y$""")
    private val ES_END_RE = Regex("""(ss|sh|ch|x|z)es$""")
    private val PLY_ILY_RE = Regex("""(ply|ily)$""")
    private val SS_US_IS_RE = Regex("""(ss|us|is)$""")
    private val HOST_EXTRACT_RE = Regex("""^[a-z][\w+.-]*://(?:[^@/]*@)?([^/:?#]+)""", RegexOption.IGNORE_CASE)

    private val SYNONYM_GROUPS: List<List<String>> = listOf(
        // Content kinds
        listOf("pdf", "paper", "document", "doc", "ebook"),
        listOf("video", "youtube", "clip", "film", "movie", "vlog"),
        listOf("article", "post", "blog", "story", "essay", "writeup"),
        listOf("note", "memo", "jot", "notes"),
        listOf("photo", "image", "picture", "pic", "screenshot"),
        listOf("podcast", "episode", "audio", "show"),
        listOf("book", "novel", "ebook", "reading"),
        listOf("link", "url", "website", "site", "page", "webpage"),
        listOf("highlight", "quote", "excerpt", "snippet"),
        listOf("thread", "tweet", "toot", "post"),
        listOf("newsletter", "digest", "email"),
        listOf("slides", "deck", "presentation", "talk", "keynote"),
        listOf("course", "class", "lesson", "lecture", "tutorial"),
        listOf("guide", "howto", "tutorial", "walkthrough", "manual"),
        listOf("docs", "documentation", "reference", "manual", "api"),
        listOf("review", "critique", "opinion"),
        listOf("interview", "conversation", "qa"),
        listOf("research", "study", "paper", "thesis", "journal"),
        listOf("news", "headline", "report"),
        listOf("list", "checklist", "todo", "tasks"),
        listOf("template", "boilerplate", "starter"),
        listOf("tool", "app", "utility", "software"),
        listOf("library", "package", "module", "framework"),
        listOf("repo", "repository", "github", "source"),
        listOf("map", "location", "place", "directions"),
        listOf("chart", "graph", "plot", "diagram", "visualization"),

        // Food & home
        listOf("recipe", "cooking", "food", "dish", "meal", "cook"),
        listOf("baking", "bread", "cake", "pastry", "dessert"),
        listOf("restaurant", "cafe", "eatery", "dining", "bistro"),
        listOf("coffee", "espresso", "latte", "brew"),
        listOf("drink", "cocktail", "beverage", "wine", "beer"),
        listOf("vegan", "vegetarian", "plantbased"),
        listOf("home", "house", "apartment", "interior"),
        listOf("garden", "gardening", "plants", "plant"),
        listOf("diy", "craft", "handmade", "project"),
        listOf("clean", "cleaning", "tidy", "declutter"),

        // Tech
        listOf("code", "programming", "dev", "coding", "software", "developer"),
        listOf("javascript", "js", "typescript", "ts", "node"),
        listOf("react", "reactnative", "expo", "jsx"),
        listOf("python", "py", "django", "pandas"),
        listOf("android", "kotlin", "compose", "jetpack"),
        listOf("ios", "swift", "swiftui", "iphone"),
        listOf("css", "style", "stylesheet", "tailwind"),
        listOf("database", "db", "sql", "sqlite", "postgres"),
        listOf("api", "endpoint", "rest", "graphql"),
        listOf("bug", "error", "issue", "crash", "fix"),
        listOf("test", "testing", "jest", "spec", "qa"),
        listOf("deploy", "deployment", "release", "ship", "hosting"),
        listOf("server", "backend", "infra", "infrastructure"),
        listOf("frontend", "web", "browser", "html"),
        listOf("ai", "ml", "llm", "gpt", "neural"),
        listOf("security", "privacy", "encryption", "auth"),
        listOf("performance", "speed", "fast", "optimization", "perf"),
        listOf("linux", "unix", "terminal", "shell", "cli", "bash"),
        listOf("git", "github", "gitlab", "commit", "branch"),
        listOf("algorithm", "algorithms", "datastructures", "leetcode"),
        listOf("game", "gaming", "videogame", "games"),
        listOf("hardware", "gadget", "device", "electronics"),
        listOf("phone", "mobile", "smartphone", "android", "iphone"),
        listOf("laptop", "computer", "pc", "mac", "desktop"),

        // Design & creative
        listOf("design", "ui", "ux", "interface", "layout"),
        listOf("font", "typeface", "typography", "type"),
        listOf("color", "colour", "palette", "colors"),
        listOf("icon", "icons", "glyph", "symbol"),
        listOf("animation", "motion", "transition", "animate"),
        listOf("logo", "brand", "branding", "identity"),
        listOf("illustration", "drawing", "art", "sketch"),
        listOf("photography", "camera", "lens", "photo"),
        listOf("music", "song", "album", "playlist", "track"),
        listOf("inspiration", "ideas", "moodboard", "inspo"),
        listOf("writing", "writer", "author", "prose"),

        // Work & money
        listOf("work", "job", "career", "office"),
        listOf("job", "hiring", "resume", "cv", "interview"),
        listOf("meeting", "call", "agenda", "standup"),
        listOf("productivity", "workflow", "efficiency", "focus"),
        listOf("startup", "company", "business", "founder"),
        listOf("marketing", "seo", "ads", "growth"),
        listOf("money", "finance", "budget", "savings", "investing"),
        listOf("invest", "investing", "stocks", "portfolio"),
        listOf("tax", "taxes", "invoice", "receipt"),
        listOf("shopping", "buy", "purchase", "store", "shop", "deal"),
        listOf("gift", "present", "wishlist"),
        listOf("price", "cost", "cheap", "deal"),
        listOf("plan", "planning", "roadmap", "strategy"),
        listOf("idea", "ideas", "brainstorm", "concept"),

        // Life
        listOf("travel", "trip", "vacation", "holiday", "journey"),
        listOf("flight", "airline", "airport", "plane"),
        listOf("hotel", "stay", "airbnb", "hostel", "lodging"),
        listOf("health", "medical", "doctor", "wellness"),
        listOf("fitness", "workout", "exercise", "gym", "training"),
        listOf("run", "running", "jog", "marathon"),
        listOf("yoga", "meditation", "mindfulness", "breathing"),
        listOf("sleep", "rest", "insomnia", "nap"),
        listOf("diet", "nutrition", "calories", "protein"),
        listOf("mental", "anxiety", "stress", "therapy"),
        listOf("kids", "children", "parenting", "family", "baby"),
        listOf("pet", "dog", "cat", "puppy", "kitten"),
        listOf("car", "auto", "vehicle", "driving"),
        listOf("bike", "bicycle", "cycling"),
        listOf("learn", "learning", "education", "study", "school"),
        listOf("language", "vocabulary", "grammar", "translate"),
        listOf("history", "historical", "past", "archive"),
        listOf("science", "physics", "chemistry", "biology"),
        listOf("space", "astronomy", "nasa", "planet", "rocket"),
        listOf("climate", "environment", "sustainability", "green"),
        listOf("politics", "election", "government", "policy"),
        listOf("sport", "sports", "football", "soccer", "cricket", "basketball"),
        listOf("event", "conference", "meetup", "festival"),
        listOf("weather", "forecast", "rain", "temperature"),
        listOf("event", "calendar", "schedule", "date"),
        listOf("friend", "friends", "social", "community"),
        listOf("how", "howto", "guide", "tips"),
        listOf("tips", "tricks", "hacks", "advice"),
        listOf("free", "opensource", "oss", "gratis"),
        listOf("funny", "humor", "meme", "joke"),
    )

    private val SYNONYMS: Map<String, List<String>> = run {
        val map = LinkedHashMap<String, LinkedHashSet<String>>()
        for (group in SYNONYM_GROUPS) {
            for (word in group) {
                val set = map.getOrPut(word) { LinkedHashSet() }
                for (other in group) {
                    if (other != word) set.add(other)
                }
            }
        }
        map.mapValues { it.value.toList() }
    }

    fun normalizeWord(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS_RE, "")
            .lowercase()

    fun words(text: String): List<String> =
        normalizeWord(text).split(NON_ALNUM_RE).filter { it.isNotEmpty() }

    fun tokenize(input: String): List<String> {
        val all = words(input).distinct()
        val kept = all.filter { it !in STOPWORDS }
        return (if (kept.isNotEmpty()) kept else all).take(MAX_TERMS)
    }

    fun stem(word: String): String {
        if (word.length <= 3 || word.any { it.isDigit() }) return word
        var s = word
        var undouble = false
        if (s.endsWith("ies") && s.length > 4) return "${s.dropLast(3)}y"
        when {
            s.endsWith("ing") && s.length >= 6 -> {
                s = s.dropLast(3)
                undouble = true
            }
            s.endsWith("ly") && s.length >= 6 && !PLY_ILY_RE.containsMatchIn(s) -> {
                s = s.dropLast(2)
            }
            s.endsWith("ed") && s.length >= 5 && !s.endsWith("eed") -> {
                s = s.dropLast(2)
                undouble = true
            }
            ES_END_RE.containsMatchIn(s) -> s = s.dropLast(2)
            s.endsWith("s") && !SS_US_IS_RE.containsMatchIn(s) -> s = s.dropLast(1)
        }
        if (undouble && DOUBLE_CONSONANT_RE.containsMatchIn(s)) s = s.dropLast(1)
        return if (s.length >= 3) s else word
    }

    fun expandTerm(word: String): List<Variant> {
        val out = mutableListOf(Variant(word, MatchKind.LITERAL, word.length >= 2))
        val seen = hashSetOf(word)
        fun add(form: String, kind: MatchKind, prefix: Boolean) {
            if (form.isEmpty() || !seen.add(form)) return
            out.add(Variant(form, kind, prefix))
        }

        val s = stem(word)
        add(s, MatchKind.STEM, true)
        if (CONS_Y_RE.containsMatchIn(s) && s.length > 3) {
            add("${s.dropLast(1)}ies", MatchKind.STEM, false)
        }

        val syn = (SYNONYMS[word].orEmpty() + SYNONYMS[s].orEmpty())
        var n = 0
        for (form in syn) {
            if (n >= MAX_SYNONYMS) break
            if (form in seen) continue
            add(form, MatchKind.SYNONYM, form.length >= 4)
            n++
        }
        return out
    }

    fun makeTerm(raw: String, word: String = raw): QueryTerm =
        QueryTerm(raw = raw, word = word, corrected = word != raw, variants = expandTerm(word))

    fun parseQuery(input: String): List<QueryTerm> = tokenize(input).map { makeTerm(it) }

    fun applyCorrections(terms: List<QueryTerm>, corrections: Map<String, String>): List<QueryTerm> =
        terms.map { t ->
            val fixed = corrections[t.raw]
            if (fixed != null && fixed != t.raw) makeTerm(t.raw, fixed) else t
        }

    fun correctedQuery(terms: List<QueryTerm>): String? =
        if (terms.any { it.corrected }) terms.joinToString(" ") { it.word } else null

    fun ownForms(term: QueryTerm): List<String> =
        term.variants.filter { it.kind != MatchKind.SYNONYM }.map { it.form }

    fun toSmartFts(terms: List<QueryTerm>, mode: String): String? {
        if (terms.isEmpty()) return null
        val joiner = if (mode == "and") " AND " else " OR "
        return terms.joinToString(joiner) { term ->
            val parts = term.variants.map { v -> "\"${v.form}\"${if (v.prefix) "*" else ""}" }
            if (parts.size == 1) parts[0] else "(${parts.joinToString(" OR ")})"
        }
    }

    fun maxTypoDistance(word: String): Int {
        if (word.length < 3 || DIGITS_RE.matches(word)) return 0
        return if (word.length >= 6) 2 else 1
    }

    fun editDistance(a: String, b: String, max: Int = Int.MAX_VALUE / 2): Int {
        if (a == b) return 0
        if (abs(a.length - b.length) > max) return max + 1
        val n = b.length
        var prev2 = IntArray(n + 1)
        var prev = IntArray(n + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(n + 1)
            cur[0] = i
            var rowMin = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var d = min(min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d = min(d, prev2[j - 2] + 1)
                }
                cur[j] = d
                if (d < rowMin) rowMin = d
            }
            if (rowMin > max) return max + 1
            prev2 = prev
            prev = cur
        }
        return prev[n]
    }

    fun pickCorrection(word: String, vocab: List<VocabWord>): String? {
        val max = maxTypoDistance(word)
        if (max == 0) return null
        var bestTerm: String? = null
        var bestD = Int.MAX_VALUE
        var bestFreq = Int.MIN_VALUE
        for ((term, freq) in vocab) {
            if (term == word || term.length < 2) continue
            val d = editDistance(word, term, max)
            if (d > max) continue
            if (bestTerm == null ||
                d < bestD ||
                (d == bestD && (freq > bestFreq || (freq == bestFreq && term < bestTerm)))
            ) {
                bestTerm = term
                bestD = d
                bestFreq = freq
            }
        }
        return bestTerm
    }

    fun hostOf(url: String?): String? {
        if (url == null) return null
        val m = HOST_EXTRACT_RE.find(url) ?: return null
        return m.groupValues[1].lowercase().removePrefix("www.")
    }

    private fun tokenMatch(tokens: List<String>, v: Variant): MatchKind? {
        var best: MatchKind? = null
        for (t in tokens) {
            if (t == v.form) return v.kind
            if (v.prefix && t.startsWith(v.form)) {
                best = if (v.kind == MatchKind.LITERAL) MatchKind.STEM else v.kind
            }
        }
        return best
    }

    private fun prepare(doc: SearchDoc): List<PreparedField> {
        val host = hostOf(doc.url)
        val out = mutableListOf(PreparedField(Field.TITLE, doc.title, words(doc.title)))
        for (tag in doc.tags) out.add(PreparedField(Field.TAG, tag, words(tag)))
        if (!doc.folder.isNullOrEmpty()) out.add(PreparedField(Field.FOLDER, doc.folder, words(doc.folder)))
        if (!doc.site.isNullOrEmpty() || !host.isNullOrEmpty()) {
            out.add(
                PreparedField(
                    Field.SITE,
                    doc.site?.takeIf { it.isNotEmpty() } ?: host.orEmpty(),
                    words("${doc.site.orEmpty()} ${host.orEmpty()}"),
                ),
            )
        }
        out.add(PreparedField(Field.BODY, "", words(doc.body)))
        return out
    }

    private fun termHits(term: QueryTerm, fields: List<PreparedField>): List<Hit> {
        val factor = if (term.corrected) TYPO_FACTOR else 1.0
        val byField = LinkedHashMap<Field, Hit>()
        for (f in fields) {
            for (v in term.variants) {
                val kind = tokenMatch(f.tokens, v) ?: continue
                val score = kind.weight * f.field.weight * factor
                val prev = byField[f.field]
                if (prev == null || score > prev.score) {
                    byField[f.field] = Hit(score, f.field, kind, v.form, f.label)
                }
            }
        }
        return Field.entries.mapNotNull { byField[it] }
    }

    private fun whyOf(hit: Hit): String? = when (hit.field) {
        Field.TAG -> "tag #${hit.label}"
        Field.FOLDER -> "in ${hit.label}"
        Field.SITE -> if (hit.kind == MatchKind.SYNONYM) "also: ${hit.form}" else "on ${hit.label}"
        Field.TITLE, Field.BODY -> if (hit.kind == MatchKind.SYNONYM) "also: ${hit.form}" else null
    }

    private fun hintRank(why: String): Int = when {
        why.startsWith("tag") -> 0
        why.startsWith("in ") -> 1
        why.startsWith("also") -> 2
        else -> 3
    }

    fun rankDocs(
        terms: List<QueryTerm>,
        docs: List<SearchDoc>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<RankedDoc> {
        if (terms.isEmpty()) return emptyList()
        val bestBm25 = docs.mapNotNull { it.bm25 }.minOrNull()?.coerceAtMost(0.0) ?: 0.0
        val out = mutableListOf<RankedDoc>()

        for (doc in docs) {
            val fields = prepare(doc)
            var sum = 0.0
            var matched = 0
            val hints = mutableListOf<Hit>()
            for (term in terms) {
                val hits = termHits(term, fields)
                if (hits.isEmpty()) continue
                matched++
                val top = hits.maxBy { it.score }
                sum += top.score + 0.25 * hits.sumOf { if (it === top) 0.0 else it.score }
                hints.add(top)
            }
            if (matched == 0 && doc.bm25 == null) continue

            val coverage = if (doc.allTerms) 1.0 else matched.toDouble() / terms.size.toDouble()
            val base = when {
                doc.bm25 == null -> 0.75
                bestBm25 < 0.0 -> 1.5 * (doc.bm25 / bestBm25)
                else -> 0.0
            }
            val ageDays = ((nowMs - doc.createdAt).toDouble() / DAY_MS).coerceAtLeast(0.0)
            val score = base +
                sum / terms.size.toDouble() +
                2.0 * coverage * coverage +
                (if (doc.favorite) 0.25 else 0.0) +
                (if (doc.unread) 0.15 else 0.0) +
                0.3 * exp(-ageDays / 45.0)

            val why = hints
                .mapNotNull { whyOf(it) }
                .minByOrNull { hintRank(it) }
            out.add(RankedDoc(doc.id, score, why))
        }

        return out.sortedWith(compareByDescending<RankedDoc> { it.score }.thenBy { it.id })
    }

    /* ------------------------- URL Canonicalization ------------------------- */

    private val TRACKING_PARAM_RE = Regex(
        """^(utm_\w+|fbclid|gclid|dclid|gbraid|wbraid|msclkid|mc_cid|mc_eid|igshid|igsh|si|ref|ref_src|ref_url|source|spm|share|feature|_hs\w+|vero_\w+|oly_\w+|rb_clickid|s_cid|cmpid|smid|guccounter)$""",
        RegexOption.IGNORE_CASE,
    )

    fun canonicalUrl(raw: String): String {
        val trimmed = raw.trim()
        val u = try {
            URI(trimmed)
        } catch (_: Exception) {
            return trimmed
        }
        val scheme = u.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return trimmed
        var host = (u.host ?: return trimmed).lowercase().replace(Regex("""^(www|m|mobile)\."""), "")
        var path = u.rawPath ?: "/"
        val params = LinkedHashMap<String, MutableList<String>>()
        u.rawQuery?.split('&')?.filter { it.isNotEmpty() }?.forEach { pair ->
            val idx = pair.indexOf('=')
            val k = decodePart(if (idx >= 0) pair.substring(0, idx) else pair)
            val v = if (idx >= 0) decodePart(pair.substring(idx + 1)) else ""
            params.getOrPut(k) { mutableListOf() }.add(v)
        }

        if (host == "youtu.be") {
            params["v"] = mutableListOf(path.removePrefix("/"))
            host = "youtube.com"
            path = "/watch"
        } else if (host == "youtube.com" && path.startsWith("/shorts/")) {
            params["v"] = mutableListOf(path.split('/').getOrNull(2).orEmpty())
            path = "/watch"
        }

        val kept = params.entries
            .filter { !TRACKING_PARAM_RE.matches(it.key) }
            .flatMap { (k, vals) -> vals.map { k to it } }
            .sortedBy { it.first }
        if (path.length > 1) path = path.replace(Regex("""/+$"""), "")
        val query = if (kept.isNotEmpty()) {
            "?" + kept.joinToString("&") { (k, v) ->
                "${java.net.URLEncoder.encode(k, "UTF-8")}=${java.net.URLEncoder.encode(v, "UTF-8")}"
            }
        } else {
            ""
        }
        return "https://$host${if (path == "/") "" else path}$query"
    }

    private fun decodePart(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        s
    }
}
