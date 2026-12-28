package dev.lilt

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    private fun contrast(a: Color, b: Color): Double {
        val (dim, bright) = listOf(a.luminance() + .05, b.luminance() + .05).sorted()
        return bright / dim
    }

    @Test fun everyThemeIsReadableInLightAndDark() {
        val weak = mutableListOf<String>()
        fun check(what: String, a: Color, b: Color, least: Double) {
            if (contrast(a, b) < least) weak += "$what %.2f".format(contrast(a, b))
        }
        for (look in Look.entries) {
            for ((side, s) in listOf("light" to look.light, "dark" to look.dark)) {
                val at = "${look.title} $side"
                check("$at ink", s.ink, s.page, 10.0)
                check("$at ink on tint", s.ink, s.tint, 7.0)
                check("$at muted", s.muted, s.page, 4.5)
                check("$at muted on tint", s.muted, s.tint, 4.0)
                check("$at accent", s.accent, s.page, 4.5)
                check("$at on accent", s.onAccent, s.accent, 4.5)
                check("$at chip", s.onChip, s.chip, 4.5)
            }
            check("${look.title} deck", look.deck.ink, look.deck.page, 10.0)
            check("${look.title} deck accent", look.deck.accent, look.deck.page, 4.5)
        }
        assertEquals(emptyList<String>(), weak)
    }

    @Test fun fiveThemesBesidesLilts() {
        assertEquals(listOf("Google", "Claude", "OpenAI", "Anomaly", "Linear"), Look.entries.drop(1).map { it.after })
        assertTrue(Look.entries.map { it.title }.distinct().size == 6)
    }
}
