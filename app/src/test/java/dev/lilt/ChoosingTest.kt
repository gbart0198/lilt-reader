package dev.lilt

import org.junit.Assert.assertEquals
import org.junit.Test

class ChoosingTest {
    private val feeds = listOf("Hacker News", "Quanta", "Aeon", "Wired").map { Feed("https://example.org/$it", it, "Ideas") }
    private fun said(vararg names: String) = showing(feeds, names.mapTo(HashSet()) { "https://example.org/$it" })

    @Test fun saysWhatTheInboxShows() {
        assertEquals("All feeds", said("Hacker News", "Quanta", "Aeon", "Wired"))
        assertEquals("All but Hacker News", said("Quanta", "Aeon", "Wired"))
        assertEquals("2 feeds", said("Quanta", "Aeon"))
        assertEquals("Quanta", said("Quanta", "No longer followed"))
        assertEquals("No feeds", said())
        assertEquals("Aeon", showing(feeds.takeLast(2), setOf(feeds[2].url)))
    }
}
