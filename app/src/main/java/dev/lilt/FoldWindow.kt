package dev.lilt

import androidx.compose.animation.core.CubicBezierEasing
import kotlin.math.roundToInt

internal const val COLLAPSE_MS = 450
private val pleats = CubicBezierEasing(.36f, 0f, .24f, 1f)
private val heading = CubicBezierEasing(.38f, .01f, .32f, 1f)

// The hidden part of the row at the instant of the tap, in physical pixels.
// Only the heading returns. Text above the viewport never enters the paper layer.
internal class FoldWindow(val skipped: Int, headingHeight: Int) {
    private val hiddenHeading = minOf(skipped, headingHeight)
    val hiddenBody = skipped - hiddenHeading

    fun headingCut(progress: Float): Int {
        val reveal = heading.transform((progress / .71f).coerceIn(0f, 1f))
        return (hiddenHeading * (1f - reveal)).roundToInt()
    }

    fun openness(progress: Float) = 1f - pleats.transform(progress)

    fun scale(height: Float, progress: Float): Float {
        if (height <= 0f) return 0f
        val open = openness(progress)
        if (hiddenHeading == 0 || height <= hiddenHeading) return open
        // Interpolate the bottom edge independently of the top crease. As the
        // heading slides in, take its height out of the pleats, not the next row.
        val projected = (height - hiddenHeading) * open + headingCut(progress)
        return (projected / height).coerceIn(0f, 1f)
    }
}
