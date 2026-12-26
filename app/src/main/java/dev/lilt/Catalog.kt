package dev.lilt

val catalog = listOf(
    Feed("https://feeds.arstechnica.com/arstechnica/index", "Ars Technica", "Technology"),
    Feed("https://www.theverge.com/rss/index.xml", "The Verge", "Technology"),
    Feed("https://hnrss.org/frontpage", "Hacker News", "Technology"),
    Feed("https://techcrunch.com/feed/", "TechCrunch", "Technology"),
    Feed("https://www.quantamagazine.org/feed/", "Quanta Magazine", "Science"),
    Feed("https://www.sciencealert.com/feed", "ScienceAlert", "Science"),
    Feed("https://www.nasa.gov/feed/", "NASA", "Science"),
    Feed("https://www.sciencenews.org/feed", "Science News", "Science"),
    Feed("https://www.openculture.com/feed", "Open Culture", "Culture"),
    Feed("https://publicdomainreview.org/rss.xml", "The Public Domain Review", "Culture"),
    Feed("https://lithub.com/feed/", "Literary Hub", "Culture"),
    Feed("https://www.thisiscolossal.com/feed/", "Colossal", "Design"),
    Feed("https://www.creativeboom.com/feed/", "Creative Boom", "Design"),
    Feed("https://news.mongabay.com/feed/", "Mongabay", "Nature"),
    Feed("https://grist.org/feed/", "Grist", "Nature"),
    Feed("https://earthsky.org/feed/", "EarthSky", "Nature"),
    Feed("https://aeon.co/feed.rss", "Aeon", "Ideas"),
    Feed("https://www.themarginalian.org/feed/", "The Marginalian", "Ideas"),
    Feed("https://psyche.co/feed.rss", "Psyche", "Ideas"),
    Feed("https://feeds.bbci.co.uk/news/world/rss.xml", "BBC News", "World"),
    Feed("https://www.theguardian.com/world/rss", "The Guardian", "World"),
    Feed("https://feeds.npr.org/1004/rss.xml", "NPR", "World"),
)

val topics = catalog.map { it.topic }.distinct()

fun illustration(topic: String) = when (topic) {
    "Technology" -> R.drawable.tech
    "Science" -> R.drawable.ice
    "Culture" -> R.drawable.rose
    "Design" -> R.drawable.dune
    "Nature" -> R.drawable.mist
    "Ideas" -> R.drawable.veil
    "World" -> R.drawable.tide
    else -> R.drawable.dawn
}

fun symbol(topic: String) = when (topic) {
    "Technology" -> "cpu"
    "Science" -> "orbit"
    "Culture" -> "landmark"
    "Design" -> "palette"
    "Nature" -> "leaf"
    "Ideas" -> "lightbulb"
    "World" -> "earth"
    else -> "rss"
}
