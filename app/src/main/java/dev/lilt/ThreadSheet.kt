package dev.lilt

import android.animation.ValueAnimator
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import java.text.DateFormat
import java.util.Date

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

private class Fold(opening: Boolean) {
    val openness = Animatable(if (opening) 0f else 1f)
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

    fun toggle(reply: Reply, index: Int) {
        // A long comment may have scrolled its own heading out of sight.
        if (scroll.firstVisibleItemIndex == index && scroll.firstVisibleItemScrollOffset > 0) {
            scroll.requestScrollToItem(index)
        }
        val id = reply.id
        val opening = id in collapsed.value
        if (ValueAnimator.areAnimatorsEnabled()) motions.getOrPut(id) { Fold(opening) }
        else motions.remove(id)
        collapsed.value = if (opening) collapsed.value - id else collapsed.value + id
    }
    // Independent hinges for adjacent rows. A second tap reverses in place.
    for ((id, fold) in active) key(id) {
        val closing = id in folded
        LaunchedEffect(fold, closing) {
            fold.openness.animateTo(if (closing) 0f else 1f,
                tween(if (closing) 340 else 380, easing = FastOutSlowInEasing))
            motions.remove(id)
        }
    }

    BoxWithConstraints(modifier) {
        val viewport = maxHeight
        LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = 20.dp)) {
            itemsIndexed(rows, key = { _, reply -> reply.id }) { index, reply ->
                val moving = active[reply.id]
                val closed = reply.id in folded
                val onTap = { toggle(reply, index) }
                Column(Modifier.branch(reply.inset, accent)) {
                    ReplyHeading(reply, closed, moving, text, accent, onTap)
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
    LazyColumn(Modifier.fillMaxWidth().paperFold(paper) { fold.openness.value }
        .heightIn(max = viewport).clearAndSetSemantics {}, userScrollEnabled = false) {
        item {
            ReplyBody(root, reading, text)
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
        clipRect(left = extra.toPx() * fold.openness.value) { this@drawWithContent.drawContent() }
    }, color = rule)
}

@Composable
private fun ReplyHeading(reply: Reply, closed: Boolean, motion: Fold?, text: Color, accent: Color,
                         toggle: (() -> Unit)?) {
    val context = LocalContext.current
    val count = reply.descendants + 1
    val label = if (closed) "Expand comment" else "Collapse comment"
    val author = reply.author.ifBlank { "Anonymous" }
    val date = remember(reply.time) {
        if (reply.time > 0) DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(reply.time)) else ""
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                    val open = motion?.openness?.value ?: if (closed) 0f else 1f
                    rotationZ = 90f * (1f - open)
                    alpha = 1f - open
                }.background(accent))
            }
            Text(author, Modifier.weight(1f), color = accent, fontWeight = FontWeight.Bold,
                fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Crossfade(closed, animationSpec = tween(180)) { hidden ->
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
