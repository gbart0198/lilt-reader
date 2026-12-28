package dev.lilt

import org.junit.Assert.*
import org.junit.Test

class FoldWindowTest {
    @Test fun theFirstFrameKeepsTheExactCutEvenSeveralScreensDown() {
        for (offset in listOf(0, 1, 63, 126, 127, 128, 504, 4_700, 25_005)) {
            val frame = FoldWindow(offset, 127)
            assertEquals(offset, frame.hiddenBody + frame.headingCut(0f))
            assertEquals(1f, frame.scale(1740f, 0f), 0f)
            assertEquals(0, frame.headingCut(1f))
            assertEquals(0f, frame.scale(1740f, 1f), 0f)
        }
    }

    @Test fun scrolledBodyDoesNotReappearWhileTheNameSlidesIn() {
        // Dimensions of the original phone recording: 504 pixels beyond the row start.
        val frame = FoldWindow(504, 127)
        assertEquals(450, COLLAPSE_MS)
        assertEquals(377, frame.hiddenBody)
        val start = frame.headingCut(0f)
        assertEquals(127, start)
        assertTrue(frame.headingCut(.1f) in 1 until start)
        assertEquals(0, frame.headingCut(.71f))
        assertTrue(frame.scale(1740f, .71f) > 0f)
        var previousBottom = 1740f
        for (ms in 0..COLLAPSE_MS) {
            val t = ms.toFloat() / COLLAPSE_MS
            val bottom = 127 - frame.headingCut(t) + 1740f * frame.scale(1740f, t)
            assertEquals(127f + 1613f * frame.openness(t), bottom, .01f)
            assertTrue(bottom <= previousBottom + .01f)
            previousBottom = bottom
        }
        assertEquals(127f, previousBottom, .01f)
    }

    @Test fun partialHeadingOnlyRevealsTheMissingPart() {
        val frame = FoldWindow(32, 127)
        assertEquals(0, frame.hiddenBody)
        assertEquals(32, frame.headingCut(0f))
        assertTrue(frame.headingCut(.25f) in 1..31)
        assertEquals(0, frame.headingCut(.9f))
    }

    @Test fun tinyRemainingBodiesNeverProduceAnInvalidScale() {
        val frame = FoldWindow(980, 128)
        for (height in listOf(0f, 1f, 17f, 127f, 128f, 129f, 800f)) {
            for (step in 0..100) {
                assertTrue(frame.scale(height, step / 100f) in 0f..1f)
            }
        }
    }
}
