package app.stash.bookmarks.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartSearchTest {
    private val now = 1_800_000_000_000L

    private fun doc(
        id: String,
        bm25: Double? = null,
        allTerms: Boolean = false,
        title: String = "",
        body: String = "",
        site: String? = null,
        url: String? = null,
        tags: List<String> = emptyList(),
        folder: String? = null,
        favorite: Boolean = false,
        unread: Boolean = false,
        createdAt: Long = now - 365L * 86_400_000L,
    ) = SearchDoc(
        id = id,
        bm25 = bm25,
        allTerms = allTerms,
        title = title,
        body = body,
        site = site,
        url = url,
        tags = tags,
        folder = folder,
        favorite = favorite,
        unread = unread,
        createdAt = createdAt,
    )

    private fun ids(terms: String, docs: List<SearchDoc>): List<String> =
        SmartSearch.rankDocs(SmartSearch.parseQuery(terms), docs, now).map { it.id }

    @Test
    fun `tokenize lowercases strips diacritics and drops stopwords`() {
        assertEquals(listOf("cafe", "paris"), SmartSearch.tokenize("The Café of Paris"))
        assertEquals(listOf("the", "of"), SmartSearch.tokenize("the of"))
        assertEquals(listOf("c", "react", "foo", "bar"), SmartSearch.tokenize("c++ \"react\" react OR foo:bar"))
    }

    @Test
    fun `stem handles plurals ing ed ly and leaves exceptions alone`() {
        val pairs = listOf(
            "recipes" to "recipe",
            "links" to "link",
            "boxes" to "box",
            "dishes" to "dish",
            "studies" to "study",
            "cooking" to "cook",
            "running" to "run",
            "stopped" to "stop",
            "cooked" to "cook",
            "quickly" to "quick",
            "really" to "real",
        )
        for ((word, out) in pairs) {
            assertEquals(out, SmartSearch.stem(word))
        }
        for (word in listOf("class", "status", "basis", "speed", "used", "bus", "apply", "family", "css", "mp3s")) {
            assertEquals(word, SmartSearch.stem(word))
        }
    }

    @Test
    fun `expandTerm orders literal stem then synonyms`() {
        val v = SmartSearch.expandTerm("videos")
        assertEquals(Variant("videos", MatchKind.LITERAL, prefix = true), v[0])
        assertEquals(Variant("video", MatchKind.STEM, prefix = true), v[1])
        val synForms = v.filter { it.kind == MatchKind.SYNONYM }.map { it.form }
        assertTrue(synForms.containsAll(listOf("youtube", "clip")))

        assertTrue(SmartSearch.expandTerm("recipes").any { it.kind == MatchKind.SYNONYM && it.form == "cooking" })
        assertTrue(SmartSearch.expandTerm("study").contains(Variant("studies", MatchKind.STEM, prefix = false)))

        val code = SmartSearch.expandTerm("code")
        assertTrue(code.count { it.kind == MatchKind.SYNONYM } <= 6)
        assertEquals(code.size, code.map { it.form }.toSet().size)
        assertFalse(SmartSearch.expandTerm("c")[0].prefix)
    }

    @Test
    fun `synonyms table is valid and symmetric`() {
        assertTrue(Synonyms.SYNONYM_GROUPS.size >= 60)
        assertTrue(Synonyms.SYNONYM_GROUPS.size <= 130)
        val wordRe = Regex("^[a-z0-9]+$")
        for (g in Synonyms.SYNONYM_GROUPS) {
            for (w in g) {
                assertTrue(wordRe.matches(w))
            }
        }
        assertTrue(Synonyms.SYNONYMS["pdf"]?.contains("paper") == true)
        assertTrue(Synonyms.SYNONYMS["paper"]?.contains("pdf") == true)
    }

    @Test
    fun `toSmartFts builds quoted OR groups joined by AND or OR`() {
        val terms = listOf(SmartSearch.makeTerm("ux"), SmartSearch.makeTerm("c"))
        val ux = """("ux"* OR "design"* OR "ui" OR "interface"* OR "layout"*)"""
        assertEquals("""$ux AND "c"""", SmartSearch.toSmartFts(terms, FtsMode.AND))
        assertEquals("""$ux OR "c"""", SmartSearch.toSmartFts(terms, FtsMode.OR))
        assertNull(SmartSearch.toSmartFts(emptyList(), FtsMode.AND))
    }

    @Test
    fun `editDistance counts edits with adjacent swaps and early exit`() {
        assertEquals(0, SmartSearch.editDistance("recipe", "recipe"))
        assertEquals(1, SmartSearch.editDistance("recpie", "recipe"))
        assertEquals(3, SmartSearch.editDistance("kitten", "sitting"))
        assertEquals(1, SmartSearch.editDistance("desgin", "design"))
        assertEquals(2, SmartSearch.editDistance("kitten", "sitting", 1))
        assertEquals(3, SmartSearch.editDistance("a", "abcdef", 2))
    }

    @Test
    fun `pickCorrection finds nearest word and breaks ties by frequency`() {
        val vocab = listOf(
            VocabWord("design", 40),
            VocabWord("resign", 2),
            VocabWord("react", 30),
            VocabWord("reach", 90),
            VocabWord("recipe", 12),
            VocabWord("recipes", 3),
        )
        assertEquals("design", SmartSearch.pickCorrection("desgin", vocab))
        assertEquals("recipes", SmartSearch.pickCorrection("recipies", vocab))
        assertEquals("reach", SmartSearch.pickCorrection("reacz", vocab))
        assertNull(SmartSearch.pickCorrection("rxacz", vocab))
        assertEquals("recipe", SmartSearch.pickCorrection("recxpx", vocab))
        assertNull(SmartSearch.pickCorrection("re", vocab))
        assertNull(SmartSearch.pickCorrection("2024", listOf(VocabWord("2025", 9))))
    }

    @Test
    fun `corrections replace term and report corrected query`() {
        val terms = SmartSearch.applyCorrections(SmartSearch.parseQuery("desgin tokens"), mapOf("desgin" to "design"))
        assertEquals("desgin", terms[0].raw)
        assertEquals("design", terms[0].word)
        assertTrue(terms[0].corrected)
        assertTrue(terms[0].variants.any { it.form == "ui" })
        assertEquals("design tokens", SmartSearch.correctedQuery(terms))
        assertNull(SmartSearch.correctedQuery(SmartSearch.parseQuery("design")))
    }

    @Test
    fun `hostOf reads host without www`() {
        assertEquals("youtube.com", SmartSearch.hostOf("https://www.youtube.com/watch?v=1"))
        assertNull(SmartSearch.hostOf(null))
    }

    @Test
    fun `rankDocs ranks literal over stem over synonym and typo below synonym`() {
        val docs = listOf(
            doc(id = "syn", title = "Weeknight cooking ideas", bm25 = -5.0),
            doc(id = "stem", title = "Recipes for spring", bm25 = -5.0),
            doc(id = "lit", title = "A recipe for bread", bm25 = -5.0),
        )
        assertEquals(listOf("lit", "stem", "syn"), ids("recipe", docs))

        val terms = SmartSearch.applyCorrections(SmartSearch.parseQuery("desgin"), mapOf("desgin" to "design"))
        val typo = SmartSearch.rankDocs(terms, listOf(doc(id = "a", title = "design", bm25 = -5.0)), now)[0].score
        val syn = SmartSearch.rankDocs(SmartSearch.parseQuery("ux"), listOf(doc(id = "b", title = "design", bm25 = -5.0)), now)[0].score
        assertTrue(syn > typo)
    }

    @Test
    fun `rankDocs boosts tags folders sites and explains matches`() {
        val tagVsBody = listOf(
            doc(id = "body", title = "Notes", body = "something about typography here", bm25 = -6.0),
            doc(id = "tag", title = "Fonts I like", tags = listOf("typography"), bm25 = null),
        )
        assertEquals(listOf("tag", "body"), ids("typography", tagVsBody))

        val folderVsBody = listOf(
            doc(id = "plain", title = "Read later", body = "research methods", bm25 = -4.0),
            doc(id = "folder", title = "Survey methods", folder = "Research", bm25 = null),
        )
        val ranked = SmartSearch.rankDocs(SmartSearch.parseQuery("research"), folderVsBody, now)
        assertEquals(listOf("folder", "plain"), ranked.map { it.id })
        assertEquals("in Research", ranked[0].why)

        val site = SmartSearch.rankDocs(
            SmartSearch.parseQuery("youtube"),
            listOf(doc(id = "s", title = "Talk", url = "https://www.youtube.com/x", bm25 = -2.0)),
            now,
        )
        assertEquals("on youtube.com", site[0].why)

        assertEquals(
            "tag #typography",
            SmartSearch.rankDocs(SmartSearch.parseQuery("typography"), listOf(doc(id = "t", title = "Fonts", tags = listOf("typography"))), now)[0].why,
        )
        assertEquals(
            "also: paper",
            SmartSearch.rankDocs(SmartSearch.parseQuery("pdf"), listOf(doc(id = "p", title = "A paper on sleep", bm25 = -3.0)), now)[0].why,
        )
        assertNull(
            SmartSearch.rankDocs(SmartSearch.parseQuery("sleep"), listOf(doc(id = "p", title = "A paper on sleep", bm25 = -3.0)), now)[0].why,
        )
    }

    @Test
    fun `rankDocs prefers full term coverage recency favorites and keeps deep FTS hits`() {
        val docs = listOf(
            doc(id = "one", title = "Bread bread bread", bm25 = -9.0),
            doc(id = "both", title = "Sourdough bread", bm25 = -3.0, allTerms = true),
        )
        assertEquals(listOf("both", "one"), ids("sourdough bread", docs))

        val tieDocs = listOf(
            doc(id = "old", title = "Bread", bm25 = -1.0),
            doc(id = "fav", title = "Bread", favorite = true, bm25 = -1.0),
            doc(id = "new", title = "Bread", createdAt = now - 86_400_000L, bm25 = -1.0),
        )
        assertEquals(listOf("new", "fav", "old"), ids("bread", tieDocs))

        assertEquals(emptyList<String>(), ids("design", listOf(doc(id = "x", title = "Other", tags = listOf("resign")))))
        assertEquals(listOf("deep"), ids("zebra", listOf(doc(id = "deep", title = "Long read", bm25 = -1.0))))
    }
}
