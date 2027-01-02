package dev.lilt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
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
fun parseDiscussion(payload: String, expected: String, ranking: List<String> = emptyList()): Discussion {
    val root = JSONObject(payload)
    require(itemNumber.matches(expected) && root.optString("id") == expected)
    // HN Search lists comments oldest first. Hacker News itself knows which are on top.
    if (ranking.isNotEmpty()) root.optJSONArray("children")?.let { all ->
        val place = ranking.withIndex().associate { it.value to it.index }
        val sorted = List(all.length()) { all.opt(it) }.sortedBy { place[(it as? JSONObject)?.optString("id")] ?: Int.MAX_VALUE }
        root.put("children", JSONArray(sorted))
    }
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

fun parseRanking(payload: String): List<String> = JSONObject(payload).optJSONArray("kids")
    ?.let { kids -> List(minOf(kids.length(), 500)) { kids.optString(it) } }.orEmpty()

/** The whole conversation in one request, and its order in another small one. Without the order it still reads fine. */
suspend fun readDiscussion(id: String): Discussion = coroutineScope {
    require(itemNumber.matches(id))
    val order = async(Dispatchers.IO) {
        runCatching { parseRanking(readQuickly("https://hacker-news.firebaseio.com/v0/item/$id.json")) }.getOrDefault(emptyList())
    }
    var tries = 0
    var page: Page? = null
    while (page == null) try { page = manualRead("https://hn.algolia.com/api/v1/items/$id") } catch (e: ReadDeclined) {
        // Two stories opened in quick succession: only our own spacing.
        if (e.wait == 0L || ++tries > 3) throw e
        delay(e.wait + 50)
    }
    parseDiscussion(page.text, id, order.await())
}

const val HACKER_NEWS = "https://hnrss.org/frontpage"
const val HACKER_NEWS_OWN = "https://news.ycombinator.com/rss"
/** The front page has more stories a day than the rest of an inbox. Followed, it brings only those with this many votes. */
const val BIG_STORY = 300

private val voted = Regex("""Points: (\d{1,6})\s+# Comments: \d""")
/** The feed writes these below the story. Whatever the story itself says of points doesn't count. */
fun votes(text: String): Int = voted.findAll(text).lastOrNull()?.groupValues?.get(1)?.toInt() ?: 0

private fun isFrontPage(url: String) = url == HACKER_NEWS || url == HACKER_NEWS_OWN
/** Where to ask for a followed feed's stories. */
fun inboxAddress(url: String) = if (isFrontPage(url)) "https://hnrss.org/newest?points=$BIG_STORY" else url
fun belongsInInbox(s: Story) = !isFrontPage(s.feedUrl) || s.points >= BIG_STORY

/** A story whose feed only points at a page and at the talk about it. */
fun fromHackerNews(s: Story) = s.feedUrl.substringAfter("://").substringBefore('/').let { it == "hnrss.org" || it == "news.ycombinator.com" } ||
    s.summary.startsWith("Discussion on Hacker News")
