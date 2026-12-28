package dev.lilt

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Feeds(vm: Shelf) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var url by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf("") }
    var opened by remember { mutableStateOf<String?>(null) }
    val counts = remember(vm.inbox) { vm.inbox.filter { it.readAt == 0L }.groupingBy { it.feedUrl }.eachCount() }
    val candidates = vm.feeds.filter { it.name.contains(query, true) || it.topic.contains(query, true) }
    val current = candidates.filter { it.followed }
    val other = candidates.filter { !it.followed && (topic == "" || it.topic == topic || topic == SUBSTACK && isSubstack(it.url)) }
        .let { all -> if (topic == SUBSTACK) all.sortedBy { it.topic != "Engineering" } else all }
    fun stopSearch() { query = ""; searching = false }
    BackHandler(searching) { stopSearch() }
    Column(Modifier.fillMaxSize()) {
        if (searching) SearchBox(query, { query = it }, "Search feeds", ::stopSearch)
        else Heading("Feeds", "${vm.following.size} following") {
            Round("search", "Search feeds") { searching = true }
            Spacer(Modifier.width(8.dp))
            Round("plus", "Add RSS feed", MaterialTheme.colorScheme.onPrimary, wine) {
                vm.addError = null
                adding = true
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            if (current.isNotEmpty()) {
                item { Kicker("Following", Modifier.padding(start = 22.dp, top = 10.dp, bottom = 5.dp)) }
                items(current, key = { it.url }) { f ->
                    SourceRow(f, vm, counts[f.url] ?: 0, Modifier.animateItem()) {
                        vm.filter = f.url
                        vm.section = Section.Inbox
                    }
                }
            } else if (!searching) item {
                Text("Follow a publication below or tap + to add a feed by address.",
                    Modifier.padding(horizontal = 22.dp, vertical = 12.dp), color = muted, lineHeight = 21.sp)
            }
            item {
                Text("Find a feed", Modifier.padding(start = 21.dp, top = 27.dp), fontFamily = Display,
                    fontSize = 29.sp, fontWeight = FontWeight.Medium, letterSpacing = (-.4).sp)
                Text("For You draws on these without filling your inbox. It looks at a few at a time, mostly on what you enjoy.",
                    Modifier.padding(start = 22.dp, end = 22.dp, top = 6.dp), color = muted, fontSize = 14.sp, lineHeight = 20.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf("", SUBSTACK) + topics).forEach { name ->
                        Chip(name.ifEmpty { "All" }, topic == name) { topic = name }
                    }
                }
            }
            if (!searching && topic != "" && other.isNotEmpty()) item(key = "for-you") {
                val on = other.count(vm::inForYou)
                ForYouSwitch("$topic in For You", if (on == other.size) "${other.size} feeds" else "$on of ${other.size} feeds",
                    topic !in vm.mutedTopics) { vm.offerTopic(topic, it) }
            }
            if (other.isEmpty()) item {
                Text("No other feeds in this view.", Modifier.padding(22.dp), color = muted)
            }
            items(other, key = { it.url }) { f -> SourceRow(f, vm, 0, Modifier.animateItem()) { opened = f.url } }
        }
    }
    vm.sources[opened]?.let { f ->
        ModalBottomSheet(onDismissRequest = { opened = null }, containerColor = sheet) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.padding(horizontal = 22.dp)) {
                    Text(f.name, fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 34.sp)
                    Text(f.topic + "   ·   " + f.url.toHttpUrlOrNull()?.host.orEmpty().removePrefix("www."),
                        Modifier.padding(top = 5.dp), color = muted, fontSize = 14.sp)
                }
                ForYouSwitch("Use in For You", "Its stories can turn up in Discover", vm.inForYou(f)) { vm.offer(f, it) }
                Box(Modifier.padding(horizontal = 22.dp)) {
                    Primary("Follow in my inbox", "plus") { vm.follow(f); opened = null }
                }
            }
        }
    }
    if (adding) ModalBottomSheet(onDismissRequest = { adding = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = sheet) {
        val keyboard = LocalSoftwareKeyboardController.current
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            Text("Add a feed", fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 32.sp)
            Text("Paste a link to a blog, a news site or an RSS feed. If a site has no feed, link to the page that lists its articles. For a Substack, its name will do.",
                color = muted, lineHeight = 21.sp)
            OutlinedTextField(url, {
                url = it
                vm.addError = null
            }, Modifier.fillMaxWidth(), singleLine = true, enabled = !vm.adding, shape = round(16.dp),
                placeholder = { Text("Address or newsletter name", fontFamily = Sans) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            vm.addError?.let { Text(it, color = MaterialTheme.colorScheme.error, lineHeight = 21.sp) }
            Primary(if (vm.adding) "Finding feed…" else "Add to inbox", "rss", !vm.adding && url.isNotBlank()) {
                keyboard?.hide()
                vm.add(url) {
                    url = ""
                    adding = false
                }
            }
            TextButton({
                keyboard?.hide()
                vm.add(url, toInbox = false) {
                    url = ""
                    adding = false
                }
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !vm.adding && url.isNotBlank()) {
                Text("Only use it in For You", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun ForYouSwitch(title: String, detail: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change)
        .padding(horizontal = 22.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, fontSize = 13.sp, color = muted)
        }
        Switch(on, null)
    }
}

@Composable
private fun SourceRow(feed: Feed, vm: Shelf, count: Int, modifier: Modifier, open: () -> Unit) {
    val busy = feed.url in vm.fetching
    val error = feed.followed && feed.url in vm.failed
    val line = when {
        busy -> "Refreshing…"
        error && socialHost(feed.url.toHttpUrlOrNull()?.host.orEmpty()) -> "External only · See Discover → Social"
        error -> "Refresh failed · Cached stories"
        feed.followed -> "${feed.topic}   ·   $count unread"
        vm.inForYou(feed) -> feed.topic
        else -> "${feed.topic}   ·   Not in For You"
    }
    Row(modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 21.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(50.dp).clip(round(16.dp)), contentAlignment = Alignment.Center) {
            if (LocalLook.current == Look.Lilt) Image(painterResource(illustration(feed.topic)), null, Modifier.matchParentSize(),
                contentScale = ContentScale.Crop)
            else Art(remember(feed.url) { feed.url.hashCode() and 0xFFFFFF }, feed.topic, Modifier.matchParentSize(), quiet = true)
            Box(Modifier.matchParentSize().background((if (LocalLook.current == Look.Lilt) dusk.copy(.35f) else Color.Black.copy(.5f))))
            Text(feed.name.trim().take(1).uppercase(), Modifier.padding(top = 4.dp), fontSize = 27.sp,
                fontFamily = Display, color = cream, fontWeight = FontWeight.Medium)
        }
        Column(Modifier.weight(1f).padding(horizontal = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(feed.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            Text(line, fontSize = 13.sp, color = if (error) wine else muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Round(if (feed.followed) "check" else "plus",
            if (feed.followed) "Unfollow ${feed.name}" else "Follow ${feed.name}",
            if (feed.followed) wine else MaterialTheme.colorScheme.onPrimary,
            if (feed.followed) tint else wine, 19.dp) { vm.follow(feed) }
    }
}
