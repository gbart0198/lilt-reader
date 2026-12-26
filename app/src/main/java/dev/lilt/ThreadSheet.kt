package dev.lilt

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadSheet(id: String, reading: Reading, paper: Color, text: Color, accent: Color,
                fetch: suspend (String) -> Discussion, close: () -> Unit) {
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
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 20.dp)) {
                items(replies, key = { it.id }) { reply ->
                    Column(Modifier.padding(start = (minOf(reply.depth, 4) * 11).dp)) {
                        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open comment on Hacker News") {
                            openLink(context, itemUrl(reply.id))
                        }
                            .heightIn(min = 45.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (reply.depth > 0) Text("↳", color = accent, fontSize = 18.sp)
                            Text(reply.author, Modifier.weight(1f), color = accent, fontWeight = FontWeight.Bold,
                                fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (reply.time > 0) Text(remember(reply.time) {
                                java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
                                    .format(java.util.Date(reply.time))
                            }, color = text.copy(.67f), fontSize = 12.sp)
                            Glyph("arrow-up-right", text.copy(.75f), 16.dp)
                        }
                        SelectionContainer {
                            Text(reply.text, color = text, fontFamily = if (reading.serif) Display else Sans,
                                fontSize = (reading.size - 1).sp,
                                lineHeight = (reading.size * if (reading.spacious) 1.61f else 1.36f).sp)
                        }
                        HorizontalDivider(Modifier.padding(top = 16.dp), color = text.copy(.1f))
                    }
                }
                item {
                    TextButton({ openLink(context, itemUrl(id)) }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Text("View on Hacker News", color = accent, fontFamily = Sans)
                    }
                }
            }
        }
    }
}
