package dev.lilt

import android.app.Application
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jsoup.Jsoup
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrl

enum class Section(val glyph: String) {
    Inbox("book-open"), Discover("compass"), Saved("bookmark"), Feeds("rss")
}

private fun Story.untouched() = !saved && !liked && !dismissed && openedAt == 0L && readAt == 0L

/** Shown with the topics in Feeds, though its newsletters cover all of them. */
const val SUBSTACK = "Substack"

class Dismissal(val before: Story, val subjects: List<String>)

class Shelf(app: Application) : AndroidViewModel(app) {
    private val archive = Archive(app)
    private val prefs = app.getSharedPreferences("shelf", 0)
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val requests = Semaphore(4)

    var ready by mutableStateOf(false)
        private set
    var setup by mutableStateOf(!prefs.getBoolean("started", false))
        private set
    var reading by mutableStateOf(Reading(
        prefs.getInt("size", 20), prefs.getBoolean("serif", true),
        prefs.getBoolean("space", false), Paper.valueOf(prefs.getString("paper", "Auto")!!)
    ))
        private set
    var section by mutableStateOf(Section.Inbox)
    var filter by mutableStateOf<String?>(null)
    var feeds by mutableStateOf<List<Feed>>(emptyList())
        private set
    var stories by mutableStateOf<List<Story>>(emptyList())
        private set
    val sources by derivedStateOf { feeds.associateBy { it.url } }
    val following by derivedStateOf { feeds.filter { it.followed } }
    val byId by derivedStateOf { stories.associateBy { it.id } }
    val inbox by derivedStateOf { stories.filter { sources[it.feedUrl]?.followed == true } }
    var failed by mutableStateOf(setOf<String>())
        private set
    var fetching by mutableStateOf(setOf<String>())
        private set
    val refreshing get() = following.any { it.url in fetching }
    var adding by mutableStateOf(false)
        private set
    var addError by mutableStateOf<String?>(null)
    var article by mutableStateOf<Story?>(null)
        private set
    var fetchingText by mutableStateOf<String?>(null)
        private set
    var expanded by mutableStateOf(false)
        private set
    var threadId by mutableStateOf<String?>(null)
        private set
    var feedRevision by mutableIntStateOf(0)
        private set
    private val conversations = object : LinkedHashMap<String, Deferred<Discussion>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Deferred<Discussion>>?) = size > 8
    }

    // Survive closing the sheet or rotating the screen without repeating the API request.
    suspend fun discussion(id: String): Discussion {
        val call = conversations[id]?.takeUnless { it.isCancelled }
            ?: viewModelScope.async(Dispatchers.IO) { readDiscussion(id) }.also { conversations[id] = it }
        return call.await()
    }

    suspend fun social(): List<Coverage> {
        val subscriptions = inbox
        return withContext(Dispatchers.IO) {
            archive.coverage(subscriptions) { ensureActive() }
        }
    }

    var picks by mutableStateOf<List<Pick>>(emptyList())
        private set
    var scouts by mutableStateOf<Map<String, Scout>>(emptyMap())
        private set
    var curating by mutableStateOf(false)
        private set
    private var lastCuration = 0L
    private var lastAttempt = 0L
    private var substackPause = prefs.getLong("substackPause", 0L)
    private var rankJob: Job? = null
    // Being ranked, so soon on the deck. Must not be pruned meanwhile.
    @Volatile private var drawn: List<String> = emptyList()

    init {
        viewModelScope.launch {
            feeds = withContext(disk) { archive.feeds() }
            foundLetters += prefs.getStringSet("letters", null).orEmpty()
            if (!prefs.getBoolean("previews", false)) {
                withContext(disk) { archive.recheck(feeds.map { it.url }.filter(::isSubstack)) }
                prefs.edit { putBoolean("previews", true) }
            }
            scouts = withContext(disk) { archive.scouts() }
            reload()
            ready = true
            if (!setup) refresh()
        }
    }

    private var revision = 0L
    private suspend fun reload() {
        // Never replace a tap with an older snapshot from an in-flight disk read.
        while (true) {
            val before = revision
            val rows = withContext(disk) { archive.stories() }
            if (before == revision) {
                // Cards on the deck may not be the reader's yet. Keep them reachable for a tap.
                val known = rows.mapTo(HashSet()) { it.id }
                stories = rows + picks.mapNotNull { pick -> (byId[pick.story.id] ?: pick.story).takeIf { it.id !in known } }
                feedRevision++
                return
            }
        }
    }

    fun start(selected: Collection<String>) {
        if (!setup || !ready) return
        val starters = selected.map { t -> catalog.first { it.topic == t }.copy(followed = true) }
        // Commit starter feeds first, so a process death never strands an empty setup.
        ready = false
        viewModelScope.launch {
            withContext(disk) {
                starters.forEach(archive::follow)
                prefs.edit(commit = true) { putBoolean("started", true) }
            }
            feeds = withContext(disk) { archive.feeds() }
            setup = false
            ready = true
            refresh()
        }
    }

    fun format(value: Reading) {
        reading = value
        prefs.edit {
            putInt("size", value.size)
            putBoolean("serif", value.serif)
            putBoolean("space", value.spacious)
            putString("paper", value.paper.name)
        }
    }

    fun tell(message: String) {
        Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
    }

    fun refresh() {
        following.forEach { feed -> viewModelScope.launch { sync(feed) } }
    }

    private fun pauseSubstack() {
        substackPause = System.currentTimeMillis() + 3_600_000
        prefs.edit { putLong("substackPause", substackPause) }
    }

    /** False when there was no answer at all, which may only mean that we are offline. */
    private suspend fun sync(feed: Feed, showNow: Boolean = true): Boolean {
        fun paused() = isSubstack(feed.url) && System.currentTimeMillis() < substackPause
        if (feed.url in fetching || paused()) return true
        fetching += feed.url
        try {
            val known = scouts[feed.url] ?: Scout(feed.url)
            val (parsed, page) = requests.withPermit {
                if (paused()) return true
                withContext(Dispatchers.IO) { revisit(known) }
            }
            val followed = sources[feed.url]?.followed == true
            withContext(disk) {
                if (followed) archive.cache(feed.url, parsed.stories)
                else archive.cache(feed.url, parsed.stories.filterNot { it.preview }.sortedByDescending { it.published }.take(12), 12,
                    picks.map { it.story.id } + drawn)
            }
            note(feed.url) { it.checked(System.currentTimeMillis(), parsed.stories, page.etag, page.modified) }
            if (showNow || followed) reload()
            failed -= feed.url
        } catch (e: Unchanged) {
            note(feed.url) { it.checked(System.currentTimeMillis(), null) }
            failed -= feed.url
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            failed += feed.url
            if (e is IOException && e !is Refused && e !is OffLimits) return false
            // One newsletter told to wait means all of them.
            if (e is Refused && e.code == 429 && isSubstack(feed.url)) pauseSubstack()
            else note(feed.url) { it.failed(System.currentTimeMillis()) }
        } finally {
            fetching -= feed.url
        }
        return true
    }

    private suspend fun note(url: String, change: (Scout) -> Scout) {
        val updated = change(scouts[url] ?: Scout(url))
        scouts = scouts + (url to updated)
        withContext(disk) { archive.scout(updated) }
    }

    var mutedTopics by mutableStateOf(prefs.getStringSet("muted", null).orEmpty().toSet())
        private set

    fun inForYou(feed: Feed): Boolean {
        val role = scouts[feed.url]?.role ?: 0
        return role > 0 || role == 0 && feed.url in catalogUrls && mutedTopics.none { feed.under(it) }
    }

    /** Lets For You draw on a feed, or keeps it out. Following is separate. */
    fun offer(feed: Feed, on: Boolean) {
        lastCuration = 0
        val plain = feed.url in catalogUrls && mutedTopics.none { feed.under(it) }
        viewModelScope.launch { note(feed.url) { it.copy(role = if (!on) -1 else if (plain) 0 else 1) } }
    }

    /** Switches a whole topic without forgetting which of its feeds were left out one by one. */
    fun offerTopic(topic: String, on: Boolean) {
        lastCuration = 0
        mutedTopics = if (on) mutedTopics - topic else mutedTopics + topic
        prefs.edit { putStringSet("muted", mutedTopics) }
        viewModelScope.launch {
            for (f in feeds) if (f.under(topic)) {
                val role = scouts[f.url]?.role ?: 0
                if (f.url in catalogUrls) { if (!on && role == 1) note(f.url) { it.copy(role = 0) } }
                else if (role != 0) note(f.url) { it.copy(role = if (on) 1 else -1) }
            }
        }
    }

    fun follow(feed: Feed) {
        val updated = feed.copy(followed = !feed.followed)
        feeds = feeds.map { if (it.url == updated.url) updated else it }
        if (!updated.followed && filter == updated.url) filter = null
        viewModelScope.launch {
            withContext(disk) { archive.follow(updated) }
            if (updated.followed) {
                // For You kept only the latest few. Show those now, and ask for the rest as if for the first time.
                note(updated.url) { it.copy(etag = "", modified = "") }
                reload()
            }
            if (section == Section.Discover) rerank(currentPick)
            if (updated.followed) sync(updated)
        }
    }

    fun add(raw: String, toInbox: Boolean = true, done: () -> Unit) {
        if (adding) return
        addError = null
        val named = newsletterNamed(raw, feeds)
        val url = runCatching { normalize(named ?: raw) }.getOrElse {
            addError = "Enter a public HTTPS feed or website address, or a newsletter’s name."
            return
        }
        if (socialHost(url.toHttpUrl().host)) {
            addError = "Lilt doesn’t poll social platforms. Find links in Discover → Social."
            return
        }
        if (url.toHttpUrl().host.removePrefix("www.") == "substack.com" && !isProfile(url)) {
            addError = "That link doesn’t say which newsletter it’s from. Try the newsletter’s name or its own address."
            return
        }
        if (System.currentTimeMillis() < substackPause && (isSubstack(url) || substackFeed(url) != null || isProfile(url))) {
            addError = "Substack asked Lilt to slow down. Try again in an hour."
            return
        }
        adding = true
        viewModelScope.launch {
            try {
                val (address, parsed) = withContext(Dispatchers.IO) { findSource(url) }
                val guessed = named != null && url !in sources && !isProfile(url)
                if (guessed && !sameName(raw, parsed.name)) throw WrongName(parsed.name, address)
                if (parsed.substack && !isSubstack(address)) {
                    foundLetters += address
                    prefs.edit { putStringSet("letters", foundLetters.toSet()) }
                }
                // The same newsletter may be listed under another of its addresses.
                val found = if (!parsed.substack || address in sources) address
                    else feeds.firstOrNull { isSubstack(it.url) && it.name.equals(parsed.name, true) }?.url ?: address
                val feed = (sources[found] ?: Feed(found, parsed.name.take(80), "Personal"))
                    .let { if (toInbox) it.copy(followed = true) else it }
                withContext(disk) {
                    archive.cache(found, parsed.stories.map { it.copy(feedUrl = found) })
                    archive.follow(feed)
                }
                feeds = feeds.filterNot { it.url == found } + feed
                reload()
                failed -= found
                done()
                if (toInbox) {
                    filter = found
                    section = Section.Inbox
                } else if (feed.followed) tell("You already follow ${feed.name}")
                else {
                    offer(feed, true)
                    tell("${feed.name} is now part of For You")
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (e is Refused && e.code == 429 && (isSubstack(url) || isProfile(url))) pauseSubstack()
                addError = when (e) {
                    is WrongName -> "That name belongs to “${e.found}”. If that’s the one, paste ${e.address.toHttpUrl().host}"
                    is OffLimits -> "This site asks apps not to read that page."
                    is Refused -> if (e.code == 429) "The site asked Lilt to slow down. Try again later."
                        else if (named != null) "No newsletter found by that name. Try pasting its address."
                        else "The site turned Lilt away. It may not allow reading apps."
                    is IOException -> "Couldn’t reach that source. Check the address or your connection."
                    else -> "Couldn’t find a feed or a list of articles there. Try the page that lists its articles."
                }
            } finally {
                adding = false
            }
        }
    }

    var currentPick: String? = null

    fun seen(id: String) {
        val story = byId[id] ?: return
        val first = story.seenAt == 0L
        change(listOf(story.copy(seenAt = System.currentTimeMillis())))
        if (first) viewModelScope.launch { note(story.feedUrl) { it.copy(shown = it.shown + 1) } }
    }

    fun enterDiscover(refresh: Boolean = false) {
        currentPick = null
        picks = emptyList()
        rerank()
        if (refresh || System.currentTimeMillis() - lastCuration > 900_000) curate()
    }

    /** Looks at the next few feeds when the reader nears the end of the deck. */
    fun extend(remaining: Int) {
        if (remaining < 8 && System.currentTimeMillis() - lastAttempt > 30_000) curate()
    }

    private fun forYou() = feeds.filter { !it.followed && inForYou(it) }
    private fun Feed.under(topic: String) = this.topic == topic || topic == SUBSTACK && isSubstack(url)

    private fun curate() {
        if (curating || !ready) return
        curating = true
        lastAttempt = System.currentTimeMillis()
        viewModelScope.launch {
            val corpus = stories
            val known = feeds
            val pool = withContext(Dispatchers.Default) {
                val now = System.currentTimeMillis()
                scout(Profile(corpus, known), forYou().filter { now > substackPause || !isSubstack(it.url) }, scouts, now)
            }
            val silent = mutableListOf<Feed>()
            coroutineScope {
                for (feed in pool) launch {
                    if (!sync(feed, false)) silent += feed
                    if (picks.isEmpty()) {
                        reload()
                        rerank()
                    }
                }
            }
            reload()
            // When few answer, it's us. Otherwise a silent site is a broken one.
            if (silent.size < pool.size || pool.isEmpty()) {
                val now = System.currentTimeMillis()
                if (silent.size * 3 < pool.size) for (feed in silent) note(feed.url) { it.failed(now) }
                lastCuration = now
            }
            curating = false
            rerank(currentPick)
        }
    }

    private fun rerank(through: String? = null) {
        val corpus = stories
        val known = feeds
        val pool = forYou()
        val inputs = known.filter { it.followed } + pool
        val notes = scouts
        rankJob?.cancel()
        rankJob = viewModelScope.launch {
            val ranked = withContext(Dispatchers.Default) {
                val now = System.currentTimeMillis()
                val turned = corpus.filter { it.dismissed }.mapTo(HashSet()) { it.feedUrl }
                val profile = Profile(corpus, known, withContext(disk) { archive.samples(turned) })
                val urls = shortlist(profile, pool, notes).map { it.url }
                val ids = corpus.mapTo(HashSet()) { it.id }
                val fresh = withContext(disk) { archive.candidates(urls, now).also { found -> drawn = found.map { it.id } } }.filter { it.id !in ids }
                // Untouched cards of the current deck are in the corpus, seen or not.
                rank(profile, corpus.filterNot { it.untouched() && (it.seenAt > now - 3 * 86_400_000L || it.preview) } + fresh,
                    inputs, now, ignored(notes, profile))
            }
            // New arrivals should not move the card under a reader’s finger, even if they swiped on meanwhile.
            val keep = if (through == null) -1
                else picks.indexOfLast { it.story.id == through || it.story.id == currentPick }
            picks = when {
                keep >= 0 -> (picks.take(keep + 1) + ranked).distinctBy { it.story.id }.take(keep + 101)
                curating && picks.isNotEmpty() -> (picks + ranked).distinctBy { it.story.id }.take(100)
                else -> ranked
            }
            val present = stories.mapTo(HashSet()) { it.id }
            stories = stories + picks.map { it.story }.filter { it.id !in present }
        }
    }

    private fun change(updated: List<Story>) {
        revision++
        val map = updated.associateBy { it.id }
        stories = stories.map { map[it.id] ?: it }
        article = article?.let { old -> map[old.id]?.copy(html = old.html) ?: old }
        viewModelScope.launch { withContext(disk) { archive.flags(updated) } }
    }

    fun save(s: Story) {
        val current = byId[s.id] ?: return
        change(listOf(if (current.saved) current.copy(saved = false)
            else current.copy(saved = true, dismissed = false, reactedAt = System.currentTimeMillis())))
        if (section == Section.Discover) rerank(s.id)
    }

    fun like(s: Story) {
        val current = byId[s.id] ?: return
        change(listOf(if (current.liked) current.copy(liked = false)
            else current.copy(liked = true, dismissed = false, reactedAt = System.currentTimeMillis())))
        if (section == Section.Discover) rerank(s.id)
    }

    /** Returns once the cards after this one reflect the choice. The card itself stays until the deck is dealt again. */
    suspend fun notInterested(s: Story): Dismissal? {
        val before = byId[s.id]?.takeUnless { it.dismissed } ?: return null
        val corpus = stories
        change(listOf(before.copy(dismissed = true, liked = false, reactedAt = System.currentTimeMillis())))
        rerank(s.id)
        val about = withContext(Dispatchers.Default) { turnedDown(before, corpus) }
        rankJob?.join()
        return Dismissal(before, about).also { dismissals[before.id] = it }
    }

    // Kept while the app runs, so the button on a card you swipe back to can take it back.
    private val dismissals = mutableMapOf<String, Dismissal>()

    fun undo(s: Story) = undo(dismissals[s.id] ?: Dismissal(s.copy(reactedAt = 0), emptyList()))

    fun undo(d: Dismissal) {
        val current = byId[d.before.id] ?: return
        if (!current.dismissed) return
        change(listOf(current.copy(dismissed = false, liked = d.before.liked, reactedAt = d.before.reactedAt)))
        rerank(d.before.id)
    }

    fun mark(list: List<Story>, read: Boolean) {
        val now = System.currentTimeMillis()
        change(list.mapNotNull { byId[it.id] }.map {
            if (read) it.copy(readAt = it.readAt.takeIf { t -> t != 0L } ?: now)
            else it.copy(readAt = 0, progress = 0f)
        })
    }

    fun open(s: Story) {
        viewModelScope.launch {
            val (html, full, thread) = withContext(disk) {
                val content = archive.body(s.id) ?: return@withContext null
                Triple(content.html, content.expanded, discussionId(s.link, content.original))
            } ?: return@launch tell("This story is no longer cached.")
            val current = byId[s.id] ?: return@launch
            val now = System.currentTimeMillis()
            val updated = current.copy(readAt = now, openedAt = now)
            change(listOf(updated))
            threadId = thread
            expanded = full
            article = updated.copy(html = html)
            // An index page has only the headline. Opening the story is asking for the rest.
            if (isPage(s.feedUrl) && !full && canRequestArticle(s.link)) expand(updated.copy(html = html))
        }
    }

    fun close() {
        if (section == Section.Discover) rerank(article?.id)
        article = null
    }

    fun progress(id: String, amount: Float) {
        val story = byId[id] ?: return
        change(listOf(story.copy(progress = amount)))
    }

    private var expansion: Job? = null

    fun expand(s: Story) {
        if (fetchingText == s.id) return
        expansion?.cancel()
        fetchingText = s.id
        expansion = viewModelScope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    val request = { fetchArticle(s.link) }
                    try { request() } catch (e: ReadDeclined) {
                        // Only our own spacing between requests to one site: wait it out.
                        if (e.wait == 0L) throw e
                        delay(e.wait + 50)
                        request()
                    }?.takeIf { (html, _) -> Jsoup.parse(html).text().length > Jsoup.parse(s.html).text().length }
                }
                if (found == null) {
                    if (article?.id == s.id) tell("No longer version found. Try Open original.")
                } else {
                    val (html, image) = found
                    withContext(disk) { archive.expand(s.id, html, image) }
                    val illustrated = byId[s.id]?.takeIf { it.image == null && image != null }?.copy(image = image)
                    if (illustrated != null) stories = stories.map { if (it.id == s.id) illustrated else it }
                    if (article?.id == s.id) {
                        article = article?.copy(html = html, image = article?.image ?: image)
                        expanded = true
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (article?.id == s.id) tell(if (e is ReadDeclined) e.message.orEmpty()
                    else "Couldn’t fetch the article. Try Open original.")
            } finally {
                if (fetchingText == s.id) fetchingText = null
            }
        }
    }
}
