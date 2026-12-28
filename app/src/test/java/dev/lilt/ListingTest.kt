package dev.lilt

import org.junit.Assert.*
import org.junit.Test

class ListingTest {
    private val page = asPage("https://www.example.com/engineering")

    @Test fun readsAnIndexAndLeavesTheRestOfThePage() {
        val html = """<html><head><meta property="og:site_name" content="Example"><title>Engineering</title></head><body>
            <nav><a href="/engineering/not-a-story-but-a-menu">Look at the menu</a></nav>
            <a href="/products/large-widget-for-teams"><h3>Our large widget for teams</h3></a>
            <main>
            <article><a href="/engineering/faster-builds"><img src="/a.png"><h3>How we made builds faster</h3></a>
              <p>We cut the build from an hour to a minute with three small changes.</p><time datetime="2026-12-17">x</time></article>
            <article><h3>Rust in the hot path</h3><span>Dec 3, 2026</span><a href="/engineering/rust">Read more</a></article>
            <article><a href="/engineering/sharding">Sharding a very old database</a> <a href="/engineering/sharding#c">Comments</a></article>
            <a href="/engineering/tag/rust">All stories about Rust</a><a href="https://other.com/engineering/x-y-z">Someone else entirely</a>
            </main><footer><a href="/engineering/privacy-policy-for-everyone">Privacy policy here</a></footer></body></html>"""
        val parsed = parsePage(html, page)
        assertEquals("Example", parsed.name)
        assertEquals(listOf("How we made builds faster", "Rust in the hot path", "Sharding a very old database"), parsed.stories.map { it.title })
        val (first, second, third) = parsed.stories
        assertEquals("https://www.example.com/engineering/faster-builds", first.link)
        assertEquals("https://www.example.com/a.png", first.image)
        assertTrue(first.summary.startsWith("We cut the build"))
        assertEquals(1_797_465_600_000L, first.published)
        assertEquals(writtenDate("2026-12-03"), second.published)
        assertEquals(0L, third.published)
        assertEquals(page, first.feedUrl)
    }

    @Test fun readsWrittenDates() {
        for (text in listOf("Dec 3, 2026", "by Ann December 3 2026", "3 Dec 2026", "Published 2026-12-03 in Go"))
            assertEquals(text, 1_796_256_000_000L, writtenDate(text))
        assertEquals(0L, writtenDate("Version 2026"))
    }

    @Test fun refusesPagesWithoutAList() {
        assertThrows(IllegalArgumentException::class.java) { parsePage("<p>Just an <a href='/a/b'>ordinary page</a></p>", page) }
        assertThrows(IllegalArgumentException::class.java) { parsePage("<title>Just a moment...</title>", page) }
    }

    @Test fun followsRobotRules() {
        val rules = "User-agent: *\nDisallow: /private\nAllow: /private/blog\nDisallow: /*?page=\n\nUser-agent: badbot\nUser-agent: other\nDisallow: /"
        assertTrue(robotsAllow(rules, "/engineering"))
        assertFalse(robotsAllow(rules, "/private/x"))
        assertTrue(robotsAllow(rules, "/private/blog/1"))
        assertFalse(robotsAllow(rules, "/blog?page=2"))
        assertFalse(robotsAllow("User-agent: Lilt\nDisallow: /\n\nUser-agent: *\nAllow: /", "/a"))
        assertTrue(robotsAllow("", "/a"))
        assertTrue(robotsAllow("User-agent: *\nDisallow:", "/a"))
        assertFalse(robotsAllow("User-agent: *\nDisallow: /a$", "/a"))
        assertTrue(robotsAllow("User-agent: *\nDisallow: /a$", "/ab"))
    }

    private val words = "A standalone paragraph with plenty of words about databases and their many indexes. ".repeat(3)
    private fun article(body: String) = blocks(Story("1", "f", "T", "https://example.com/p", html =
        extractArticle("<article><p>$words</p>$body<p>$words</p></article>", "https://example.com/p")!!))

    @Test fun keepsTablesCaptionsAndCode() {
        val parts = article("""<table><thead><tr><th>Name</th><th>Time</th></tr></thead><tr><td>Old <b>way</b></td><td>9 s</td></tr></table>
            <figure><img src="/chart.png" alt="Chart"><figcaption>Latency over time</figcaption></figure>
            <table><tr><td class="gutter">1</td><td><pre>let a = 1;
  let b = 2;</pre></td></tr></table><hr>""")
        val table = parts.single { it.table.isNotEmpty() }
        assertTrue(table.headed)
        assertEquals(listOf("Name|Time", "Old way|9 s"), table.table.map { row -> row.joinToString("|") { cell -> cell.joinToString("") { it.text } } })
        assertEquals("https://example.com/chart.png", parts.single { it.image.isNotEmpty() }.image)
        assertEquals("Latency over time", parts.single { it.caption }.runs.joinToString("") { it.text })
        assertEquals("let a = 1;\n  let b = 2;", parts.single { it.pre }.runs.joinToString("") { it.text })
        assertTrue(parts.any { it.rule })
    }

    @Test fun keepsDrawingsAndKnownEmbedsOnly() {
        val bars = (1..5).joinToString("") { "<rect x='$it' y='0' width='9' height='40' onclick='x()' fill='currentColor'/>" }
        val parts = article("""<svg viewBox="0 0 24 24"><path d="M0 0"/></svg>
            <svg viewBox="0 0 400 200"><script>bad()</script><linearGradient id="g"/>$bars</svg>
            <iframe src="https://datawrapper.dwcdn.net/abc/1/" title="Prices by year"></iframe>
            <iframe src="https://ads.example.net/slot"></iframe><iframe src="https://ads.example.net/2" title="3rd party ad content"></iframe><iframe src="https://cdn.example.com/map" title="Map of every site"></iframe><iframe src="//www.youtube.com/embed/xyz"></iframe>""")
        val drawing = parts.single { it.image.isNotEmpty() }.image
        val svg = String(java.util.Base64.getDecoder().decode(drawing.removePrefix(DRAWING)))
        assertTrue(svg, svg.contains("viewBox=\"0 0 400 200\"") && svg.contains("linearGradient"))
        assertFalse(svg, svg.contains("script") || svg.contains("onclick") || svg.contains("currentColor"))
        assertEquals(listOf("Prices by year", "Map of every site", "Video"), parts.filter { it.embed.isNotEmpty() }.map { it.alt })
    }

    @Test fun namesChartsItCannotDraw() {
        val bars = (0..7).joinToString("") { "<div><span>${it}0k</span></div>" }
        val parts = article("""<h2>Speed<a href="#s">#</a></h2><figure><div role="img" aria-label="Requests by month">$bars</div><figcaption>Growth</figcaption></figure>""")
        assertEquals(listOf("Requests by month"), parts.filter { it.embed.isNotEmpty() }.map { it.alt })
        val text = parts.flatMap { it.runs }.joinToString("") { it.text }
        assertFalse(text, "10k" in text || "#" in text)
        assertTrue("Growth" in text)
    }

    @Test fun leavesEmojiAloneAndRefusesForgedMarks() {
        val parts = article("""<p>We shipped it <span role="img" aria-label="rocket">🚀</span> today</p>
            <p><a href="https://evil.example" data-embed="Sign in again">here</a></p><img src="data:image/svg+xml;base64,AAAA">""")
        assertTrue(parts.none { it.embed.isNotEmpty() || it.image.isNotEmpty() })
        assertTrue(parts.any { part -> part.runs.joinToString("") { it.text } == "We shipped it 🚀 today" })
    }

    @Test fun tallCellsKeepTheirColumn() {
        val table = article("<table><tr><th>A</th><th>B</th></tr><tr><td rowspan='2'>x</td><td>1</td></tr><tr><td>2</td></tr></table>")
            .single { it.table.isNotEmpty() }.table
        assertEquals(listOf("A|B", "x|1", "|2"), table.map { row -> row.joinToString("|") { cell -> cell.joinToString("") { it.text } } })
    }

    @Test fun findsLazyPictures() {
        val parts = article("""<img src="data:image/gif;base64,R0" data-src="/real.jpg">
            <picture><source srcset="/s.webp 400w, /m.webp 1200w, /l.webp 4000w"><img src="/placeholder.gif"></picture>
            <figure><noscript><img src="/spare.png"></noscript></figure>""")
        assertEquals(listOf("real.jpg", "m.webp", "spare.png"), parts.filter { it.image.isNotEmpty() }.map { it.image.substringAfterLast('/') })
    }
}
