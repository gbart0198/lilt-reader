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
        assertEquals("5", discover(candidates + dismissed + history.last(), sources, now).first().story.id)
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

    private val outlets = listOf(Feed("atl", "The Atlantic", "Ideas"), Feed("verge", "The Verge", "Technology"),
        Feed("bbc", "BBC News", "World"))
    private val politics = story("p1", "atl", "Congress returns for a vote on the budget")
    private val fresh = listOf(
        story("p2", "atl", "The senator who wants to be president"),
        story("t2", "atl", "What your smartphone does all night"),
        story("p3", "verge", "Lawmakers question the governor"),
        story("t3", "verge", "A laptop with two screens"),
        story("p4", "bbc", "Election results are due on Sunday"),
        story("w4", "bbc", "Elephants return to the valley")
    )
    private fun order(vararg history: Story) = discover(history.toList() + fresh, outlets, now).map { it.story.id }

    @Test fun notInterestedIsAboutTheSubjectAndNotTheFeed() {
        val picks = order(politics.copy(dismissed = true, reactedAt = now))
        assertEquals(setOf("t2", "t3", "w4"), picks.take(3).toSet())
        assertEquals("Political stories get rarer, not banned", setOf("p2", "p3", "p4"), picks.drop(3).toSet())
        // The feed's other stories are exactly as likely as before.
        val twin = Feed("twin", "Twin", "Ideas")
        val pair = listOf(story("a", "twin", "What a tablet does all night"), story("b", "atl", "What a tablet does all day"))
        val ranked = discover(pair + politics.copy(dismissed = true, reactedAt = now), outlets + twin, now)
        assertEquals(listOf("a", "b"), ranked.map { it.story.id })
        assertEquals("Explore Ideas", ranked.last().reason)
    }

    @Test fun readingASubjectAgainBringsItBackButOldReadingDoesNot() {
        val dismissed = politics.copy(dismissed = true, reactedAt = now)
        fun read(id: Int, at: Long) = story("r$id", "gone", "Parliament debates, day $id").copy(readAt = at, openedAt = at)
        val before = (1..5).map { read(it, now - 100 + it) }
        val after = (1..5).map { read(it, now + it) }
        assertTrue(order(*before.toTypedArray()).first().startsWith("p"))
        assertEquals(setOf("t2", "t3", "w4"), order(*before.toTypedArray(), dismissed).take(3).toSet())
        assertTrue(order(dismissed, *after.toTypedArray()).first().startsWith("p"))
        val liked = story("l", "gone", "Parliament debates").copy(liked = true, reactedAt = now + 1)
        assertTrue(order(dismissed, liked).first().startsWith("p"))
    }

    @Test fun aSubjectTheReaderEnjoysIsNotBlamedForAMixedStory() {
        val mixed = story("m", "atl", "Congress questions chatbot makers")
        assertEquals(setOf("politics", "AI"), turnedDown(mixed, listOf(mixed)).toSet())
        val fan = story("f", "verge", "A better chatbot").copy(liked = true, reactedAt = now - 1)
        assertEquals(listOf("politics"), turnedDown(mixed, listOf(mixed, fan)))
        assertTrue(turnedDown(story("x", "atl", "Lost and found"), emptyList()).isEmpty())
    }

    @Test fun oneOldReadDoesNotShiftTheBlame() {
        val mixed = story("m", "atl", "Trump and Congress fight over hospital bill")
        val opened = story("o", "bbc", "Parliament debates").copy(readAt = now - 5, openedAt = now - 5)
        assertEquals(listOf("politics"), turnedDown(mixed, listOf(mixed, opened)))
    }

    @Test fun repeatedPressesOutweighFreshnessAndALikedFeed() {
        val liked = story("l", "bbc", "Elephants return").copy(liked = true, reactedAt = now - 9)
        val presses = (1..4).map { story("d$it", "gone", "Senate vote $it").copy(dismissed = true, reactedAt = now + it) }
        val old = story("old", "atl", "What a tablet does all night").copy(published = now - 86_400_000L)
        val picks = discover(listOf(liked, old, story("p", "bbc", "Congress adjourns")) + presses, outlets, now)
        assertEquals("old", picks.first().story.id)
    }

    @Test fun feedBoilerplateIsNotHeldAgainstTheFeed() {
        fun item(id: String, title: String) = story(id, "verge", title)
            .copy(summary = "Article URL: https://news.example.com/item?id=$id Discuss this gizmo thread")
        val others = listOf("Lost", "Found", "Quiet", "Round", "Seven").mapIndexed { i, t -> item("h$i", t) }
        val rival = story("z", "atl", "Penny").copy(published = now - 3_600_000)
        val picks = discover(others + rival + item("x", "Blue").copy(dismissed = true, reactedAt = now), outlets, now)
        assertEquals("verge", picks.first().story.feedUrl)
    }

    @Test fun readingATurnedDownStoryTakesItBack() {
        val read = politics.copy(dismissed = true, reactedAt = now, readAt = now + 1, openedAt = now + 1)
        val picks = order(read)
        assertTrue("p1" !in picks)
        assertTrue(picks.first().startsWith("p"))
    }

    @Test fun aSlowBlogStaysFreshLongerThanANewsFeed() {
        val day = 86_400_000L
        val blog = (1..3).map { story("s$it", "atl", "Essay $it").copy(published = now - it * 7 * day) }
        val news = (1..3).map { story("n$it", "bbc", "Item $it").copy(published = now - 7 * day - it * 3_600_000) }
        assertEquals("s1", discover(blog + news, outlets, now).first().story.id)
    }

    @Test fun feedsShownInVainSlipDown() {
        val pair = listOf(story("a", "atl", "Penny"), story("b", "bbc", "Lantern"))
        assertEquals("b", discover(pair, outlets, now, mapOf("atl" to 12)).first().story.id)
        assertEquals("a", discover(pair, outlets, now, mapOf("bbc" to 12)).first().story.id)
    }
}
