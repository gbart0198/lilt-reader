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
import androidx.compose.foundation.pager.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@Composable
fun Discover(vm: Shelf) {
    var social by rememberSaveable { mutableStateOf(false) }
    val pager = rememberPagerState { vm.picks.size }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var why by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val accessibility = LocalAccessibilityManager.current
    var dismissal by remember { mutableStateOf<Dismissal?>(null) }
    fun undo(d: Dismissal) {
        vm.undo(d)
        dismissal = null
        val page = vm.picks.indexOfFirst { it.story.id == d.before.id }
        if (page >= 0) scope.launch { pager.animateScrollToPage(page) }
    }
    fun turnDown(s: Story) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            val result = vm.notInterested(s) ?: return@launch
            dismissal = result
            // Wait for the new order, then move on, unless the reader already did.
            withFrameNanos { }
            val page = vm.picks.indexOfFirst { it.story.id == s.id }
            if (pager.currentPage == page && !pager.isScrollInProgress && page < vm.picks.lastIndex)
                pager.animateScrollToPage(page + 1, animationSpec = tween(420))
        }
    }
    LaunchedEffect(dismissal) {
        if (dismissal != null) {
            kotlinx.coroutines.delay(accessibility?.calculateRecommendedTimeoutMillis(7000,
                containsText = true, containsControls = true) ?: 7000)
            dismissal = null
        }
    }
    LaunchedEffect(social) {
        if (social) return@LaunchedEffect
        vm.enterDiscover()
        pager.requestScrollToPage(0)
        snapshotFlow { vm.picks.getOrNull(pager.settledPage)?.story?.id }.collect { id ->
            vm.currentPick = id
        }
    }
    LaunchedEffect(vm.currentPick, social) {
        if (!social) vm.currentPick?.let { id ->
            kotlinx.coroutines.delay(1200)
            vm.seen(id)
        }
    }
    Box(Modifier.fillMaxSize().background(dusk)) {
        if (social) SocialDeck(vm)
        else if (vm.picks.isNotEmpty()) {
            VerticalPager(pager, Modifier.fillMaxSize(), key = { vm.picks[it].story.id },
                beyondViewportPageCount = 1) { page ->
                val pick = vm.picks[page]
                val s = vm.byId[pick.story.id] ?: pick.story
                val f = vm.sources.getValue(s.feedUrl)
                val offset = { (pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(-1f, 1f) }
                BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
                    val short = maxHeight < 610.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.13f
                    val compact = maxHeight < 470.dp
                    Poster(s, f.topic, Modifier.matchParentSize().graphicsLayer {
                        val v = offset()
                        translationY = size.height * .25f * v
                        scaleX = 1.01f + .14f * v.absoluteValue
                        scaleY = scaleX
                    })
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to Color(0xD5170D20), .16f to Color(0x38160C20),
                        .38f to Color(0x66160D20), .67f to Color(0xD4160D20), .9f to Color(0xEF160E1D), 1f to dusk
                    )).clickable(onClickLabel = "Read story") { vm.open(s) })
                    Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 600.dp)
                        .fillMaxWidth().statusBarsPadding().padding(top = 64.dp, start = 22.dp, end = 22.dp,
                            bottom = if (short) 12.dp else 22.dp)
                        .graphicsLayer {
                            val v = offset()
                            translationY = -size.height * .17f * v
                            alpha = (1 - v.absoluteValue * 1.35f).coerceIn(0f, 1f)
                        }, verticalArrangement = Arrangement.spacedBy(if (short) 10.dp else 15.dp)) {
                        Column(Modifier.weight(1f, false).clickable { vm.open(s) }) {
                            if (!compact) Row(Modifier.clip(CircleShape).background(dusk.copy(.68f))
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Glyph("sparkles", coral, 16.dp)
                                Text(pick.reason, Modifier.padding(start = 8.dp), color = cream,
                                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(s.title, Modifier.padding(top = if (compact) 0.dp else 13.dp), fontFamily = Display,
                                color = cream, style = LocalTextStyle.current.copy(shadow = Shadow(Color.Black.copy(.74f),
                                    androidx.compose.ui.geometry.Offset(0f, 2f), 14f)),
                                fontSize = (if (compact) 22 else if (short || s.title.length > 105) 30 else 37).sp,
                                lineHeight = (if (compact) 25 else if (short || s.title.length > 105) 33 else 40).sp,
                                fontWeight = FontWeight.Medium, letterSpacing = (-.64).sp,
                                maxLines = if (compact) 2 else if (short) 3 else 5, overflow = TextOverflow.Ellipsis)
                            if (s.summary.isNotBlank() && !short) Text(s.summary, Modifier.padding(top = 10.dp),
                                color = cream.copy(.87f), fontSize = 16.sp, lineHeight = 23.sp, maxLines = 3,
                                overflow = TextOverflow.Ellipsis)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(f.name, color = cream, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOf(f.topic, age(s)).filter { it.isNotBlank() }.joinToString("   ·   "),
                                    Modifier.padding(top = 3.dp), fontSize = 13.sp, color = cream.copy(.76f))
                            }
                            Row(Modifier.clip(CircleShape).border(1.dp, cream.copy(.42f), CircleShape)
                                .clickable { vm.follow(f) }.heightIn(min = 43.dp).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Glyph(if (f.followed) "check" else "plus", cream, 17.dp)
                                Text(if (f.followed) " Following" else " Follow", color = cream,
                                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(Modifier.weight(1f).clip(CircleShape).background(cream)
                                .clickable { vm.open(s) }.heightIn(min = 50.dp),
                                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Text("Read", color = dusk, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Spacer(Modifier.width(10.dp))
                                Glyph("arrow-right", dusk, 19.dp)
                            }
                            val glass = cream.copy(.13f)
                            Heart(s.liked, cream, glass, coral) { vm.like(s) }
                            Round(if (s.saved) "bookmark-check" else "bookmark", if (s.saved) "Unsave" else "Save",
                                if (s.saved) coral else cream, glass) { vm.save(s) }
                            Round("share-2", "Share", cream, glass) { share(context, s) }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(Modifier.clip(CircleShape)
                                .background(if (s.dismissed) coral.copy(.2f) else Color.Transparent)
                                .border(1.dp, if (s.dismissed) coral else cream.copy(.42f), CircleShape)
                                .clickable(role = Role.Button, onClickLabel = if (s.dismissed) "Undo" else null) {
                                    if (s.dismissed) { vm.undo(s); dismissal = null } else turnDown(s)
                                }
                                .semantics { selected = s.dismissed }
                                .heightIn(min = 44.dp).padding(horizontal = 15.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Glyph("eye-off", if (s.dismissed) coral else cream, 17.dp)
                                Text("Not interested", Modifier.padding(start = 8.dp), color = if (s.dismissed) coral else cream,
                                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            if (!short) Row(verticalAlignment = Alignment.CenterVertically) {
                                if (page < vm.picks.lastIndex) Glyph("chevron-up", cream.copy(.7f), 15.dp)
                                Text(if (page == vm.picks.lastIndex) "End of this edition" else "  Swipe for more",
                                    fontSize = 12.sp, color = cream.copy(.75f))
                            }
                        }
                    }
                }
            }
        } else {
            Box(Modifier.align(Alignment.Center).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 30.dp, vertical = 88.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (vm.curating) CircularProgressIndicator(color = coral, strokeWidth = 2.dp)
                    else Glyph("compass", coral, 36.dp)
                    Text(if (vm.curating) "Finding your next read…" else "No fresh picks yet",
                        fontFamily = Display, fontSize = 28.sp, color = cream, textAlign = TextAlign.Center)
                    if (!vm.curating) {
                        Text("Check your connection or try again as publishers post new stories.",
                            color = cream.copy(.8f), lineHeight = 22.sp, textAlign = TextAlign.Center)
                        TextButton({ vm.enterDiscover(true) }) { Text("Try again", color = coral) }
                    }
                }
            }
        }
        Row(Modifier.statusBarsPadding().displayCutoutPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically) {
                for (tab in listOf("For you", "Social")) {
                    val active = social == (tab == "Social")
                    val color by animateColorAsState(if (active) cream else cream.copy(.72f))
                    Row(Modifier.heightIn(min = 48.dp).clip(CircleShape)
                        .semantics { selected = active }
                        .clickable(role = Role.Tab) { if (active) why = true else social = !social }
                        .padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tab, fontFamily = Display, fontSize = if (active) 28.sp else 22.sp, color = color,
                            fontWeight = FontWeight.Medium, letterSpacing = (-.6).sp)
                        if (active) Glyph("chevron-down", cream, 17.dp)
                    }
                }
            }
            if (social) Round("rss", "Choose feeds", cream) { vm.section = Section.Feeds }
            else if (vm.curating) CircularProgressIndicator(Modifier.padding(13.dp).size(19.dp), color = coral, strokeWidth = 2.dp)
            else Round("refresh-cw", "Refresh picks", cream) {
                scope.launch { pager.scrollToPage(0); vm.enterDiscover(true) }
            }
        }
        var last by remember { mutableStateOf<Dismissal?>(null) }
        SideEffect { dismissal?.let { last = it } }
        AnimatedVisibility(dismissal != null && !social, Modifier.align(Alignment.TopCenter).statusBarsPadding()
            .displayCutoutPadding().padding(top = 60.dp, start = 16.dp, end = 16.dp),
            enter = fadeIn(tween(220)) + slideInVertically(tween(320)) { -it / 2 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(240)) { -it / 2 }) {
            val shown = dismissal ?: last ?: return@AnimatedVisibility
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cream)
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(if (shown.subjects.isEmpty()) "Fewer stories like that"
                        else "Fewer " + shown.subjects.joinToString(" and ") + " stories",
                        color = dusk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("You’ll still see " + (vm.sources[shown.before.feedUrl]?.name ?: "this feed"),
                        color = dusk.copy(.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton({ undo(shown) }, Modifier.heightIn(min = 48.dp)) {
                    Text("Undo", color = Color(0xFF832F4F), fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
    if (why) AlertDialog(onDismissRequest = { why = false }, containerColor = sheet,
        title = { Text(if (social) "Links from your feeds" else "How Discover works", fontFamily = Display) },
        text = {
            Text(if (social) "Lilt finds links to X and Reddit posts in feeds you follow. Stories linking to the same post appear together, with posts mentioned by several feeds first.\n\nThe headlines and images are from your feeds. Lilt doesn’t poll either social network. Open a post to visit the original site." else "Swipe through stories from feeds you don’t follow yet. Tap the heart to get more like a story. A like counts six times as much as an open, and a bookmark counts twice.\n\nTap Not interested for fewer stories on the same subject, such as politics. The feed stays, with its other stories. Liking or reading that subject again brings it back.\n\nLilt ranks stories on this phone using your reading and the feeds you follow.",
                fontFamily = Sans, fontSize = 16.sp, lineHeight = 23.sp)
        }, confirmButton = { TextButton({ why = false }) { Text("Got it") } })
}
