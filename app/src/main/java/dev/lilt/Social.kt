package dev.lilt

import java.net.URI
import java.net.URISyntaxException
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeFilter.FilterResult

data class PostRef(val network: String, val key: String, val url: String, val label: String? = null)
data class Coverage(val post: PostRef, val stories: List<Story>, val sourceCount: Int)

private const val POST_LIMIT = 12
private const val TEXT_LIMIT = 65536
private const val URL_LIMIT = 2048
private val plainUrl = Regex("""(?:^|[\s(<\[“‘"'])((?i:https?)://[^\s<>"'”’]+)""")
private val tweet = Regex("""/(?:[A-Za-z0-9_]{1,15}|i/web)/status(?:es)?/([1-9][0-9]{0,19})(?:/(?:photo|video)/[1-4]|/quotes)?/?""")
private val thread = Regex("""/(?:r/[A-Za-z0-9_]{1,32}/)?comments/([A-Za-z0-9]{1,16})(?:/[^/]+(?:/[A-Za-z0-9]+)?)?/?""")
private val shortThread = Regex("""/([A-Za-z0-9]{1,16})/?""")
private val xHosts = setOf("x.com", "twitter.com").flatMap { listOf(it, "www.$it", "mobile.$it", "m.$it") }.toSet()
private val redditHosts = setOf("reddit.com", "www.reddit.com", "old.reddit.com", "new.reddit.com", "m.reddit.com", "mobile.reddit.com")

// Match raw authorities and paths, never resolve redirects or reuse untrusted URL parts.
private fun parsePost(raw: String): PostRef? {
    if (raw.length > URL_LIMIT) return null
    val uri = try { URI(raw.trim()) } catch (_: URISyntaxException) { return null }
    when (uri.scheme?.lowercase()) {
        "https", "http" -> Unit
        else -> return null
    }
    val host = uri.rawAuthority?.lowercase() ?: return null
    val path = uri.rawPath ?: return null
    if (host in xHosts) {
        val id = tweet.matchEntire(path)?.groupValues?.get(1) ?: return null
        val handle = path.substringAfter('/').substringBefore('/').takeUnless { it == "i" }
        return PostRef("X", "x:$id", "https://x.com/i/web/status/$id", handle?.let { "@$it" })
    }
    val pattern = when (host) {
        in redditHosts -> thread
        "redd.it", "www.redd.it" -> shortThread
        else -> return null
    }
    if (path.split('/').any { it == "." || it == ".." || it.contains("%2e", ignoreCase = true) }) return null
    val id = pattern.matchEntire(path)?.groupValues?.get(1)?.lowercase() ?: return null
    val community = if (path.startsWith("/r/")) "r/" + path.substring(3).substringBefore('/') else null
    return PostRef("Reddit", "reddit:$id", "https://www.reddit.com/comments/$id/", community)
}

fun findPosts(link: String, html: String, summary: String): List<PostRef> {
    val posts = linkedMapOf<String, PostRef>()
    fun add(raw: String) {
        val post = parsePost(raw) ?: return
        if (posts[post.key]?.label == null) posts[post.key] = post
    }
    add(link)
    for (source in listOf(html, summary)) {
        if (posts.size == POST_LIMIT || source.isEmpty()) continue
        val fragment = if (source.length <= TEXT_LIMIT) source else source.take(TEXT_LIMIT) + "|"
        if (!fragment.contains("://") && !fragment.contains('&')) continue
        if (!fragment.contains("x.com", true) && !fragment.contains("twitter.com", true) &&
            !fragment.contains("reddit.com", true) &&
            !fragment.contains("redd.it", true) && !fragment.contains("&#")) continue
        Jsoup.parseBodyFragment(fragment).body().filter { node, _ ->
            when {
                posts.size == POST_LIMIT -> FilterResult.STOP
                node is Element && node.normalName() in ignoredTags -> FilterResult.SKIP_CHILDREN
                node is Element && node.normalName() == "a" && node.hasAttr("href") -> {
                    add(node.attr("href"))
                    // A misleading label must not override the actual destination.
                    FilterResult.SKIP_CHILDREN
                }
                else -> {
                    if (node is TextNode) {
                        for (match in plainUrl.findAll(node.wholeText)) {
                            add(match.groupValues[1].trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}'))
                            if (posts.size == POST_LIMIT) break
                        }
                    }
                    FilterResult.CONTINUE
                }
            }
        }
    }
    return posts.values.toList()
}

private val ignoredTags = setOf("script", "style", "noscript", "template", "iframe", "textarea", "svg")

fun groupPosts(items: List<Pair<Story, List<PostRef>>>): List<Coverage> {
    val groups = linkedMapOf<String, Pair<PostRef, MutableMap<String, Story>>>()
    for ((story, posts) in items) {
        for (post in posts) {
            val stories = groups.getOrPut(post.key) { post to linkedMapOf<String, Story>() }.second
            val previous = stories[story.id]
            if (previous == null || previous.published < story.published) stories[story.id] = story
        }
    }
    return groups.values.map { (post, stories) ->
        val ordered = stories.values.sortedByDescending { it.published }
        Coverage(post, ordered, ordered.map { it.feedUrl }.toSet().size)
    }.sortedWith(compareByDescending<Coverage> { it.sourceCount }
        .thenByDescending { it.stories.first().published })
}
