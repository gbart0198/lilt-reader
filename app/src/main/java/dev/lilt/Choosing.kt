package dev.lilt

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

/** What the Inbox shows, in a few words. */
fun showing(all: List<Feed>, shown: Set<String>): String {
    val on = all.filter { it.url in shown }
    return when {
        on.size == all.size -> "All feeds"
        on.isEmpty() -> "No feeds"
        on.size == 1 -> on[0].name
        on.size == all.size - 1 -> "All but " + all.first { it.url !in shown }.name
        else -> "${on.size} feeds"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedChooser(all: List<Feed>, shown: Set<String>, choose: (Set<String>) -> Unit, close: () -> Unit) {
    val urls = all.mapTo(LinkedHashSet()) { it.url }
    ModalBottomSheet(onDismissRequest = close, containerColor = sheet) {
        Text("Show in Inbox", Modifier.padding(start = 24.dp, end = 24.dp, bottom = 6.dp).semantics { heading() },
            color = ink, fontFamily = Display, fontSize = 24.sp)
        Text("Feeds you leave out stay followed, and their stories stay unread.",
            Modifier.padding(start = 24.dp, end = 24.dp, bottom = 10.dp), color = muted, fontSize = 14.sp)
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "all") {
                val state = when {
                    shown.containsAll(urls) -> ToggleableState.On
                    shown.none { it in urls } -> ToggleableState.Off
                    else -> ToggleableState.Indeterminate
                }
                Choice("All feeds", state, true) { choose(if (state == ToggleableState.On) emptySet() else urls) }
                HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = rule)
            }
            items(all, key = { it.url }) { feed ->
                val on = feed.url in shown
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Choice(feed.name, ToggleableState(on), false, Modifier.weight(1f)) {
                        choose(if (on) shown - feed.url else shown + feed.url)
                    }
                    if (all.size > 1) TextButton({ choose(setOf(feed.url)) },
                        Modifier.padding(end = 14.dp).heightIn(min = 46.dp).semantics { contentDescription = "Only ${feed.name}" }) {
                        Text("Only", color = wine, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(name: String, state: ToggleableState, strong: Boolean, modifier: Modifier = Modifier, click: () -> Unit) {
    Row(modifier.fillMaxWidth().triStateToggleable(state, role = Role.Checkbox, onClick = click)
        .heightIn(min = 52.dp).padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        TriStateCheckbox(state, null)
        Text(name, Modifier.padding(start = 16.dp), color = ink, fontSize = 16.sp,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
