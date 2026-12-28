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
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

private fun publicTarget(url: okhttp3.HttpUrl) =
    url.isHttps && url.port == 443 && url.username.isBlank() && url.password.isBlank() &&
        url.host.contains('.') && url.host.any { it.isLetter() } && ':' !in url.host

private lateinit var budget: ReadBudget
private object Manual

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
        val visited = mutableSetOf<String>()
        val hosts = mutableSetOf<String>()
        while (true) {
            val host = request.url.host.trimEnd('.')
            if (!publicTarget(request.url) || socialHost(host) || !visited.add(request.url.toString()) ||
                visited.size > (if (manual) 4 else 7)) throw IOException("Invalid HTTPS target")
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
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
        .crossfade(380)
        .build()
}

fun normalize(raw: String): String {
    val trimmed = raw.trim().removePrefix("feed://")
    val url = (if ("://" in trimmed) trimmed else "https://$trimmed").toHttpUrlOrNull()
    require(url != null && publicTarget(url) && trimmed.length < 4096)
    return url.newBuilder().fragment(null).build().toString()
}

data class Page(val url: String, val text: String, val etag: String = "", val modified: String = "")
class Unchanged : IOException("Not modified")
class Refused(code: Int) : IOException("Publisher returned $code")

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
        if (manual && result.headers("X-Robots-Tag").any { it.contains("noarchive", true) }) {
            throw ReadDeclined("This publisher asks not to keep a copy.")
        }
        val charset = media?.charset() ?: Charsets.UTF_8
        val source = result.body.source()
        val bytes = Buffer()
        val max = 4L * 1024 * 1024
        while (bytes.size <= max) {
            if (source.read(bytes, 32_768) == -1L) break
        }
        if (bytes.size > max) throw IOException("Document too large")
        val text = bytes.readString(charset)
        if (manual && media?.subtype != "json" &&
            (result.header("cf-mitigated") == "challenge" || challengePage(text))) {
            budget.finish(result.request.url.host.trimEnd('.'), 403, null, System.currentTimeMillis())
        }
        Page(result.request.url.toString(), text, result.header("ETag").orEmpty(), result.header("Last-Modified").orEmpty())
    }
}

fun manualRead(url: String) = fetch(url, true)

/** Asks a feed again, throwing [Unchanged] if it has nothing new. */
fun revisit(known: Scout): Pair<Parsed, Page> {
    val page = fetch(known.url, known = known)
    return parseFeed(page.text, known.url, System.currentTimeMillis()) to page.copy(text = "")
}

fun fetchFeed(url: String, autodetect: Boolean = false): Pair<String, Parsed> {
    val page = fetch(url).text
    val now = System.currentTimeMillis()
    return try {
        url to parseFeed(page, url, now)
    } catch (e: IllegalArgumentException) {
        if (!autodetect) throw e
        val found = normalize(findFeed(page, url) ?: throw e)
        found to parseFeed(fetch(found).text, found, now)
    }
}

fun fetchArticle(url: String): String? {
    val page = manualRead(url)
    return extractArticle(page.text, page.url)
}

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
