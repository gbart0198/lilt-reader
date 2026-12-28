package dev.lilt

import org.junit.Assert.*
import org.junit.Test

class ReadingTest {
    @Test fun mapsCommentReferencesWithoutMistakingAnExternalStoryForTheThread() {
        val post = "https://example.org/article"
        val thread = "https://news.ycombinator.com/item?id=591"
        val xml = """<rss><channel><item><title>Example</title><link>$post</link>
            <comments>$thread</comments><description>A story.</description></item></channel></rss>"""
        val entry = parseFeed(xml, "https://example.org/rss", 0).stories.single()
        assertEquals(post, entry.link)
        assertEquals("591", discussionId(entry.link, entry.html))
        assertEquals("591", discussionId(thread, ""))
        listOf("https://news.ycombinator.com.evil.org/item?id=123", "$thread&id=1",
            "https://news.ycombinator.com/item?id=123%2F4", "https://example.org/").forEach {
            assertNull(itemId(it))
        }
    }

    @Test fun conversationIgnoresDeletedTextAndPreservesReplies() {
        val payload = """{"id":1,"children":[
          {"id":2,"author":"Ada","text":"<p>One &amp; two.</p><script>bad()</script>","children":[
          {"id":3,"author":null,"text":"private","children":[
          {"id":4,"author":"Bo","text":"This is a reply."}]}]},
          {"id":2,"author":"Eve","text":"duplicate"}]}"""
        val thread = parseDiscussion(payload, "1")
        assertEquals(listOf("2", "4"), thread.replies.map { it.id })
        assertEquals(2, thread.replies.last().depth)
        assertEquals("One & two.", thread.replies.first().text)
        assertThrows(IllegalArgumentException::class.java) { parseDiscussion(payload, "10") }
        val many = (1..160).joinToString { """{"id":$it,"author":"A","text":"ok"}""" }
        val limited = parseDiscussion("""{"id":900,"children":[$many]}""", "900")
        assertEquals(120, limited.replies.size)
        assertTrue(limited.limited)
    }

    @Test fun observesRefusalsRetryAfterAndPerHostSpacing() {
        val saved = mutableMapOf<String, Long>()
        fun budget() = ReadBudget({ saved[it] ?: 0L }, { site, time -> saved[site] = time })
        val host = "example.org"
        budget().begin(host, 50)
        assertThrows(ReadDeclined::class.java) { budget().begin(host, 1000) }
        budget().begin("other.example.org", 1000)
        budget().begin(host, 15_051)
        assertThrows(ReadDeclined::class.java) { budget().finish(host, 429, "7200", 16_000) }
        assertThrows(ReadDeclined::class.java) { budget().begin(host, 7_210_000) }
        budget().begin(host, 7_216_001)
        assertEquals(86_400_000L, pauseUntil(403, null, 0L))
        assertEquals(172_800_000L, pauseUntil(503, "Sat, 3 Jan 1970 00:00:00 GMT", 0L))
        assertEquals(3_600_000L, pauseUntil(429, "0", 0L))
    }

    @Test fun noSocialPollingOrThreadScraping() {
        listOf("x.com", "mobile.twitter.com", "t.co", "old.reddit.com", "i.redd.it", "pbs.twimg.com").forEach {
            assertTrue(socialHost(it))
            assertFalse(canRequestArticle("https://$it/test"))
        }
        assertFalse(canRequestArticle("https://news.ycombinator.com/item?id=1"))
        assertFalse(canRequestArticle("https://www.sciencealert.com/private"))
        assertTrue(canRequestArticle("https://www.example.org/a"))
        assertTrue(canRequestArticle("https://hn.algolia.com/api/v1/items/1"))
    }

    @Test fun structuralClassesAreNotAutomaticallyReaderChrome() {
        val snippet = "A long standalone paragraph about the return of the Arctic tern. ".repeat(4)
        val result = extractArticle("""<body class="has-sidebar">
            <article class="tag-social"><p>$snippet</p></article></body>""", "https://example.org")
        assertTrue(result?.contains("Arctic tern") == true)
        assertTrue(challengePage("<title>Just a moment...</title>"))
        assertFalse(challengePage("<article>Regular news</article>"))
    }

    private val prose = (1..14).joinToString("") { "<p>${"Paragraph $it says something worth reading about tides. ".repeat(6)}</p>" }
    private fun read(html: String) = extractArticle(html, "https://example.org/a")

    @Test fun showsButNeverKeepsPagesThatOptOutOfCopies() {
        val page = """<html><head><meta name="robots" content="index, noarchive"></head><body><article>$prose</article></body></html>"""
        assertFalse(mayKeep(page))
        assertTrue(mayKeep(page.replace("noarchive", "follow")))
        assertTrue("Paragraph 8" in read(page)!!)
    }

    @Test fun aPaywallNameIsNoGateWhenThePublisherSaysTheStoryIsFree() {
        val marked = "<main><div class='body__inner-container'>${prose.replace("<p>", "<p class='paywall'>")}</div>" +
            "<aside></aside><div class='PaywallModal__paywall-modal'>Subscribe to continue reading</div></main>"
        fun page(free: String) = """<script type="application/ld+json">{"isAccessibleForFree":$free}</script>$marked"""
        val text = read(page("true"))!!
        assertTrue("Paragraph 8" in text)
        assertFalse("Subscribe" in text)
        assertNull(read(page("false")))
        assertNull(read(marked))
    }

    @Test fun aLayoutNameDoesNotHideTheStory() {
        val text = read("""<div class="content--with-sidebar">$prose<div class="sidebar"><p>Our newsletter is lovely and you should have it.</p></div></div>""")!!
        assertTrue("Paragraph 1 " in text)
        assertFalse("lovely" in text)
    }

    @Test fun aListOfStoriesIsNotAStory() {
        val cards = (1..9).joinToString("") { "<article><h3><a href='/$it'>Story number $it</a></h3><p>A teaser that goes on for quite a while about story $it here.</p></article>" }
        assertNull(read("<main>$cards</main>"))
    }

    @Test fun subscriberStoriesAreLeftToTheirPage() {
        val page = """<title>Tides explained</title><script type="application/ld+json">{"isAccessibleForFree": false}</script><article>$prose</article>"""
        assertNull(read(page))
        assertNotNull(extractArticle(page, "https://example.org/a", seen = true))
        assertNull(read("<article>$prose</article><div class='paywall-overlay'>Join us</div>"))
        val menu = "<ul><li class='paywall-login'>Log in</li></ul>"
        assertNotNull(read("$menu<article>$prose</article>"))
        assertFalse(articleSeen(page, "https://example.org/a", "Tides, explained")!!.keep)
        assertNull(articleSeen(page, "https://example.org/a", "Completely different headline"))
    }

    @Test fun commentsNeverJoinTheStory() {
        val talk = (1..20).joinToString("") { "<p>${"I disagree with everything written here today. ".repeat(6)}</p>" }
        assertFalse("disagree" in read("<div class='entry-content'>$prose</div><div class='comments'>$talk</div>")!!)
    }

    @Test fun theTitleIsNotRepeated() {
        val story = Story("1", "f", "Tides, explained", "https://example.org/a", html = "<h2>Tides explained</h2><p>Text.</p><h2>More</h2><p>End.</p>")
        assertEquals(listOf("Text.", "More", "End."), blocks(story).map { part -> part.runs.joinToString("") { it.text } })
    }
}
