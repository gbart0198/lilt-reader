package dev.lilt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectsTest {
    private fun about(title: String, link: String = "", tags: String = "", summary: String = "") =
        subjects(Story("1", "feed", title, link, summary, tags = tags)).keys.toList()

    @Test fun readsHeadlinesSectionsAndCategories() {
        assertEquals(listOf("politics"), about("Senators clash over the new governor"))
        assertEquals(listOf("politics"), about("The long goodbye", "https://www.theatlantic.com/politics/2026/12/goodbye/1/"))
        assertEquals(listOf("politics"), about("A quiet winter", tags = "US politics\nWorld news"))
        assertEquals(listOf("space"), about("NASA’s rover finds an old lake on Mars"))
    }

    @Test fun phrasesWinOverTheirWordsAndTheSlugIsNotASection() {
        assertEquals(listOf("film and TV"), about("The best Star Wars yet"))
        assertEquals(listOf("politics"), about("A trade war nobody wants"))
        assertTrue(about("Penny, here", "https://example.org/essays/politics-of-war").isEmpty())
    }

    @Test fun saysNothingWhenUnsure() {
        assertTrue(about("Lost and found").isEmpty())
        assertTrue(about("Lost and found", summary = "He asked the president of the club.").isEmpty())
    }
}
