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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun age(story: Story): String {
    if (story.published == 0L) return ""
    val min = (System.currentTimeMillis() - story.published) / 60_000
    return when {
        min < 1 -> "Now"
        min < 60 -> "${min}m"
        min < 1440 -> "${min / 60}h"
        min < 10080 -> "${min / 1440}d"
        else -> Instant.ofEpochMilli(story.published).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MMM d"))
    }
}

@Composable
fun Heading(title: String, subtitle: String, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 21.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Kicker(subtitle)
            Text(title, fontFamily = Banner, fontWeight = FontWeight.Medium, fontSize = LocalLook.current.titleSize.sp,
                letterSpacing = (-1.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

@Composable
fun SearchBox(query: String, update: (String) -> Unit, placeholder: String, onExit: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(query, update, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)
        .focusRequester(focus), singleLine = true, shape = Pill,
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = tint, unfocusedContainerColor = tint),
        placeholder = { Text(placeholder, fontFamily = Sans, color = muted) },
        leadingIcon = { Glyph("search", muted, 21.dp) },
        trailingIcon = { Round("x", "Close search", click = onExit) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Timeline(vm: Shelf, library: Boolean) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableIntStateOf(0) }
    var sheetStory by remember { mutableStateOf<Story?>(null) }
    var bulk by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val filter = if (library) null else vm.filter
    val shown = if (library) emptySet() else vm.shown
    val label = if (filter != null) vm.sources[filter]?.name.orEmpty() else showing(vm.following, shown)
    val corpus = remember(vm.stories, vm.following, shown, library, category) {
        if (library) when (category) {
            1 -> vm.stories.filter { it.liked }
            2 -> vm.stories.filter { it.openedAt > 0 }.sortedByDescending { it.openedAt }
            else -> vm.stories.filter { it.saved }
        } else vm.inbox.filter { it.feedUrl in shown }
    }
    val matches = remember(corpus, query, category) {
        corpus.filter {
            (library || category != 1 || it.readAt == 0L) &&
                (query.isBlank() || it.title.contains(query.trim(), true) ||
                    vm.sources[it.feedUrl]?.name?.contains(query.trim(), true) == true ||
                    it.summary.contains(query.trim(), true))
        }
    }
    val unread = corpus.count { it.readAt == 0L }
    val listState = rememberLazyListState()
    val labels = if (library) listOf("Bookmarks", "Liked", "History") else listOf("All", "Unread  $unread")
    val unavailable = vm.following.filter { it.url in vm.failed && it.url in shown }
    fun endSearch() { searching = false; query = "" }
    BackHandler(searching || filter != null) { if (searching) endSearch() else vm.filter = null }
    var prior by rememberSaveable { mutableStateOf("") }
    val key = "$category/${shown.hashCode()}/$query"
    LaunchedEffect(key) {
        if (prior.isNotEmpty() && prior != key) listState.scrollToItem(0)
        prior = key
    }
    Column(Modifier.fillMaxSize()) {
        if (searching) SearchBox(query, { query = it }, "Find a story or source", ::endSearch)
        else Heading(if (library) "Saved" else "Inbox", if (library) "Your library"
            else LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d"))) {
            if (!library) Round("palette", "Themes") { vm.dressing = true }
            Round("search", "Search stories") { searching = true }
            if (!library) Box {
                Round("more-horizontal", "Inbox actions") { menu = true }
                DropdownMenu(menu, { menu = false }, shape = round(18.dp), containerColor = sheet) {
                    DropdownMenuItem(text = { Text("Refresh feeds", fontFamily = Sans) },
                        leadingIcon = { Glyph("refresh-cw", wine, 19.dp) },
                        onClick = { menu = false; vm.refresh() })
                    DropdownMenuItem(text = { Text("Mark all read", fontFamily = Sans) },
                        leadingIcon = { Glyph("check-check", wine, 19.dp) }, enabled = unread > 0,
                        onClick = { menu = false; bulk = true })
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { i, name -> Chip(name, category == i) { category = i } }
            if (!library) Box {
                var choosing by remember { mutableStateOf(false) }
                Row(Modifier.widthIn(max = 230.dp).clip(Pill)
                    .clickable { vm.filter = null; choosing = true }.heightIn(min = 42.dp).padding(horizontal = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f, false), color = wine,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Glyph("chevron-down", wine, 17.dp)
                }
                if (choosing) FeedChooser(vm.following, shown, vm::choose) { choosing = false }
            }
        }
        PullToRefreshBox(isRefreshing = !library && vm.refreshing && matches.isNotEmpty(),
            onRefresh = vm::refresh, modifier = Modifier.fillMaxSize(), enabled = !library) {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
                // Keep the top anchored as faster feeds arrive before the rest.
                item(key = "top") { Spacer(Modifier.height(1.dp)) }
                if (!library && unavailable.isNotEmpty() && matches.isNotEmpty() && !vm.refreshing) item {
                    val warning = if (unavailable.size == 1) "1 feed is offline" else "${unavailable.size} feeds are offline"
                    Text("$warning  ·  Retry",
                        Modifier.fillMaxWidth().clickable { vm.refresh() }.padding(horizontal = 22.dp, vertical = 12.dp),
                        color = wine, fontSize = 14.sp)
                }
                if (matches.isEmpty()) item {
                    when {
                        query.isNotBlank() -> Empty("Nothing found", "Try another headline or feed.", "search")
                        library -> when (category) {
                            1 -> Empty("A place for favorites", "Tap a heart to see more stories like it in Discover.", "heart")
                            2 -> Empty("Your reading trail", "Stories you open will appear here.", "book-open")
                            else -> Empty("For a quiet moment", "Bookmark any story to keep it here for later.", "bookmark")
                        }
                        vm.following.isEmpty() -> Empty("Make it yours", "Add a favorite website or follow a feed.",
                            "rss", "Browse feeds") { vm.section = Section.Feeds }
                        shown.isEmpty() -> Empty("No feeds chosen", "Choose the feeds you’d like to see here.",
                            "list-filter", "Show all feeds") { vm.choose(vm.following.mapTo(HashSet()) { it.url }) }
                        vm.refreshing -> Loading("Gathering your stories…")
                        unavailable.isNotEmpty() -> Empty("Can’t reach your feeds",
                            "Check your connection and try again.", "wifi-off", "Retry", vm::refresh)
                        else -> Empty("All caught up", "You’ve read every story in this view.", "check-check",
                            "Explore Discover") { vm.section = Section.Discover }
                    }
                }
                itemsIndexed(matches, key = { _, s -> s.id }) { index, story ->
                    val feed = vm.sources.getValue(story.feedUrl)
                    val open = { vm.open(story) }
                    val more = { sheetStory = story }
                    val save = { vm.save(story) }
                    // Only for rows that stay on screen, not for those flying past.
                    if (vm.wantsPicture(story)) LaunchedEffect(story.id) {
                        kotlinx.coroutines.delay(400)
                        vm.picture(story)
                    }
                    Box(Modifier.animateItem()) {
                        if (index == 0 && !library && !searching) Lead(story, feed, open, more, save)
                        else StoryRow(story, feed, open, more, save)
                    }
                }
            }
        }
    }
    if (bulk) AlertDialog(onDismissRequest = { bulk = false }, containerColor = sheet,
        title = { Text("Mark $unread as read?", fontFamily = Display) },
        text = { Text(if (label == "All feeds") "All your followed feeds" else label, fontFamily = Sans) },
        confirmButton = {
            TextButton({ vm.mark(corpus.filter { it.readAt == 0L }, true); bulk = false }) { Text("Mark read") }
        }, dismissButton = { TextButton({ bulk = false }) { Text("Cancel") } })
    sheetStory?.let { story ->
        val context = LocalContext.current
        ModalBottomSheet(onDismissRequest = { sheetStory = null }, containerColor = sheet) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text(story.title, fontSize = 21.sp, fontFamily = Display, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                @Composable fun option(icon: String, label: String, action: () -> Unit) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable { action(); sheetStory = null },
                        verticalAlignment = Alignment.CenterVertically) {
                        Glyph(icon, wine, 20.dp)
                        Text(label, Modifier.padding(start = 14.dp), color = ink, fontSize = 16.sp)
                    }
                }
                option("mail", if (story.readAt > 0) "Mark unread" else "Mark read") {
                    vm.mark(listOf(story), story.readAt == 0L)
                }
                option("heart", if (story.liked) "Unlike" else "Like") { vm.like(story) }
                option("share-2", "Share") { share(context, story) }
            }
        }
    }
}

@Composable
private fun Meta(s: Story, feed: Feed, dark: Boolean = false) {
    val color = if (dark) cream else wine
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (s.readAt == 0L) Box(Modifier.size(7.dp).background(if (dark) coral else wine, Pill)
            .semantics { contentDescription = "Unread" })
        else Glyph("check-check", if (dark) cream else muted, 15.dp)
        Text(feed.name, Modifier.weight(1f, false), color = color, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (s.published > 0) Text("·  " + age(s), color = if (dark) cream else muted, fontSize = 13.sp)
        if (s.preview) Text("·  Preview", color = if (dark) cream else muted, fontSize = 13.sp)
        if (s.liked) Icon(painterResource(R.drawable.heart_solid), "Liked", Modifier.size(14.dp),
            tint = if (dark) coral else wine)
    }
}

@Composable
private fun Lead(s: Story, feed: Feed, open: () -> Unit, more: () -> Unit, save: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 6.dp).clip(round(24.dp))
        .combinedClickable(onClick = open, onLongClick = more, onLongClickLabel = "Story actions")) {
        Photo(s, feed.topic, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(.12f),
            .22f to dusk.copy(.07f), .52f to dusk.copy(.66f), .76f to dusk.copy(.84f), 1f to dusk.copy(.98f))))
        Column(Modifier.heightIn(min = 298.dp).fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Kicker(feed.topic, Modifier.background(dusk.copy(.68f), Pill)
                    .padding(horizontal = 12.dp, vertical = 7.dp), cream)
                Spacer(Modifier.weight(1f))
                Round(if (s.saved) "bookmark-check" else "bookmark",
                    if (s.saved) "Unsave" else "Save", if (s.saved) dusk else cream,
                    if (s.saved) coral else dusk.copy(.62f), click = save)
            }
            Spacer(Modifier.height(72.dp))
            Spacer(Modifier.weight(1f))
            Meta(s, feed, true)
            Text(s.title, Modifier.padding(top = 10.dp), color = cream, fontFamily = Display, fontSize = 28.sp,
                lineHeight = 31.sp, letterSpacing = (-.36).sp, fontWeight = FontWeight.Medium,
                maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StoryRow(s: Story, feed: Feed, open: () -> Unit, more: () -> Unit, save: () -> Unit) {
    Column(Modifier.combinedClickable(onClick = open, onLongClick = more, onLongClickLabel = "Story actions")
        .fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 17.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Meta(s, feed)
                Text(s.title, color = if (s.readAt > 0) muted else ink, fontFamily = Display,
                    fontWeight = FontWeight.Medium, fontSize = 21.sp, lineHeight = 24.sp,
                    letterSpacing = (-.2).sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Box {
                Photo(s, feed.topic, Modifier.size(98.dp).clip(round(16.dp)))
                Box(Modifier.align(Alignment.BottomEnd).size(46.dp).clip(Pill)
                    .semantics { contentDescription = if (s.saved) "Unsave" else "Save" }
                    .clickable(role = Role.Button, onClick = save), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(31.dp).background(if (s.saved) coral else dusk.copy(.7f), Pill),
                        contentAlignment = Alignment.Center) {
                        Glyph(if (s.saved) "bookmark-check" else "bookmark", if (s.saved) dusk else cream, 17.dp)
                    }
                }
            }
        }
        HorizontalDivider(color = rule)
    }
}
