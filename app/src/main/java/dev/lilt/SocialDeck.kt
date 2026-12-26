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
import androidx.compose.foundation.pager.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.absoluteValue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialDeck(vm: Shelf) {
    var results by remember { mutableStateOf<List<Coverage>?>(null) }
    var selected by remember { mutableStateOf<Coverage?>(null) }
    val context = LocalContext.current
    LaunchedEffect(vm.feedRevision, vm.following) {
        if (results != null) kotlinx.coroutines.delay(360)
        results = vm.social()
    }
    val groups = results.orEmpty()
    val pager = rememberPagerState { groups.size }
    if (groups.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            Image(painterResource(R.drawable.veil), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                listOf(dusk.copy(.78f), dusk.copy(.17f), dusk.copy(.88f), dusk))))
            Column(Modifier.align(Alignment.BottomCenter).statusBarsPadding().padding(top = 65.dp)
                .verticalScroll(rememberScrollState()).widthIn(max = 530.dp).padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Kicker("X  +  Reddit", color = coral)
                Text(if (results == null) "Finding links…" else "No links yet", color = cream,
                    fontFamily = Display, fontSize = 36.sp)
                Text("When the feeds you follow link to a post, you’ll see their stories together here.",
                    color = cream, fontSize = 17.sp, lineHeight = 24.sp)
                Button({ vm.section = Section.Feeds }, colors = ButtonDefaults.buttonColors(containerColor = cream)) {
                    Text("Browse feeds", fontFamily = Sans, color = dusk)
                }
            }
        }
        return
    }

    VerticalPager(pager, Modifier.fillMaxSize(), key = { groups[it].post.key }) { page ->
        val group = groups[page]
        val post = group.post
        val primary = group.stories.first()
        val story = vm.byId[primary.id] ?: primary
        val feed = vm.sources.getValue(story.feedUrl)
        val offset = { (pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(-1f, 1f) }
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
            val short = maxHeight < 560.dp || LocalDensity.current.fontScale > 1.2f
            Poster(story, feed.topic, Modifier.matchParentSize().graphicsLayer {
                translationY = size.height * offset() * .25f
                scaleX = 1.02f + .1f * offset().absoluteValue
                scaleY = scaleX
            })
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to dusk.copy(.82f), .2f to dusk.copy(.25f), .5f to dusk.copy(.67f),
                .84f to dusk.copy(.96f), 1f to dusk
            )).clickable(onClickLabel = "Read feed story") { vm.open(story) })
            Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 600.dp).fillMaxWidth()
                .statusBarsPadding().padding(top = 60.dp, start = 21.dp, end = 21.dp, bottom = 14.dp)
                .graphicsLayer {
                    alpha = (1f - offset().absoluteValue * 1.3f).coerceIn(0f, 1f)
                    translationY = -size.height * offset() * .16f
                }, verticalArrangement = Arrangement.spacedBy(if (short) 9.dp else 15.dp)) {
                Column(Modifier.weight(1f, false).clickable { vm.open(story) }) {
                    Row(Modifier.clip(CircleShape).background(dusk.copy(.75f)).padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Glyph("messages", coral, 17.dp)
                        Text(listOfNotNull(if (post.network == "X") "X post" else "Reddit thread", post.label)
                            .joinToString("  ·  "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontSize = 14.sp, color = cream, fontWeight = FontWeight.SemiBold)
                    }
                    Text(story.title, Modifier.padding(top = 14.dp), color = cream, fontFamily = Display,
                        fontSize = if (short) 28.sp else 34.sp, lineHeight = if (short) 31.sp else 37.sp,
                        fontWeight = FontWeight.Medium, letterSpacing = (-.6).sp,
                        maxLines = if (short) 3 else 5, overflow = TextOverflow.Ellipsis)
                    if (!short && story.summary.isNotBlank() && !story.summary.startsWith("https://")) {
                        Text(story.summary, Modifier.padding(top = 10.dp), color = cream.copy(.88f),
                            fontSize = 16.sp, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 49.dp).clip(RoundedCornerShape(14.dp))
                    .clickable { if (group.stories.size > 1) selected = group else vm.open(story) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(feed.name, fontSize = 17.sp, color = cream, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val detail = if (group.sourceCount > 1) "See coverage from ${group.sourceCount} feeds"
                            else if (group.stories.size > 1) "See all ${group.stories.size} stories"
                            else listOf(feed.topic, age(story)).filter { it.isNotEmpty() }.joinToString(" · ")
                        Text(detail, color = if (group.stories.size > 1) coral else cream.copy(.8f),
                            fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (group.stories.size > 1) Glyph("chevron-up", coral, 21.dp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).heightIn(min = 49.dp).clip(CircleShape).background(cream)
                        .clickable(role = Role.Button) { vm.open(story) }, horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Read story", color = dusk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.weight(1f).heightIn(min = 49.dp).clip(CircleShape).background(cream.copy(.14f))
                        .clickable(role = Role.Button) { openLink(context, post.url) },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Text("Open ${post.network}", color = cream, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Glyph("arrow-up-right", cream, 18.dp)
                    }
                }
                if (!short) Row(Modifier.align(Alignment.CenterHorizontally),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (page < groups.lastIndex) Glyph("chevron-up", cream, 15.dp)
                    Text(if (page < groups.lastIndex) "Swipe up  ·  ${page + 1} of ${groups.size}"
                        else "From your feeds  ·  ${page + 1} of ${groups.size}", fontSize = 13.sp, color = cream.copy(.82f))
                }
            }
        }
    }
    selected?.let { cluster ->
        ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = sheet) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 21.dp)) {
                Kicker("${cluster.post.network} · Linked coverage")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Around this post", Modifier.weight(1f).padding(vertical = 12.dp), color = ink,
                        fontFamily = Display, fontSize = 29.sp, fontWeight = FontWeight.Medium)
                    Round("external-link", "Open ${cluster.post.network} post", wine, tint) { openLink(context, cluster.post.url) }
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 14.dp)) {
                    items(cluster.stories, key = { it.id }) { s ->
                        val current = vm.byId[s.id] ?: s
                        Row(Modifier.fillMaxWidth().clickable { selected = null; vm.open(current) }
                            .padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(listOf(vm.sources.getValue(s.feedUrl).name, age(s)).filter { it.isNotBlank() }
                                    .joinToString("  ·  "), color = wine,
                                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(s.title, Modifier.padding(top = 5.dp), color = if (current.readAt > 0) muted else ink,
                                    fontFamily = Display, fontSize = 20.sp, lineHeight = 23.sp, maxLines = 4,
                                    overflow = TextOverflow.Ellipsis)
                            }
                            Glyph("chevron-right", wine, 20.dp)
                        }
                        HorizontalDivider(color = rule)
                    }
                }
            }
        }
    }
}
