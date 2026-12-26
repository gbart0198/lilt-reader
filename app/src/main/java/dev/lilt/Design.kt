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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.cos

private fun family(resource: Int) = FontFamily(
    *listOf(400, 500, 600, 700).map { weight ->
        Font(resource, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
    }.toTypedArray()
)
val Display = family(R.font.newsreader)
val Sans = family(R.font.dmsans)

val sheet: Color @Composable get() = MaterialTheme.colorScheme.background
val ink: Color @Composable get() = MaterialTheme.colorScheme.onBackground
val wine: Color @Composable get() = MaterialTheme.colorScheme.primary
val muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val tint: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
val rule: Color @Composable get() = ink.copy(alpha = .105f)
val dusk = Color(0xFF22182C)
val cream = Color(0xFFFFF8EF)
val coral = Color(0xFFFFA088)

@Composable
fun LiltTheme(content: @Composable () -> Unit) {
    val palette = if (isSystemInDarkTheme()) darkColorScheme(
        background = Color(0xFF201C24), surface = Color(0xFF201C24), primary = Color(0xFFFFA48D),
        onPrimary = Color(0xFF43132A), onBackground = cream, onSurface = cream,
        onSurfaceVariant = Color(0xFFC4B8BD), surfaceVariant = Color(0xFF362E38)
    ) else lightColorScheme(
        background = Color(0xFFFAF7F0), surface = Color(0xFFFAF7F0), primary = Color(0xFF832F4F),
        onPrimary = Color.White, onBackground = Color(0xFF271F2C), onSurface = Color(0xFF271F2C),
        onSurfaceVariant = Color(0xFF706670), surfaceVariant = Color(0xFFEEE9E2)
    )
    MaterialTheme(colorScheme = palette) {
        ProvideTextStyle(androidx.compose.ui.text.TextStyle(color = ink, fontFamily = Sans, fontSize = 15.sp)) {
            content()
        }
    }
}

@Composable
fun Glyph(name: String, tint: Color, size: Dp = 24.dp) {
    Icon(painterResource(glyphResource(name)), null, Modifier.size(size), tint = tint)
}

@Composable
fun Round(icon: String, label: String, color: Color = ink, background: Color = Color.Transparent,
          size: Dp = 22.dp, click: () -> Unit) {
    Box(Modifier.size(46.dp).clip(CircleShape).background(background).clickable(role = Role.Button, onClick = click)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Glyph(icon, color, size)
    }
}

@Composable
fun Heart(liked: Boolean, color: Color, backdrop: Color = Color.Transparent,
          active: Color = wine, onLike: () -> Unit) {
    val burst = remember { Animatable(1f) }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val fill by animateColorAsState(if (liked) active else color, tween(240))
    Box(Modifier.size(48.dp).semantics {
        contentDescription = if (liked) "Unlike story" else "Like story"
        selected = liked
    }.background(backdrop, CircleShape).drawBehind {
        val p = burst.value
        if (p < 1f) for (i in 0..7) {
            val a = (i * PI / 4 + p * .3).toFloat()
            val r = (12 + 16 * p).dp.toPx()
            drawCircle(active.copy(alpha = 1 - p), (2.6f - 1.3f * p).dp.toPx(),
                center + androidx.compose.ui.geometry.Offset(cos(a) * r, sin(a) * r))
        }
    }.clip(CircleShape).clickable(role = Role.Button) {
        if (!liked) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scope.launch {
                burst.snapTo(0f)
                burst.animateTo(1f, tween(480, easing = LinearOutSlowInEasing))
            }
        }
        onLike()
    }, contentAlignment = Alignment.Center) {
        Icon(painterResource(if (liked) R.drawable.heart_solid else R.drawable.ic_heart), null,
            Modifier.size(23.dp).graphicsLayer {
                val v = 1f + .32f * sin(PI.toFloat() * burst.value)
                scaleX = v; scaleY = v
            }, tint = fill)
    }
}

@Composable
fun Photo(story: Story, topic: String, modifier: Modifier) {
    Box(modifier.clipToBounds()) {
        val art = remember(story.id, topic) {
            // Vary placeholder prints even when a publisher never supplies photographs.
            val seed = story.id.take(6).toIntOrNull(16) ?: 0
            if (seed % 3 == 0) illustration(topic) else illustration(topics[seed % topics.size])
        }
        Image(painterResource(art), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        if (story.image != null) AsyncImage(model = story.image, contentDescription = null,
            modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun Primary(title: String, icon: String = "arrow-right", enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, enabled = enabled, shape = CircleShape,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(title, color = LocalContentColor.current, fontFamily = Sans,
            fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Spacer(Modifier.width(12.dp))
        Glyph(icon, LocalContentColor.current, 20.dp)
    }
}

@Composable
fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = wine) {
    Text(text.uppercase(), modifier, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        letterSpacing = 1.55.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Chip(label: String, active: Boolean, icon: String? = null, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) wine else tint)
    val fg by animateColorAsState(if (active) MaterialTheme.colorScheme.onPrimary else ink)
    Row(Modifier.clip(CircleShape).background(bg).clickable(role = Role.Button, onClick = onClick)
        .semantics { selected = active }.heightIn(min = 42.dp).padding(horizontal = 15.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (icon != null) Crossfade(if (active) "check" else icon) { Glyph(it, fg, 17.dp) }
        Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Empty(title: String, copy: String, icon: String, button: String? = null, click: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(76.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(icon, wine, 30.dp)
        }
        Text(title, fontFamily = Display, fontSize = 29.sp, textAlign = TextAlign.Center)
        Text(copy, color = muted, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
        if (button != null) TextButton(onClick = click) { Text(button, fontFamily = Sans, color = wine) }
    }
}

@Composable
fun Loading(message: String) {
    val animation = rememberInfiniteTransition()
    val turn by animation.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)))
    Column(Modifier.fillMaxWidth().padding(vertical = 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.graphicsLayer { rotationZ = turn }) { Glyph("orbit", wine, 38.dp) }
        Spacer(Modifier.height(24.dp))
        Text(message, fontFamily = Display, color = ink, fontSize = 23.sp)
    }
}
