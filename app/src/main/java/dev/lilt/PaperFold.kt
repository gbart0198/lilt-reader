package dev.lilt

import android.graphics.Matrix
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Fold a page into pairs of hinged strips. Layout gives the released space to the
 * next comment, but the page itself is measured flat. Replay that single layer
 * through each trapezoid, so even the lettering follows the crease.
 */
internal fun Modifier.paperFold(paper: Color, returningHeading: Boolean, openness: (Float) -> Float): Modifier =
    clipToBounds().layout { measurable, constraints ->
        val page = measurable.measure(constraints)
        layout(page.width, (page.height * openness(page.height.toFloat())).roundToInt()) { page.place(0, 0) }
    }.drawWithCache {
        val width = size.width
        val pairs = (size.height / 124.dp.toPx()).roundToInt().coerceIn(1, 6)
        val strips = pairs * 2
        val span = size.height / strips
        val matrix = Matrix()
        val source = FloatArray(8)
        val target = FloatArray(8)
        val night = paper.luminance() < .35f
        val shadow = Color.Black.copy(if (night) .53f else .255f)
        val light = Color.White.copy(if (night) .17f else .68f)
        val lip = Brush.verticalGradient(listOf(Color.Black.copy(if (night) .14f else .052f),
            Color.Transparent), endY = 11.dp.toPx())
        val shades = List(strips) { i ->
            val stops = if (i % 2 == 0) arrayOf(0f to shadow.copy(.022f),
                .72f to shadow.copy(shadow.alpha * .45f), 1f to shadow)
            else arrayOf(0f to shadow.copy(.12f), .45f to Color.Transparent,
                .97f to light.copy(light.alpha * .68f), 1f to light)
            Brush.verticalGradient(*stops, startY = i * span, endY = (i + 1) * span)
        }
        onDrawWithContent {
            val open = openness(size.height)
            if (open >= 1f) {
                drawContent()
                return@onDrawWithContent
            }
            if (open <= 0f || size.height * open < 1f || width <= 0f) return@onDrawWithContent
            val depth = minOf(span * .19f, 11.dp.toPx(), width * .055f)
            val canvas = drawContext.canvas.nativeCanvas
            var y = 0f
            for (i in 0 until strips) {
                // The bottom pleats tuck away first. Opposite offsets cancel out,
                // keeping the total projected height identical to layout's height.
                val bias = if (pairs == 1) 0f else 1f - 2f * (i / 2) / (pairs - 1)
                val local = open + .68f * bias * open * (1f - open)
                val tilt = sqrt(1f - local * local)
                val inset = depth * tilt
                val top = span * i
                val bottom = span * (i + 1)
                val a = if (i % 2 == 0) 0f else inset
                val b = inset - a
                source.corners(width, top, bottom, 0f, 0f)
                target.corners(width, y, y + span * local, a, b)
                y += span * local
                if (!matrix.setPolyToPoly(source, 0, target, 0, 4)) continue
                val save = canvas.save()
                canvas.concat(matrix)
                canvas.clipRect(0f, top, width, bottom)
                drawContent()
                drawRect(paper, alpha = .64f * (1f - local).pow(1.35f))
                drawRect(shades[i], alpha = tilt)
                canvas.restoreToCount(save)
            }
            if (returningHeading) {
                val strength = minOf(1f, (1f - open) * 8f, size.height * open / 32.dp.toPx())
                drawRect(lip, alpha = strength)
            }
        }
    }.graphicsLayer {
        clip = true
        compositingStrategy = CompositingStrategy.Offscreen
    }

private fun FloatArray.corners(width: Float, top: Float, bottom: Float, a: Float, b: Float) {
    this[0] = a; this[1] = top
    this[2] = width - a; this[3] = top
    this[4] = width - b; this[5] = bottom
    this[6] = b; this[7] = bottom
}
