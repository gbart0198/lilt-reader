package dev.lilt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AddressesTest {
    @Test fun normalizeWebsiteAndFeed() {
        assertEquals("https://example.com/rss", normalize("  EXAMPLE.com/rss#news "))
        assertEquals("https://example.org/", normalize("feed://example.org"))
    }

    @Test fun rejectUnsafeAddresses() {
        listOf("http://example.org", "ftp://example.org", "https://localhost", "https://10.0.0.2/",
            "https://[::1]/", "https://example.org:8888/", "https://reader@example.org").forEach {
            assertThrows(IllegalArgumentException::class.java) { normalize(it) }
        }
    }
}
