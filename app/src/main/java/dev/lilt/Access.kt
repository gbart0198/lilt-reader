package dev.lilt

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private fun String.matchesHost(domain: String) = this == domain || endsWith(".$domain")

// Social is a local index of RSS mentions, not a client of the platforms.
private val externalOnly = setOf("x.com", "twitter.com", "twimg.com", "t.co", "reddit.com",
    "redd.it", "redditmedia.com", "redditstatic.com", "redditinc.com")

fun socialHost(host: String) = externalOnly.any { host.trimEnd('.').matchesHost(it) }

fun canRequestArticle(link: String): Boolean {
    val url = link.toHttpUrlOrNull() ?: return false
    val host = url.host.trimEnd('.')
    if (!url.isHttps || socialHost(host) || host.matchesHost("news.ycombinator.com") ||
        host.matchesHost("sciencealert.com")) return false
    return true
}

/** [wait]: how long until asking again is fine, when it is only a matter of pacing. */
class ReadDeclined(message: String, val wait: Long = 0L, val closed: Boolean = false) : IOException(message)

// One deliberate tap at a time. The client checks redirects against the same policy.
// A temporary refusal is remembered across restarts. A server can ask for even longer.
internal fun pauseUntil(status: Int, retry: String?, now: Long): Long {
    val baseline = when (status) {
        401, 402, 403, 451 -> 86_400_000L
        429, 503 -> 3_600_000L
        else -> 0L
    }
    val token = retry?.trim() ?: return now + baseline
    val duration = token.toLongOrNull()
    val requested = if (duration != null) {
        now + duration.coerceIn(0, (Long.MAX_VALUE - now) / 1000) * 1000
    } else runCatching { ZonedDateTime.parse(token, DateTimeFormatter.RFC_1123_DATE_TIME)
        .toInstant().toEpochMilli() }.getOrDefault(now)
    return maxOf(now + baseline, requested)
}

// A challenge can be HTML with a successful HTTP status. Never try a different
// user agent, execute the challenge or hit another version of the page.
internal fun challengePage(page: String) = Regex(
    """(?i)cf-challenge|id=["']challenge-form["']|captcha-page|just a moment\.{3}</title>|verify (?:that )?you are (?:a )?human|checking your browser"""
).containsMatchIn(page.take(100_000))

internal class ReadBudget(
    private val get: (String) -> Long, private val put: (String, Long) -> Unit
) {
    @Synchronized
    fun until(host: String) = get(host)

    @Synchronized
    fun begin(host: String, now: Long) {
        val delay = get(host) - now
        if (delay > 0) {
            val message = if (delay > 60_000L) "This site is paused. Open the original instead."
                else "Please wait a moment before requesting this site again."
            throw ReadDeclined(message, if (delay <= 15_000L) delay else 0L)
        }
        put(host, now + if (host == "hn.algolia.com") 3_000L else 15_000L)
    }

    @Synchronized
    fun finish(host: String, status: Int, retry: String?, now: Long) {
        val until = pauseUntil(status, retry, now)
        if (until > get(host)) put(host, until)
        if (until > now && status !in 200..299) {
            throw ReadDeclined("The site asked us to stop. Open the original instead.", closed = status in setOf(401, 402, 403, 451))
        }
    }
}
