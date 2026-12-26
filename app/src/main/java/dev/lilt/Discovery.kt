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

private fun Story.terms() = word.findAll((title.take(300) + " " + summary.take(650)).lowercase())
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

private data class Evidence(val name: String, val liked: Boolean)

private class Signals {
    private val weights = mutableMapOf<String, Double>()
    private val sources = mutableMapOf<String, Evidence>()
    fun add(key: String, weight: Double, source: Evidence? = null) {
        if (key.isBlank()) return
        weights[key] = (weights[key] ?: 0.0) + weight
        if (source != null && weight > 0 && (source.liked || key !in sources)) sources[key] = source
    }
    fun source(key: String) = sources[key]
    // Diminishing returns keep prolific sources from dominating.
    operator fun get(key: String): Double {
        val w = weights[key] ?: return 0.0
        return if (w < 0) -ln1p(-w) else ln1p(w)
    }
}

private data class Ranked(val entry: Entry, val score: Double, val reason: String, val explore: Boolean)

fun discover(stories: List<Story>, feeds: List<Feed>, now: Long): List<Pick> {
    val byUrl = feeds.associateBy { it.url }
    val topics = Signals()
    val publishers = Signals()
    val words = Signals()
    val seen = Seen()
    val pool = mutableListOf<Entry>()
    val subscriptionWords = mutableSetOf<String>()
    for (feed in feeds) if (feed.followed) {
        topics.add(feed.topic.trim().lowercase(), 2.0)
        if (feed.topic == "Personal") {
            // Custom feeds have no editorial category. Sample recent headlines to infer one.
            val headlines = stories.asSequence().filter { it.feedUrl == feed.url }
                .take(8).joinToString(" ") { it.title }
            val labels = word.findAll((feed.name + " " + headlines).lowercase()).map { it.value }
                .filterNot { it in filler }.distinct().take(60)
            for (term in labels) {
                words.add(term, .4)
                subscriptionWords.add(term)
            }
        }
    }

    for (s in stories) {
        val feed = byUrl[s.feedUrl]
        val e = Entry(s, feed, feed?.topic.orEmpty().trim().lowercase())
        val weight = when {
            s.dismissed -> -3.0
            s.liked -> 6.0
            s.saved -> 2.0
            s.openedAt > 0 -> 1.0
            else -> 0.0
        }
        if (weight != 0.0) {
            val source = feed?.name?.takeIf { it.isNotBlank() && (s.liked || s.openedAt > 0) }
                ?.let { Evidence(it.take(32), s.liked) }
            publishers.add(s.feedUrl, weight, source)
            topics.add(e.topic, weight, source)
            for (term in s.terms()) words.add(term, weight, source)
        }
        // Orphaned history still teaches us, but don't surface a removed source.
        if (weight != 0.0 || s.readAt > 0 || feed?.followed != false) seen.add(e) else pool.add(e)
    }

    val ranked = pool.filterNot(seen::contains).map { e ->
        val s = e.story
        val ageDays = (now.toDouble() - s.published) / 86_400_000.0
        val freshness = if (s.published <= 0 || ageDays < -0.25) 0.65
            else 2.5 / (1 + ageDays.coerceAtLeast(0.0) / 3)
        val topic = topics[e.topic]
        val publisher = publishers[s.feedUrl]
        val matches = s.terms().map { it to words[it] }.filter { it.second != 0.0 }
            .sortedByDescending { kotlin.math.abs(it.second) }.take(4).toList()
        // Discount extra matches rather than clipping strong and weak signals to the same score.
        val overlap = matches.mapIndexed { i, match -> match.second / (i + 1) }.sum()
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
            e.topic.isNotBlank() -> "Explore " + e.feed?.topic.orEmpty().trim().take(32)
            else -> "Something to try"
        }
        val impression = if (s.seenAt > 0 && now - s.seenAt < 86_400_000) 30.0 else 0.0
        Ranked(e, freshness + 1.6 * topic + publisher + 1.8 * overlap - impression, reason,
            topic == 0.0 && publisher == 0.0 && overlap >= 0)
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
