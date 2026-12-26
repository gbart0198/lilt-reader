package dev.lilt

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

private data class Run(
    val text: String = "", val bold: Boolean = false, val italic: Boolean = false,
    val code: Boolean = false, val url: String = ""
)
private data class Block(
    val runs: List<Run> = emptyList(), val image: String = "", val alt: String = "",
    val heading: Int = 0, val quote: Boolean = false, val pre: Boolean = false,
    val marker: String = ""
)

private fun Element.secure(attr: String) = absUrl(attr).takeIf { it.startsWith("https://", true) }.orEmpty()

// Split at block boundaries and media, retaining inherited inline styles across both.
private fun blocks(story: Story): List<Block> {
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
                        runs += if (runs.last().url == face.url) face.copy(text = " ") else Run(" ")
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
                val src = node.secure("src")
                if (src.isNotEmpty() && src.substringBefore('#') != story.image?.substringBefore('#')) {
                    flush(style)
                    result += Block(image = src, alt = node.attr("alt"))
                }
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
            "h1", "h2", "h3", "h4", "h5", "h6" -> style.copy(heading = tag.last().digitToInt())
            else -> style
        }
        val font = when (tag) {
            "strong", "b" -> face.copy(bold = true)
            "em", "i" -> face.copy(italic = true)
            "code" -> face.copy(code = true)
            "a" -> face.copy(url = node.secure("href"))
            else -> face
        }
        node.childNodes().forEach { walk(it, next, font) }
        if (boundary) flush(next)
        if (tag == "li") marker = ""
    }
    walk(Jsoup.parseBodyFragment(story.html, story.link).body(), Block(), Run())
    if (result.none { it.runs.isNotEmpty() } && story.summary.isNotBlank())
        result += Block(runs = listOf(Run(story.summary)))
    return result
}

@Composable
internal fun RichText(story: Story, topic: String, reading: Reading, ink: Color, accent: Color) {
    val parts = remember(story.html, story.summary, story.image, story.link) { blocks(story) }
    val context = LocalContext.current
    val body = if (reading.serif) Display else Sans
    Column(verticalArrangement = Arrangement.spacedBy(if (reading.spacious) 29.dp else 20.dp)) {
        for (part in parts) {
            if (part.image.isNotEmpty()) {
                ReaderPhoto(story.copy(image = part.image, title = part.alt), topic,
                    Modifier.fillMaxWidth().heightIn(max = 480.dp).clip(RoundedCornerShape(8.dp)), inline = true)
                continue
            }
            val heading = part.heading > 0
            val scale = when {
                part.pre -> .8f
                part.heading in 1..2 -> 1.36f
                heading -> 1.16f
                part.quote -> 1.08f
                else -> 1f
            }
            val points = reading.size * scale
            val leading = (points * when { heading -> 1.19f; reading.spacious -> 1.78f; else -> 1.49f }).sp
            val linkColor = if (part.runs.any { it.url.isNotEmpty() }) accent else Color.Unspecified
            val text = remember(part, context, linkColor) {
                buildAnnotatedString {
                    var linkStart = 0
                    for ((i, run) in part.runs.withIndex()) {
                        if (run.url != part.runs.getOrNull(i - 1)?.url) linkStart = length
                        val start = length
                        append(run.text)
                        if (run.bold || run.italic || run.code) addStyle(SpanStyle(
                            fontWeight = if (run.bold) FontWeight.Bold else null,
                            fontStyle = if (run.italic) FontStyle.Italic else null,
                            fontFamily = if (run.code) FontFamily.Monospace else null,
                            fontSize = if (run.code && !part.pre) .86.em else TextUnit.Unspecified
                        ), start, length)
                        if (run.url.isNotEmpty() && part.runs.getOrNull(i + 1)?.url != run.url) {
                            val styles = TextLinkStyles(
                                style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                                pressedStyle = SpanStyle(background = linkColor.copy(alpha = .13f))
                            )
                            val link = LinkAnnotation.Url(run.url, styles) { openLink(context, run.url) }
                            addLink(link, linkStart, length)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = if (heading) 12.dp else 0.dp)) {
                if (part.marker.isNotEmpty()) Text(part.marker, Modifier.padding(end = 12.dp),
                    color = accent, fontFamily = body, fontSize = points.sp, lineHeight = leading)
                Text(text, modifier = when {
                    part.pre -> Modifier.fillMaxWidth()
                        .background(ink.copy(alpha = .055f), RoundedCornerShape(8.dp)).padding(14.dp)
                    part.quote -> Modifier.drawBehind {
                        drawRect(accent.copy(alpha = .6f), size = size.copy(width = 2.dp.toPx()))
                    }.padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                    else -> Modifier
                }, style = TextStyle(
                    color = if (part.quote) accent else ink,
                    fontFamily = when { part.pre -> FontFamily.Monospace; heading || part.quote -> Display; else -> body },
                    fontStyle = if (part.quote && !part.pre) FontStyle.Italic else FontStyle.Normal,
                    fontWeight = if (heading) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = points.sp,
                    hyphens = if (part.pre) Hyphens.None else Hyphens.Auto,
                    lineBreak = if (heading) LineBreak.Heading else LineBreak.Simple,
                    lineHeight = leading
                ))
            }
        }
    }
}
