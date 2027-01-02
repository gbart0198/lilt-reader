package dev.lilt

data class Feed(val url: String, val name: String, val topic: String, val followed: Boolean = false)

data class Story(
    val id: String,
    val feedUrl: String,
    val title: String,
    val link: String,
    val summary: String = "",
    val html: String = "",
    val image: String? = null,
    val author: String = "",
    val published: Long = 0L,
    val readAt: Long = 0L,
    val saved: Boolean = false,
    val dismissed: Boolean = false,
    val progress: Float = 0f,
    val liked: Boolean = false,
    val openedAt: Long = 0L,
    val seenAt: Long = 0L,
    // When the reader last liked, saved or turned down the story, so newer choices can outweigh older ones.
    val reactedAt: Long = 0L,
    // The publisher's own categories, one per line.
    val tags: String = "",
    // Whether the linked page was already asked for a picture, found or not.
    val looked: Boolean = false,
    // Votes on Hacker News, when last heard.
    val points: Int = 0
)

data class Parsed(val name: String, val stories: List<Story>, val substack: Boolean = false)
data class Pick(val story: Story, val reason: String)

enum class Paper { Auto, Day, Sepia, Night }

/** Body type: the theme's own, or always a serif or a sans. */
enum class Face { Theme, Serif, Sans }

data class Reading(
    val size: Int = 20,
    val face: Face = Face.Theme,
    val spacious: Boolean = false,
    val paper: Paper = Paper.Auto
)
