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
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: Shelf = viewModel()
            LiltTheme(vm.look, vm.daylight) {
                Root(vm)
                if (vm.dressing) Wardrobe(vm)
            }
        }
    }
}

@Composable
private fun Root(vm: Shelf) {
    val win = LocalActivity.current?.window
    val view = LocalView.current
    val light = !LocalDark.current
    // Behind the app while it starts and during transitions.
    val page = sheet
    SideEffect { win?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(page.toArgb())) }
    val discover = vm.section == Section.Discover
    DisposableEffect(light, discover, vm.setup) {
        win?.let {
            val bars = WindowCompat.getInsetsController(it, view)
            bars.isAppearanceLightStatusBars = light && !vm.setup && !discover
            bars.isAppearanceLightNavigationBars = light && !discover
        }
        onDispose { }
    }
    Box(Modifier.fillMaxSize().background(sheet)) {
        if (vm.ready || vm.setup) AnimatedContent(vm.setup, transitionSpec = {
            (fadeIn(tween(420, 110)) + slideInVertically(tween(480)) { it / 9 }) togetherWith
                (fadeOut(tween(300)) + scaleOut(tween(450), targetScale = 1.08f))
        }) { setup ->
            if (setup) Welcome(vm) else Home(vm)
        }
        val story = vm.article
        var last by remember { mutableStateOf<Story?>(null) }
        SideEffect { if (story != null) last = story }
        AnimatedVisibility(story != null,
            enter = fadeIn(tween(250)) + slideInVertically(tween(410)) { it / 5 } +
                scaleIn(tween(410), initialScale = .955f),
            exit = slideOutVertically(tween(285)) { it / 7 } + fadeOut(tween(250)) + scaleOut(targetScale = .96f)) {
            val s = story ?: last ?: return@AnimatedVisibility
            val feed = vm.sources.getValue(s.feedUrl)
            Reader(s, feed, vm.reading, vm.fetchingText == s.id, !vm.expanded && !s.preview && canRequestArticle(s.link),
                needsPage = vm.needsPage, onText = { vm.use(s, it) },
                threadId = vm.threadId, loadDiscussion = vm::discussion, readyDiscussion = vm::arrived,
                onExpand = { vm.expand(s) }, onClose = vm::close, onSave = { vm.save(s) },
                onLike = { vm.like(s) }, onUnread = { vm.mark(listOf(s), false); vm.close() },
                onReading = vm::format, onProgress = { vm.progress(s.id, it) }, onFollow = { vm.follow(feed) })
        }
    }
}

@Composable
private fun Welcome(vm: Shelf) {
    val selected = rememberSaveable { mutableStateOf(listOf("Science", "Design", "Technology")) }
    val drift = rememberInfiniteTransition()
    val pan by drift.animateFloat(1f, 1.09f, infiniteRepeatable(tween(16000), RepeatMode.Reverse))
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(880, easing = LinearOutSlowInEasing)) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * .43f).coerceIn(260.dp, 480.dp)
        Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(heroHeight).clipToBounds()) {
                Image(painterResource(R.drawable.dawn), null, Modifier.matchParentSize().graphicsLayer {
                    scaleX = pan + (1f - appear.value) * .12f; scaleY = scaleX
                }, contentScale = ContentScale.Crop)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    listOf(dusk.copy(.28f), Color.Transparent, Color.Transparent, dusk.copy(.7f)))))
                Text("Lilt", Modifier.align(Alignment.BottomStart).padding(start = 26.dp, bottom = 22.dp)
                    .graphicsLayer {
                        alpha = appear.value
                        translationY = (1 - appear.value) * 42.dp.toPx()
                    }, color = cream, fontFamily = Display, fontSize = 82.sp,
                    letterSpacing = (-4).sp, fontWeight = FontWeight.Medium)
            }
            Column(Modifier.widthIn(max = 560.dp).padding(horizontal = 24.dp).graphicsLayer {
                alpha = appear.value
                translationY = (1 - appear.value) * 26.dp.toPx()
            }) {
                Spacer(Modifier.height(26.dp))
                Text("What draws you in?", fontFamily = Display, letterSpacing = (-.65).sp,
                    fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium)
                Text("Pick a few interests. We’ll start you with one feed for each.",
                    Modifier.padding(top = 7.dp), color = muted, fontSize = 15.sp, lineHeight = 22.sp)
                FlowRow(Modifier.padding(vertical = 19.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    for (t in starters) {
                        val chosen = t in selected.value
                        Chip(t, chosen, symbol(t)) {
                            selected.value = if (chosen) selected.value - t else selected.value + t
                        }
                    }
                }
                Primary(if (selected.value.isEmpty()) "Choose my own feeds" else "Start reading",
                    enabled = vm.ready) { vm.start(selected.value) }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun Home(vm: Shelf) {
    val state = rememberSaveableStateHolder()
    val dark = vm.section == Section.Discover
    val base by animateColorAsState(if (dark) dusk else sheet)
    BackHandler(vm.section != Section.Inbox) { vm.section = Section.Inbox }
    Column(Modifier.fillMaxSize().background(base)) {
        AnimatedContent(vm.section, Modifier.weight(1f), transitionSpec = {
            val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
            (slideInHorizontally(tween(380)) { direction * it / 7 } + fadeIn(tween(320, 45))) togetherWith
                (slideOutHorizontally(tween(270)) { -direction * it / 9 } + fadeOut(tween(210)))
        }) { section ->
            state.SaveableStateProvider(section.name) {
                when (section) {
                    Section.Discover -> Discover(vm)
                    else -> Box(Modifier.fillMaxSize().background(sheet).statusBarsPadding().displayCutoutPadding(),
                        contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = 720.dp)) {
                            if (section == Section.Feeds) Feeds(vm)
                            else Timeline(vm, section == Section.Saved)
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = if (dark) Color.White.copy(.12f) else rule)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 7.dp, vertical = 4.dp)) {
            Section.entries.forEach { tab ->
                val active = tab == vm.section
                val accent by animateColorAsState(if (active) { if (dark) coral else wine }
                    else if (dark) cream.copy(.7f) else muted)
                val selected by animateFloatAsState(if (active) 1f else 0f,
                    spring(dampingRatio = .63f, stiffness = 370f))
                val bend = with(androidx.compose.ui.platform.LocalDensity.current) { LocalLook.current.bend(30.dp).toPx() }
                Column(Modifier.weight(1f).clip(round(22.dp))
                    .clickable(role = Role.Tab) { vm.section = tab }
                    .semantics { this.selected = active }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(52.dp, 30.dp).drawBehind {
                        val span = size.width * selected.coerceIn(0f, 1f)
                        drawRoundRect(accent.copy(.13f), topLeft = androidx.compose.ui.geometry.Offset(
                            (size.width - span) / 2, 0f), size = size.copy(width = span),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(bend))
                    }, contentAlignment = Alignment.Center) {
                        Box(Modifier.graphicsLayer { scaleX = .93f + selected * .13f; scaleY = scaleX }) {
                            Glyph(tab.glyph, accent, 21.dp)
                        }
                    }
                    Text(tab.name, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 3.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
