package dev.lilt

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.max
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONTokener
import kotlin.coroutines.resume
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

internal data class Run(
    val text: String = "", val bold: Boolean = false, val italic: Boolean = false,
    val code: Boolean = false, val url: String = "", val shift: Int = 0, val struck: Boolean = false, val marked: Boolean = false
)
internal data class Block(
    val runs: List<Run> = emptyList(), val image: String = "", val alt: String = "",
    val heading: Int = 0, val quote: Boolean = false, val pre: Boolean = false,
    val marker: String = "", val caption: Boolean = false, val rule: Boolean = false,
    val embed: String = "", val table: List<List<List<Run>>> = emptyList(), val headed: Boolean = false
)

// Inline content of a table cell. Breaks inside it stay breaks.
private fun cell(node: Element): List<Run> {
    val runs = mutableListOf<Run>()
    fun walk(n: Node, face: Run) {
        if (n is TextNode) {
            val text = n.wholeText.replace(Regex("""\s+"""), " ")
            if (text.isNotBlank() || text.isNotEmpty() && runs.lastOrNull()?.text?.endsWith(" ") == false) runs += face.copy(text = text)
        } else if (n is Element) {
            if ((n.normalName() == "br" || n.isBlock) && runs.isNotEmpty() && runs.last().text != "\n") runs += Run("\n")
            n.childNodes().forEach { walk(it, face.styled(n)) }
        }
    }
    node.childNodes().forEach { walk(it, Run()) }
    while (runs.lastOrNull()?.text?.isBlank() == true) runs.removeAt(runs.lastIndex)
    return runs
}

private fun Run.styled(node: Element) = when (node.normalName()) {
    "strong", "b", "dt" -> copy(bold = true)
    "em", "i" -> copy(italic = true)
    "code" -> copy(code = true)
    "sup" -> copy(shift = 1)
    "sub" -> copy(shift = -1)
    "s", "del" -> copy(struck = true)
    "mark" -> copy(marked = true)
    "a" -> copy(url = node.secure("href"))
    else -> this
}

// Pages also use tables for layout and for numbering code. Those read better as ordinary text.
private fun grid(table: Element): Block? {
    if (table.selectFirst("pre,table table,h1,h2,h3") != null) return null
    val all = table.select("tr")
    val held = mutableMapOf<Int, Int>() // Columns still covered by a taller cell above, and for how many rows.
    val rows = all.take(200).map { row ->
        val line = mutableListOf<List<Run>>()
        fun skipHeld() {
            while ((held[line.size] ?: 0) > 0) {
                held[line.size] = held.getValue(line.size) - 1
                line += emptyList<Run>()
            }
        }
        for (cell in row.children()) if ((cell.normalName() == "td" || cell.normalName() == "th") && line.size < 24) {
            skipHeld()
            val down = (cell.attr("rowspan").toIntOrNull() ?: 1).coerceIn(1, 200) - 1
            repeat((cell.attr("colspan").toIntOrNull() ?: 1).coerceIn(1, 24)) { i ->
                if (down > 0) held[line.size] = down
                line += if (i == 0) cell(cell) else emptyList()
            }
        }
        skipHeld()
        line.toList()
    }.filter { row -> row.any { it.isNotEmpty() } }.let {
        if (all.size > 200) it.plusElement(listOf(listOf(Run("${all.size - 200} more rows in the original", italic = true)))) else it
    }
    val columns = rows.maxOfOrNull { it.size } ?: 0
    if (rows.size < 2 || columns < 2 || table.select("img").size > 2) return null
    val first = table.selectFirst("tr")
    return Block(table = rows.map { it + List(columns - it.size) { emptyList() } },
        headed = first?.parent()?.normalName() == "thead" || first?.children()?.all { it.normalName() == "th" } == true)
}

private fun Element.secure(attr: String) = absUrl(attr).takeIf { it.startsWith("https://", true) }.orEmpty()

// Image services serve one upload under many addresses, but the upload keeps its own long name.
internal fun samePicture(a: String, b: String?): Boolean {
    if (b == null) return false
    fun name(url: String) = url.substringBefore('#').substringBefore('?').replace("%2F", "/", true).substringAfterLast('/')
    return a.substringBefore('#') == b.substringBefore('#') || name(a).length > 30 && name(a) == name(b)
}

// Split at block boundaries and media, retaining inherited inline styles across both.
internal fun blocks(story: Story): List<Block> {
    val result = mutableListOf<Block>()
    val runs = mutableListOf<Run>()
    var marker = ""
    var space = false
    fun flush(style: Block) {
        while (!style.pre && runs.lastOrNull()?.text == "\n") runs.removeAt(runs.lastIndex)
        if (runs.any { it.text.isNotBlank() }) {
            result += style.copy(runs = runs.toList(), marker = marker)
            marker = ""
        }
        runs.clear()
        space = false
    }
    fun walk(node: Node, style: Block, face: Run) {
        if (node is TextNode) {
            val raw = node.wholeText
            if (style.pre) runs += face.copy(text = raw)
            else if (raw.isNotEmpty()) {
                val word = node.text().trim()
                if (word.isNotEmpty()) {
                    if ((space || raw.first().isWhitespace()) && runs.isNotEmpty() && runs.last().text != "\n")
                        runs += if (runs.last().url == face.url) Run(" ", url = face.url) else Run(" ")
                    runs += face.copy(text = word)
                }
                space = raw.last().isWhitespace()
            }
            return
        }
        if (node !is Element) return
        val tag = node.normalName()
        when (tag) {
            "br" -> {
                if (runs.isNotEmpty() && runs.last().text != "\n") runs += Run("\n")
                space = false
                return
            }
            "img" -> {
                val src = node.attr("src").takeIf { it.startsWith(DRAWING) } ?: node.secure("src")
                if (src.isNotEmpty() && !(samePicture(src, story.image) && result.none { it.image.isNotEmpty() })) {
                    flush(style)
                    result += Block(image = src, alt = node.attr("alt"))
                }
                return
            }
            "hr" -> {
                flush(style)
                if (result.isNotEmpty() && !result.last().rule) result += Block(rule = true)
                return
            }
            "a" -> if (node.hasAttr("data-embed") && node.secure("href").isNotEmpty()) {
                flush(style)
                result += Block(embed = node.secure("href"), alt = node.attr("data-embed"))
                return
            }
            "table" -> grid(node)?.let { block ->
                flush(style)
                node.selectFirst("caption")?.text()?.takeIf { it.isNotBlank() }?.let { result += Block(listOf(Run(it)), caption = true) }
                result += block
                return
            }
        }
        val boundary = node.isBlock && !style.pre
        if (boundary) flush(style)
        if (tag == "li") {
            marker = if (node.parent()?.normalName() == "ol") "${node.elementSiblingIndex() + 1}." else "•"
        }
        val next = when (tag) {
            "blockquote" -> style.copy(quote = true)
            "pre" -> style.copy(pre = true)
            "figcaption", "caption" -> style.copy(caption = true)
            "h1", "h2", "h3", "h4", "h5", "h6" -> style.copy(heading = tag.last().digitToInt())
            else -> style
        }
        val font = face.styled(node)
        node.childNodes().forEach { walk(it, next, font) }
        if (boundary) flush(next)
        if (tag == "li") marker = ""
    }
    walk(Jsoup.parseBodyFragment(story.html, story.link).body(), Block(), Run())
    while (result.lastOrNull()?.rule == true) result.removeAt(result.lastIndex)
    // The reader has already shown the title.
    fun String.plain() = lowercase().filter { it.isLetterOrDigit() }
    result.take(3).firstOrNull { block -> block.heading > 0 && block.runs.joinToString("") { it.text }.plain() == story.title.plain() }?.let(result::remove)
    if (result.none { it.runs.isNotEmpty() } && story.summary.isNotBlank())
        result += Block(runs = listOf(Run(story.summary)))
    return result
}

@Composable
internal fun RichText(story: Story, topic: String, reading: Reading, ink: Color, accent: Color, onPage: (String) -> Unit) {
    val parts = remember(story.html, story.summary, story.image, story.link) { blocks(story) }
    val context = LocalContext.current
    val body = face(reading.face)
    Column(verticalArrangement = Arrangement.spacedBy(if (reading.spacious) 29.dp else 20.dp)) {
        for (part in parts) {
            if (part.image.isNotEmpty()) {
                val drawn = isDrawing(part.image)
                ReaderPhoto(story.copy(image = part.image, title = part.alt), topic,
                    Modifier.fillMaxWidth().heightIn(max = 480.dp).clip(round(8.dp))
                        // Charts are drawn for white pages and often have no background of their own.
                        .then(if (drawn) Modifier.background(Color.White).padding(10.dp) else Modifier), inline = true)
                continue
            }
            if (part.rule) {
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(ink.copy(alpha = .16f)))
                continue
            }
            if (part.embed.isNotEmpty()) {
                Embed(part.embed, part.alt, ink, accent, onPage)
                continue
            }
            if (part.table.isNotEmpty()) {
                Grid(part, (reading.size * .82f), ink, accent)
                continue
            }
            val heading = part.heading > 0
            val scale = when {
                part.pre || part.caption -> .8f
                part.heading in 1..2 -> 1.36f
                heading -> 1.16f
                part.quote -> 1.08f
                else -> 1f
            }
            val points = reading.size * scale
            val leading = (points * when { heading -> 1.19f; reading.spacious -> 1.78f; else -> 1.49f }).sp
            val linkColor = if (part.runs.any { it.url.isNotEmpty() }) accent else Color.Unspecified
            val text = remember(part, context, linkColor) { annotate(part.runs, part.pre, linkColor, context) }
            if (part.pre) {
                // Code keeps its lines and scrolls sideways.
                Box(Modifier.fillMaxWidth().background(ink.copy(alpha = .055f), round(8.dp))
                    .horizontalScroll(rememberScrollState()).padding(14.dp)) {
                    Text(text, softWrap = false, style = TextStyle(color = ink, fontFamily = FontFamily.Monospace,
                        fontSize = points.sp, lineHeight = (points * 1.5f).sp))
                }
                continue
            }
            Row(Modifier.fillMaxWidth().padding(top = if (heading) 12.dp else 0.dp)) {
                if (part.marker.isNotEmpty()) Text(part.marker, Modifier.padding(end = 12.dp),
                    color = accent, fontFamily = body, fontSize = points.sp, lineHeight = leading)
                Text(text, modifier = when {
                    part.quote -> Modifier.drawBehind {
                        drawRect(accent.copy(alpha = .6f), size = size.copy(width = 2.dp.toPx()))
                    }.padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                    else -> Modifier
                }, style = TextStyle(
                    color = if (part.caption) ink.copy(alpha = .72f) else if (part.quote) accent else ink,
                    fontFamily = when { part.caption -> Sans; heading || part.quote -> Display; else -> body },
                    fontStyle = if (part.quote) FontStyle.Italic else FontStyle.Normal,
                    fontWeight = if (heading) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = points.sp,
                    hyphens = Hyphens.Auto,
                    lineBreak = if (heading) LineBreak.Heading else LineBreak.Simple,
                    lineHeight = leading
                ))
            }
        }
    }
}

internal fun isDrawing(url: String) = url.startsWith(DRAWING) || url.substringBefore('?').endsWith(".svg", true)

private fun annotate(runs: List<Run>, pre: Boolean, linkColor: Color, context: Context) = buildAnnotatedString {
    var linkStart = 0
    for ((i, run) in runs.withIndex()) {
        if (run.url != runs.getOrNull(i - 1)?.url) linkStart = length
        val start = length
        append(run.text)
        if (run != Run(run.text, url = run.url)) addStyle(SpanStyle(
            fontWeight = if (run.bold) FontWeight.Bold else null,
            fontStyle = if (run.italic) FontStyle.Italic else null,
            fontFamily = if (run.code) FontFamily.Monospace else null,
            fontSize = if (run.shift != 0) .7.em else if (run.code && !pre) .86.em else TextUnit.Unspecified,
            baselineShift = when { run.shift > 0 -> BaselineShift.Superscript; run.shift < 0 -> BaselineShift.Subscript; else -> null },
            textDecoration = if (run.struck) TextDecoration.LineThrough else null,
            background = if (run.marked) Color(0x55FFC04D) else Color.Unspecified
        ), start, length)
        if (run.url.isNotEmpty() && runs.getOrNull(i + 1)?.url != run.url) {
            val styles = TextLinkStyles(
                style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                pressedStyle = SpanStyle(background = linkColor.copy(alpha = .13f))
            )
            addLink(LinkAnnotation.Url(run.url, styles) { openLink(context, run.url) }, linkStart, length)
        }
    }
}

/** A table whose columns fit their words, scrolling sideways when they don't fit the screen. */
@Composable
private fun Grid(part: Block, points: Float, ink: Color, accent: Color) {
    val context = LocalContext.current
    val columns = part.table.first().size
    val line = ink.copy(alpha = .14f)
    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        var bottoms by remember(part) { mutableStateOf(listOf<Int>()) }
        Layout(content = {
            part.table.forEachIndexed { y, row ->
                for (cell in row) {
                    val text = remember(cell, accent) { annotate(cell, false, accent, context) }
                    Text(text, Modifier.padding(end = 18.dp, top = 9.dp, bottom = 9.dp), color = ink, fontFamily = Sans,
                        fontSize = points.sp, lineHeight = (points * 1.36f).sp,
                        fontWeight = if (y == 0 && part.headed) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }, modifier = Modifier.drawBehind {
            for (y in bottoms) drawLine(line, Offset(0f, y.toFloat()), Offset(size.width, y.toFloat()), 1.dp.toPx())
        }) { cells, limits ->
            val widest = 230.dp.roundToPx()
            val placed = cells.map { it.measure(Constraints(maxWidth = widest)) }
            val widths = IntArray(columns) { x -> placed.filterIndexed { i, _ -> i % columns == x }.maxOf { it.width } }
            val rows = placed.chunked(columns)
            val heights = rows.map { row -> row.maxOf { it.height } }
            val ends = heights.runningReduce(Int::plus)
            if (bottoms != ends) bottoms = ends
            layout(max(widths.sum(), limits.minWidth), heights.sum()) {
                var top = 0
                rows.forEachIndexed { y, row ->
                    var left = 0
                    row.forEachIndexed { x, item ->
                        item.placeRelative(left, top)
                        left += widths[x]
                    }
                    top += heights[y]
                }
            }
        }
    }
}

/** A chart that lives on another site. Nothing is requested from it until the reader asks. */
@Composable
private fun Embed(url: String, title: String, ink: Color, accent: Color, onPage: (String) -> Unit) {
    val context = LocalContext.current
    val known = remember(url) { embedName(url) }
    val name = known?.first
    val chart = known?.second == true
    var open by remember(url) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(round(14.dp)).background(ink.copy(alpha = .055f))) {
        if (open) EmbeddedPage(url) { open = false }
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                if (chart && !open) open = true else if (known == null) onPage(url) else openLink(context, url)
            }
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, color = ink, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
                Text(if (known == null) "See it on the page as published" else if (chart && !open) "Tap to load it from $name" else "Open on $name",
                    Modifier.padding(top = 2.dp), color = accent, fontFamily = Sans, fontSize = 13.sp)
            }
            Glyph(if (chart && !open) "chevron-down" else if (known == null) "globe" else "external-link", accent, 20.dp)
        }
    }
}

@Composable
private fun PauseWithApp(view: WebView?) {
    LifecycleResumeEffect(view) {
        view?.onResume()
        onPauseOrDispose { view?.onPause() }
    }
}

// A copy of the page without what the reader can't see on it. Empty when something stands in front of the story.
private const val VISIBLE_PAGE = """(function(){
  var marked = [];
  try {
    var all = document.body.querySelectorAll('*'), gate = false, tall = innerHeight, wide = innerWidth;
    if (all.length > 30000) return '';
    // A page that can't be scrolled is being held.
    [document.documentElement, document.body].forEach(function(r) {
      if (/hidden|clip/.test(getComputedStyle(r).overflowY) && document.body.scrollHeight > tall * 1.5) gate = true;
    });
    for (var i = 0; i < all.length && !gate; i++) {
      var e = all[i], c = getComputedStyle(e), box = e.getBoundingClientRect();
      var name = (e.getAttribute('class') || '') + ' ' + e.id + ' ' + (e.tagName === 'IFRAME' ? e.src : '');
      // Text further down may only be waiting to fade in.
      var faint = c.opacity === '0' && box.top < tall;
      if (c.display === 'none' || c.visibility === 'hidden' || faint || /blur/.test(c.filter)) { marked.push(e); continue; }
      if (c.position === 'fixed' && box.height > tall * .35 && box.width > wide * .6 && c.pointerEvents !== 'none' &&
          box.top < tall && box.bottom > 0) gate = true;
      if (c.position === 'fixed' && box.height > 60 && box.width > wide * .6 && box.top < tall && box.bottom > 0 &&
          /subscri|sign in|log in|register|membership|free trial|keep reading|continue reading/i.test(e.innerText || '')) gate = true;
      if (e.tagName !== 'P' && /pay-?wall|reg-?wall|barrier|piano|tp-(modal|container|iframe)|gateway|gated/i.test(name) &&
          box.height > 140 && box.width > 200 && (e.innerText || '').length < 1500) gate = true;
      if (/hidden|clip/.test(c.overflowY) && e !== document.body && e.scrollHeight > e.clientHeight * 1.4 + 40) {
        var held = (e.innerText || '').length;
        if (held > 1500 && e.clientHeight > 200) gate = true;
        else if (held > 200) marked.push(e);
      }
    }
    if (gate) return '';
    marked.forEach(function(e) { e.setAttribute('data-lilt-unseen', ''); });
    var copy = document.documentElement.cloneNode(true);
    copy.querySelectorAll('[data-lilt-unseen]').forEach(function(e) { e.remove(); });
    return copy.outerHTML;
  } catch (e) { return ''; }
  finally { marked.forEach(function(e) { e.removeAttribute('data-lilt-unseen'); }); }
})()"""

/** The page as its publisher made it, for what a reading view can't show. Only opened by a tap. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun PublishedPage(url: String, page: Color, ink: Color, accent: Color, title: String, onText: ((FullText) -> Unit)?, onClose: () -> Unit) {
    var readable by remember { mutableStateOf<FullText?>(null) }
    // Where the story's address led by itself, before the reader followed any link.
    var landed by remember { mutableStateOf<String?>(null) }
    var strayed by remember { mutableStateOf(false) }
    var visits by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var view by remember { mutableStateOf<WebView?>(null) }
    var host by remember { mutableStateOf(android.net.Uri.parse(url).host.orEmpty()) }
    PauseWithApp(view)
    Dialog({ view?.takeIf { it.canGoBack() }?.goBack() ?: onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Column(Modifier.fillMaxSize().background(page).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Round("x", "Close page", ink, click = onClose)
                Text(host.removePrefix("www."), Modifier.weight(1f).padding(horizontal = 6.dp),
                    color = ink, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                if (loading) CircularProgressIndicator(Modifier.padding(12.dp).size(18.dp), color = ink, strokeWidth = 2.dp)
                Round("external-link", "Open in browser", ink) { openLink(context, url) }
            }
            // Look again a few times: pages fill in late, and the reader may sign in or answer a banner.
            LaunchedEffect(visits) {
                readable = null
                if (visits > 0 && onText != null) for (pause in listOf(900L, 2500L, 5000L, 8000L, 12_000L, 20_000L, 30_000L)) {
                    delay(pause)
                    val current = view ?: break
                    val here = current.url ?: break
                    if (listOfNotNull(url, landed).none { samePage(here, it) }) break
                    val html = suspendCancellableCoroutine { next ->
                        current.evaluateJavascript(VISIBLE_PAGE) { if (next.isActive) next.resume(it) }
                    }
                    readable = withContext(Dispatchers.Default) {
                        runCatching { (JSONTokener(html).nextValue() as? String)?.let { articleSeen(it, here, title) } }.getOrNull()
                    }
                    if (readable != null) break
                }
            }
            readable?.let { text ->
                Row(Modifier.fillMaxWidth().background(accent).clickable(role = Role.Button) { onText?.invoke(text) }
                    .heightIn(min = 52.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center) {
                    Glyph("book-open", page, 19.dp)
                    Text("Read it in Lilt", Modifier.padding(start = 10.dp), color = page, fontFamily = Sans,
                        fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
            }
            AndroidView(factory = { owner ->
                WebView(owner).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setGeolocationEnabled(false)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (request.isForMainFrame && request.hasGesture()) strayed = true
                            return request.isForMainFrame && request.url.scheme != "https"
                        }
                        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                            host = android.net.Uri.parse(url).host.orEmpty()
                        }
                        override fun onPageFinished(view: WebView, url: String) {
                            loading = false
                            if (!strayed) landed = url
                            visits++
                        }
                        // The page ran out of memory. Close it instead of the app.
                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                            onClose()
                            return true
                        }
                    }
                    view = this
                    loadUrl(url)
                }
            }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxSize())
        }
    }
}

// A chart service we know, after a tap, kept away from files and third-party cookies.
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EmbeddedPage(url: String, onGone: () -> Unit) {
    var shown by remember { mutableStateOf<WebView?>(null) }
    PauseWithApp(shown)
    AndroidView(factory = { context ->
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setGeolocationEnabled(false)
            settings.useWideViewPort = true
            android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    if (request.hasGesture()) openLink(context, request.url.toString())
                    // Follow the service's own redirects and nothing else.
                    return request.hasGesture() || embedName(request.url.toString())?.second != true
                }
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    onGone()
                    return true
                }
            }
            shown = this
            loadUrl(url)
        }
    }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxWidth().height(430.dp).background(Color.White))
}

private fun samePage(a: String, b: String): Boolean {
    fun key(url: String) = url.substringBefore('#').substringAfter("://").removePrefix("www.").let { address ->
        address.substringBefore('?').trimEnd('/') + address.substringAfter('?', "").split('&')
            .filter { it.isNotEmpty() && !it.startsWith("utm_") && !it.startsWith("fbclid") }.sorted()
    }
    return key(a) == key(b)
}
