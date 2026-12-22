package app.stash.bookmarks.domain.search

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.exp

enum class MatchKind {
    LITERAL,
    STEM,
    SYNONYM,
}

enum class Field {
    TITLE,
    TAG,
    FOLDER,
    SITE,
    BODY,
}

enum class FtsMode {
    AND,
    OR,
}

data class Variant(
    val form: String,
    val kind: MatchKind,
    val prefix: Boolean,
)

data class QueryTerm(
    /** What the user typed (normalized). */
    val raw: String,
    /** The word actually searched: raw, or its typo correction. */
    val word: String,
    val corrected: Boolean,
    val variants: List<Variant>,
)

data class VocabWord(
    val term: String,
    val freq: Int,
)

/** One candidate row, flattened to plain strings for matching. */
data class SearchDoc(
    val id: String,
    /** Raw FTS bm25 (negative; lower is better), or null when found only through tags/folders. */
    val bm25: Double? = null,
    /** True when the FTS AND pass found it: every term matched somewhere in its text. */
    val allTerms: Boolean = false,
    val title: String = "",
    /** Description, note and a slice of the content. */
    val body: String = "",
    val site: String? = null,
    val url: String? = null,
    val tags: List<String> = emptyList(),
    val folder: String? = null,
    val favorite: Boolean = false,
    val unread: Boolean = false,
    val createdAt: Long = 0L,
)

data class RankedDoc(
    val id: String,
    val score: Double,
    val why: String?,
)

object SmartSearch {
    /** literal > stem/prefix > synonym > typo correction. */
    val KIND_WEIGHT: Map<MatchKind, Double> = mapOf(
        MatchKind.LITERAL to 1.0,
        MatchKind.STEM to 0.7,
        MatchKind.SYNONYM to 0.45,
    )

    /** Multiplies every match of a typo-corrected term (corrected literal 0.4 < synonym 0.45). */
    const val TYPO_FACTOR = 0.4

    /** Where a term matched: tags and titles matter most, body text least. */
    val FIELD_WEIGHT: Map<Field, Double> = mapOf(
        Field.TITLE to 3.0,
        Field.TAG to 3.0,
        Field.FOLDER to 2.5,
        Field.SITE to 2.0,
        Field.BODY to 1.0,
    )

    private const val MAX_TERMS = 8
    private const val MAX_SYNONYMS = 6
    private const val DAY = 86_400_000.0
    private val FIELD_ORDER = listOf(Field.TITLE, Field.TAG, Field.FOLDER, Field.SITE, Field.BODY)

    private val STOPWORDS = setOf(
        "a", "an", "and", "the", "of", "for", "to", "in", "on", "at", "by", "with", "from", "or", "is", "it", "my", "about",
    )

    private val COMBINING_MARKS_RE = Regex("""\p{M}+""")
    private val NON_WORD_RE = Regex("""[^\p{L}\p{N}]+""")
    private val HAS_DIGIT_RE = Regex("""\d""")
    private val ALL_DIGITS_RE = Regex("""^\d+$""")
    private val PLY_ILY_RE = Regex("""(ply|ily)$""")
    private val SIBILANT_ES_RE = Regex("""(ss|sh|ch|x|z)es$""")
    private val SS_US_IS_RE = Regex("""(ss|us|is)$""")
    private val DOUBLE_CONS_RE = Regex("""([^aeiouslz])\1$""")
    private val CONSONANT_Y_RE = Regex("""[^aeiou]y$""")
    private val HOST_RE = Regex("""^[a-z][\w+.-]*://(?:[^@/]*@)?([^/:?#]+)""", RegexOption.IGNORE_CASE)
    private val WWW_RE = Regex("""^www\.""")

    /* --------------------------------- Parsing -------------------------------- */

    /** Lowercase and strip diacritics, like the FTS tokenizer (unicode61 remove_diacritics 2). */
    fun normalizeWord(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(COMBINING_MARKS_RE, "").lowercase()

    /** Splits text into normalized word tokens (letters and digits only). */
    fun words(text: String): List<String> =
        normalizeWord(text).split(NON_WORD_RE).filter { it.isNotEmpty() }

    /** Query tokens: stopwords dropped (unless that leaves nothing), duplicates removed, capped. */
    fun tokenize(input: String): List<String> {
        val all = words(input).distinct()
        val kept = all.filter { it !in STOPWORDS }
        return (if (kept.isNotEmpty()) kept else all).take(MAX_TERMS)
    }

    /**
     * Light English stemmer: plurals, -ing, -ed and -ly. Deliberately conservative: the literal
     * word is always searched too, so a stem only has to widen recall, never replace the word.
     */
    fun stem(word: String): String {
        if (word.length <= 3 || HAS_DIGIT_RE.containsMatchIn(word)) return word
        var s = word
        var undouble = false
        if (s.endsWith("ies") && s.length > 4) return s.dropLast(3) + "y"
        if (s.endsWith("ing") && s.length >= 6) {
            s = s.dropLast(3)
            undouble = true
        } else if (s.endsWith("ly") && s.length >= 6 && !PLY_ILY_RE.containsMatchIn(s)) {
            s = s.dropLast(2)
        } else if (s.endsWith("ed") && s.length >= 5 && !s.endsWith("eed")) {
            s = s.dropLast(2)
            undouble = true
        } else if (SIBILANT_ES_RE.containsMatchIn(s)) {
            s = s.dropLast(2)
        } else if (s.endsWith("s") && !SS_US_IS_RE.containsMatchIn(s)) {
            s = s.dropLast(1)
        }
        // running -> runn -> run, stopped -> stopp -> stop (but not "fall", "kiss", "buzz").
        if (undouble && DOUBLE_CONS_RE.containsMatchIn(s)) s = s.dropLast(1)
        return if (s.length >= 3) s else word
    }

    /** Every searched form of one word, best first: literal, stem forms, then synonyms. */
    fun expandTerm(
        word: String,
        synonyms: Map<String, List<String>> = Synonyms.SYNONYMS,
    ): List<Variant> {
        val out = ArrayList<Variant>()
        out.add(Variant(form = word, kind = MatchKind.LITERAL, prefix = word.length >= 2))
        val seen = HashSet<String>().apply { add(word) }
        fun add(form: String, kind: MatchKind, prefix: Boolean) {
            if (form.isEmpty() || !seen.add(form)) return
            out.add(Variant(form = form, kind = kind, prefix = prefix))
        }

        val s = stem(word)
        add(s, MatchKind.STEM, true)
        // study -> studies (a prefix on "study" can't reach the -ies plural).
        if (CONSONANT_Y_RE.containsMatchIn(s) && s.length > 3) {
            add(s.dropLast(1) + "ies", MatchKind.STEM, false)
        }

        val syn = (synonyms[word].orEmpty()) + (synonyms[s].orEmpty())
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

    fun parseQuery(input: String): List<QueryTerm> =
        tokenize(input).map { makeTerm(it) }

    /** Replaces terms that had no hits with their corrections (raw -> corrected word). */
    fun applyCorrections(terms: List<QueryTerm>, corrections: Map<String, String>): List<QueryTerm> =
        terms.map { t ->
            val fixed = corrections[t.raw]
            if (fixed != null && fixed != t.raw) makeTerm(t.raw, fixed) else t
        }

    /** The query as the user would read it after corrections ("Showing results for …"). */
    fun correctedQuery(terms: List<QueryTerm>): String? =
        if (terms.any { it.corrected }) terms.joinToString(" ") { it.word } else null

    /** Forms that count as "the word itself is in the stash" (no synonyms) for typo checks. */
    fun ownForms(term: QueryTerm): List<String> =
        term.variants.filter { it.kind != MatchKind.SYNONYM }.map { it.form }

    /* ----------------------------------- FTS ---------------------------------- */

    private fun ftsVariant(v: Variant): String = "\"${v.form}\"${if (v.prefix) "*" else ""}"

    /** One term as an FTS5 OR group. Forms are letters/digits only, so quoting is always safe. */
    fun ftsGroup(term: QueryTerm): String {
        val parts = term.variants.map(::ftsVariant)
        return if (parts.size == 1) parts[0] else "(${parts.joinToString(" OR ")})"
    }

    /** 'and' needs every term (in some form); 'or' any term, for the looser second pass. */
    fun toSmartFts(terms: List<QueryTerm>, mode: FtsMode): String? {
        if (terms.isEmpty()) return null
        return terms.joinToString(if (mode == FtsMode.AND) " AND " else " OR ", transform = ::ftsGroup)
    }

    /* ------------------------------ Typo tolerance ---------------------------- */

    /** <=1 edit for short words, <=2 from six letters; none under three letters or for numbers. */
    fun maxTypoDistance(word: String): Int {
        if (word.length < 3 || ALL_DIGITS_RE.matches(word)) return 0
        return if (word.length >= 6) 2 else 1
    }

    /**
     * Optimal string alignment distance (Levenshtein + adjacent transposition), giving up early:
     * returns max + 1 as soon as the distance must exceed max.
     */
    fun editDistance(a: String, b: String, max: Int = Int.MAX_VALUE): Int {
        if (a == b) return 0
        val exceed = if (max == Int.MAX_VALUE) Int.MAX_VALUE else max + 1
        if (abs(a.length - b.length) > max) return exceed
        val n = b.length
        var prev2 = IntArray(0)
        var prev = IntArray(n + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(n + 1)
            cur[0] = i
            var rowMin = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var d = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d = minOf(d, prev2[j - 2] + 1)
                }
                cur[j] = d
                if (d < rowMin) rowMin = d
            }
            if (rowMin > max) return exceed
            prev2 = prev
            prev = cur
        }
        return prev[n]
    }

    /** Nearest vocabulary word within the allowed distance; ties go to the more frequent word. */
    fun pickCorrection(word: String, vocab: List<VocabWord>): String? {
        val max = maxTypoDistance(word)
        if (max == 0) return null
        var bestTerm: String? = null
        var bestD = Int.MAX_VALUE
        var bestFreq = -1
        for ((term, freq) in vocab) {
            if (term == word || term.length < 2) continue
            val d = editDistance(word, term, max)
            if (d > max) continue
            if (
                bestTerm == null ||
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

    /* --------------------------------- Ranking -------------------------------- */

    private data class Hit(
        val score: Double,
        val field: Field,
        val kind: MatchKind,
        val form: String,
        val label: String,
    )

    private data class PreparedField(
        val field: Field,
        val label: String,
        val tokens: List<String>,
    )

    fun hostOf(url: String?): String? {
        if (url == null) return null
        val m = HOST_RE.find(url) ?: return null
        return m.groupValues[1].lowercase().replaceFirst(WWW_RE, "")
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
        val out = ArrayList<PreparedField>()
        out.add(PreparedField(Field.TITLE, doc.title, words(doc.title)))
        for (tag in doc.tags) {
            out.add(PreparedField(Field.TAG, tag, words(tag)))
        }
        if (doc.folder != null) {
            out.add(PreparedField(Field.FOLDER, doc.folder, words(doc.folder)))
        }
        if (doc.site != null || host != null) {
            val label = doc.site?.takeIf { it.isNotEmpty() } ?: host!!
            out.add(PreparedField(Field.SITE, label, words("${doc.site ?: ""} ${host ?: ""}")))
        }
        out.add(PreparedField(Field.BODY, "", words(doc.body)))
        return out
    }

    /** Best hit per field for one term; fields in FIELD_ORDER so ties keep the title first. */
    private fun termHits(term: QueryTerm, fields: List<PreparedField>): List<Hit> {
        val factor = if (term.corrected) TYPO_FACTOR else 1.0
        val byField = HashMap<Field, Hit>()
        for (f in fields) {
            for (v in term.variants) {
                val kind = tokenMatch(f.tokens, v) ?: continue
                val score = KIND_WEIGHT.getValue(kind) * FIELD_WEIGHT.getValue(f.field) * factor
                val prev = byField[f.field]
                if (prev == null || score > prev.score) {
                    byField[f.field] = Hit(score = score, field = f.field, kind = kind, form = v.form, label = f.label)
                }
            }
        }
        return FIELD_ORDER.mapNotNull { byField[it] }
    }

    private fun whyOf(hit: Hit): String? = when (hit.field) {
        Field.TAG -> "tag #${hit.label}"
        Field.FOLDER -> "in ${hit.label}"
        Field.SITE -> if (hit.kind == MatchKind.SYNONYM) "also: ${hit.form}" else "on ${hit.label}"
        else -> if (hit.kind == MatchKind.SYNONYM) "also: ${hit.form}" else null
    }

    private fun hintRank(why: String): Int = when {
        why.startsWith("tag") -> 0
        why.startsWith("in ") -> 1
        why.startsWith("also") -> 2
        else -> 3
    }

    /**
     * Re-ranks FTS candidates: normalized bm25 + per-term match quality (field x kind) + term
     * coverage + small favorite/unread/recency boosts. Rows found only through tags or folders
     * are dropped unless a term really matches them.
     */
    fun rankDocs(
        terms: List<QueryTerm>,
        docs: List<SearchDoc>,
        now: Long = System.currentTimeMillis(),
    ): List<RankedDoc> {
        if (terms.isEmpty()) return emptyList()
        val bestBm25 = minOf(0.0, docs.mapNotNull { it.bm25 }.minOrNull() ?: 0.0)
        val out = ArrayList<RankedDoc>()

        for (doc in docs) {
            val fields = prepare(doc)
            var sum = 0.0
            var matched = 0
            val hints = ArrayList<Hit>()
            for (term in terms) {
                val hits = termHits(term, fields)
                if (hits.isEmpty()) continue
                matched++
                val top = hits.reduce { a, b -> if (b.score > a.score) b else a }
                // The best field counts fully; extra fields (e.g. title and tag) add a smaller boost.
                sum += top.score + 0.25 * hits.sumOf { h -> if (h === top) 0.0 else h.score }
                hints.add(top)
            }
            if (matched == 0 && doc.bm25 == null) continue

            val coverage = if (doc.allTerms) 1.0 else matched.toDouble() / terms.size
            // Rows found only through a tag or folder name get a middling base (no bm25 to go on).
            val base = when {
                doc.bm25 == null -> 0.75
                bestBm25 < 0.0 -> 1.5 * (doc.bm25 / bestBm25)
                else -> 0.0
            }
            val ageDays = maxOf(0.0, (now - doc.createdAt).toDouble() / DAY)
            val score = base +
                sum / terms.size +
                2.0 * coverage * coverage +
                (if (doc.favorite) 0.25 else 0.0) +
                (if (doc.unread) 0.15 else 0.0) +
                0.3 * exp(-ageDays / 45.0)

            // Explain the most telling reason: a tag or folder beats a synonym beats a site.
            val why = hints.mapNotNull(::whyOf).sortedBy(::hintRank).firstOrNull()
            out.add(RankedDoc(id = doc.id, score = score, why = why))
        }

        return out.sortedWith(compareByDescending<RankedDoc> { it.score }.thenBy { it.id })
    }
}
