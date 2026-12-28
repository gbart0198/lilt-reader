package dev.lilt

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/*
 * Substack publishes every newsletter as an ordinary feed. Free posts are in it whole, posts for paying
 * subscribers as a preview. Nothing here asks for more than that.
 */

// Kept among a story's categories, so it travels with the story.
internal const val PREVIEW = "Subscriber preview"
val Story.preview get() = tags.lineSequence().any { it == PREVIEW }

private val handle = Regex("[a-z0-9_-]{2,60}")

/** The feed behind the addresses Substack's app and site share, or null if [address] isn't one of them. */
internal fun substackFeed(address: String): String? {
    val url = address.toHttpUrlOrNull() ?: return null
    val host = url.host.removePrefix("www.")
    val name = when {
        host == "open.substack.com" -> url.pathSegments.takeIf { it.size > 1 && it[0] == "pub" }?.get(1)
        host.endsWith(".substack.com") -> host.removeSuffix(".substack.com")
        else -> null
    }?.lowercase()
    return name?.takeIf { it.matches(handle) }?.let { "https://$it.substack.com/feed" }
}

private val primary = Regex(""""primaryPublication\\{0,3}":\{[^{}]{0,400}?subdomain\\{0,3}":\\{0,3}"([a-z0-9_-]{2,60})""")

/** A writer's profile, substack.com/@name, names the newsletter they mainly write. */
internal fun isProfile(address: String) = address.toHttpUrlOrNull()?.let {
    it.host.removePrefix("www.") == "substack.com" && it.pathSegments[0].startsWith("@") } == true
internal fun profileFeed(page: String): String? = primary.find(page)?.let { "https://${it.groupValues[1]}.substack.com/feed" }

private fun String.plain() = lowercase().removePrefix("the ").filter { it.isLetterOrDigit() }
internal fun sameName(a: String, b: String): Boolean {
    val (short, long) = listOf(a.plain(), b.plain()).sortedBy { it.length }
    return short.length >= 3 && short in long && short.length * 5 >= long.length * 3
}

/** Understands a newsletter's name as well as its address: first among the feeds we know, then as a Substack. */
internal fun newsletterNamed(raw: String, known: Collection<Feed>): String? {
    val name = raw.trim()
    if (name.startsWith("@") && name.drop(1).lowercase().matches(handle)) return "https://substack.com/$name"
    if (name.length !in 3..80 || '.' in name || '/' in name || ':' in name) return null
    val key = name.plain()
    if (key.length < 3) return null
    val matches = known.filter { it.name.plain() == key }.ifEmpty { known.filter { sameName(name, it.name) } }
    matches.singleOrNull()?.let { return it.url }
    return key.takeIf { it.matches(handle) }?.let { "https://$it.substack.com/feed" }
}

/** A guess at the address found something else. Better to say what than to follow a stranger. */
class WrongName(val found: String, val address: String) : IllegalArgumentException("Found $found")

private val prompt = Regex("""(?i)/subscribe\b|action=share|/gift|donate=true|/leaderboard|substack\.com/app\b""")
internal fun isPrompt(href: String) = prompt.containsMatchIn(href)
