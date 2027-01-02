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

    @Test fun onlyBigStoriesReachTheInbox() {
        fun story(feed: String, points: Int) = Story("1", feed, "T", "https://example.org/a", points = points)
        assertFalse(belongsInInbox(story(HACKER_NEWS, 299)))
        assertTrue(belongsInInbox(story(HACKER_NEWS, 300)))
        assertFalse(belongsInInbox(story(HACKER_NEWS_OWN, 0)))
        assertTrue(belongsInInbox(story("https://example.org/feed", 0)))
        assertEquals("https://hnrss.org/newest?points=300", inboxAddress(HACKER_NEWS))
        assertEquals("https://example.org/feed", inboxAddress("https://example.org/feed"))
        assertTrue(catalog.any { it.url == HACKER_NEWS })
    }

    @Test fun readsVotesEvenBelowALongQuestion() {
        val long = "Points: 9 are made here. " + "words ".repeat(200)
        fun feed(body: String) = """<rss version="2.0"><channel><title>HN</title><item><title>T</title><description><![CDATA[$body]]></description>
            <link>https://news.ycombinator.com/item?id=5</link><comments>https://news.ycombinator.com/item?id=5</comments></item></channel></rss>"""
        fun read(body: String) = parseFeed(feed(body), HACKER_NEWS, 0L).stories.single().points
        assertEquals(353, read("<p>$long</p><hr><p>Points: 353</p>\n<p># Comments: 93</p>"))
        assertEquals(0, read("<p>No votes</p>"))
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
