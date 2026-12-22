package app.stash.bookmarks.domain

import app.stash.bookmarks.domain.feeds.ParsedItem
import app.stash.bookmarks.domain.feeds.discoverFeeds
import app.stash.bookmarks.domain.feeds.htmlToText
import app.stash.bookmarks.domain.feeds.looksLikeFeed
import app.stash.bookmarks.domain.feeds.parseFeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class FeedParserTest {
    private val isoFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)
    private fun iso(epochMs: Long?): String? = epochMs?.let { isoFmt.format(Instant.ofEpochMilli(it)) }

    private val rss2 = "\uFEFF<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
        "<?xml-stylesheet type=\"text/xsl\" href=\"/style.xsl\"?>\n" +
        "<!-- generator: test -->\n" +
        "<rss version=\"2.0\"\n" +
        "  xmlns:content=\"http://purl.org/rss/1.0/modules/content/\"\n" +
        "  xmlns:dc=\"http://purl.org/dc/elements/1.1/\"\n" +
        "  xmlns:media=\"http://search.yahoo.com/mrss/\"\n" +
        "  xmlns:atom=\"http://www.w3.org/2005/Atom\">\n" +
        "<channel>\n" +
        "  <title>Example &amp; Co <![CDATA[Blog]]></title>\n" +
        "  <atom:link href=\"https://example.com/feed.xml\" rel=\"self\" type=\"application/rss+xml\" />\n" +
        "  <link>https://example.com/</link>\n" +
        "  <description><![CDATA[News <b>about</b> things]]></description>\n" +
        "  <image><url>/logo.png</url><title>Example</title></image>\n" +
        "  <item>\n" +
        "    <title><![CDATA[First post: <em>CDATA</em> & friends]]></title>\n" +
        "    <link>/posts/first?a=1&amp;b=2</link>\n" +
        "    <guid isPermaLink=\"false\">tag:example.com,2024:1</guid>\n" +
        "    <pubDate>Tue, 05 Mar 2024 14:30:00 +0100</pubDate>\n" +
        "    <dc:creator>Jane Doe</dc:creator>\n" +
        "    <description><![CDATA[<p>Short <a href=\"/x\">summary</a> here.</p>]]></description>\n" +
        "    <content:encoded><![CDATA[\n" +
        "      <h2>Heading</h2>\n" +
        "      <p>First paragraph with &mdash; dash.</p>\n" +
        "      <script>alert('x')</script>\n" +
        "      <ul><li>One</li><li>Two</li></ul>\n" +
        "      <p><img src=\"/inline.jpg\" alt=\"\"> Last.</p>\n" +
        "    ]]></content:encoded>\n" +
        "    <media:thumbnail url='/thumb.jpg' width='300' />\n" +
        "  </item>\n" +
        "  <item>\n" +
        "    <title>Escaped markup</title>\n" +
        "    <link>https://example.com/posts/second</link>\n" +
        "    <description>&lt;p&gt;Hello &amp;amp; &lt;strong&gt;world&lt;/strong&gt;&lt;/p&gt;&lt;p&gt;&lt;img src=\"https://cdn.example.com/a.png\"&gt;&lt;/p&gt;</description>\n" +
        "    <author>bob@example.com (Bob Smith)</author>\n" +
        "    <enclosure url=\"https://cdn.example.com/ep.mp3\" type=\"audio/mpeg\" length=\"1\" />\n" +
        "    <pubDate>Wed, 6 Mar 24 09:00 GMT</pubDate>\n" +
        "  </item>\n" +
        "  <item>\n" +
        "    <title>Double escaped</title>\n" +
        "    <guid>https://example.com/posts/third</guid>\n" +
        "    <description>&amp;lt;p&amp;gt;Hi there&amp;lt;/p&amp;gt;</description>\n" +
        "    <enclosure url=\"https://cdn.example.com/pic.jpg\" type=\"image/jpeg\" length=\"1\" />\n" +
        "    <pubDate>not a date</pubDate>\n" +
        "  </item>\n" +
        "  <item></item>\n" +
        "</channel>\n" +
        "</rss>"

    private val atom = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
        "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:media=\"http://search.yahoo.com/mrss/\">\n" +
        "  <title type=\"html\">Atom &lt;i&gt;Feed&lt;/i&gt;</title>\n" +
        "  <subtitle>All the things</subtitle>\n" +
        "  <link href=\"https://blog.example.org/atom.xml\" rel=\"self\"/>\n" +
        "  <link href=\"https://blog.example.org/\" />\n" +
        "  <icon>/favicon.png</icon>\n" +
        "  <logo>/logo.png</logo>\n" +
        "  <id>urn:uuid:feed</id>\n" +
        "  <updated>2024-01-02T10:00:00Z</updated>\n" +
        "  <author><name>Feed Author</name></author>\n" +
        "  <entry>\n" +
        "    <title>XHTML entry</title>\n" +
        "    <link rel=\"alternate\" type=\"text/html\" href=\"/2024/01/xhtml\"/>\n" +
        "    <link rel=\"edit\" href=\"/edit/1\"/>\n" +
        "    <link rel=\"enclosure\" type=\"audio/mpeg\" href=\"/a.mp3\"/>\n" +
        "    <id>urn:uuid:1</id>\n" +
        "    <published>2024-01-02T10:00:00+02:00</published>\n" +
        "    <updated>2024-01-03T10:00:00Z</updated>\n" +
        "    <summary type=\"text\">A plain &amp; simple summary.</summary>\n" +
        "    <content type=\"xhtml\">\n" +
        "      <div xmlns=\"http://www.w3.org/1999/xhtml\">\n" +
        "        <p>Para <b>one</b> &amp; more.</p>\n" +
        "        <p>Para two<br/>next line</p>\n" +
        "        <img src=\"/img/pic.png\"/>\n" +
        "      </div>\n" +
        "    </content>\n" +
        "  </entry>\n" +
        "  <entry>\n" +
        "    <title type=\"html\">&lt;b&gt;HTML&lt;/b&gt; entry</title>\n" +
        "    <link rel=\"edit\" href=\"https://blog.example.org/edit/2\"/>\n" +
        "    <link href=\"https://blog.example.org/2024/01/html\"/>\n" +
        "    <id>urn:uuid:2</id>\n" +
        "    <updated>2024-01-04</updated>\n" +
        "    <author><name>Entry Author</name></author>\n" +
        "    <content type=\"html\">&lt;p&gt;Hello&lt;/p&gt;&lt;ol&gt;&lt;li&gt;a&lt;/li&gt;&lt;li&gt;b&lt;/li&gt;&lt;/ol&gt;</content>\n" +
        "    <media:thumbnail url=\"https://cdn.example.org/t.jpg\"/>\n" +
        "  </entry>\n" +
        "</feed>"

    private val rdf = "<?xml version=\"1.0\"?>\n" +
        "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\" xmlns=\"http://purl.org/rss/1.0/\"\n" +
        "  xmlns:dc=\"http://purl.org/dc/elements/1.1/\">\n" +
        "  <channel rdf:about=\"http://rdf.example.net/\">\n" +
        "    <title>RDF Site</title>\n" +
        "    <link>http://rdf.example.net/</link>\n" +
        "    <description>RSS 1.0 feed</description>\n" +
        "    <image rdf:resource=\"http://rdf.example.net/logo.gif\" />\n" +
        "    <items><rdf:Seq><rdf:li resource=\"http://rdf.example.net/1\" /></rdf:Seq></items>\n" +
        "  </channel>\n" +
        "  <image rdf:about=\"http://rdf.example.net/logo.gif\">\n" +
        "    <url>http://rdf.example.net/logo.gif</url>\n" +
        "  </image>\n" +
        "  <item rdf:about=\"http://rdf.example.net/1\">\n" +
        "    <title>RDF item one</title>\n" +
        "    <link>http://rdf.example.net/1</link>\n" +
        "    <description>Desc one</description>\n" +
        "    <dc:date>2023-12-31T23:59:59-05:00</dc:date>\n" +
        "    <dc:creator>Rita</dc:creator>\n" +
        "  </item>\n" +
        "  <item rdf:about=\"http://rdf.example.net/2\">\n" +
        "    <title>RDF item two</title>\n" +
        "  </item>\n" +
        "</rdf:RDF>"

    @Test
    fun `rss2 parses channel metadata and items`() {
        val feed = parseFeed(rss2, "https://feeds.example.com/rss")

        assertEquals("Example & Co Blog", feed.title)
        assertEquals("https://example.com/", feed.siteUrl)
        assertEquals("News about things", feed.description)
        assertEquals("https://example.com/logo.png", feed.iconUrl)

        assertEquals(
            listOf("First post: CDATA & friends", "Escaped markup", "Double escaped"),
            feed.items.map { it.title },
        )

        val it0 = feed.items[0]
        assertEquals("tag:example.com,2024:1", it0.guid)
        assertEquals("https://example.com/posts/first?a=1&b=2", it0.url)
        assertEquals("Jane Doe", it0.author)
        assertEquals("Short summary here.", it0.summary)
        assertEquals("Heading\n\nFirst paragraph with — dash.\n\n• One\n• Two\n\nLast.", it0.content)
        assertEquals("https://example.com/thumb.jpg", it0.imageUrl)
        assertEquals("2024-03-05T13:30:00.000Z", iso(it0.publishedAt))

        val it1 = feed.items[1]
        assertEquals("https://example.com/posts/second", it1.guid)
        assertEquals("Hello & world", it1.summary)
        assertEquals("Hello & world", it1.content)
        assertEquals("Bob Smith", it1.author)
        assertEquals("https://cdn.example.com/a.png", it1.imageUrl)
        assertEquals("2024-03-06T09:00:00.000Z", iso(it1.publishedAt))

        val it2 = feed.items[2]
        assertEquals("https://example.com/posts/third", it2.url)
        assertEquals("https://example.com/posts/third", it2.guid)
        assertEquals("Hi there", it2.summary)
        assertEquals("Hi there", it2.content)
        assertEquals("https://cdn.example.com/pic.jpg", it2.imageUrl)
        assertNull(it2.publishedAt)
    }

    @Test
    fun `atom parses feed metadata and entries`() {
        val feed = parseFeed(atom, "https://blog.example.org/atom.xml")

        assertEquals("Atom Feed", feed.title)
        assertEquals("https://blog.example.org/", feed.siteUrl)
        assertEquals("All the things", feed.description)
        assertEquals("https://blog.example.org/favicon.png", feed.iconUrl)
        assertEquals(2, feed.items.size)

        val it0 = feed.items[0]
        assertEquals("urn:uuid:1", it0.guid)
        assertEquals("https://blog.example.org/2024/01/xhtml", it0.url)
        assertEquals("XHTML entry", it0.title)
        assertEquals("A plain & simple summary.", it0.summary)
        assertEquals("Para one & more.\n\nPara two\nnext line", it0.content)
        assertEquals("Feed Author", it0.author)
        assertEquals("https://blog.example.org/img/pic.png", it0.imageUrl)
        assertEquals("2024-01-02T08:00:00.000Z", iso(it0.publishedAt))

        val it1 = feed.items[1]
        assertEquals("HTML entry", it1.title)
        assertEquals("https://blog.example.org/2024/01/html", it1.url)
        assertEquals("Hello\n\n• a\n• b", it1.content)
        assertEquals("Hello • a • b", it1.summary)
        assertEquals("Entry Author", it1.author)
        assertEquals("https://cdn.example.org/t.jpg", it1.imageUrl)
        assertEquals("2024-01-04T00:00:00.000Z", iso(it1.publishedAt))
    }

    @Test
    fun `rdf parses channel and root-level items`() {
        val feed = parseFeed(rdf, "http://rdf.example.net/index.rdf")

        assertEquals("RDF Site", feed.title)
        assertEquals("http://rdf.example.net/", feed.siteUrl)
        assertEquals("RSS 1.0 feed", feed.description)
        assertEquals("http://rdf.example.net/logo.gif", feed.iconUrl)
        assertEquals(2, feed.items.size)
        assertEquals(
            ParsedItem(
                guid = "http://rdf.example.net/1",
                url = "http://rdf.example.net/1",
                title = "RDF item one",
                summary = "Desc one",
                content = "Desc one",
                author = "Rita",
                imageUrl = null,
                publishedAt = Instant.parse("2024-01-01T04:59:59.000Z").toEpochMilli(),
            ),
            feed.items[0],
        )
        assertEquals("http://rdf.example.net/2", feed.items[1].url)
        assertEquals("http://rdf.example.net/2", feed.items[1].guid)
    }

    @Test
    fun `throws on HTML pages and garbage`() {
        val html = "<!doctype html><html><head><title>Hi</title></head><body><p>x</p></body></html>"
        for (bad in listOf(html, "", "just text", "<rss version=\"2.0\"></rss>")) {
            val err = try {
                parseFeed(bad, "https://x.com/")
                null
            } catch (e: IllegalArgumentException) {
                e.message
            }
            assertEquals("Not a feed", err)
        }
    }

    @Test
    fun `caps items at 100 in document order`() {
        val items = (0 until 150).joinToString("") { i -> "<item><title>T$i</title><link>/p/$i</link></item>" }
        val feed = parseFeed("<rss><channel><title>Big</title>$items</channel></rss>", "https://big.example/feed")
        assertEquals(100, feed.items.size)
        assertEquals("https://big.example/p/0", feed.items[0].url)
        assertEquals("T99", feed.items[99].title)
    }

    @Test
    fun `falls back to title plus date guid and tolerates unclosed tags`() {
        val xml = "<rss><channel><title>T</title>\n" +
            "  <item><title>No link</title><pubDate>2024-02-01T00:00:00Z</pubDate><description><p>raw <br> html</description></item>\n" +
            "</channel></rss>"
        val feed = parseFeed(xml, "https://t.example/")
        assertEquals("No link|2024-02-01T00:00:00.000Z", feed.items[0].guid)
        assertNull(feed.items[0].url)
        assertEquals("raw\nhtml", feed.items[0].content)
        assertNull(feed.siteUrl)
    }

    @Test
    fun `prefers media content images inside media group`() {
        val xml = "<rss xmlns:media=\"http://search.yahoo.com/mrss/\"><channel><title>T</title>\n" +
            "  <item><title>a</title><link>https://m.example/a</link>\n" +
            "    <media:group><media:content url=\"https://m.example/v.mp4\" type=\"video/mp4\"/>\n" +
            "      <media:content url=\"https://m.example/i.jpg\" medium=\"image\"/></media:group>\n" +
            "  </item></channel></rss>"
        assertEquals("https://m.example/i.jpg", parseFeed(xml, "https://m.example/feed").items[0].imageUrl)
    }

    private fun dateAt(d: String): String? {
        val xml = "<rss><channel><title>T</title><item><title>x</title><link>https://d.example/</link><pubDate>$d</pubDate></item></channel></rss>"
        return iso(parseFeed(xml, "https://d.example/").items[0].publishedAt)
    }

    @Test
    fun `parses RFC 822 and ISO 8601 date variants`() {
        assertEquals("2024-01-01T00:00:00.000Z", dateAt("Mon, 01 Jan 2024 00:00:00 GMT"))
        assertEquals("2024-01-01T05:00:00.000Z", dateAt("Mon, 01 Jan 2024 00:00:00 EST"))
        assertEquals("2024-01-01T20:00:00.000Z", dateAt("1 Jan 2024 12:00 -0800"))
        assertEquals("2024-09-15T02:35:09.000Z", dateAt("Sunday, 15 September 2024 08:05:09 +05:30"))

        assertEquals("2024-06-01T12:34:56.789Z", dateAt("2024-06-01T12:34:56.789Z"))
        assertEquals("2024-06-01T10:34:56.000Z", dateAt("2024-06-01T12:34:56+0200"))
        assertEquals("2024-06-01T12:34:56.000Z", dateAt("2024-06-01 12:34:56"))
        assertEquals("2024-06-01T00:00:00.000Z", dateAt("2024-06-01"))

        assertNull(dateAt("yesterday-ish"))
        assertNull(dateAt(""))
    }

    @Test
    fun `decodes entities and does not re-parse decoded markup`() {
        assertEquals(
            "ABC —’…“”éÿ©€",
            htmlToText("&#65;&#x42;&#X43; &nbsp;&mdash;&rsquo;&hellip;&ldquo;&rdquo;&eacute;&yuml;&copy;&euro;"),
        )
        assertEquals("AT&T &foo; a & b & c", htmlToText("AT&T &foo; a & b &amp c"))
        assertEquals("<script>x</script>", htmlToText("<p>&lt;script&gt;x&lt;/script&gt;</p>"))
    }

    @Test
    fun `htmlToText formats blocks, lists, drops scripts, and handles empty`() {
        assertEquals(
            "a b\n\nc\n\nd\n\ntext bold tail",
            htmlToText("<div>  a\n  b </div><p>c</p><h3>d</h3>text <b>bold</b> tail"),
        )
        assertEquals(
            "Intro\n\n• One\n• Two it\n\nafter\nline",
            htmlToText("<p>Intro</p><ul>\n<li>One</li>\n<li>Two <i>it</i></li></ul>after<br/>line"),
        )
        assertEquals(
            "Hi",
            htmlToText("<style>.a{}</style><p>Hi<!-- secret --></p><script type=\"x\">var a = \"<p>\";</script>"),
        )
        assertEquals("", htmlToText(""))
        assertEquals("", htmlToText("<p> </p><br>"))
    }

    @Test
    fun `truncates summary to 400 chars on a word boundary with ellipsis`() {
        val longText = (0 until 200).joinToString(" ") { "word$it" }
        val xml = "<rss><channel><title>T</title><item><title>x</title><link>https://s.example/</link><description>$longText</description></item></channel></rss>"
        val it = parseFeed(xml, "https://s.example/").items[0]
        val summary = it.summary
        assertNotNull(summary)
        summary!!
        assertTrue(summary.length <= 400)
        assertTrue(summary.endsWith("…"))
        val body = summary.dropLast(1)
        assertTrue(Regex("word\\d+$").containsMatchIn(body))
        assertTrue(longText.startsWith(body))
    }

    @Test
    fun `discoverFeeds returns absolute deduped hrefs and honours base`() {
        val html = "<!doctype html><html><head>\n" +
            "  <link rel=\"stylesheet\" href=\"/s.css\">\n" +
            "  <link rel=\"alternate\" type=\"application/rss+xml\" title=\"RSS\" href=\"/feed.xml\">\n" +
            "  <link type='application/atom+xml' rel='alternate' href='../atom.xml?x=1&amp;y=2'>\n" +
            "  <link rel=\"alternate\" type=\"application/rss+xml\" href=\"https://example.com/feed.xml\">\n" +
            "  <link rel=\"alternate\" type=\"application/feed+json\" href=\"/feed.json\">\n" +
            "  <link rel=\"alternate\" hreflang=\"de\" href=\"/de/\">\n" +
            "  <!-- <link rel=\"alternate\" type=\"application/rss+xml\" href=\"/commented.xml\"> -->\n" +
            "  <link rel=\"alternate\" type=\"application/rss+xml; charset=utf-8\" href=\"//cdn.example.com/c.rss\" />\n" +
            "</head><body></body></html>"
        assertEquals(
            listOf(
                "https://example.com/feed.xml",
                "https://example.com/atom.xml?x=1&y=2",
                "https://cdn.example.com/c.rss",
            ),
            discoverFeeds(html, "https://example.com/blog/post.html"),
        )
        val withBase = "<head><base href=\"https://other.example/sub/\"><link rel=\"alternate\" type=\"application/atom+xml\" href=\"a.xml\"></head>"
        assertEquals(listOf("https://other.example/sub/a.xml"), discoverFeeds(withBase, "https://example.com/"))
        assertEquals(emptyList<String>(), discoverFeeds("<html><head></head></html>", "https://example.com/"))
    }

    @Test
    fun `looksLikeFeed detects feeds and rejects HTML or other documents`() {
        assertTrue(looksLikeFeed(rss2))
        assertTrue(looksLikeFeed(atom))
        assertTrue(looksLikeFeed(rdf))
        assertTrue(looksLikeFeed("  <feed xmlns=\"http://www.w3.org/2005/Atom\">"))

        assertFalse(looksLikeFeed("<!DOCTYPE html><html><head></head></html>"))
        assertFalse(looksLikeFeed("<?xml version=\"1.0\"?><svg></svg>"))
        assertFalse(looksLikeFeed("{\"version\":\"https://jsonfeed.org/version/1\"}"))
        assertFalse(looksLikeFeed(""))
        assertFalse(looksLikeFeed("<rssfoo>"))
    }
}
