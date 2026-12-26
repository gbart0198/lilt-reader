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
        Story(
            id = digest(url, key.ifBlank { link.ifBlank { "$title\n$published\n$summary" } }),
            feedUrl = url, title = title.ifBlank { name }, link = link, summary = summary,
            html = body?.html.orEmpty(), image = image, published = published,
            author = item.authorName().ifBlank { defaultAuthor }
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

private val boilerplate = Regex("""(?i)\b(?:comments?|related|social|share|sidebar|subscribe|promo|ads?|advertisement|newsletter|cookie|recommendations|outbrain|paywall)\b""")

fun extractArticle(html: String, url: String): String? {
    val doc = Jsoup.parse(html, url)
    doc.select("script,style,nav,aside,footer,form,button,dialog,noscript,iframe,[hidden],[aria-hidden=true],[role=navigation]").remove()
    for (node in doc.select("[class],[id]")) {
        if (boilerplate.containsMatchIn(node.className() + " " + node.id())) node.remove()
    }
    doc.select("header, .post-navigation, .pswp-caption-content, .ad, .byline, .author-box").remove()
    // Some publishers split one story into several adjacent containers around ads.
    val sections = doc.select(".post-content, .entry-content, [itemprop=articleBody], .article-body")
        .filter { node -> node.parents().none { it.hasClass("post-content") || it.hasClass("entry-content") ||
            it.attr("itemprop") == "articleBody" || it.hasClass("article-body") } }
    if (sections.isNotEmpty()) {
        val article = clean(sections.joinToString("\n") { it.html() }, url)
        if (article.text.length >= 220) return article.html
    }
    val scores = mutableMapOf<Element, Int>()
    for (p in doc.select("p")) {
        val length = p.text().length
        if (length < 45 || p.select("a").sumOf { it.text().length } > length / 3) continue
        var ancestor = p.parent()
        for (depth in 0..5) {
            val node = ancestor ?: break
            val weight = when {
                node.tagName() == "article" || node.attr("itemprop") == "articleBody" -> 15
                node.tagName() == "main" -> 11
                else -> 10 - depth
            }
            scores[node] = (scores[node] ?: 0) + weight * length
            ancestor = node.parent()
        }
    }
    val best = scores.maxByOrNull { it.value }?.key ?: return null
    val content = clean(best.html(), url)
    return content.html.takeIf { content.text.length >= 220 }
}
