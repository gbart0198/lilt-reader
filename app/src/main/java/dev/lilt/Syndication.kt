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

// A row holds two copies of a body and must fit in one 2 MB read.
private const val BODY_LIMIT = 220_000
private const val DRAWING_LIMIT = 300_000
private val tracker = Regex("""(?i)(?:^|[./_?&=-])(?:pixel|beacon|track(?:er|ing)?|1x1|spacer|feedflare|analytics|doubleclick|feedsportal)(?:$|[./_?&=-])""")
private val imageFile = Regex("""(?i)\.(?:jpe?g|png|webp|avif|gif)(?:[?#]|$)""")
internal const val DRAWING = "data:image/svg+xml;base64,"
private val semantic = Cleaner(Safelist.none().addTags(
    "p", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "ul", "ol", "li",
    "strong", "b", "i", "em", "pre", "code", "br", "img", "a", "figure", "figcaption", "hr", "sub", "sup", "del", "s", "mark",
    "table", "thead", "tbody", "tfoot", "tr", "th", "td", "caption", "dl", "dt", "dd"
).addAttributes("a", "href", "data-embed").addAttributes("th", "colspan", "rowspan").addAttributes("td", "colspan", "rowspan").addAttributes("img", "src", "alt").preserveRelativeLinks(true))

internal fun secure(raw: String, base: String): String? {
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

/** The address of a picture wherever a page keeps it, preferring a size that suits a phone. */
internal fun Element.source(base: String): String? {
    val sets = listOf(attr("data-srcset"), attr("data-lazy-srcset"), attr("srcset")) +
        (parent()?.takeIf { it.tagName() == "picture" }?.select("source")?.map { it.attr("srcset").ifBlank { it.attr("data-srcset") } } ?: emptyList())
    val sized = sets.asSequence().flatMap { set ->
        // Addresses may contain commas, so split only where a new candidate starts.
        set.trim().split(Regex(""",\s+|(?<=\d[wx]),""")).mapNotNull { part ->
            val bits = part.trim().split(Regex("\\s+"))
            val size = bits.getOrNull(1) ?: "1x"
            val width = if (size.endsWith("w")) size.dropLast(1).toIntOrNull() else size.removeSuffix("x").toDoubleOrNull()?.let { (it * 700).toInt() }
            if (bits[0].startsWith("data:") || width == null) null else picture(bits[0], base)?.let { it to width }
        }
    }.toList()
    val plain = sequenceOf("data-src", "data-original", "data-lazy-src", "data-original-src", "src")
        .firstNotNullOfOrNull { key -> attr(key).takeUnless { it.startsWith("data:") }?.let { picture(it, base) } }
    if (plain != null && !Regex("(?i)placeholder|blank|loading|lazy|/transparent").containsMatchIn(plain.substringAfterLast('/')) && sized.none { it.second in 1000..2000 }) return plain
    return (sized.filter { it.second <= 1800 }.maxByOrNull { it.second } ?: sized.minByOrNull { it.second })?.first ?: plain
}

private val players = mapOf("youtube.com" to "YouTube", "youtube-nocookie.com" to "YouTube", "vimeo.com" to "Vimeo")
private val charts = mapOf("datawrapper.dwcdn.net" to "Datawrapper", "flo.uri.sh" to "Flourish", "flourish.studio" to "Flourish",
    "observablehq.com" to "Observable", "infogram.com" to "Infogram", "ourworldindata.org" to "Our World in Data",
    "public.tableau.com" to "Tableau", "plotly.com" to "Plotly", "codepen.io" to "CodePen", "desmos.com" to "Desmos",
    "geogebra.org" to "GeoGebra", "jsfiddle.net" to "JSFiddle", "codesandbox.io" to "CodeSandbox", "google.com" to "Google")

/** What to call an embedded page we can show, or null for ads and trackers. */
internal fun embedName(url: String): Pair<String, Boolean>? {
    val host = runCatching { URI(url).host }.getOrNull() ?: return null
    fun match(all: Map<String, String>) = all.entries.firstOrNull { host == it.key || host.endsWith("." + it.key) }?.value
    if (host.endsWith("google.com") && !url.contains("/spreadsheets/") && !url.contains("/maps/")) return null
    return match(players)?.let { it to false } ?: match(charts)?.let { it to true }
}

private fun figureLink(target: String, label: String) = Element("p").appendChild(Element("a").attr("href", target).attr("data-embed", label))

/** Our own marks for embeds and drawings mean something in the reader. A publisher can't supply them. */
private fun dropForgeries(root: Element) {
    root.select("a[data-embed]").removeAttr("data-embed")
    root.select("img[src^=data:]").removeAttr("src")
}

/** Turns drawings and embeds into something that survives cleaning. Runs before scripts and hidden parts are dropped. */
private fun keepFigures(root: Element, base: String) {
    for (box in root.select("noscript")) {
        val spare = Jsoup.parseBodyFragment(box.wholeText().ifBlank { box.html() }, base).selectFirst("img")
        val place = box.parent()
        val shown = place?.select("img")?.any { box !in it.parents() && it.source(base) != null } == true
        if (spare?.source(base) != null && !shown) box.replaceWith(spare) else box.remove()
    }
    for (math in root.select(".katex-display, .katex, mjx-container, math")) {
        if (math.parent() == null) continue
        val tex = math.selectFirst("annotation[encoding=application/x-tex]")?.text() ?: math.attr("alttext").ifBlank { math.selectFirst("math")?.text() ?: math.text() }
        if (tex.isNotBlank()) math.replaceWith(Element("code").text(tex.trim()))
    }
    for (frame in root.select("iframe")) {
        val raw = listOf("src", "data-src", "data-lazy-src").firstNotNullOfOrNull { key -> frame.attr(key).takeIf { it.isNotBlank() && it != "about:blank" } }
        val target = raw?.let { secure(if (it.startsWith("//")) "https:$it" else it, base) }
        val label = target?.let(::embedName)
        val title = frame.attr("title").trim()
        // The publisher's own interactive: we can't tell what it is, but its title says it isn't an advert.
        if (label == null && title.count { it == ' ' } >= 2 && !Regex("(?i)\\bads?\\b|advert|sponsor|consent|cookie|recaptcha|sign.?in|newsletter|comment").containsMatchIn(title))
            frame.replaceWith(figureLink(base, title.take(120)))
        else if (label == null) frame.remove()
        else frame.replaceWith(figureLink(target, frame.attr("title").ifBlank { frame.attr("aria-label") }.take(120).ifBlank { if (label.second) "Interactive chart" else "Video" }))
    }
    for (svg in root.select("svg")) {
        if (svg.parents().any { it.tagName() == "svg" }) continue
        val picture = drawing(svg)
        if (picture == "") svg.replaceWith(figureLink(base, svg.attr("aria-label").ifBlank { svg.selectFirst("title")?.text().orEmpty() }.ifBlank { "Chart" }.take(120)))
        else if (picture == null) svg.remove()
        else svg.replaceWith(Element("img").attr("src", picture)
            .attr("alt", (svg.selectFirst("title")?.text() ?: svg.attr("aria-label")).take(200)))
    }
    for (anchor in root.select("a")) if (anchor.text().trim() in setOf("#", "¶", "§", "🔗") && anchor.selectFirst("img") == null) anchor.remove()
    // Drawn by a script or a style sheet, which we don't run. Its axis labels alone would read as debris,
    // so name the chart and link to the page that shows it.
    for (canvas in root.select("figure canvas")) canvas.replaceWith(figureLink(base, "Interactive chart"))
    for (box in root.select("figure,[role=img]")) {
        if (box.tagName() == "img" || box.parent() == null || box.parents().any { it.tagName() == "pre" || it.tagName() == "a" }) continue
        if (box.selectFirst("img,picture,table,pre,blockquote,video,audio,a[data-embed]") != null) continue
        val pieces = box.getAllElements().filter { it.ownText().isNotBlank() && it.closest("figcaption") == null }.map { it.ownText().length }
        // Emoji and icons are often marked as images too. A chart has several labels, or a sentence to describe it.
        val described = (sequenceOf(box) + box.select("[role=img]").asSequence()).any { it.attr("role") == "img" && it.isBlock && it.attr("aria-label").count { c -> c == ' ' } >= 2 }
        val chart = described || (pieces.size >= 6 && pieces.average() < 14)
        if (!chart) continue
        val caption = box.selectFirst("figcaption")
        val label = (sequenceOf(box) + box.select("[role=img]").asSequence()).map { it.attr("aria-label") }.firstOrNull { it.isNotBlank() }
        box.empty().appendChild(figureLink(base, (label ?: "Chart").take(160)))
        if (caption != null) box.appendChild(caption)
        box.removeAttr("role")
    }
}

/** An inline chart as a picture, null for icons, or empty if only the page's own style sheet can draw it. */
private fun drawing(svg: Element): String? {
    val box = svg.attr("viewBox").ifBlank { svg.attr("viewbox") }.trim().split(Regex("[\\s,]+")).mapNotNull { it.toDoubleOrNull() }
    val width = box.getOrNull(2) ?: svg.attr("width").removeSuffix("px").toDoubleOrNull() ?: return null
    val height = box.getOrNull(3) ?: svg.attr("height").removeSuffix("px").toDoubleOrNull() ?: return null
    if (width < 150 || height < 60 || svg.select("path,rect,circle,line,polyline,polygon,text,ellipse").size < 4) return null
    val shapes = svg.select("path,rect,circle,polyline,polygon,ellipse")
    fun painted(shape: Element) = (listOf(shape) + shape.parents().takeWhile { it != svg.parent() }).any {
        it.hasAttr("fill") || it.hasAttr("stroke") || "fill" in it.attr("style") || "stroke" in it.attr("style") }
    if (svg.selectFirst("style") == null && shapes.count { it.hasAttr("class") && !painted(it) } * 3 > shapes.size) return ""
    val copy = svg.clone()
    copy.select("script,foreignObject,foreignobject,iframe,image,use[href^=http],animate,set").remove()
    for (node in copy.getAllElements()) for (attribute in node.attributes().toList())
        if (attribute.key.startsWith("on", true) || attribute.value.contains("javascript:", true)) node.removeAttr(attribute.key)
    copy.attr("xmlns", "http://www.w3.org/2000/svg")
    if (copy.html().contains("xlink:")) copy.attr("xmlns:xlink", "http://www.w3.org/1999/xlink")
    copy.removeAttr("class").removeAttr("style").attr("width", width.toString()).attr("height", height.toString())
    if (box.size < 4) copy.attr("viewBox", "0 0 $width $height")
    val doc = org.jsoup.nodes.Document("")
    doc.outputSettings().syntax(org.jsoup.nodes.Document.OutputSettings.Syntax.xml).prettyPrint(false)
    doc.appendChild(copy)
    // The HTML parser lowercases names that SVG spells in camel case.
    val xml = doc.html().replace("viewbox=", "viewBox=").replace(Regex("(?i)(</?)(lineargradient|radialgradient|clippath|textpath)"))
        { it.groupValues[1] + mapOf("lineargradient" to "linearGradient", "radialgradient" to "radialGradient",
            "clippath" to "clipPath", "textpath" to "textPath").getValue(it.groupValues[2].lowercase()) }
        .replace("currentColor", "#3b3340", true)
    if (xml.length > 90_000) return ""
    return "data:image/svg+xml;base64," + java.util.Base64.getEncoder().encodeToString(xml.toByteArray())
}

// Buttons and sign-up boxes that newsletters repeat between paragraphs.
private const val PROMPTS = ".subscription-widget-wrap,.subscription-widget-wrap-editor,.image-link-expand,.fake-input-wrapper"

private data class Body(val html: String, val text: String, val image: String?)

private fun clean(source: String, base: String, prepared: Boolean = false): Body {
    val doc = Jsoup.parseBodyFragment(source, base)
    if (!prepared) {
        dropForgeries(doc.body())
        keepFigures(doc.body(), base)
    }
    doc.select(".gutter,.lineno,.linenos,.line-numbers-rows,.line-number,button").remove()
    doc.select(PROMPTS).remove()
    // Writers also use these buttons for links of their own. Those stay.
    for (box in doc.select(".captioned-button-wrap,.button-wrapper"))
        if (box.select("a").let { links -> links.isNotEmpty() && links.all { isPrompt(it.attr("href")) } }) box.remove()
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
        val src = img.attr("src").takeIf { it.startsWith(DRAWING) } ?: img.source(base)
        if (src == null) img.remove() else img.attr("src", src)
    }
    for (div in doc.select("div,section").filter { block -> block.parents().none { it.tagName() == "pre" || it.tagName() == "td" } }) div.appendElement("br")
    val safe = semantic.clean(doc)
    safe.outputSettings().prettyPrint(false)
    val body = safe.body()
    var ink = DRAWING_LIMIT
    for (img in body.select("img[src^=data:]")) {
        ink -= img.attr("src").length
        if (ink < 0) img.replaceWith(figureLink(base, img.attr("alt").ifBlank { "Chart" }))
    }
    fun Element.weight() = outerHtml().length - select("img[src^=data:]").sumOf { it.attr("src").length }
    // Trim whole nodes rather than cutting through a serialized attribute.
    if (body.weight() > BODY_LIMIT) {
        var remaining = BODY_LIMIT
        for (child in body.childNodes().toList()) {
            remaining -= (child as? Element)?.weight() ?: child.outerHtml().length
            if (remaining < 0) child.remove()
        }
    }
    return Body(body.html().trim(), body.text(), body.select("img").map { it.attr("src") }.firstOrNull { !it.startsWith(DRAWING) })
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

internal fun date(raw: String): Long? {
    val value = raw.trim().take(100)
    if (value.isBlank()) return null
    val rss = value.substringAfter(", ").substringBefore(" (")
    return runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
        ?: rssDates.firstNotNullOfOrNull { runCatching { ZonedDateTime.parse(rss, it).toInstant().toEpochMilli() }.getOrNull() }
        ?: runCatching { LocalDateTime.parse(value).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
        ?: runCatching { LocalDate.parse(value).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
}

internal fun digest(feed: String, key: String): String {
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
    val substack = channel.named("generator")?.text()?.trim() == "Substack"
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
        // A post for paying subscribers ends early, with a link to itself.
        val preview = substack && item.named("content:encoded")?.let { source ->
            Jsoup.parseBodyFragment(source.raw().takeLast(1200)).select("a").lastOrNull()?.let {
                it.text().trim() == "Read more" && it.attr("href").trim().substringBefore('?') == link.substringBefore('?') }
        } == true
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
            points = if (comments != null) votes(short?.text.orEmpty()) else 0,
            author = item.authorName().ifBlank { defaultAuthor },
            tags = item.children().filter { it.tagName().substringAfter(':') == "category" }
                .map { it.attr("label").ifBlank { it.attr("term") }.ifBlank { it.plain() }.replace('\n', ' ').trim().take(60) }
                .filter { it.isNotEmpty() }.distinct().take(12).let { if (preview) it + PREVIEW else it }.joinToString("\n")
        )
    }.distinctBy { it.id }.take(50).toList()
    require(stories.isNotEmpty()) { "No stories in feed" }
    return Parsed(name, stories, substack)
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
// Of those, the ones that are never the story, however much text they hold.
private val others = Regex("""(?i)\b(?:comments?|related|recommendations?|references|bibliography|newsletter|cookie|outbrain)\b""")
private val concealed = Regex("""(?i)(?:^|;)\s*(?:display\s*:\s*none|(?:content-)?visibility\s*:\s*(?:hidden|collapse)|opacity\s*:\s*0(?:\.0+)?(?=\s*(?:;|!|$)))""")
private val restricted = Regex("""(?i)pay-?wall|subscriber-?only|members?-only|content-gated|gated-content|reg-?wall|tp-modal|restricted-content|access-denied|login-required|cf-challenge|challenge-form|captcha-page""")
private val wallText = Regex(
    """(?i)\b(?:(?:log ?in|sign ?in|subscribe|register|purchase|unlock)(?: now)? (?:to |for )?(?:continue|read|access|full text|the full article)|""" +
        """(?:subscription|login|authentication) required|you.ve reached your (?:free |article )?limit|verify (?:that )?you are (?:a )?human|checking your browser|enable javascript and cookies|access denied|page not found|service unavailable)\b"""
)
private const val STORY_BODY = "[itemprop=articleBody], .post-content, .entry-content, .article-body, .article__body, .articleBody, .article-content, .story-body, .c-article-body, #article-body"
private const val DISCARD = "script,style,template,noscript,svg,math,iframe,object,canvas,nav,aside,footer,button,dialog,select,textarea,details:not([open]),[hidden],[inert],[aria-hidden=true],[role=navigation],[role=banner],[role=complementary],[role=dialog],[role=contentinfo]"

private fun Element.substance() = select("p,pre,blockquote").sumOf { it.text().length }
private fun Element.carries(total: Int) = substance().let { it >= 800 && it * 5 >= total * 2 }

// Prune before measuring text. Don't unwrap a gate or use a hidden copy as a fallback.
// [free]: the publisher declares the story free, so a class named after their paywall isn't one here.
// [loose]: a long story with a small sign-up link somewhere isn't gated by that link.
private fun visibleArticleTree(node: Element, total: Int, free: Boolean, loose: Boolean, depth: Int = 0): Boolean {
    if (depth > 80) return false
    val label = (node.className() + " " + node.id()).replace('_', '-')
    if (restricted.containsMatchIn(label) || node.hasAttr("data-paywall")) {
        val small = !node.carries(total)
        // "Subscriber login" in a menu is a link. Anything in the story's own way is a gate.
        val link = node.tagName() in setOf("li", "a") || node.parents().any { it.tagName() in setOf("li", "ul") }
        if (!free && !(loose && small && link)) return false
        // Their paragraphs carry the plain word. Anything longer is the sign-up box itself.
        if (small && !(free && node.classNames().contains("paywall"))) {
            node.remove()
            return true
        }
    }
    val structural = node.tagName() in setOf("body", "main", "article") || node.attr("role") in setOf("main", "article")
    val hidden = node.classNames().any { it in setOf("hidden", "visually-hidden", "sr-only", "d-none") }
    // A wrapper called "with-sidebar" holds the story as well. Most of a page's text is never its furniture.
    if (hidden || concealed.containsMatchIn(node.attr("style")) ||
        (!structural && boilerplate.containsMatchIn(label) && (others.containsMatchIn(label) || !node.carries(total)))) {
        node.remove()
        return true
    }
    for (child in node.children()) if (!visibleArticleTree(child, total, free, loose, depth + 1)) return false
    return true
}

private fun Element.outerMatches(selector: String): List<Element> {
    val matches = select(selector).toSet()
    return matches.filter { node -> node.parents().none { it in matches } }
}

private val furniture = Regex("(?i)(?<![a-z])(?:logo|icons?)(?![a-z])|favicon|avatar|sprite|badge|button|banner-ad|placeholder|gravatar|emoji|spacer|shields\\.io")

fun leadImage(html: String, url: String): String? = Jsoup.parse(html.take(600_000), url)
    .select("meta[property=og:image],meta[property=og:image:url],meta[property=og:image:secure_url],meta[name=twitter:image],meta[property=twitter:image],meta[name=twitter:image:src],link[rel=image_src]")
    .firstNotNullOfOrNull { tag -> secure(tag.attr("content").ifBlank { tag.attr("href") }, url) }

/** Failing that, the first picture in the page that looks like part of the story. */
fun pagePicture(html: String, url: String): String? {
    leadImage(html, url)?.let { return it }
    val page = Jsoup.parse(html, url).body()
    page.select("nav,footer,aside,[hidden],noscript").remove()
    val scope = page.selectFirst("article") ?: page.selectFirst("main,[role=main]") ?: page.also { it.select("header").remove() }
    return scope.select("img").asSequence().take(80).filter { img ->
        val wide = img.dimension("width")
        (wide == null || wide >= 200) && (img.dimension("height") ?: 200) >= 120 &&
            !furniture.containsMatchIn(img.className() + " " + img.id() + " " + img.attr("alt") + " " + img.attr("src").substringAfterLast('/'))
    }.mapNotNull { it.source(url) }.firstOrNull { !it.substringBefore('?').endsWith(".svg", true) && !it.substringBefore('?').endsWith(".gif", true) }
}

private val access = Regex(""""isAccessibleForFree\\?"\s*:\s*\\?"?(true|false)""", RegexOption.IGNORE_CASE)

/** Some publishers let a page be read but not kept. */
fun mayKeep(html: String) = Jsoup.parse(html.take(400_000)).select("meta[name=robots],meta[name=googlebot]")
    .none { it.attr("content").contains("noarchive", true) }

private val telling = Regex("""[\p{L}\p{N}]{4,}""")
/** Whether a page is about the story it was opened for, and not a consent form, an error or the next article. */
internal fun sameStory(html: String, title: String): Boolean {
    val wanted = telling.findAll(title.lowercase()).map { it.value }.toSet()
    val doc = Jsoup.parse(html)
    val found = telling.findAll((listOf(doc.title()) + doc.select("h1").map { it.text() } +
        doc.select("meta[property=og:title]").map { it.attr("content") }).joinToString(" ").lowercase()).map { it.value }.toSet()
    return wanted.isNotEmpty() && wanted.count { it in found } * 5 >= wanted.size * 2
}

/** [seen]: the page as it stood in front of the reader, already without anything hidden from them. */
fun extractArticle(html: String, url: String, seen: Boolean = false): String? {
    if (html.length > 3_000_000) return null
    val doc = Jsoup.parse(html, url)
    val page = doc.body()
    if (page.getAllElements().size > 30_000) return null
    val declared = access.findAll(html).map { it.groupValues[1].lowercase() }.toSet()
    if (!seen && doc.select("[itemprop=isAccessibleForFree]").any { (it.attr("content") + it.attr("href") + it.text()).contains("false", true) }) return null
    val free = seen || declared == setOf("true")
    // The publisher says this one is for subscribers. The page itself decides what to show them.
    if (!seen && "false" in declared) return null
    if (!free && page.selectFirst("[data-paywall],.paywall,#paywall") != null ||
        page.selectFirst("body[hidden],body[aria-hidden=true]") != null) return null
    dropForgeries(page)
    keepFigures(page, url)
    page.select(DISCARD).remove()
    val total = page.substance()
    // Many open pages carry a sign-in box somewhere. It only means a gate when there is little else to read.
    val open = total > 3000 || free
    if ((total < 1200 && !free && page.selectFirst("input[type=password]") != null) ||
        !visibleArticleTree(page, total, free, total > 3000) || page.parent() == null) return null
    val wall = wallText.findAll(page.text()).map { it.value.lowercase() }
    if ((!free || seen) && wall.any { phrase -> (!open && !seen) || " to " in phrase || " for " in phrase || "limit" in phrase }) return null
    page.select("header,form,.login,.post-navigation").remove()
    // The reader shows the title itself.
    page.select("h1").filter { it.text().length > 3 && doc.title().contains(it.text(), true) }.forEach { it.remove() }

    // Publishers' own markup first. If that finds nothing, or a fraction of the page, look for where the text is.
    val dense = page.clone().let(::densest)
    val marked = markedArticle(page)
    val length = marked?.sumOf { it.text().length } ?: 0
    val selected = if (dense != null && dense.text().length > maxOf(1200, length * 8 / 5)) listOf(dense)
        else if (length >= 80) marked!! else listOf(dense ?: return null)
    val source = selected.joinToString("\n") { it.outerHtml() }
    if (source.length > 1_500_000) return null
    val result = clean(source, url, prepared = true)
    return result.html.takeIf { result.text.length >= 80 }
}

/** The element whose own paragraphs carry the most prose. Null for lists of other stories. */
private fun densest(page: Element): Element? {
    val scores = mutableMapOf<Element, Double>()
    for (block in page.select("p,pre,blockquote")) {
        if (block.parents().any { it.tagName() == "blockquote" || it.tagName() == "li" }) continue
        val length = block.text().length
        if (length < 40 || block.select("a").sumOf { it.text().length } * 2 > length) continue
        block.parents().take(4).forEachIndexed { i, parent -> scores[parent] = (scores[parent] ?: 0.0) + length * listOf(1.0, .8, .6, .4)[i] }
    }
    return scores.entries.sortedByDescending { it.value }.take(6).map { it.key }.firstOrNull { best ->
        val prose = best.select("p,pre,blockquote").filter { it.text().length >= 40 }
        val text = best.text().length
        best.tagName() !in setOf("html", "#root") && prose.size >= 3 && prose.sumOf { it.text().length } >= 600 &&
            best.select("h2 a,h3 a,h4 a").size * 2 <= prose.size && best.select("article").size <= 2 &&
            best.select("a").sumOf { it.text().length } * 5 <= text * 2
    }
}

private fun markedArticle(page: Element): List<Element>? {
    // Never pool paragraphs from different cards in a listing.
    var articles = page.outerMatches("article,[role=article]")
    if (articles.size > 1) {
        // One long article above a few teasers is still that article.
        val lengths = articles.map { it.text().length }
        val longest = lengths.indices.maxBy { lengths[it] }
        if (lengths[longest] < 1500 || lengths.filterIndexed { i, _ -> i != longest }.any { it * 5 > lengths[longest] }) return null
        articles = listOf(articles[longest])
    }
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
    return selected
}
