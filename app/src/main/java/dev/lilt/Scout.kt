package dev.lilt

import kotlin.math.ln1p

/** What is known about fetching one feed. [role]: 1 also draws on a feed the reader added, -1 keeps a feed out of For You. */
data class Scout(
    val url: String,
    val role: Int = 0,
    val checkedAt: Long = 0L,
    val nextAt: Long = 0L,
    val fails: Int = 0,
    val shown: Int = 0,
    val etag: String = "",
    val modified: String = ""
)

private const val HOUR = 3_600_000L

/** When a feed is worth asking again, given what it last returned. */
fun Scout.checked(now: Long, stories: List<Story>?, etag: String = this.etag, modified: String = this.modified): Scout {
    val dates = stories.orEmpty().map { it.published }.filter { it in 1..now }.sortedDescending().take(8)
    val rest = when {
        stories == null -> ((nextAt - checkedAt) * 3 / 2).coerceIn(3 * HOUR, 72 * HOUR) // Unchanged: ask less often.
        dates.size < 2 -> 12 * HOUR
        else -> (2 * (dates.first() - dates.last()) / (dates.size - 1)).coerceIn(2 * HOUR, 48 * HOUR)
    }
    return copy(checkedAt = now, nextAt = now + rest, fails = 0, etag = etag, modified = modified)
}

fun Scout.failed(now: Long) =
    copy(checkedAt = now, nextAt = now + (6 * HOUR shl fails.coerceAtMost(6)).coerceAtMost(14 * 24 * HOUR), fails = fails + 1)

/** Shown and passed over, allowing several cards for each one that led somewhere. */
internal fun ignored(scouts: Map<String, Scout>, profile: Profile) =
    scouts.mapValues { (url, s) -> (s.shown - 4 * (profile.engaged[url] ?: 0)).coerceAtLeast(0) }.filterValues { it > 0 }

internal fun worth(feed: Feed, profile: Profile, ignored: Int): Double {
    val subject = mainSubject(feed.topic)
    val taste = profile.tastes.subjects
    return 1.6 * profile.topics[feed.topic.trim().lowercase()] + profile.publishers[feed.url] +
        (if (subject == null) 0.0 else 1.2 * taste[subject].coerceAtLeast(0.0) - 1.5 * taste.aversion(subject)) -
        .6 * ln1p(ignored.toDouble())
}

/**
 * Chooses which feeds to ask next. Most requests go where the reader's interest is. The rest rotate through
 * everything else, topic by topic, so new interests can still turn up. A feed that keeps missing rests for a month.
 */
internal fun scout(profile: Profile, pool: List<Feed>, scouts: Map<String, Scout>, now: Long, count: Int = 24): List<Feed> {
    val missed = ignored(scouts, profile)
    // Shuffles equals differently each day, but not between two looks at the same deck.
    val day = now / 86_400_000
    fun jitter(f: Feed) = ((f.url.hashCode() * 31L + day) * 2_654_435_761L ushr 8 and 1023) / 1023.0
    val due = pool.filter { (scouts[it.url]?.nextAt ?: 0L) <= now }
    val worth = due.associate { it.url to worth(it, profile, missed[it.url] ?: 0) }
    val chosen = LinkedHashSet<Feed>()
    val perTopic = mutableMapOf<String, Int>()
    fun take(f: Feed) { if (chosen.add(f)) perTopic[f.topic] = (perTopic[f.topic] ?: 0) + 1 }
    // Hundreds of newsletters, but one company answering for all of them.
    fun crowded(f: Feed) = isSubstack(f.url) && chosen.count { isSubstack(it.url) } >= count / 3

    val favorites = count * 2 / 3
    for (f in due.filter { worth.getValue(it.url) > .5 }.sortedByDescending { worth.getValue(it.url) + jitter(it) }) {
        if (chosen.size >= favorites) break
        if ((perTopic[f.topic] ?: 0) < 5 && !crowded(f)) take(f)
    }
    val rest = due.filter { f ->
        f !in chosen && (worth.getValue(f.url) > -1 || now - (scouts[f.url]?.checkedAt ?: 0L) > 30L * 86_400_000)
    }.sortedWith(compareBy({ scouts[it.url]?.checkedAt ?: 0L }, { jitter(it) })).toMutableList()
    while (chosen.size < count) {
        val next = rest.minByOrNull { perTopic[it.topic] ?: 0 } ?: break
        rest.remove(next)
        if (!crowded(next)) take(next)
    }
    return chosen.toList()
}

/** Feeds whose cached stories go into the next ranking: the most promising, and the ones just looked at. */
internal fun shortlist(profile: Profile, pool: List<Feed>, scouts: Map<String, Scout>): List<Feed> {
    val missed = ignored(scouts, profile)
    val known = pool.filter { (scouts[it.url]?.checkedAt ?: 0L) > 0 }
    return (known.sortedByDescending { worth(it, profile, missed[it.url] ?: 0) }.take(45) +
        known.sortedByDescending { scouts.getValue(it.url).checkedAt }.take(25)).distinct()
}
