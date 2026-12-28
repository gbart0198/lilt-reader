package dev.lilt

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import org.jsoup.Jsoup

private val itemNumber = Regex("[1-9][0-9]{0,14}")

fun itemId(link: String): String? {
    val url = link.toHttpUrlOrNull() ?: return null
    if (!url.isHttps || url.host != "news.ycombinator.com" || url.port != 443 ||
        url.username.isNotEmpty() || url.password.isNotEmpty() || url.encodedPath != "/item") return null
    return url.queryParameterValues("id").singleOrNull()?.takeIf(itemNumber::matches)
}

fun discussionId(link: String, feedHtml: String): String? {
    itemId(link)?.let { return it }
    if (!feedHtml.contains("news.ycombinator.com", true)) return null
    return Jsoup.parseBodyFragment(feedHtml).select("a[href]").firstNotNullOfOrNull { itemId(it.attr("href")) }
}

fun itemUrl(id: String) = "https://news.ycombinator.com/item?id=$id"

data class Reply(
    val id: String, val author: String, val text: String, val depth: Int, val time: Long,
    val descendants: Int = 0
)

data class Discussion(val replies: List<Reply>, val limited: Boolean) {
    // Keep preorder and skip whole spans, without losing folds inside a folded branch.
    fun visible(folded: Set<String>, start: Int = 0, end: Int = replies.size): List<Reply> = buildList {
        var i = start
        while (i < end) {
            val reply = replies[i++]
            add(reply)
            if (reply.id in folded) i += reply.descendants
        }
    }
}

// Algolia's item endpoint includes the nested conversation in one response. Never request
// children individually or run any of the user-supplied HTML. Keep the sheet bounded.
fun parseDiscussion(payload: String, expected: String): Discussion {
    val root = JSONObject(payload)
    require(itemNumber.matches(expected) && root.optString("id") == expected)
    val replies = mutableListOf<Reply>()
    val seen = mutableSetOf(expected)
    var remaining = 120_000
    var limited = false
    fun walk(node: JSONObject, level: Int) {
        val children = node.optJSONArray("children") ?: return
        if (level > 24) {
            if (children.length() > 0) limited = true
            return
        }
        for (i in 0 until children.length()) {
            if (replies.size >= 120 || remaining <= 0) {
                limited = true
                return
            }
            val child = children.optJSONObject(i) ?: continue
            val id = child.optString("id")
            if (!itemNumber.matches(id) || !seen.add(id)) continue
            val start = replies.size
            if (!child.isNull("text") && !child.isNull("author") &&
                !child.optBoolean("deleted") && !child.optBoolean("dead")) {
                val body = Jsoup.parseBodyFragment(child.optString("text").take(32_000)).body()
                body.select("script,style,img,iframe,object,svg,form,[hidden]").remove()
                body.select("p,pre,br").forEach { it.before("\n\n") }
                val text = body.wholeText().trim().replace(Regex("\\n{3,}"), "\n\n")
                if (text.isNotBlank() && text != "[deleted]" && text != "[dead]") {
                    val cap = minOf(12_000, remaining)
                    val visible = if (text.length > cap) {
                        limited = true
                        text.take(cap) + "…"
                    } else text
                    val time = child.optLong("created_at_i").takeIf { it in 1L..32_503_680_000L }?.times(1000)
                        ?: runCatching { java.time.Instant.parse(child.optString("created_at")).toEpochMilli() }
                            .getOrDefault(0L)
                    replies += Reply(id, child.optString("author").take(60), visible, level, time)
                    remaining -= visible.length
                }
            }
            // Depth can jump over deleted comments. Count the actual visible subtree,
            // not all subsequent rows with greater depth (which can include cousins).
            val shown = replies.size > start
            walk(child, level + 1)
            if (shown && replies.size > start + 1) {
                replies[start] = replies[start].copy(descendants = replies.size - start - 1)
            }
        }
    }
    walk(root, 0)
    return Discussion(replies, limited)
}

fun readDiscussion(id: String): Discussion {
    require(itemNumber.matches(id))
    val page = manualRead("https://hn.algolia.com/api/v1/items/$id")
    return parseDiscussion(page.text, id)
}
