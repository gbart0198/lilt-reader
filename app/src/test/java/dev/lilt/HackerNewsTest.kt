package dev.lilt

import org.junit.Assert.*
import org.junit.Test

class HackerNewsTest {
    private val payload = """{"id":1,"children":[
        {"id":2,"author":"a","text":"oldest","children":[{"id":5,"author":"d","text":"answer","children":[]}]},
        {"id":3,"author":"b","text":"middle","children":[]},
        {"id":4,"author":"c","text":"newest","children":[]}]}"""

    @Test fun topCommentsComeFirstWithTheirReplies() {
        val order = parseRanking("""{"id":1,"kids":[4,2,9]}""")
        assertEquals(listOf("4", "2", "9"), order)
        val talk = parseDiscussion(payload, "1", order)
        assertEquals(listOf("4", "2", "5", "3"), talk.replies.map { it.id })
        assertEquals(1, talk.replies[1].descendants)
        assertEquals(listOf("2", "5", "3", "4"), parseDiscussion(payload, "1").replies.map { it.id })
        assertTrue(parseRanking("""{"id":1}""").isEmpty())
    }

    @Test fun knowsStoriesThatOnlyPointElsewhere() {
        fun story(feed: String, summary: String = "") = Story("1", feed, "T", "https://example.org/a", summary)
        assertTrue(fromHackerNews(story("https://hnrss.org/frontpage")))
        assertTrue(fromHackerNews(story("https://example.org/feed", "Discussion on Hacker News Points: 3")))
        assertFalse(fromHackerNews(story("https://example.org/hnrss.org")))
    }

    private val page = "https://example.org/a/b"
    @Test fun prefersThePictureMadeForLinks() {
        assertEquals("https://example.org/card.png", pagePicture("""<head><meta property="og:image" content="/card.png"></head><body><img src="/x.jpg"></body>""", page))
        assertEquals("https://example.org/t.png", leadImage("""<meta name="twitter:image" content="https://example.org/t.png">""", page))
        assertEquals("https://example.org/google-pixel-9.jpg", leadImage("""<meta property="og:image" content="/google-pixel-9.jpg">""", page))
        assertNull(leadImage("<title>None</title>", page))
    }

    @Test fun otherwiseTakesAPictureFromTheStoryAndNotItsFurniture() {
        val html = """<header><img src="/banner.jpg"></header><main><img src="/logo.png"><img class="avatar" src="/me.jpg">
            <img src="/tiny.jpg" width="40"><img src="/chart.svg"><img src="/photo.jpg" width="900"></main>"""
        assertEquals("https://example.org/photo.jpg", pagePicture(html, page))
        val badges = (1..15).joinToString("") { "<img src='/badge$it.png'>" }
        assertEquals("https://example.org/apple-silicon-die.jpg", pagePicture("<article><header>$badges<img src='/apple-silicon-die.jpg'></header></article>", page))
        assertNull(pagePicture("<main><img src='/site-logo.png'></main>", page))
    }
}
