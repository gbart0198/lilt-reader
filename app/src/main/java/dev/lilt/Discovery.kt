package dev.lilt

import kotlin.math.ln1p

private val word = Regex("""[\p{L}\p{M}]{3,}""")
private val filler = setOf(
    "the", "and", "for", "from", "that", "this", "with", "are", "was", "has", "have",
    "how", "why", "what", "when", "your", "you", "our", "its", "but", "their", "they",
    "not", "can", "will", "more", "about", "into", "new", "one", "who", "out", "all",
    "first", "post", "appeared", "read", "https", "www", "com", "amp", "than", "been",
    "out", "our", "but", "who", "own", "you", "get", "now", "ever", "where", "could", "too",
    "story", "year", "years", "last", "just", "through", "often", "such", "good", "before",
    "after", "next", "says", "say", "his", "her", "she", "here", "may", "might", "much",
    "article", "comments", "url", "points", "right", "like", "most", "many", "another", "its"
)

private fun Story.terms() = word.findAll((title.take(300) + " " + summary.take(650).replace(address, " ")).lowercase())
    .map { it.value }.filterNot { it in filler }.distinct().take(48)

private fun String.linkKey(): String {
    val url = trim().substringBefore('#').substringAfter("://")
    val base = url.substringBefore('?').trimEnd('/')
    val host = base.substringBefore('/')
    val query = url.substringAfter('?', "").split('&').filterNot {
        val key = it.substringBefore('=').lowercase()
        it.isBlank() || key.startsWith("utm_") || key == "fbclid" || key == "gclid"
    }
    return host.lowercase().removePrefix("www.") + base.drop(host.length) +
        if (query.isEmpty()) "" else "?" + query.joinToString("&")
}

private val punctuation = Regex("""[^\p{L}\p{M}\p{N}]+""")
private data class Entry(val story: Story, val feed: Feed?, val topic: String) {
    val headline = story.title.lowercase().replace(punctuation, " ").trim()
    val url = story.link.linkKey()
}

private class Seen {
    private val ids = mutableSetOf<String>()
    private val links = mutableSetOf<String>()
    private val titles = mutableSetOf<String>()
    fun add(e: Entry) {
        if (e.story.id.isNotBlank()) ids.add(e.story.id)
        if (e.url.isNotEmpty()) links.add(e.url)
        if (e.headline.isNotEmpty()) titles.add(e.headline)
    }
    fun contains(e: Entry) = e.story.id in ids || e.url in links || e.headline in titles
}

internal data class Evidence(val name: String, val liked: Boolean)

internal class Signals {
    private val weights = mutableMapOf<String, Double>()
    private val sources = mutableMapOf<String, Evidence>()
    fun turnDown(key: String, weight: Double) {
        // One "Not interested" should be felt even after years of reading, but a few likes or
        // reads must always be able to win the subject back.
        val before = weights[key] ?: 0.0
        weights[key] = (if (before > 0) before * .25 - weight else before - weight).coerceAtLeast(-12.0)
    }
    // How many times over a subject was turned down, less whatever interest came back since.
    // Each press counts for more than the last: the first makes a subject rarer, a fourth all but ends it.
    fun aversion(key: String): Double {
        val times = -(weights[key] ?: 0.0).coerceAtMost(0.0) / 3
        return .5 * times + .25 * times * times
    }
    fun interest(key: String) = (weights[key] ?: 0.0).coerceAtLeast(0.0)
    fun add(key: String, weight: Double, source: Evidence? = null) {
        if (key.isBlank()) return
        weights[key] = (weights[key] ?: 0.0) + weight
        // Stories arrive oldest first: name the latest one, but prefer a like.
        if (source != null && weight > 0 && (source.liked || sources[key]?.liked != true)) sources[key] = source
    }
    fun source(key: String) = sources[key]
    // Diminishing returns keep prolific sources from dominating.
    operator fun get(key: String): Double {
        val w = weights[key] ?: return 0.0
        return if (w < 0) -ln1p(-w) else ln1p(w)
    }
}

private fun Story.interest() = when {
    // Reading it after all takes that back.
    dismissed && (reactedAt == 0L || openedAt <= reactedAt) -> -3.0
    dismissed -> 1.0
    liked -> 6.0
    saved -> 2.0
    openedAt > 0 -> 1.0
    else -> 0.0
}

// Likes and saves from before 1.3 have no time of their own.
private fun Story.reacted() = when {
    interest() == 1.0 || reactedAt == 0L -> openedAt
    else -> reactedAt
}

/** What the reader makes of each kind of story, learned in the order they reacted. */
internal class Tastes(stories: List<Story>, samples: List<Story> = emptyList()) {
    // Words a feed repeats in story after story say nothing about one of them. Counting them
    // against it would punish the feed.
    private val refrains = stories.filter { it.interest() < 0 }.map { it.feedUrl }.toSet().let { turned ->
        (stories + samples).filter { it.feedUrl in turned && !it.dismissed }.distinctBy { it.id }.groupBy { it.feedUrl }.mapValues { (_, all) ->
            val counts = all.asSequence().flatMap { it.terms() }.groupingBy { it }.eachCount()
            counts.filterValues { all.size >= 5 && it > all.size * .3 }.keys
        }
    }
    val subjects = Signals()
    val words = Signals()

    // Turning down "Congress debates AI" says little about AI if they like to read about AI.
    fun blame(about: Map<String, Double>): Map<String, Double> {
        // A clear favorite only: having opened one such story doesn't make it one.
        val favorite = about.keys.maxByOrNull { subjects.interest(it) }?.takeIf { best ->
            val runnerUp = about.keys.filter { it != best }.maxOfOrNull { subjects.interest(it) } ?: 0.0
            subjects.interest(best) >= maxOf(3.0, 2 * runnerUp)
        }
        val shares = about.mapValues { (subject, strength) -> if (subject == favorite) strength * .5 else strength }
        val total = shares.values.sum()
        return shares.mapValues { it.value / total }
    }

    fun learn(story: Story, source: Evidence?) {
        val weight = story.interest()
        val about = subjects(story)
        if (weight > 0) {
            val total = about.values.sum()
            for ((subject, strength) in about) subjects.add(subject, weight * strength / total, source)
            for (term in story.terms()) words.add(term, weight, source)
        } else {
            for ((subject, share) in blame(about)) subjects.turnDown(subject, -weight * share)
            // Without a recognized subject, its words are all there is to go on.
            val dull = refrains[story.feedUrl].orEmpty()
            for (term in story.terms().filterNot { it in dull }) if (about.isEmpty()) words.turnDown(term, -weight) else words.add(term, -.5)
        }
    }
}

/** The subjects that turning down [story] would count against most, for telling the reader. */
fun turnedDown(story: Story, stories: List<Story>): List<String> {
    val tastes = Tastes(stories)
    stories.filter { it.interest() != 0.0 && it.id != story.id }.sortedBy { it.reacted() }.forEach { tastes.learn(it, null) }
    val blame = tastes.blame(subjects(story))
    val most = blame.values.maxOrNull() ?: return emptyList()
    return blame.filter { it.value >= most * .8 }.keys.take(2)
}

private data class Ranked(val entry: Entry, val score: Double, val reason: String, val explore: Boolean)

/** Everything the reader's own feeds and reactions say, as used to rank stories and to choose feeds. */
internal class Profile(stories: List<Story>, feeds: List<Feed>, samples: List<Story> = emptyList()) {
    val topics = Signals()
    val publishers = Signals()
    val tastes = Tastes(stories, samples)
    val engaged = mutableMapOf<String, Int>()
    val subscriptionWords = mutableSetOf<String>()

    init {
        val byUrl = feeds.associateBy { it.url }
        for (feed in feeds) if (feed.followed) {
            topics.add(feed.topic.trim().lowercase(), 2.0)
            if (feed.topic == "Personal") {
                // Custom feeds have no editorial category. Sample recent headlines to infer one.
                val headlines = stories.asSequence().filter { it.feedUrl == feed.url }
                    .take(8).joinToString(" ") { it.title }
                val labels = word.findAll((feed.name + " " + headlines).lowercase()).map { it.value }
                    .filterNot { it in filler }.distinct().take(60)
                for (term in labels) {
                    tastes.words.add(term, .4)
                    subscriptionWords.add(term)
                }
            }
        }
        // Order matters: what the reader does after turning a subject down can bring it back.
        for (s in stories.filter { it.interest() != 0.0 }.sortedBy { it.reacted() }) {
            val feed = byUrl[s.feedUrl]
            val weight = s.interest()
            val source = feed?.name?.takeIf { it.isNotBlank() && (s.liked || s.openedAt > 0) }
                ?.let { Evidence(it.take(32), s.liked) }
            // Turning a story down is about its subject. It never counts against its feed or that feed's topic.
            if (weight > 0) {
                publishers.add(s.feedUrl, weight, source)
                topics.add(feed?.topic.orEmpty().trim().lowercase(), weight, source)
                engaged[s.feedUrl] = (engaged[s.feedUrl] ?: 0) + 1
            }
            tastes.learn(s, source)
        }
    }
}

/** [ignored]: how often each feed was shown without anything coming of it. */
fun discover(stories: List<Story>, feeds: List<Feed>, now: Long, ignored: Map<String, Int> = emptyMap()): List<Pick> =
    rank(Profile(stories, feeds), stories, feeds, now, ignored)

internal fun rank(profile: Profile, stories: List<Story>, feeds: List<Feed>, now: Long, ignored: Map<String, Int>): List<Pick> {
    val byUrl = feeds.associateBy { it.url }
    val topics = profile.topics
    val publishers = profile.publishers
    val tastes = profile.tastes
    val words = tastes.words
    val subscriptionWords = profile.subscriptionWords
    val seen = Seen()
    val pool = mutableListOf<Entry>()
    for (s in stories) {
        val feed = byUrl[s.feedUrl]
        val e = Entry(s, feed, feed?.topic.orEmpty().trim().lowercase())
        // Orphaned history still teaches us, but don't surface a removed source.
        if (s.interest() != 0.0 || s.dismissed || s.readAt > 0 || feed?.followed != false) seen.add(e) else pool.add(e)
    }
    // A monthly essay is still fresh after a week; a wire story is not.
    val pace = pool.groupBy { it.story.feedUrl }.mapValues { (_, entries) ->
        val dates = entries.map { it.story.published }.filter { it > 0 }
        if (dates.size < 3) 3.0
        else (3.0 * (dates.max() - dates.min()) / 86_400_000.0 / (dates.size - 1)).coerceIn(3.0, 21.0)
    }

    val ranked = pool.filterNot(seen::contains).map { e ->
        val s = e.story
        val ageDays = (now.toDouble() - s.published) / 86_400_000.0
        val freshness = if (s.published <= 0 || ageDays < -0.25) 0.65
            else 2.5 / (1 + ageDays.coerceAtLeast(0.0) / (pace[s.feedUrl] ?: 3.0))
        val topic = topics[e.topic]
        val publisher = publishers[s.feedUrl]
        val about = subjects(s)
        val strengths = about.values.sum()
        val liking = about.entries.sumOf { (subject, strength) ->
            tastes.subjects[subject].coerceAtLeast(0.0) * strength / strengths
        }
        // The full strength counts here: a political story about AI is still a political story.
        val aversion = about.entries.sumOf { (subject, strength) ->
            tastes.subjects.aversion(subject) * strength
        }
        val matches = s.terms().map { it to words[it] }.filter { it.second != 0.0 }
            .sortedByDescending { kotlin.math.abs(it.second) }.take(4).toList()
        // Discount extra matches rather than clipping strong and weak signals to the same score.
        // Familiar names shouldn't carry a story back in on a subject the reader has turned down.
        val overlap = matches.mapIndexed { i, match -> match.second / (i + 1) }.sum()
            .let { if (it > 0 && aversion > 0) it * .35 else it }
        val related = matches.filter { it.second > 0 && overlap > 0 }.mapNotNull { words.source(it.first) }
        val liked = (related + listOfNotNull(
            publishers.source(s.feedUrl)?.takeIf { publisher > 0 },
            topics.source(e.topic)?.takeIf { topic > 0 }
        )).firstOrNull { it.liked }
        val reason = when {
            liked != null -> "Because you liked " + liked.name
            related.isNotEmpty() -> "Because you read " + related.first().name
            overlap > 0 && matches.any { it.first in subscriptionWords } -> "Related to your feeds"
            overlap > 0 -> "Related to your reading"
            topic > 0 -> "More in " + e.feed?.topic.orEmpty().trim().take(32)
            publisher > 0 -> "More from this feed"
            e.topic == "personal" -> "From a feed you added"
            e.topic.isNotBlank() -> "Explore " + e.feed?.topic.orEmpty().trim().take(32)
            else -> "Something to try"
        }
        val impression = if (s.seenAt > 0 && now - s.seenAt < 86_400_000) 30.0 else 0.0
        Ranked(e, freshness + 1.6 * topic + publisher + 1.8 * overlap + 1.2 * liking - aversion - impression -
            .4 * ln1p((ignored[s.feedUrl] ?: 0).toDouble()), reason,
            topic == 0.0 && publisher == 0.0 && overlap >= 0 && aversion == 0.0)
    }.sortedByDescending { it.score }

    // Only compare the best remaining article per feed on each turn.
    val queues = ranked.groupBy { it.entry.story.feedUrl }.values.map { ArrayDeque(it) }
    val counts = mutableMapOf<String, Int>()
    val result = mutableListOf<Pick>()
    var previousTopic = ""
    while (result.size < 100) {
        val heads = queues.mapNotNull { queue ->
            while (queue.isNotEmpty() && seen.contains(queue.first().entry)) queue.removeFirst()
            queue.firstOrNull()
        }
        val previous = result.lastOrNull()?.story?.feedUrl
        val choices = heads.filter { it.entry.story.feedUrl != previous }.ifEmpty { heads }
        val winner = choices.maxByOrNull {
            val e = it.entry
            val repeat = if (e.topic.isNotEmpty() && e.topic == previousTopic) 1.5 else 0.0
            val novelty = if (result.size % 5 == 4 && it.explore) 20.0 else 0.0
            it.score + novelty - repeat - (counts[e.story.feedUrl] ?: 0) * 0.7
        } ?: break
        val e = winner.entry
        seen.add(e)
        previousTopic = e.topic
        counts[e.story.feedUrl] = (counts[e.story.feedUrl] ?: 0) + 1
        result.add(Pick(e.story, winner.reason))
    }
    return result
}
