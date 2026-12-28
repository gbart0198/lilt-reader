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
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage

/** A soft extension fills portrait space without slicing the sides off landscape reporting. */
@Composable
fun Poster(s: Story, topic: String, modifier: Modifier) {
    Box(modifier) {
        val image = s.image
        if (image == null) Photo(s, topic, Modifier.matchParentSize())
        else {
            Photo(s, topic, Modifier.matchParentSize().blur(28.dp))
            Box(Modifier.fillMaxWidth().fillMaxHeight(.62f), contentAlignment = Alignment.Center) {
                AsyncImage(image, null, Modifier.fillMaxWidth()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithCache {
                        val mask = Brush.verticalGradient(0f to Color.Transparent, .19f to Color.Black,
                            .67f to Color.Black, 1f to Color.Transparent)
                        onDrawWithContent {
                            drawContent()
                            drawRect(mask, blendMode = BlendMode.DstIn)
                        }
                    }, contentScale = ContentScale.Fit)
            }
        }
    }
}

@Composable
fun ReaderPhoto(s: Story, topic: String, modifier: Modifier, inline: Boolean = false) {
    val url = s.image
    if (url == null) return Photo(s, topic, modifier)
    var show by remember { mutableStateOf(false) }
    val frame = modifier.clickable(onClickLabel = "View full image") { show = true }
    if (inline) {
        // Pictures fill the column. Icons and logos stay the size they were made.
        var small by remember(url) { mutableStateOf(false) }
        AsyncImage(url, s.title.ifBlank { null }, frame, contentScale = if (small) ContentScale.Inside else ContentScale.Fit,
            onSuccess = { small = it.result.image.width in 1..220 && !isDrawing(url) })
    } else Photo(s, topic, frame)
    if (show) Dialog({ show = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var zoom by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize().background(if (isDrawing(url)) Color.White else Color.Black)) {
            AsyncImage(url, s.title, Modifier.fillMaxSize().pointerInput(Unit) {
                detectTransformGestures { _, pan, scale, _ ->
                    val next = (zoom * scale).coerceIn(1f, 6f)
                    val x = (next - 1f) * size.width / 2
                    val y = (next - 1f) * size.height / 2
                    offset = Offset((offset.x + pan.x).coerceIn(-x, x), (offset.y + pan.y).coerceIn(-y, y))
                    zoom = next
                }
            }.graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = offset.x
                translationY = offset.y
            }, contentScale = ContentScale.Fit)
            Box(Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(12.dp)) {
                Round("x", "Close image", cream, dusk.copy(.66f)) { show = false }
            }
        }
    }
}
