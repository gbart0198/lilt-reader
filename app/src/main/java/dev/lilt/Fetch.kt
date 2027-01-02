package dev.lilt

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import org.jsoup.Jsoup
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

private fun publicTarget(url: okhttp3.HttpUrl) =
    url.isHttps && url.port == 443 && url.username.isBlank() && url.password.isBlank() &&
        url.host.contains('.') && url.host.any { it.isLetter() } && ':' !in url.host

private lateinit var budget: ReadBudget
private object Manual
/** Asked before following a redirect, which may lead somewhere with rules of its own. */
private class Manners(val before: (String) -> Unit)

private val client = OkHttpClient.Builder()
    .connectTimeout(7, TimeUnit.SECONDS)
    .callTimeout(16, TimeUnit.SECONDS)
    .followRedirects(false)
    .addNetworkInterceptor { chain ->
        val response = chain.proceed(chain.request())
        // Prevent OkHttp replaying a 503 immediately when a server sends Retry-After: 0.
        if (response.code == 503 && response.header("Retry-After") == "0")
            response.newBuilder().header("Retry-After", "1").build()
        else response
    }
    .addInterceptor { chain ->
        // Validate every hop *before* connecting, including publisher image redirects.
        var request = chain.request()
        val manual = request.tag() === Manual
        val manners = request.tag() as? Manners
        val visited = mutableSetOf<String>()
        val hosts = mutableSetOf<String>()
        while (true) {
            val host = request.url.host.trimEnd('.')
            if (!publicTarget(request.url) || socialHost(host) || !visited.add(request.url.toString()) ||
                visited.size > (if (manual) 4 else 7)) throw Unsafe()
            if (manual) {
                if (!canRequestArticle(request.url.toString())) throw ReadDeclined("Open the original on this site.")
                if (hosts.add(host)) budget.begin(host, System.currentTimeMillis())
            }
            val response = chain.proceed(request)
            if (manual) {
                try {
                    budget.finish(host, response.code, response.header("Retry-After"), System.currentTimeMillis())
                } catch (e: ReadDeclined) {
                    response.close()
                    throw e
                }
            }
            if (!response.isRedirect) return@addInterceptor response
            response.close()
            val next = response.header("Location")?.let(request.url::resolve)
                ?: throw IOException("Missing redirect location")
            manners?.before?.invoke(next.toString())
            request = request.newBuilder().url(next).removeHeader("Authorization").build()
        }
        @Suppress("UNREACHABLE_CODE")
        error("Unreachable")
    }
    .dns { host ->
        Dns.SYSTEM.lookup(host).filterNot {
            it.isAnyLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress ||
                it.isSiteLocalAddress || it.isMulticastAddress ||
                (it.address.size == 16 && it.address.first().toInt() and 254 == 252)
        }.ifEmpty { throw UnknownHostException("Public sites only") }
    }.build()

private val manualClient = client.newBuilder().retryOnConnectionFailure(false).build()

class LiltApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        val pauses = getSharedPreferences("site-pauses", MODE_PRIVATE)
        budget = ReadBudget({ pauses.getLong(it, 0L) }, { site, until ->
            pauses.edit().putLong(site, until).apply()
        })
    }

    override fun newImageLoader(context: Context) = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { client }))
            add(coil3.svg.SvgDecoder.Factory())
            if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory()) else add(coil3.gif.GifDecoder.Factory())
        }
        .crossfade(380)
        .build()
}

fun normalize(raw: String): String {
    val trimmed = raw.trim().removePrefix("feed://")
    val url = (if ("://" in trimmed) trimmed else "https://$trimmed").toHttpUrlOrNull()
    require(url != null && publicTarget(url) && trimmed.length < 4096)
    return url.newBuilder().fragment(null).build().toString()
}

data class Page(val url: String, val text: String, val etag: String = "", val modified: String = "", val keep: Boolean = true)

/** A story's full text. Without [keep] it may be shown now, but not stored. */
class FullText(val html: String, val image: String?, val keep: Boolean)
class Unchanged : IOException("Not modified")
class OffLimits : IOException("This site asks apps not to read this page")
/** An address Lilt never follows, however often it is asked. */
class Unsafe : IOException("Invalid HTTPS target")
class Refused(val code: Int, val host: String = "") : IOException("Publisher returned $code")

private fun fetch(url: String, manual: Boolean = false, known: Scout? = null): Page {
    val request = Request.Builder().url(normalize(url))
        .header("User-Agent", "Lilt/1.1 (Android; RSS reader)")
        .apply {
            if (manual) tag(Manual)
            if (known != null && known.etag.isNotEmpty()) header("If-None-Match", known.etag)
            if (known != null && known.modified.isNotEmpty()) header("If-Modified-Since", known.modified)
        }.build()
    return (if (manual) manualClient else client).newCall(request).execute().use { result ->
        if (result.code == 304 && known != null) throw Unchanged()
        if (!result.isSuccessful) throw Refused(result.code)
        val media = result.body.contentType()
        if (manual && media != null && media.subtype !in setOf("html", "xhtml+xml", "json")) {
            throw ReadDeclined("This format needs a browser. Open the original instead.")
        }
        val charset = media?.charset() ?: Charsets.UTF_8
        val source = result.body.source()
        val bytes = Buffer()
        val max = 4L * 1024 * 1024
        while (bytes.size <= max) {
            if (source.read(bytes, 32_768) == -1L) break
        }
        if (bytes.size > max) throw Refused(413)
        val text = bytes.readString(charset)
        if (manual && media?.subtype != "json" &&
            (result.header("cf-mitigated") == "challenge" || challengePage(text))) {
            budget.finish(result.request.url.host.trimEnd('.'), 403, null, System.currentTimeMillis())
        }
        Page(result.request.url.toString(), text, result.header("ETag").orEmpty(), result.header("Last-Modified").orEmpty(),
            result.headers("X-Robots-Tag").none { it.contains("noarchive", true) })
    }
}

fun manualRead(url: String) = fetch(url, true)
/** Whether a site asked for a break the last time it was read. */
fun resting(link: String, now: Long) = link.toHttpUrlOrNull()?.let { budget.until(it.host.trimEnd('.')) - now > 60_000L } == true

private val hasty by lazy { client.newBuilder().callTimeout(3, TimeUnit.SECONDS).build() }
/** For what is nice to have but not worth waiting for. */
internal fun readQuickly(url: String): String =
    hasty.newCall(Request.Builder().url(normalize(url)).header("User-Agent", "Lilt/1.1 (Android; RSS reader)").build()).execute().use {
        if (!it.isSuccessful) throw Refused(it.code)
        it.body.source().run { request(64 * 1024L); buffer.readUtf8() }
    }

/**
 * The picture a page offers for links to it. Reads no further than the page's head when it is named there,
 * and never more than half a megabyte. Null when there is none, or the site doesn't want to be asked.
 */
fun thumbnail(link: String, welcome: (String) -> Boolean = { true }): String? {
    checkRobots(link)
    val manners = Manners { next ->
        if (next.toHttpUrlOrNull()?.let(::publicTarget) != true) throw Unsafe()
        if (!welcome(next)) throw IOException("Resting for now")
        checkRobots(next)
    }
    val request = Request.Builder().url(normalize(link)).header("User-Agent", "Lilt/1.1 (Android; RSS reader)")
        .header("Accept", "text/html,application/xhtml+xml").tag(manners).build()
    client.newCall(request).execute().use { result ->
        if (!result.isSuccessful) throw Refused(result.code, result.request.url.host)
        val media = result.body.contentType()
        if (media != null && media.subtype !in setOf("html", "xhtml+xml")) return null
        val charset = media?.charset() ?: Charsets.UTF_8
        val source = result.body.source()
        val bytes = Buffer()
        val address = result.request.url.toString()
        var head = false
        while (bytes.size < 512 * 1024) {
            if (source.read(bytes, 16_384) == -1L) break
            if (!head) {
                val text = bytes.snapshot().string(charset)
                if (text.contains("</head", true)) {
                    head = true
                    leadImage(text, address)?.let { return it }
                }
            }
        }
        return pagePicture(bytes.readString(charset), address)
    }
}

/** Asks a feed again, throwing [Unchanged] if it has nothing new. */
fun revisit(known: Scout, address: String = known.url): Pair<Parsed, Page> {
    if (isPage(known.url)) checkRobots(known.url)
    val page = fetch(address, known = known)
    // The list may have moved somewhere with other rules.
    if (isPage(known.url) && page.url != normalize(known.url)) checkRobots(page.url)
    return read(page.text, known.url) to page.copy(text = "")
}

private fun read(text: String, url: String) =
    if (isPage(url)) parsePage(text, url) else parseFeed(text, url, System.currentTimeMillis())

/** Works out how to follow an address: as a feed, through the feed it names or keeps in the usual place, or as a list of headlines. */
fun findSource(address: String): Pair<String, Parsed> {
    val url = substackFeed(address) ?: address
    val page = fetch(url)
    if (isProfile(url)) return findSource(profileFeed(page.text) ?: throw IllegalArgumentException("No newsletter"))
    // A newsletter with its own domain is known by that, not by its Substack name.
    val settled = if (substackFeed(url) != null && page.url.endsWith("/feed")) normalize(page.url) else url
    runCatching { return settled to read(page.text, settled) }
    findFeed(page.text, page.url)?.let { named ->
        runCatching { val found = normalize(named); return found to read(fetch(found).text, found) }
    }
    val address = page.url.toHttpUrlOrNull() ?: throw IOException("Invalid address")
    val folder = address.encodedPath.trimEnd('/')
    for (path in listOf("$folder/feed", "$folder/rss.xml", "$folder/feed.xml", "$folder/atom.xml", "$folder/index.xml").distinct()) {
        val guess = address.newBuilder().encodedPath(path).query(null).build().toString()
        try {
            return guess to read(fetch(guess).text, guess)
        } catch (e: Refused) {
            if (e.code == 429 || e.code == 503) throw e
        } catch (e: IllegalArgumentException) { // A page, not a feed.
        } catch (e: IOException) { // Redirected somewhere odd.
        }
    }
    checkRobots(page.url)
    val listing = asPage(page.url)
    return listing to read(page.text, listing)
}

private val robots = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()

/** Index pages are read on a schedule, so they follow the site's rules for robots. */
private fun checkRobots(url: String) {
    val address = url.toHttpUrlOrNull() ?: throw IOException("Invalid address")
    val now = System.currentTimeMillis()
    val rules = robots[address.host]?.takeIf { now - it.first < 86_400_000 }?.second ?: try {
        fetch(address.newBuilder().encodedPath("/robots.txt").query(null).fragment(null).build().toString()).text
    } catch (e: Refused) {
        if (e.code !in 400..499 || e.code == 429) throw e
        ""
    }.also { robots[address.host] = now to it }
    if (!robotsAllow(rules, address.encodedPath + (address.encodedQuery?.let { "?$it" } ?: ""))) throw OffLimits()
}

fun fetchArticle(url: String, title: String): FullText? {
    val page = manualRead(url)
    // A dead link often leads to the front page. That isn't the story.
    fun depth(address: String) = address.substringAfter("://").substringBefore('?').trim('/').count { it == '/' }
    if (depth(page.url) < depth(url) && !sameStory(page.text, title)) return null
    return extractArticle(page.text, page.url)?.let {
        FullText(it, leadImage(page.text, page.url), page.keep && mayKeep(page.text))
    }
}

/** The same, from a page the reader opened in the app. Asks the site for nothing, and is never stored. */
fun articleSeen(html: String, url: String, title: String): FullText? =
    if (challengePage(html) || !sameStory(html, title)) null
    else extractArticle(html, url, seen = true)?.takeIf { Jsoup.parse(it).text().length > 600 }?.let { FullText(it, leadImage(html, url), false) }

fun openLink(context: Context, url: String) {
    if (!url.startsWith("https://")) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show() }
}

fun share(context: Context, story: Story) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, story.title + "\n" + story.link)
    }
    runCatching { context.startActivity(Intent.createChooser(send, "Share story")) }
}
