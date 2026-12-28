package dev.lilt

import org.junit.Assert.*
import org.junit.Test

class NewslettersTest {
    @Test fun findsTheFeedBehindSharedAddresses() {
        val feed = "https://betterengineers.substack.com/feed"
        listOf("https://betterengineers.substack.com", "https://betterengineers.substack.com/p/and?utm_source=x",
            "https://open.substack.com/pub/betterengineers/p/and?r=1", feed).forEach { assertEquals(feed, substackFeed(it)) }
        assertNull(substackFeed("https://substack.com/home/post/p-1"))
        assertNull(substackFeed("https://newsletter.pragmaticengineer.com/feed"))
        assertTrue(isProfile("https://substack.com/@noahpinion"))
        val page = """x "primaryPublication":{"id":35345,"subdomain":"noahpinion","custom_domain":"www.noahpinion.blog"} y"""
        assertEquals("https://noahpinion.substack.com/feed", profileFeed(page))
        assertEquals("https://noahpinion.substack.com/feed", profileFeed(page.replace("\"", "\\\"")))
    }

    @Test fun understandsNames() {
        assertEquals("https://betterengineers.substack.com/feed", newsletterNamed("better engineer", catalog))
        assertEquals("https://newsletter.pragmaticengineer.com/feed", newsletterNamed("Pragmatic Engineer", catalog))
        assertEquals("https://someoneelse.substack.com/feed", newsletterNamed("Someone Else", catalog))
        assertEquals("https://substack.com/@ada", newsletterNamed("@ada", catalog))
        assertNull(newsletterNamed("example.com", catalog))
        assertEquals("https://next.substack.com/feed", newsletterNamed("Next", catalog))
        assertTrue(sameName("better engineer", "Better Engineers"))
        assertFalse(sameName("The Bulwark", "Bulwark Capital"))
        assertFalse(sameName("Letters", "Tender Tales"))
    }

    private fun item(slug: String, end: String) = """<item><title>$slug</title><link>https://a.substack.com/p/$slug</link>
        <category>Design</category><content:encoded><![CDATA[<p>Hello there reader.</p>
        <p class="button-wrapper"><a class="button primary" href="https://a.substack.com/subscribe">Subscribe now</a></p>
        <p class="button-wrapper"><a class="button primary" href="https://forms.example/1">Take the survey</a></p>$end]]></content:encoded></item>"""

    @Test fun marksPreviewsAndDropsPrompts() {
        val more = "<p>And then&#8230;</p><p>  <a href=\"https://a.substack.com/p/paid\">  Read more </a></p>"
        fun feed(generator: String) = parseFeed("<rss><channel><title>A</title><generator>$generator</generator>" +
            item("free", "") + item("paid", more) + "</channel></rss>", "https://a.substack.com/feed", 0).stories
        val (free, paid) = feed("Substack")
        assertFalse(free.preview)
        assertTrue(paid.preview)
        assertEquals("Design\n$PREVIEW", paid.tags)
        assertFalse(free.html, "Subscribe" in free.html)
        assertTrue("Take the survey" in free.html)
        assertTrue(feed("WordPress").none { it.preview })
    }

    @Test fun asksOnlySomeNewslettersAtOnce() {
        assertTrue(catalog.count { isSubstack(it.url) } > 80)
        val now = 1_800_000_000_000L
        val batch = scout(Profile(emptyList(), catalog), catalog.filter { isSubstack(it.url) }, emptyMap(), now)
        assertEquals(8, batch.size)
    }

    @Test fun knowsOneUploadUnderTwoAddresses() {
        val upload = "8a2f1c0e-1234-4cde-9abc-1234567890ab_1200x800.png"
        assertTrue(samePicture("https://substackcdn.com/image/fetch/w_1456/https%3A%2F%2Fbucket.example%2Fimages%2F$upload",
            "https://substackcdn.com/image/fetch/h_600/https%3A%2F%2Fbucket.example%2Fimages%2F$upload"))
        assertFalse(samePicture("https://a.example/1/photo.jpg", "https://a.example/2/photo.jpg"))
    }
}
