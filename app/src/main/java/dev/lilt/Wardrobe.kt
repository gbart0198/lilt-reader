package dev.lilt

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Where themes are tried on. A tap dresses the whole app at once; what is behind the sheet is the mirror. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Wardrobe(vm: Shelf) {
    ModalBottomSheet(onDismissRequest = { vm.dressing = false }, containerColor = sheet,
        // Low and barely shaded, so the page behind shows the theme at once.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = .12f)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Themes", Modifier.padding(horizontal = 20.dp), fontFamily = Banner, fontWeight = FontWeight.Medium, fontSize = 30.sp)
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).selectableGroup().clip(Pill).background(tint).padding(3.dp)) {
                for (option in Daylight.entries) {
                    val active = option == vm.daylight
                    val fill by animateColorAsState(if (active) MaterialTheme.colorScheme.secondaryContainer else tint)
                    Box(Modifier.weight(1f).clip(Pill).background(fill).selectable(active, role = Role.RadioButton) { vm.wear(vm.look, option) }
                        .heightIn(min = 44.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text(option.title, color = if (active) MaterialTheme.colorScheme.onSecondaryContainer else ink,
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            val row = rememberLazyListState(initialFirstVisibleItemIndex = vm.look.ordinal.coerceAtMost(Look.entries.size - 2))
            LazyRow(Modifier.fillMaxWidth().selectableGroup(), state = row, contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(Look.entries, key = { it.name }) { look ->
                    Sample(look, look == vm.look, Modifier.width(152.dp)) { vm.wear(look, vm.daylight) }
                }
            }
        }
    }
}

/** A small page of the app, set in the theme it stands for. */
@Composable
private fun Sample(look: Look, worn: Boolean, modifier: Modifier, choose: () -> Unit) {
    val shade = look.shade(LocalDark.current)
    val source = if (look.after.isEmpty()) "The original" else "After ${look.after}"
    Column(modifier.selectable(worn, role = Role.RadioButton, onClick = choose)
        .semantics(mergeDescendants = true) { contentDescription = "${look.title}. $source. ${look.idea}" }) {
        Column(Modifier.fillMaxWidth().clearAndSetSemantics { }
            .border(if (worn) 2.5.dp else 1.dp, if (worn) wine else ink.copy(alpha = .16f), look.round(18.dp))
            .clip(look.round(18.dp)).background(shade.page).padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Inbox", fontFamily = look.banner, fontWeight = FontWeight.Medium, fontSize = 21.sp, lineHeight = 23.sp,
                letterSpacing = (-.5).sp, color = shade.ink)
            Art(when (look) { Look.Primary -> 21; Look.Clay -> 7; Look.Plain -> 5; Look.Signal -> 3; Look.Orbit -> 12; else -> 0 },
                "Culture", Modifier.fillMaxWidth().height(66.dp).clip(look.round(12.dp)), look)
            Text("The quiet return of the paper map", fontFamily = look.display, fontWeight = FontWeight.Medium,
                fontSize = 14.sp, lineHeight = 17.sp, color = shade.ink, maxLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Unread", Modifier.clip(look.control).background(shade.chip).padding(horizontal = 9.dp, vertical = 4.dp),
                    fontFamily = look.label, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, color = shade.onChip)
                Text("2h", fontFamily = look.label, fontSize = 11.sp, color = shade.accent, fontWeight = FontWeight.Bold)
            }
        }
        Row(Modifier.padding(top = 8.dp, start = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clearAndSetSemantics { }) {
                Text(look.title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(source, fontSize = 12.sp, color = muted)
            }
            if (worn) Glyph("check", wine, 18.dp)
        }
    }
}
