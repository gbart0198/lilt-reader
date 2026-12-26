package dev.lilt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryTest {
    private val now = 1_800_000_000_000L
    private val feeds = listOf(
        Feed("a", "Aeon", "Culture"),
        Feed("b", "Orbit", "Science"),
        Feed("c", "Lens", "Culture")
    )
    private fun story(id: String, feed: String, title: String = id) =
        Story(id, feed, title, "https://example.org/$id", published = now)

    @Test fun customHistoryConnectsSummaryToTitleAcrossTopics() {
        val history = story("1", "custom", "Travel").copy(summary = "Antarctic ice", readAt = now, openedAt = now)
        val candidates = listOf(story("2", "a", "Painting"), story("3", "b", "Antarctic research"))
        val sources = feeds + Feed("custom", "My blog", "Travel", true)
        assertEquals("2", discover(candidates, sources, now).first().story.id)
        val pick = discover(candidates + history, sources, now).first()
        assertEquals("3", pick.story.id)
        assertEquals("Because you read My blog", pick.reason)
        val saved = history.copy(readAt = 0, openedAt = 0, saved = true)
        assertEquals("3", discover(candidates + saved, feeds, now).first().story.id)
    }

    @Test fun subscriptionAlonePromotesRelatedFeeds() {
        val sources = feeds.map { it.copy(followed = it.url == "a") }
        val picks = discover(listOf(story("1", "b"), story("2", "c"), story("3", "a")), sources, now)
        assertEquals(listOf("2", "1"), picks.map { it.story.id })
        assertEquals("More in Culture", picks.first().reason)
    }

    @Test fun customSubscriptionsTeachBeforeOpeningAnything() {
        val sources = feeds + Feed("custom", "Wildlife", "Personal", true)
        val subscribed = story("1", "custom", "Humpback whales near Antarctica")
        val stories = listOf(subscribed, story("2", "a", "Robotics"), story("3", "b", "Whales in the wild"))
        val pick = discover(stories, sources, now).first()
        assertEquals("3", pick.story.id)
        assertEquals("Related to your feeds", pick.reason)
    }

    @Test fun filtersHistoryOrphansAndSyndicatedCopies() {
        val stories = listOf(
            story("1", "a", "Hello world!"), story("2", "b", "HELLO — world"),
            story("3", "b").copy(link = "http://www.example.org/9/?utm_source=abc#top"),
            story("9", "a"),
            story("4", "b").copy(readAt = now, openedAt = now), story("5", "c").copy(saved = true),
            story("6", "a").copy(dismissed = true), story("7", "gone"),
            story("8", "c").copy(link = "https://example.org/4")
        )
        val ids = discover(stories, feeds, now).map { it.story.id }
        assertEquals(2, ids.size)
        assertEquals(1, ids.count { it == "1" || it == "2" })
        assertEquals(1, ids.count { it == "3" || it == "9" })
        assertTrue(discover(stories, emptyList(), now).isEmpty())
    }

    @Test fun likedTopicOutranksOpenedTopicAndKeepsItsSource() {
        val sources = feeds + Feed("d", "Sky", "Science") + Feed("e", "Arts", "Culture")
        val history = listOf(
            story("1", "a").copy(liked = true),
            story("2", "c").copy(readAt = now, openedAt = now),
            story("3", "b").copy(readAt = now, openedAt = now),
            story("4", "b").copy(readAt = now, openedAt = now)
        )
        val picks = discover(history + listOf(story("5", "d"), story("6", "e")), sources, now)
        assertEquals(listOf("6", "5"), picks.map { it.story.id })
        assertEquals("Because you liked Aeon", picks.first().reason)
    }

    @Test fun likedTermsBeatMultipleOpenedMatchesWithoutSaturation() {
        val liked = "Copper silver bronze nickel"
        val opened = "Willow pine cedar maple"
        val history = listOf(
            story("1", "a", liked).copy(liked = true),
            story("2", "b", opened).copy(readAt = now, openedAt = now),
            story("3", "b", opened + " forest").copy(readAt = now, openedAt = now),
            story("4", "b", "Copper wire").copy(readAt = now, openedAt = now)
        )
        val sources = feeds + Feed("d", "Weekly", "News")
        val candidates = listOf(story("5", "d", "$opened trees"), story("6", "d", "$liked coins"))
        val pick = discover(history + candidates, sources, now).first()
        assertEquals("6", pick.story.id)
        assertEquals("Because you liked Aeon", pick.reason)
    }

    @Test fun likedPublisherWinsWithoutTopicOrWordMatches() {
        val sources = feeds.map { it.copy(topic = "") }
        val stories = listOf(
            story("1", "a").copy(liked = true),
            story("2", "b").copy(readAt = now, openedAt = now),
            story("3", "b"), story("4", "a")
        )
        val pick = discover(stories, sources, now).first()
        assertEquals("4", pick.story.id)
        assertEquals("Because you liked Aeon", pick.reason)
    }

    @Test fun likeDoesNotStackWithSaveAndOpenAndDismissalOverridesLike() {
        val sources = feeds.map { it.copy(topic = "") }
        val history = listOf(
            story("1", "a").copy(liked = true, saved = true, readAt = now, openedAt = now),
            story("2", "b").copy(liked = true),
            story("3", "b").copy(readAt = now, openedAt = now)
        )
        val candidates = listOf(story("4", "a"), story("5", "b"))
        assertEquals("5", discover(history + candidates, sources, now).first().story.id)
        val dismissed = history.first().copy(dismissed = true)
        assertEquals("5", discover(candidates + dismissed, sources, now).first().story.id)
    }

    @Test fun bulkMarkingIsNotReadingAndAnImpressionDoesNotMeanDislike() {
        val bulk = (1..70).map { story("old$it", "b").copy(readAt = now) }
        val preferred = story("liked", "c").copy(liked = true)
        val stories = bulk + preferred + listOf(story("2", "b"), story("3", "a"))
        val ranked = discover(stories, feeds, now)
        assertEquals(listOf("3", "2"), ranked.map { it.story.id })
        val seen = stories.map { if (it.id == "3") it.copy(seenAt = now) else it }
        assertEquals(listOf("2", "3"), discover(seen, feeds, now).map { it.story.id })
        assertEquals("3", discover(seen, feeds, now + 86_400_001).first().story.id)
    }

    @Test fun alternatesFeedsAndCapsResults() {
        val stories = listOf("a", "b").flatMap { feed -> (1..80).map { story("$feed$it", feed) } }
        val picks = discover(stories, feeds, now)
        assertEquals(100, picks.size)
        assertTrue(picks.zipWithNext().all { (a, b) -> a.story.feedUrl != b.story.feedUrl })
    }

    @Test fun coldStartBalancesUnknownDatesAndDismissals() {
        val old = story("1", "a").copy(published = now - 90L * 86_400_000)
        val unknown = story("2", "a").copy(published = 0)
        val fresh = story("3", "a")
        val picks = discover(listOf(old, unknown, fresh), feeds, now)
        assertEquals(listOf("3", "2", "1"), picks.map { it.story.id })
        val disliked = story("4", "a", "Volcanoes").copy(dismissed = true)
        val similar = story("5", "b", "Active volcanoes")
        val other = story("6", "b", "Stars")
        assertEquals(other, discover(listOf(disliked, similar, other), feeds, now).first().story)
    }
}
