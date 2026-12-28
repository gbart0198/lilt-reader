package dev.lilt

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/*
 * Sites without a feed. The site's own index page is read like one: its list of headlines, nothing more.
 * An article is only requested when the reader opens it.
 */

// Marks a source as an index page, so an error page is never mistaken for one when a real feed breaks.
private const val PAGE_MARK = "#page"
fun isPage(url: String) = url.endsWith(PAGE_MARK)
fun asPage(url: String) = url.substringBefore('#') + PAGE_MARK

private val sideways = Regex("""(?i)^(?:tags?|topics?|categor(?:y|ies)|authors?|about|contact|careers?|jobs|login|signin|sign-?up|register|subscribe|newsletters?|privacy|terms|legal|search|page|account|help|support|pricing|products?|solutions|customers?|events?|press|cookies?|advertis\w+|shop|store|donate|rss|feed)$""")
private val asset = Regex("""(?i)\.(?:jpe?g|png|gif|webp|svg|pdf|zip|mp[34]|xml|css|js)$""")
private val months = "Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|June?|July?|Aug(?:ust)?|Sept?(?:ember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?"
private val written = Regex("""(?i)(?<![\d-])(?:($months)\.? (\d{1,2})(?:st|nd|rd|th)?,? (\d{4})|(\d{1,2}) ($months)\.?,? (\d{4})|(\d{4})-(\d{2})-(\d{2}))(?!\d)""")
private val shortMonth = DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("MMM d uuuu").toFormatter(Locale.US)

internal fun writtenDate(text: String): Long {
    val (m1, d1, y1, d2, m2, y2, y3, m3, d3) = written.find(text)?.destructured ?: return 0
    return runCatching {
        if (y3.isNotEmpty()) LocalDate.of(y3.toInt(), m3.toInt(), d3.toInt())
        else LocalDate.parse((m1 + m2).take(3) + " " + d1 + d2 + " " + y1 + y2, shortMonth)
    }.getOrNull()?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli() ?: 0
}

private fun String.site() = runCatching { URI(this).host.orEmpty().lowercase().removePrefix("www.") }.getOrDefault("")
private fun String.steps() = runCatching { URI(this).rawPath.orEmpty() }.getOrDefault("").trim('/').split('/').filter { it.isNotEmpty() }

private data class Find(val link: String, val title: String, val group: String, val card: Element, val headed: Boolean)

fun parsePage(html: String, source: String): Parsed {
    val url = source.substringBefore('#')
    val doc = Jsoup.parse(html, url)
    require(!challengePage(html)) { "Not a listing" }
    val name = (doc.selectFirst("meta[property=og:site_name]")?.attr("content").orEmpty()
        .ifBlank { doc.title().split(" | ", " – ", " — ", " · ").minByOrNull { it.length }.orEmpty() }).trim().ifBlank { url.site() }
    doc.select("nav,footer,script,style,noscript,template,form,[hidden],[aria-hidden=true] a,[role=navigation],[role=contentinfo]").remove()
    val home = url.site()
    val here = url.steps()

    // A link leads to a story if its address reads like one.
    val targets = LinkedHashMap<Element, String>()
    for (a in doc.select("a[href]")) {
        val link = secure(a.attr("href"), url)?.substringBefore('#')?.takeIf { it.site() == home && !asset.containsMatchIn(it.substringBefore('?')) } ?: continue
        val steps = link.steps()
        if (steps.isEmpty() || steps == here || here.size > steps.size && here.take(steps.size) == steps) continue
        if (steps.last().matches(sideways) || steps.dropLast(1).any { it.lowercase() in setOf("tag", "tags", "topic", "label", "category", "author", "authors", "page") }) continue
        val below = steps.size > here.size && steps.take(here.size) == here && here.isNotEmpty()
        val slug = steps.last()
        if (!below && !(slug.length >= 12 && slug.count { it == '-' || it == '_' } >= 2) && !slug.any { it.isDigit() }) continue
        // A link in running text points away from the list, not at an item of it.
        val prose = a.parents().firstOrNull { it.tagName() == "p" }
        if (prose != null && prose.text().length > a.text().length * 2 + 30) continue
        targets[a] = link.trimEnd('/')
    }
    val finds = LinkedHashMap<String, Find>()
    for ((a, link) in targets) {
        // Its card is the largest box around it that leads nowhere else.
        var card = a
        for (parent in a.parents().take(7)) {
            if (parent.tagName() in setOf("body", "main", "html") || parent.select("a").any { (targets[it] ?: link) != link }) break
            card = parent
        }
        val heading = card.selectFirst("h1,h2,h3,h4,h5,h6")
        val anchor = card.select("a").filter { targets[it] == link }.maxByOrNull { it.text().length } ?: a
        // Without a heading, a link around a whole card still has the title as a piece of its own.
        val piece = anchor.getAllElements().drop(1).map { it.text() }.firstOrNull { text ->
            text.length in 12..160 && text.count { it == ' ' } >= 2 && writtenDate(text) == 0L && text.length < anchor.text().length }
        val title = (heading?.text() ?: piece ?: anchor.text())
            .replace(written, " ").replace(Regex("""\s+"""), " ").trim(' ', '·', '|', '—', '-')
        if (title.length !in 8..220 || title.count { it.isLetter() } < 6 || ' ' !in title) continue
        val steps = link.steps()
        val group = steps.dropLast(1).joinToString("/") { step -> if (step.all(Char::isDigit)) "#" else step }
        val old = finds[link]
        if (old == null || !old.headed && heading != null) finds[link] = Find(link, title, group, card, heading != null)
    }
    // Stories share a path. The rest of the page, such as products and policies, doesn't.
    val prefix = here.joinToString("/")
    fun score(group: String, all: List<Find>) = all.size *
        (if (prefix.isNotEmpty() && (group == prefix || group.startsWith("$prefix/"))) 3.0 else 1.0) *
        (if (all.count { it.headed } * 2 > all.size) 1.5 else 1.0) *
        (if (all.map { it.title.count { c -> c == ' ' } }.average() >= 2.5) 1.0 else .3)
    val scores = finds.values.groupBy { it.group }.mapValues { score(it.key, it.value) }
    val best = scores.values.maxOrNull() ?: 0.0
    val under = finds.values.filter { prefix.isNotEmpty() && (it.group == prefix || it.group.startsWith("$prefix/")) }
    val chosen = (if (under.size >= 5) under else finds.values.filter { scores.getValue(it.group) >= best * .4 }).take(40)
    require(chosen.size >= 3) { "Not a listing" }
    return Parsed(name.take(80), chosen.map { find ->
        val card = find.card
        val date = card.selectFirst("time[datetime]")?.attr("datetime")?.let(::date) ?: writtenDate(card.text())
        val summary = card.select("p").map { it.text() }
            .firstOrNull { it.length > 40 && it != find.title && !find.title.startsWith(it) }.orEmpty().take(450)
        Story(id = digest(source, find.link), feedUrl = source, title = find.title, link = find.link, summary = summary,
            image = card.select("img").firstNotNullOfOrNull { it.source(url) }, published = date)
    }.distinctBy { it.id })
}

/** Whether robots.txt lets us read [path]. Rules for "lilt" win over those for everyone. The longest match decides. */
internal fun robotsAllow(robots: String, path: String): Boolean {
    val groups = mutableListOf<Pair<MutableSet<String>, MutableList<Pair<Boolean, String>>>>()
    var naming = false
    for (raw in robots.take(500_000).lineSequence()) {
        val line = raw.substringBefore('#').trim()
        val value = line.substringAfter(':', "").trim()
        when (line.substringBefore(':').trim().lowercase()) {
            "user-agent" -> {
                if (!naming) groups += mutableSetOf<String>() to mutableListOf()
                groups.last().first += value.lowercase()
                naming = true
            }
            "allow", "disallow" -> {
                naming = false
                if (value.isNotEmpty()) groups.lastOrNull()?.second?.add(line.startsWith("a", true) to value)
            }
        }
    }
    val rules = groups.filter { "lilt" in it.first }.ifEmpty { groups.filter { "*" in it.first } }.flatMap { it.second }
    fun matches(rule: String): Boolean {
        val exact = rule.endsWith('$')
        val pattern = rule.removeSuffix("$").split('*').joinToString(".*") { Regex.escape(it) }
        return Regex(pattern).matchAt(path, 0)?.let { !exact || Regex(pattern).matches(path) } == true
    }
    return rules.filter { matches(it.second) }.maxWithOrNull(compareBy({ it.second.length }, { it.first }))?.first ?: true
}
