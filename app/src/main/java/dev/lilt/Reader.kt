package dev.lilt

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.core.view.WindowCompat
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.flow.first
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private data class ReaderPalette(val page: Color, val ink: Color, val accent: Color) {
    val muted get() = ink.copy(alpha = .7f)
    val rule get() = ink.copy(alpha = .12f)
}

@Composable
private fun colors(paper: Paper): ReaderPalette {
    val target = when {
        paper == Paper.Night || (paper == Paper.Auto && LocalDark.current) ->
            LocalLook.current.dark.let { ReaderPalette(it.page, it.ink, it.accent) }
        paper == Paper.Sepia -> ReaderPalette(Color(0xFFF3E4C9), Color(0xFF39261F), Color(0xFF89391F))
        else -> LocalLook.current.light.let { ReaderPalette(it.page, it.ink, it.accent) }
    }
    return ReaderPalette(animateColorAsState(target.page).value, animateColorAsState(target.ink).value,
        animateColorAsState(target.accent).value)
}

@Composable
fun Reader(
    story: Story, feed: Feed, reading: Reading, loading: Boolean, canExpand: Boolean,
    needsPage: Boolean, onText: (FullText) -> Unit,
    threadId: String?, loadDiscussion: suspend (String) -> Discussion, readyDiscussion: (String) -> Discussion?,
    onExpand: () -> Unit, onClose: () -> Unit, onSave: () -> Unit, onLike: () -> Unit, onUnread: () -> Unit,
    onReading: (Reading) -> Unit, onProgress: (Float) -> Unit, onFollow: () -> Unit
) = key(story.id) {
    val context = LocalContext.current
    val palette = colors(reading.paper)
    ReaderBars(reading.paper)
    var options by remember { mutableStateOf(false) }
    var conversation by rememberSaveable { mutableStateOf(false) }
    if (threadId != null) {
        ThreadSheet(threadId, conversation, reading, palette.page, palette.ink, palette.accent, loadDiscussion, readyDiscussion) {
            conversation = false
        }
    }
    var more by remember { mutableStateOf(false) }
    var published by rememberSaveable { mutableStateOf<String?>(null) }
    published?.let { PublishedPage(it, palette.page, palette.ink, palette.accent, story.title,
        onText = if (it == story.link) { text -> onText(text); published = null } else null) { published = null } }
    var leaving by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val report by rememberUpdatedState(onProgress)
    val layout by rememberUpdatedState(reading.copy(paper = Paper.Auto))
    val initial = remember { story.progress.coerceIn(0f, 1f) }
    var restored by remember { mutableStateOf(false) }
    var reported by remember { mutableFloatStateOf(initial) }
    fun fraction() = if (scroll.maxValue in 1 until Int.MAX_VALUE)
        scroll.value.toFloat() / scroll.maxValue else 0f
    fun record(force: Boolean) {
        if (!restored || leaving || scroll.maxValue == 0) return
        val now = fraction()
        if (now != reported && (force || now == 1f || kotlin.math.abs(now - reported) >= .04f)) {
            reported = now
            report(now)
        }
    }
    fun close() {
        record(true)
        leaving = true
        onClose()
    }
    fun unread() {
        leaving = true
        onUnread()
    }
    BackHandler { if (options) options = false else close() }
    LaunchedEffect(scroll) {
        val range = snapshotFlow { scroll.maxValue }.first { it != Int.MAX_VALUE }
        if (initial > 0f) scroll.scrollTo((initial * range).roundToInt())
        restored = true
        var format = layout
        var position = fraction()
        var scrolling = false
        snapshotFlow { Triple(scroll.value, scroll.maxValue, scroll.isScrollInProgress) }.collect { (_, max, moving) ->
            // Keep the reader near the same passage after text reflows, not at the same pixel.
            if (format != layout && !moving) scroll.scrollTo((position * max).roundToInt())
            format = layout
            position = fraction()
            if (moving || scrolling) record(!moving)
            scrolling = moving
        }
    }
    Column(Modifier.fillMaxSize().background(palette.page).systemBarsPadding().displayCutoutPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Tool("arrow-left", "Close article", palette.ink, ::close)
            Text(feed.name, Modifier.weight(1f).padding(horizontal = 6.dp), color = palette.ink,
                style = label(15), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Heart(story.liked, palette.ink, active = palette.accent, onLike = onLike)
            Tool("type", "Reading settings", if (options) palette.accent else palette.ink,
                { options = !options }, options)
            Tool(if (story.saved) "bookmark-check" else "bookmark",
                if (story.saved) "Remove bookmark" else "Save article",
                if (story.saved) palette.accent else palette.ink, onSave, story.saved)
            Box {
                Tool("more-horizontal", "Article actions", palette.ink, { more = true })
                DropdownMenu(expanded = more, onDismissRequest = { more = false },
                    shape = round(20.dp), containerColor = palette.page) {
                    Column(Modifier.widthIn(min = 212.dp).padding(horizontal = 18.dp)) {
                        Action("share-2", "Share article", palette) { more = false; share(context, story) }
                        if (canRequestArticle(story.link)) Action("globe", "View as published", palette) {
                            more = false
                            published = story.link
                        }
                        if (story.link.isNotEmpty()) Action("external-link", "Open original", palette) {
                            more = false
                            openLink(context, story.link)
                        }
                        Action("mail", "Mark unread", palette) { more = false; unread() }
                    }
                }
            }
        }
        AnimatedVisibility(options, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                ReadingPanel(reading, palette, onReading)
            }
        }
        Spacer(Modifier.fillMaxWidth().height(2.dp).drawBehind {
            drawRect(palette.rule)
            drawRect(palette.accent, size = size.copy(width = size.width * fraction()))
        })
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (threadId == null || story.image != null) {
                ReaderPhoto(story, feed.topic, Modifier.widthIn(max = 800.dp).fillMaxWidth()
                    .heightIn(max = 390.dp).aspectRatio(1.68f))
            }
            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 22.dp)) {
                Row(Modifier.padding(top = 16.dp).heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        val caps = LocalLook.current.caps
                        Text(feed.topic.ifBlank { feed.name }.let { if (caps) it.uppercase() else it }, color = palette.accent,
                            style = label(if (caps) 12 else 14).copy(letterSpacing = if (caps) 1.45.sp else 0.sp))
                    }
                    AnimatedVisibility(!feed.followed) {
                        Pill("Follow", palette, onFollow, icon = "plus")
                    }
                }
                SelectionContainer {
                    Column {
                        val headline = when {
                            story.title.length > 115 -> 30
                            story.title.length > 65 -> 33
                            else -> 37
                        }
                        Text(story.title, Modifier.padding(top = 8.dp), color = palette.ink,
                            style = TextStyle(fontFamily = Display, lineBreak = LineBreak.Heading,
                                fontWeight = FontWeight.Medium, fontSize = headline.sp,
                                lineHeight = (headline + 4).sp, letterSpacing = (-.55).sp))
                        val byline = remember(story.author, story.published, feed.name) {
                            listOfNotNull(story.author.ifBlank { feed.name },
                                story.published.takeIf { it > 0 }?.let {
                                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it))
                                }).joinToString("   ·   ")
                        }
                        Text(byline, Modifier.padding(top = 14.dp), color = palette.muted,
                            style = label(14).copy(fontWeight = FontWeight.Normal))
                        if (threadId != null) {
                            Spacer(Modifier.height(16.dp))
                            Pill("Read HN discussion", palette, { conversation = true }, "messages")
                        }
                        HorizontalDivider(Modifier.padding(vertical = 22.dp), color = palette.rule)
                        RichText(story, feed.topic, reading, palette.ink, palette.accent) { published = it }
                    }
                }
                if (story.preview) Column(Modifier.fillMaxWidth().padding(top = 26.dp)
                    .background(palette.accent.copy(alpha = .075f), round(16.dp)).padding(18.dp)) {
                    Text("The rest is for paying subscribers", color = palette.ink, style = label(16))
                    Text("This is the free preview. If you subscribe, sign in on the page to read on.",
                        Modifier.padding(top = 4.dp, bottom = 12.dp), color = palette.muted,
                        style = label(14).copy(fontWeight = FontWeight.Normal))
                    Pill("View as published", palette, { published = story.link }, icon = "globe")
                }
                AnimatedVisibility(canExpand || loading) {
                    Row(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.Center) {
                        if (needsPage && !loading) Pill("Open the full story", palette, { published = story.link },
                            prominent = true, icon = "globe")
                        else Pill(if (loading) "Fetching full text…" else "Fetch full text", palette, onExpand,
                            prominent = true, icon = "book-open", busy = loading)
                    }
                }
                HorizontalDivider(Modifier.padding(top = 32.dp, bottom = 14.dp), color = palette.rule)
                if (story.link.isNotEmpty()) Action("external-link", "Open original", palette) { openLink(context, story.link) }
                Action("mail", "Mark unread", palette, ::unread)
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
private fun ReaderBars(paper: Paper) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val light = paper != Paper.Night && (paper != Paper.Auto || !LocalDark.current)
    DisposableEffect(window, view, light) {
        val bars = WindowCompat.getInsetsController(window, view)
        val status = bars.isAppearanceLightStatusBars
        val nav = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = light
        bars.isAppearanceLightNavigationBars = light
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = nav
        }
    }
}

@Composable
private fun label(points: Int) = TextStyle(fontFamily = Sans,
    fontSize = points.sp, lineHeight = (points + 5).sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Tool(icon: String, title: String, tint: Color, click: () -> Unit, active: Boolean = false,
                 enabled: Boolean = true) {
    IconButton(onClick = click, enabled = enabled, modifier = Modifier.size(48.dp)
        .semantics { contentDescription = title }) {
        Box(Modifier.size(38.dp).background(if (active) tint.copy(alpha = .1f) else Color.Transparent, Pill),
            contentAlignment = Alignment.Center) {
            Crossfade(icon) { Glyph(it, if (enabled) tint else tint.copy(alpha = .35f), 22.dp) }
        }
    }
}

@Composable
private fun Action(icon: String, title: String, p: ReaderPalette, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, p.accent, 21.dp)
        Text(title, Modifier.padding(start = 14.dp), color = p.ink, style = label(16))
    }
}

@Composable
private fun Pill(title: String, p: ReaderPalette, click: () -> Unit, icon: String,
                 prominent: Boolean = false, busy: Boolean = false) {
    val tint = if (prominent) p.page else p.accent
    Surface(onClick = click, enabled = !busy, shape = round(16.dp),
        color = if (prominent) p.accent else p.accent.copy(alpha = .075f), modifier = Modifier.heightIn(min = 46.dp)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = tint, strokeWidth = 2.dp)
            else Glyph(icon, tint, 18.dp)
            Text(title, Modifier.padding(start = 6.dp), color = tint, style = label(14))
        }
    }
}

@Composable
private fun Choices(p: ReaderPalette, titles: List<String>, current: Int, preview: Boolean = false,
                    choose: (Int) -> Unit) {
    val thumb = LocalLook.current.bend(28.dp)
    val position by animateFloatAsState(current.coerceAtLeast(0).toFloat())
    Row(Modifier.fillMaxWidth().selectableGroup()
        .background(p.ink.copy(alpha = .055f), round(17.dp))
        .drawBehind {
            if (current < 0) return@drawBehind
            val step = size.width / titles.size
            val inset = 3.dp.toPx()
            val slot = if (layoutDirection == LayoutDirection.Rtl) titles.lastIndex - position else position
            drawRoundRect(p.accent, Offset(step * slot + inset, inset),
                Size(step - 2 * inset, size.height - 2 * inset), CornerRadius(thumb.toPx()))
        }, verticalAlignment = Alignment.CenterVertically) {
        titles.forEachIndexed { i, title ->
            val color by animateColorAsState(if (i == current) p.page else p.ink)
            Box(Modifier.weight(1f).heightIn(min = 48.dp)
                .selectable(i == current, role = Role.RadioButton) { choose(i) }
                .padding(horizontal = 5.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                val style = if (preview) label(15).copy(fontFamily = face(Face.entries[i])) else label(14)
                Text(title, color = color, style = style)
            }
        }
    }
}

@Composable
private fun ReadingPanel(r: Reading, p: ReaderPalette, change: (Reading) -> Unit) {
    Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().heightIn(max = 260.dp)
        .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Text size", Modifier.weight(1f), style = label(16), color = p.ink)
            Tool("minus", "Smaller text", p.accent, { change(r.copy(size = r.size - 1)) }, enabled = r.size > 15)
            AnimatedContent(r.size) { Text("$it", style = label(17), color = p.ink) }
            Tool("plus", "Larger text", p.accent, { change(r.copy(size = r.size + 1)) }, enabled = r.size < 32)
        }
        Choices(p, listOf("Theme", "Serif", "Sans"), r.face.ordinal, preview = true) {
            change(r.copy(face = Face.entries[it]))
        }
        Choices(p, listOf("Standard", "Spacious"), if (r.spacious) 1 else 0) {
            change(r.copy(spacious = it == 1))
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth / LocalDensity.current.fontScale < 296.dp) 2 else 4
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Paper.entries.chunked(columns).forEach { papers ->
                    Choices(p, papers.map { it.name }, papers.indexOf(r.paper)) {
                        change(r.copy(paper = papers[it]))
                    }
                }
            }
        }
    }
}
