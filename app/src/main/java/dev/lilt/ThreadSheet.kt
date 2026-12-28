package dev.lilt

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadSheet(id: String, visible: Boolean, reading: Reading, paper: Color, text: Color, accent: Color,
                fetch: suspend (String) -> Discussion, close: () -> Unit) {
    // Keep the reader's position and folds outside the sheet's dialog lifetime.
    val scroll = rememberLazyListState()
    val collapsed = rememberSaveable(id) { mutableStateOf(emptyList<String>()) }
    if (!visible) return
    val context = LocalContext.current
    var result by remember(id) { mutableStateOf<Discussion?>(null) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        try {
            result = fetch(id)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = if (e is ReadDeclined) e.message else "Couldn’t load replies. Open the original thread on Hacker News."
        }
    }
    ModalBottomSheet(onDismissRequest = close, containerColor = paper, contentColor = text,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).padding(horizontal = 21.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Kicker("Hacker News", color = accent)
                    Text("Discussion", Modifier.padding(top = 5.dp), color = text,
                        fontFamily = Display, fontSize = 31.sp, fontWeight = FontWeight.Medium)
                }
                Round("external-link", "Open thread on Hacker News", text) { openLink(context, itemUrl(id)) }
                Round("x", "Close discussion", text, text.copy(.07f), click = close)
            }
            val thread = result
            val replies = thread?.replies.orEmpty()
            val status = when {
                error != null -> error!!
                thread == null -> "Loading replies…"
                replies.isEmpty() -> "No public replies available yet."
                thread.limited -> "Showing ${replies.size} replies · Full thread on Hacker News"
                else -> "${replies.size} ${if (replies.size == 1) "reply" else "replies"} · via HN Search"
            }
            Text(status, Modifier.padding(vertical = 13.dp), color = text.copy(.7f), fontSize = 14.sp, lineHeight = 20.sp)
            HorizontalDivider(color = text.copy(.14f))
            if (error == null && thread == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = accent)
            if (thread != null) {
                ReplyList(thread, reading, paper, text, accent, scroll, collapsed, Modifier.fillMaxWidth().weight(1f)) {
                    openLink(context, itemUrl(id))
                }
            }
        }
    }
}

private class Fold(private val opening: Boolean, val window: FoldWindow) {
    // One clock for both hinges, including reversals in the middle of a tap.
    val progress = Animatable(if (opening) 1f else 0f)
    val openness get() = if (opening) FastOutSlowInEasing.transform(1f - progress.value)
        else window.openness(progress.value)
    fun paperScale(height: Float) = if (opening) openness else window.scale(height, progress.value)
}

// Measure the original text at its normal width. Trim before applying the fold,
// so the layer begins with the exact scanline at the top of the reader.
private fun Modifier.trimTop(cut: () -> Int) = clipToBounds().layout { measurable, constraints ->
    val child = measurable.measure(constraints)
    val skip = cut().coerceIn(0, child.height)
    layout(child.width, child.height - skip) { child.place(0, -skip) }
}

private val Reply.inset get() = (minOf(depth, 4) * 12).dp

@Composable
private fun ReplyList(thread: Discussion, reading: Reading, paper: Color, text: Color, accent: Color,
                      scroll: LazyListState, collapsed: MutableState<List<String>>,
                      modifier: Modifier, openThread: () -> Unit) {
    val motions = remember { mutableStateMapOf<String, Fold>() }
    val active = motions.toMap()
    val folded = remember(collapsed.value) { collapsed.value.toSet() }
    val rows = remember(thread, folded, active) { thread.visible(folded + active.keys) }

    fun toggle(reply: Reply, headingHeight: Int) {
        val id = reply.id
        val opening = id in collapsed.value
        val animate = ValueAnimator.areAnimatorsEnabled()
        if (!animate) motions.remove(id)
        if (id !in motions) {
            val row = scroll.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }
            val skipped = if (opening || row == null) 0 else (-row.offset).coerceAtLeast(0)
            if (animate) motions[id] = Fold(opening, FoldWindow(skipped, headingHeight))
            // Rebase the list and trim the same pixels from the row in ONE layout
            // pass. No intermediate frame shows the start of a scrolled comment.
            if (row != null && skipped > 0) scroll.requestScrollToItem(row.index)
        }
        collapsed.value = if (opening) collapsed.value - id else collapsed.value + id
    }
    // Independent hinges for adjacent rows. A second tap reverses in place.
    for ((id, fold) in active) key(id) {
        val closing = id in folded
        LaunchedEffect(fold, closing) {
            val target = if (closing) 1f else 0f
            val duration = if (closing) COLLAPSE_MS else 380
            val remaining = (duration * abs(target - fold.progress.value)).roundToInt().coerceAtLeast(120)
            fold.progress.animateTo(target, tween(remaining, easing = LinearEasing))
            if (!closing && fold.window.skipped > 0) {
                // A second tap reversed this collapse. Put the clipped pixels back
                // without changing the visible line or stealing another row's anchor.
                val anchor = scroll.layoutInfo.visibleItemsInfo.firstOrNull()
                if (anchor?.key == id) {
                    scroll.requestScrollToItem(anchor.index, fold.window.skipped - anchor.offset)
                }
            }
            motions.remove(id)
        }
    }

    BoxWithConstraints(modifier) {
        val viewport = maxHeight
        // An interrupted fold must put its cropped prefix back under the same
        // anchor. Only guard that brief reversal, never a normal collapse.
        val restoring = active.any { (id, fold) -> id !in folded && fold.window.skipped > 0 }
        LazyColumn(Modifier.fillMaxSize(), state = scroll, userScrollEnabled = !restoring,
            contentPadding = PaddingValues(bottom = 20.dp)) {
            items(rows, key = { it.id }) { reply ->
                val moving = active[reply.id]
                val closed = reply.id in folded
                var headingHeight by remember { mutableIntStateOf(0) }
                val onTap = { toggle(reply, headingHeight) }
                Column(Modifier.branch(reply.inset, accent)) {
                    val heading = if (moving != null && moving.window.skipped > 0) {
                        Modifier.trimTop { moving.window.headingCut(moving.progress.value) }
                    } else Modifier
                    ReplyHeading(reply, closed, moving, text, accent, onTap,
                        heading.onSizeChanged { headingHeight = it.height })
                    if (moving != null) {
                        val children = remember(moving, folded, thread) {
                            val start = thread.replies.indexOf(reply) + 1
                            thread.visible(folded, start, start + reply.descendants)
                        }
                        FoldingPage(reply, children, folded, reading, text, accent, paper, viewport, moving)
                    } else {
                        if (!closed) ReplyBody(reply, reading, text, onTap)
                        HorizontalDivider(color = text.copy(.1f))
                    }
                }
            }
            item {
                TextButton(openThread, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                    Text("View on Hacker News", color = accent, fontFamily = Sans)
                }
            }
        }
    }
}

private fun Modifier.branch(indent: Dp, accent: Color): Modifier {
    if (indent == 0.dp) return this
    return drawBehind {
        val x = (indent - 7.dp).toPx()
        drawLine(accent.copy(.15f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
    }.padding(start = indent)
}

// Only the visible page needs to fold. Keep long subtrees lazy, and restore
// separate, keyed rows once the paper lies flat again.
@Composable
private fun FoldingPage(root: Reply, children: List<Reply>, folded: Set<String>, reading: Reading,
                        text: Color, accent: Color, paper: Color, viewport: Dp, fold: Fold) {
    val rule = text.copy(.1f)
    LazyColumn(Modifier.fillMaxWidth().paperFold(paper, fold.window.skipped > 0, fold::paperScale)
        .heightIn(max = viewport).clearAndSetSemantics {}, userScrollEnabled = false) {
        item {
            val crop = fold.window.hiddenBody
            if (crop > 0) {
                Box(Modifier.trimTop { crop }) { ReplyBody(root, reading, text) }
            } else ReplyBody(root, reading, text)
            if (children.isNotEmpty()) HorizontalDivider(color = rule)
        }
        itemsIndexed(children, key = { _, it -> it.id }) { index, child ->
            Column(Modifier.branch(child.inset - root.inset, accent)) {
                ReplyHeading(child, child.id in folded, null, text, accent, toggle = null)
                if (child.id !in folded) ReplyBody(child, reading, text)
                if (index != children.lastIndex) HorizontalDivider(color = rule)
            }
        }
    }
    val extra = (children.lastOrNull()?.inset ?: root.inset) - root.inset
    HorizontalDivider(Modifier.drawWithContent {
        clipRect(left = extra.toPx() * fold.openness) { this@drawWithContent.drawContent() }
    }, color = rule)
}

@Composable
private fun ReplyHeading(reply: Reply, closed: Boolean, motion: Fold?, text: Color, accent: Color,
                         toggle: (() -> Unit)?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val count = reply.descendants + 1
    val label = if (closed) "Expand comment" else "Collapse comment"
    val author = reply.author.ifBlank { "Anonymous" }
    val date = remember(reply.time) {
        if (reply.time > 0) DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(reply.time)) else ""
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = toggle != null, role = Role.Button, onClickLabel = label) { toggle?.invoke() }
            .semantics {
                stateDescription = "Level ${reply.depth + 1}, " + if (closed) "collapsed" else "expanded"
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(21.dp).background(accent.copy(if (closed) .15f else .075f), CircleShape),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(11.dp, 1.6.dp).background(accent))
                Box(Modifier.size(11.dp, 1.6.dp).graphicsLayer {
                    val open = motion?.openness ?: if (closed) 0f else 1f
                    rotationZ = 90f * (1f - open)
                    alpha = 1f - open
                }.background(accent))
            }
            Text(author, Modifier.weight(1f), color = accent, fontWeight = FontWeight.Bold,
                fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            AnimatedContent(closed, transitionSpec = {
                (fadeIn(tween(95, delayMillis = 75)) togetherWith fadeOut(tween(75))).using(null)
            }) { hidden ->
                Text(if (hidden) "$count hidden" else date, color = if (hidden) accent else text.copy(.67f),
                    fontSize = 12.sp, fontWeight = if (hidden) FontWeight.Medium else FontWeight.Normal)
            }
        }
        if (toggle != null) {
            Round("arrow-up-right", "Open comment by $author on Hacker News", text.copy(.72f), size = 17.dp) {
                openLink(context, itemUrl(reply.id))
            }
        } else {
            Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                Glyph("arrow-up-right", text.copy(.72f), 17.dp)
            }
        }
    }
}

@Composable
private fun ReplyBody(reply: Reply, reading: Reading, text: Color, toggle: (() -> Unit)? = null) {
    val body = @Composable {
        Text(reply.text, Modifier.fillMaxWidth().padding(bottom = 16.dp), color = text,
            fontFamily = if (reading.serif) Display else Sans, fontSize = (reading.size - 1).sp,
            lineHeight = (reading.size * if (reading.spacious) 1.61f else 1.36f).sp)
    }
    if (toggle == null) {
        body()
        return
    }
    // Observe short taps without consuming presses needed for selection or scrolling.
    val onTap by rememberUpdatedState(toggle)
    Box(Modifier.pointerInput(reply.id) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
            if (up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis &&
                (up.position - down.position).getDistance() < viewConfiguration.touchSlop) onTap()
        }
    }) { SelectionContainer(content = body) }
}
