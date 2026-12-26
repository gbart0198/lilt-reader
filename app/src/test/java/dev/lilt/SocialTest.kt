package dev.lilt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialTest {
    @Test fun combinesDestinationsAndVisibleTextInOrder() {
        val posts = findPosts(
            "https://mobile.twitter.com/alice/status/123/photo/1?s=20#x",
            """
                <a href="https://www.x.com/i/web/status/123">duplicate</a>
                <a href="https://old.reddit.com/r/Kotlin/comments/AbC/title/def/?context=3">comment</a>
                <p>Also (https://X.com/bob/status/456).</p>
            """,
            "https://redd.it/abc and https://www.reddit.com/comments/xyz/!"
        )
        assertEquals(listOf(
            PostRef("X", "x:123", "https://x.com/i/web/status/123", "@alice"),
            PostRef("Reddit", "reddit:abc", "https://www.reddit.com/comments/abc/", "r/Kotlin"),
            PostRef("X", "x:456", "https://x.com/i/web/status/456", "@bob"),
            PostRef("Reddit", "reddit:xyz", "https://www.reddit.com/comments/xyz/")
        ), posts)
    }

    @Test fun ignoresNonDestinationsAndDisguisedLinks() {
        val url = "https://x.com/a/status/123"
        val html = """
            <script>open('$url')</script><style>/* $url */</style>
            <img src="$url" alt="$url"><!-- $url -->
            <a href="javascript:open('$url')">$url</a>
            <a href="https://twitter.com/intent/tweet?url=$url">share</a>
            <a href="https://127.0.0.1/?next=$url">redirect</a>
        """
        assertTrue(findPosts("https://t.co/foo", html, "https://example.org/?target=$url").isEmpty())
        for (bad in listOf("https://x.com/profile", "https://reddit.com/r/test",
            "https://reddit.com/r/test/s/token", "https://i.redd.it/abc.jpg",
            "https://x.com.evil.org/a/status/123", "https://user@x.com/a/status/123",
            "https://x.com:8000/a/status/123", "custom://x.com/a/status/123",
            "https://x.com/a/status/123bad", "https://reddit.com/comments/abc/../def",
            "https://x.com/a/status/%31", "https://[invalid")) {
            assertTrue(bad, findPosts(bad, "", "").isEmpty())
        }
    }

    @Test fun boundsWorkAndCountsOnlyUniquePosts() {
        val summary = (1..30).joinToString(" ") { "https://redd.it/$it https://redd.it/$it" }
        assertEquals((1..12).map { "reddit:$it" }, findPosts("", "", summary).map { it.key })
        assertTrue(findPosts("", "a".repeat(100000) + " https://redd.it/abc", "").isEmpty())
    }

    @Test fun groupsByKeyAndRanksIndependentCoverageBeforeRecency() {
        val x = findPosts("https://twitter.com/i/status/123", "", "").single()
        val reddit = findPosts("https://m.reddit.com/comments/123", "", "").single()
        val other = findPosts("https://new.reddit.com/comments/abc", "", "").single()
        val old = Story("a", "feed1", "old", "", published = 1)
        val second = old.copy(id = "b", feedUrl = "feed2", published = 2)
        val recent = old.copy(id = "c", published = 3)
        val groups = groupPosts(listOf(
            recent to listOf(reddit), old to listOf(x, reddit, x, other),
            second to listOf(x.copy(url = "https://x.com/a/status/123")), old to listOf(x)
        ))
        assertEquals(listOf(
            Coverage(x, listOf(second, old), 2),
            Coverage(reddit, listOf(recent, old), 1),
            Coverage(other, listOf(old), 1)
        ), groups)
        assertTrue(groupPosts(emptyList()).isEmpty())
    }
}
