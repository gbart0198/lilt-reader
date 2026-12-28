package dev.lilt

import org.junit.Assert.*
import org.junit.Test

class SyndicationTest {
    private val url = "https://example.org/blog/rss.xml"
    private fun rss(items: String) = "<rss><channel><title>News &amp; Views</title>$items</channel></rss>"

    @Test fun rssPrefersRichContentButKeepsExcerptAndIdentity() {
        val xml = rss("""<item><guid isPermaLink="false">fixed</guid><title>First</title>
            <link>posts/story</link><dc:creator>Chris</dc:creator>
            <pubDate>Thu, 1 Jan 1970 01:00:01 +0100</pubDate>
            <description>&lt;p&gt;Short &amp;amp; sweet&lt;/p&gt;</description>
            <content:encoded><![CDATA[<h2>Details</h2><p><a href="more">More</a>
              <blockquote><strong>quote</strong></blockquote><p>unfinished]]></content:encoded>
            <media:thumbnail url="thumb.jpg"/><enclosure type="image/jpeg" url="/large.jpg"/>
            </item>""")
        val parsed = parseFeed(xml, url, 123)
        assertEquals("News & Views", parsed.name)
        val story = parsed.stories.single()
        assertEquals(url, story.feedUrl)
        assertEquals("Chris", story.author)
        assertEquals(1000L, story.published)
        assertEquals("Short & sweet", story.summary)
        assertEquals("https://example.org/blog/posts/story", story.link)
        assertEquals("https://example.org/large.jpg", story.image)
        assertTrue(story.html.contains("<strong>quote</strong>"))
        assertTrue(story.html.contains("https://example.org/blog/posts/more"))
        assertEquals(story.id, parseFeed(xml.replace("posts/story", "new"), url, 789).stories.single().id)
        assertNotEquals(story.id, parseFeed(xml, "$url?other", 123).stories.single().id)
    }

    @Test fun prefixedAtomWithXhtmlAndXmlBase() {
        val xml = """<atom:feed xml:base="https://news.org/"><atom:title>Atom</atom:title>
            <atom:author><atom:name>Ada</atom:name></atom:author>
            <atom:entry xml:base="articles/"><atom:id>urn:post:one</atom:id>
              <atom:link rel="self" href="entry.xml"/><atom:link href="one"/>
              <atom:published>1970-01-01T00:00:01.123Z</atom:published>
              <atom:content type="xhtml"><div><p>Example <em>text</em></p><img src="photo.png"/></div></atom:content>
            </atom:entry></atom:feed>"""
        val story = parseFeed(xml, url, 0).stories.single()
        assertEquals("https://news.org/articles/one", story.link)
        assertEquals("https://news.org/articles/photo.png", story.image)
        assertEquals("Ada", story.author)
        assertEquals(1123L, story.published)
        assertTrue(story.html.contains("<em>text</em>"))
    }

    @Test fun rssOneAndMissingDates() {
        val xml = """<rdf:RDF><channel><title>RDF</title></channel>
            <item rdf:about="https://example.org/a"><title>A</title><dc:date>2020-01-01</dc:date></item>
            <item><title>B</title></item></rdf:RDF>"""
        val stories = parseFeed(xml, url, 123456).stories
        assertEquals(1577836800000L, stories.first().published)
        assertEquals("https://example.org/a", stories.first().link)
        assertEquals(0L, stories.last().published)
        assertEquals("", stories.last().link)
    }

    @Test fun hostileMarkupCannotRetainUnsafeTargetsOrTrackingPixels() {
        val xml = rss("""<item><link>javascript:bad()</link><title>Test</title>
            <media:content type="image/jpeg" url="https://example.org/pixel.gif"/>
            <description><![CDATA[<script>evil()</script><svg onload="bad()"></svg>
              <p style="display:none"><a href="jav&#x61;script:bad()">Keep me</a></p>
              <img width="1" src="/tiny"><img src="data:image/png,abc"><img src="http://bad.org/x">
              <img src="//cdn.example.org/ok.jpg" onerror="bad()" srcset="bad">
              <a href="https://good.org@bad.org">No credentials</a>]]></description></item>""")
        val story = parseFeed(xml, url, 999).stories.single()
        assertEquals("", story.link)
        assertEquals("https://cdn.example.org/ok.jpg", story.image)
        assertTrue(story.summary.contains("Keep me"))
        listOf("bad", "tiny", "data:", "evil", "style", "href", "srcset", "onerror").forEach {
            assertFalse(it, story.html.contains(it))
        }
    }

    @Test fun limitsAndDuplicates() {
        val item = "<item><title>Test</title><guid>0</guid><description>${"a".repeat(500)}</description></item>"
        val xml = rss(item + (0..60).joinToString("") { item.replace(">0<", ">$it<") })
        val stories = parseFeed(xml, url, 0).stories
        assertEquals(50, stories.size)
        assertEquals(50, stories.map { it.id }.distinct().size)
        assertEquals(450, stories.first().summary.length)
    }

    @Test fun rejectNonFeedsAndEmptyItems() {
        for (xml in listOf("", "<html><item>fake</item></html>", "<feed/>", rss("<item/>"))) {
            try {
                parseFeed(xml, url, 0)
                fail("Accepted $xml")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun discoveryRequiresSafeAlternate() {
        assertNull(findFeed("<a href='/rss'>RSS</a>", url))
        val html = """<link rel="alternate" type="application/rss+xml" href="data:feed">
            <link rel="ALTERNATE" type="application/atom+xml; charset=utf-8" href="atom.xml">"""
        assertEquals("https://example.org/blog/atom.xml", findFeed(html, url))
    }

    @Test fun reconstructsArticleSectionsWithoutPageFurniture() {
        val prose = "A long and winding part of the story, told with great care. ".repeat(4)
        val page = "<article><header>masthead</header><div class='post-content'><p>$prose</p></div>" +
            "<div class='ad'>shop</div><div class='post-content'><p>Last word.</p></div></article>"
        val clean = requireNotNull(extractArticle(page, url))
        assertTrue(clean.contains("Last word."))
        assertFalse(clean.contains("masthead"))
        assertFalse(clean.contains("shop"))
    }

    @Test fun discussionTeasersRetainTheLinkButNotTheUrlDump() {
        val parsed = parseFeed(rss("""<item><title>Title</title><description><![CDATA[
            <p>Article URL: <a href="https://example.org/a">https://example.org/a</a></p>
            <p>Comments URL: <a href="https://news.ycombinator.com/item?id=123">Comments</a></p>
        ]]></description></item>"""), url, 0).stories.single()
        assertTrue(parsed.html.contains("https://news.ycombinator.com/item?id=123"))
        assertEquals("Discussion on Hacker News", parsed.summary)
    }

    @Test fun articleRejectsShortAndRemovesBoilerplate() {
        assertNull(extractArticle("<article><p>Small</p></article>", url))
        val prose = "This is a paragraph with a significant amount of original reporting. ".repeat(3)
        val html = "<article><p>$prose</p><div class='related-posts'>spam</div><p>$prose</p><footer>spam</footer></article>"
        val article = requireNotNull(extractArticle(html, url))
        assertTrue(article.contains("original reporting"))
        assertFalse(article.contains("spam"))
    }

    private val report = "Researchers measured the temperature of the lake every morning for six weeks. The results surprised the team."

    @Test fun scienceSectionsKeepInlineMarkupAndParagraphsOnce() {
        val html = """<main><div class="c-article-body"><section class="c-article-section">
            <h2>Results</h2><div class="c-article-section__content">
            <div class="Para"><span>Researchers</span> measured <em>lake temperatures</em> daily for six weeks.</div>
            <div class="Para">See the <a href="/data">data</a> for the <strong>final</strong> week of the experiment.</div>
            </div></section><section class="references"><p>unrelated citation</p></section></div></main>"""
        val result = requireNotNull(extractArticle(html, url))
        assertEquals(2, org.jsoup.Jsoup.parse(result).select("p").size)
        assertTrue(result.contains("<em>lake temperatures</em>"))
        assertTrue(result.contains("https://example.org/data"))
        assertTrue(result.contains("<strong>final</strong>"))
        assertFalse(result.contains("unrelated"))
    }

    @Test fun shortReportExcludesInvisibleAndNonArticleContent() {
        val page = """<article><p>$report</p><script>secret</script><template>secret</template>
            <div style="color:red; display: none !important">secret</div>
            <p aria-hidden="true">secret</p><div class="visually-hidden">secret</div>
            <div class="related_stories">secret</div><p><a href="/">secret navigation</a></p></article>"""
        val result = requireNotNull(extractArticle(page, url))
        assertTrue(result.contains("six weeks"))
        assertFalse(result.contains("secret"))
    }

    @Test fun rejectGatesChallengesAndListings() {
        val story = "<article><p>$report</p></article>"
        for (gate in listOf("<div class='paywall'>Locked</div>", "<form>Sign in to continue</form>",
            "<h1>Verify you are human</h1>", "<h1>Page not found</h1>", story)) {
            assertNull(gate, extractArticle(gate + story, url))
        }
        assertNull(extractArticle("<article hidden><p>$report</p></article>", url))
    }

    @Test fun keepsPublisherCategories() {
        val item = parseFeed(rss("""<item><title>A</title><category><![CDATA[US politics]]></category>
            <category>Policy &amp; Law</category><category>US politics</category></item>"""), url, 0).stories.single()
        assertEquals("US politics\nPolicy & Law", item.tags)
        val entry = parseFeed("""<feed><title>F</title><entry><title>B</title><id>1</id>
            <category term="tech"/><category term="x" label="Science"/></entry></feed>""", url, 0).stories.single()
        assertEquals("tech\nScience", entry.tags)
    }
}
