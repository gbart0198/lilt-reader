package dev.lilt

import org.junit.Assert.*
import org.junit.Test

class ScoutTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L
    private fun story(id: String, feed: String, title: String) =
        Story(id, feed, title, "https://example.org/$id", published = now)
    private fun choose(history: List<Story> = emptyList(), scouts: List<Scout> = emptyList(), feeds: List<Feed> = catalog) =
        scout(Profile(history, feeds), feeds.filter { !it.followed }, scouts.associateBy { it.url }, now)

    @Test fun listingIsUsable() {
        assertTrue(catalog.size > 350)
        assertEquals(catalog.size, catalogUrls.size)
        assertEquals(catalog.size, catalog.map { it.name }.distinct().size)
        assertTrue(catalog.all { it.url.startsWith("https://") && it.topic.isNotEmpty() && it.url == it.url.trim() })
        assertTrue(topics.containsAll(starters))
        assertTrue(catalog.any { it.name == "The Atlantic" })
    }

    @Test fun aNewReaderGetsAFewFeedsFromEveryTopic() {
        val first = choose()
        assertEquals(24, first.size)
        assertEquals(topics.toSet(), first.map { it.topic }.toSet())
    }

    @Test fun rotationReachesEverythingWithoutRepeating() {
        var scouts = listOf<Scout>()
        val met = mutableSetOf<String>()
        repeat((catalog.size + 23) / 24) {
            val batch = choose(scouts = scouts)
            assertTrue(batch.none { it.url in met })
            met += batch.map { it.url }
            scouts = scouts + batch.map { Scout(it.url, checkedAt = now, nextAt = now + day) }
        }
        assertEquals(catalogUrls, met)
        assertTrue(choose(scouts = scouts).isEmpty())
    }

    @Test fun interestSteersMostRequestsButNotAll() {
        val food = catalog.first { it.topic == "Food" }
        val likes = (1..3).map { story("l$it", food.url, "A better soup recipe $it").copy(liked = true, reactedAt = now) }
        val batch = choose(likes)
        assertTrue(food in batch)
        assertTrue(batch.count { it.topic == "Food" } >= 4)
        assertTrue(batch.map { it.topic }.distinct().size > 8)
    }

    @Test fun feedsThatKeepMissingRestForAMonth() {
        val politics = catalog.filter { it.topic == "Politics" }
        val turned = (1..4).map { story("d$it", "x", "Senate election $it").copy(dismissed = true, reactedAt = now + it) }
        assertTrue(choose(turned, politics.map { Scout(it.url, checkedAt = now - 5 * day) }).none { it.topic == "Politics" })
        assertTrue(choose(turned, politics.map { Scout(it.url, checkedAt = now - 31 * day) }).any { it.topic == "Politics" })
        val dull = catalog[5]
        assertFalse(dull in choose(scouts = listOf(Scout(dull.url, checkedAt = now - 3 * day, shown = 20))))
    }

    @Test fun waitsLongerForQuietUnchangedAndFailingFeeds() {
        val s = Scout("a")
        val hourly = (0..7).map { story("$it", "a", "t").copy(published = now - it * day / 24) }
        val weekly = hourly.mapIndexed { i, x -> x.copy(published = now - i * 7 * day) }
        assertEquals(now + day / 12, s.checked(now, hourly).nextAt)
        assertEquals(now + 2 * day, s.checked(now, weekly).nextAt)
        val quiet = s.checked(now, hourly, "tag").checked(now + day, null)
        assertEquals("tag", quiet.etag)
        assertEquals(now + day + day / 8, quiet.nextAt)
        val failed = s.failed(now)
        assertEquals(now + day / 4, failed.nextAt)
        assertEquals(now + day / 2, failed.failed(now).nextAt)
        assertEquals(0, s.unreachable(now).fails)
    }
}
