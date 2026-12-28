package dev.lilt

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val BODY_LIMIT = 120_000
private val tracker = Regex("""(?i)(?:^|[./_?&=-])(?:pixel|beacon|track(?:er|ing)?|1x1|spacer|feedflare|analytics|doubleclick|feedsportal)(?:$|[./_?&=-])""")
private val imageFile = Regex("""(?i)\.(?:jpe?g|png|webp|avif|gif)(?:[?#]|$)""")
private val semantic = Cleaner(Safelist.none().addTags(
    "p", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "ul", "ol", "li",
    "strong", "b", "i", "em", "pre", "code", "br", "img", "a"
).addAttributes("a", "href").addAttributes("img", "src", "alt").preserveRelativeLinks(true))

private fun secure(raw: String, base: String): String? {
    val value = raw.trim()
    if (value.isEmpty() || value.length > 4096 || '\\' in value) return null
    return runCatching {
        val ref = URI(value.replace(" ", "%20"))
        val target = if (ref.isAbsolute) ref else URI(base).resolve(ref)
        target.takeIf { it.scheme.equals("https", true) && it.host != null && it.rawUserInfo == null &&
            it.port in -1..65535 }?.toASCIIString()?.replaceFirst(Regex("^https:", RegexOption.IGNORE_CASE), "https:")
    }.getOrNull()
}

private fun Element.dimension(key: String) = attr(key).removeSuffix("px").toIntOrNull()
private fun Element.picture(raw: String, base: String): String? {
    if ((dimension("width") ?: 100) <= 2 || (dimension("height") ?: 100) <= 2) return null
    return secure(raw, base)?.takeUnless { tracker.containsMatchIn(it) }
}

private data class Body(val html: String, val text: String, val image: String?)

private fun clean(source: String, base: String): Body {
    val doc = Jsoup.parseBodyFragment(source.take(BODY_LIMIT), base)
    doc.select("script,style,noscript,iframe,object,svg,math,template,form,nav,footer,[hidden]").remove()
    // A publisher’s teaser often ends with navigation links duplicated by reader controls.
    val discussion = base.startsWith("https://news.ycombinator.com/") ||
        source.contains("Comments URL: <a href=\"https://news.ycombinator.com/")
    for (p in doc.select("p")) {
        if (discussion) {
            if (p.text().startsWith("Article URL:")) { p.remove(); continue }
            if (p.text().startsWith("Comments URL:")) {
                p.selectFirst("a")?.let { link ->
                    link.text("Discussion on Hacker News")
                    p.empty().appendChild(link)
                }
            }
        }
        if (p.childrenSize() == 1 && p.child(0).tagName() == "a" &&
            p.text().trim().lowercase() in setOf("read full article", "read more", "comments", "continue reading")) p.remove()
    }
    for (a in doc.select("a")) {
        val href = secure(a.attr("href"), base)
        if (href == null) a.unwrap() else a.attr("href", href)
    }
    for (img in doc.select("img")) {
        val src = sequenceOf("data-src", "data-original", "src").firstNotNullOfOrNull { img.picture(img.attr(it), base) }
        if (src == null) img.remove() else img.attr("src", src)
    }
    for (div in doc.select("div,section,figure,figcaption")) div.appendElement("br")
    val safe = semantic.clean(doc)
    safe.outputSettings().prettyPrint(false)
    val body = safe.body()
    // Trim whole nodes rather than cutting through a serialized attribute.
    if (body.html().length > BODY_LIMIT) {
        var remaining = BODY_LIMIT
        for (child in body.childNodes().toList()) {
            remaining -= child.outerHtml().length
            if (remaining < 0) child.remove()
        }
    }
    return Body(body.html().trim(), body.text(), body.selectFirst("img")?.attr("src"))
}

private fun Element.named(vararg names: String): Element? = names.firstNotNullOfOrNull { name ->
    children().firstOrNull { it.tagName().removePrefix("atom:").equals(name, true) }
}
private fun Element.raw() = if (childrenSize() == 0) wholeText().trim() else html()
private fun Element.plain() = Jsoup.parseBodyFragment(raw().take(4096)).text().take(500)
private fun Element.authorName(): String {
    val author = named("dc:creator", "author", "itunes:author") ?: return ""
    return (author.named("name") ?: author).plain()
}
private fun Element.base(default: String) = secure(attr("xml:base"), default) ?: default

private val rssDates = listOf(DateTimeFormatter.RFC_1123_DATE_TIME,
    DateTimeFormatter.ofPattern("d MMM uuuu HH:mm:ss z", Locale.US),
    DateTimeFormatter.ofPattern("d MMM uuuu HH:mm:ss XXX", Locale.US))

private fun date(raw: String): Long? {
    val value = raw.trim().take(100)
    if (value.isBlank()) return null
    val rss = value.substringAfter(", ").substringBefore(" (")
    return runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
        ?: rssDates.firstNotNullOfOrNull { runCatching { ZonedDateTime.parse(rss, it).toInstant().toEpochMilli() }.getOrNull() }
        ?: runCatching { LocalDateTime.parse(value).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
        ?: runCatching { LocalDate.parse(value).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
}

private fun digest(feed: String, key: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest("$feed\u0000$key".toByteArray())
    return bytes.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}

private fun Element.cover(base: String): String? {
    val media = children().flatMap { if (it.tagName() == "media:group") it.children().toList() else listOf(it) }
    return media.mapNotNull { node ->
        val tag = node.tagName().lowercase().removePrefix("atom:")
        val type = node.attr("type").lowercase()
        val raw = node.attr("url").ifBlank { node.attr("href") }
        val rank = when {
            tag == "media:thumbnail" -> 1
            tag == "itunes:image" -> 2
            tag == "media:content" || tag == "enclosure" || (tag == "link" && node.attr("rel") == "enclosure") -> {
                if (type.startsWith("image/") || node.attr("medium") == "image" ||
                    (type.isEmpty() && imageFile.containsMatchIn(raw))) 3 else return@mapNotNull null
            }
            else -> return@mapNotNull null
        }
        node.picture(raw, node.base(base))?.let { it to (rank * 10000 + (node.dimension("width") ?: 0).coerceIn(0, 9999)) }
    }.maxByOrNull { it.second }?.first
}

@Suppress("UNUSED_PARAMETER")
fun parseFeed(xml: String, url: String, now: Long): Parsed {
    val doc = Jsoup.parse(xml.removePrefix("\uFEFF"), url, Parser.xmlParser())
    doc.outputSettings().prettyPrint(false)
    val root = requireNotNull(doc.children().firstOrNull()) { "Missing feed" }
    val kind = root.tagName().substringAfter(':').lowercase()
    val channel = when (kind) {
        "feed", "channel" -> root
        "rss", "rdf" -> requireNotNull(root.named("channel")) { "Missing channel" }
        else -> throw IllegalArgumentException("Not a feed")
    }
    val parent = if (kind == "rdf") root else channel
    val base = if (parent === root) root.base(url) else parent.base(root.base(url))
    val name = channel.named("title")?.plain().orEmpty().ifBlank { runCatching { URI(url).host }.getOrNull() ?: url }
    val defaultAuthor = channel.authorName()
    val stories = parent.children().asSequence().filter {
        it.tagName().substringAfter(':').equals(if (kind == "feed") "entry" else "item", true)
    }.mapNotNull { item ->
        val itemBase = item.base(base)
        val guid = item.named("guid", "id")
        val key = guid?.text().orEmpty().ifBlank { item.attr("rdf:about") }
        val link = item.children().asSequence().filter {
            it.tagName().substringAfter(':').equals("link", true) &&
                (it.attr("rel").isBlank() || it.attr("rel").equals("alternate", true))
        }.firstNotNullOfOrNull { secure(it.attr("href").ifBlank { it.text() }, it.base(itemBase)) }
            ?: key.takeIf { it.startsWith("https://", true) && !guid?.attr("isPermaLink").equals("false", true) }
                ?.let { secure(it, itemBase) }.orEmpty()
        val bodyBase = if (item.hasAttr("xml:base") || parent.hasAttr("xml:base") || root.hasAttr("xml:base")) itemBase
            else link.ifBlank { itemBase }
        fun fragment(node: Element): Body = clean(node.raw(), node.base(bodyBase))
        val short = item.named("summary", "description", "dc:description", "media:description")?.let(::fragment)
        val full = item.named("content:encoded", "content")?.let(::fragment)
        val body = full?.takeIf { it.text.isNotBlank() || it.image != null } ?: short
        val summary = short?.text.orEmpty().ifBlank { body?.text.orEmpty() }.take(450)
        val title = item.named("title")?.plain().orEmpty().ifBlank { summary.take(100) }
        val image = item.cover(itemBase) ?: body?.image ?: short?.image
        if (title.isBlank() && link.isEmpty() && image == null) return@mapNotNull null
        val published = listOf("published", "pubDate", "dc:date", "issued", "updated", "modified")
            .firstNotNullOfOrNull { item.named(it)?.text()?.let(::date) } ?: 0L
        val fragment = body?.html.orEmpty()
        // In some HN feeds the discussion exists only in <comments>, not in the teaser.
        val comments = item.named("comments")?.text()?.let(::itemId)
        val thread = if (comments != null && discussionId(link, fragment) == null)
            """<p><a href="${itemUrl(comments)}">Discussion on Hacker News</a></p>""" else ""
        Story(
            id = digest(url, key.ifBlank { link.ifBlank { "$title\n$published\n$summary" } }),
            feedUrl = url, title = title.ifBlank { name }, link = link, summary = summary,
            html = fragment + thread, image = image, published = published,
            author = item.authorName().ifBlank { defaultAuthor },
            tags = item.children().filter { it.tagName().substringAfter(':') == "category" }
                .map { it.attr("label").ifBlank { it.attr("term") }.ifBlank { it.plain() }.replace('\n', ' ').trim().take(60) }
                .filter { it.isNotEmpty() }.distinct().take(12).joinToString("\n")
        )
    }.distinctBy { it.id }.take(50).toList()
    require(stories.isNotEmpty()) { "No stories in feed" }
    return Parsed(name, stories)
}

fun findFeed(html: String, url: String): String? {
    val doc = Jsoup.parse(html, url)
    val base = doc.selectFirst("base[href]")?.let { secure(it.attr("href"), url) } ?: url
    for (node in doc.select("link[href][rel][type]")) {
        if (node.attr("rel").lowercase().split(Regex("\\s+")).none { it == "alternate" }) continue
        when (node.attr("type").substringBefore(';').trim().lowercase()) {
            "application/rss+xml", "application/atom+xml", "application/rdf+xml", "text/rss+xml" ->
                secure(node.attr("href"), base)?.let { return it }
        }
    }
    return null
}

private val boilerplate = Regex("""(?i)\b(?:comments?|related|social|share|sharing|sidebar|subscribe|promo|ads?|advertisement|newsletter|cookie|recommendations?|outbrain|byline|author-box|navigation|pswp-caption-content|references|bibliography|metrics|tools|breadcrumb|pagination|teaser|sr-only|visually-hidden|hidden|d-none|signup)\b""")
private val concealed = Regex("""(?i)(?:^|;)\s*(?:display\s*:\s*none|(?:content-)?visibility\s*:\s*(?:hidden|collapse)|opacity\s*:\s*0(?:\.0+)?(?=\s*(?:;|!|$)))""")
private val restricted = Regex("""(?i)pay-?wall|subscriber-?only|members?-only|restricted-content|access-denied|login-required|cf-challenge|challenge-form|captcha-page""")
private val wallText = Regex(
    """(?i)\b(?:(?:log ?in|sign ?in|subscribe|register|purchase|unlock)(?: now)? (?:to |for )?(?:continue|read|access|full text|the full article)|""" +
        """(?:subscription|login|authentication) required|you.ve reached your (?:free |article )?limit|verify (?:that )?you are (?:a )?human|checking your browser|enable javascript and cookies|access denied|page not found|service unavailable)\b"""
)
private const val STORY_BODY = "[itemprop=articleBody], .post-content, .entry-content, .article-body, .article__body, .articleBody, .article-content, .story-body, .c-article-body, #article-body"
private const val DISCARD = "script,style,template,noscript,svg,math,iframe,object,canvas,nav,aside,footer,button,dialog,select,textarea,details:not([open]),[hidden],[inert],[aria-hidden=true],[role=navigation],[role=banner],[role=complementary],[role=dialog],[role=contentinfo]"

// Prune before measuring text. Don't unwrap a gate or use a hidden copy as a fallback.
private fun visibleArticleTree(node: Element, depth: Int = 0): Boolean {
    if (depth > 80) return false
    val label = (node.className() + " " + node.id()).replace('_', '-')
    if (restricted.containsMatchIn(label) || node.hasAttr("data-paywall")) return false
    val structural = node.tagName() in setOf("body", "main", "article") || node.attr("role") in setOf("main", "article")
    val hidden = node.classNames().any { it in setOf("hidden", "visually-hidden", "sr-only", "d-none") }
    if (hidden || concealed.containsMatchIn(node.attr("style")) ||
        (!structural && boilerplate.containsMatchIn(label))) {
        node.remove()
        return true
    }
    for (child in node.children()) if (!visibleArticleTree(child, depth + 1)) return false
    return true
}

private fun Element.outerMatches(selector: String): List<Element> {
    val matches = select(selector).toSet()
    return matches.filter { node -> node.parents().none { it in matches } }
}

fun extractArticle(html: String, url: String): String? {
    if (html.length > 3_000_000) return null
    val doc = Jsoup.parse(html, url)
    if (doc.select("meta[name=robots]").any { it.attr("content").contains("noarchive", true) }) return null
    val page = doc.body()
    if (page.getAllElements().size > 30_000) return null
    if (page.selectFirst("[data-paywall],.paywall,#paywall,body[hidden],body[aria-hidden=true]") != null) return null
    page.select(DISCARD).remove()
    if (page.selectFirst("input[type=password]") != null || !visibleArticleTree(page) ||
        page.parent() == null || wallText.containsMatchIn(page.text())) return null
    page.select("header,form,.login,.post-navigation").remove()

    // Never pool paragraphs from different cards in a listing.
    val articles = page.outerMatches("article,[role=article]")
    if (articles.size > 1) return null
    val scope = articles.singleOrNull() ?: page.outerMatches("main,[role=main]").singleOrNull() ?: page
    val bodies = scope.outerMatches(STORY_BODY)
    if (bodies.size > 1 && ((articles.isEmpty() && bodies.any { it.parent() != bodies.first().parent() }) ||
            bodies.drop(1).any { it.selectFirst("h1,h2 a") != null })) return null
    val roots = bodies.ifEmpty { listOf(scope) }

    // A section wrapper may contain many paragraphs. Score only its leaf blocks,
    // including publishers' div paragraphs with inline citations and emphasis.
    val scores = mutableMapOf<Element, Int>()
    var letters = 0
    var blocks = 0
    val containers = setOf("div", "section", "p", "article", "main", "blockquote", "ul", "ol", "pre", "h1", "h2", "h3", "figure", "table")
    for (root in roots) {
        for (block in root.select("p,div,section,article,main,blockquote,pre").asReversed()) {
            if (block.children().any { it.tagName() in containers }) continue
            val text = block.text()
            val linked = block.select("a").sumOf { it.text().length }
            if (linked > text.length / 2) {
                if (block !== root) block.remove()
                continue
            }
            if (block.tagName() == "div" || block.tagName() == "section") block.tagName("p")
            val count = text.count { it.isLetter() }
            if (count < 20) continue
            letters += count
            blocks++
            if (block === root) continue
            for ((depth, parent) in block.parents().take(8).withIndex()) {
                scores[parent] = (scores[parent] ?: 0) + (10 - depth) * count.coerceAtMost(600)
                if (parent === root) break
            }
        }
    }
    val identified = bodies.isNotEmpty() || articles.isNotEmpty()
    if (letters < (if (identified) 64 else 100) || (!identified && scope === page && blocks < 2)) return null
    val selected = if (identified || scope.tagName() == "p") roots else listOf(scores.maxByOrNull { it.value }?.key ?: scope)
    if (selected.any { it.tagName() == "html" || it.tagName() == "#root" }) return null
    val source = selected.joinToString("\n") { it.outerHtml() }
    if (source.length > BODY_LIMIT) return null
    val result = clean(source, url)
    return result.html.takeIf { result.text.length >= 80 }
}
