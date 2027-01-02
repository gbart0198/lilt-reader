package dev.lilt

import android.app.Application
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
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
        prefs.getInt("size", 20),
        // Before themes, serif was simply how Lilt looked. Sans was a choice.
        prefs.getString("face", null)?.let { name -> Face.entries.firstOrNull { it.name == name } }
            ?: if (prefs.getBoolean("serif", true)) Face.Theme else Face.Sans,
        prefs.getBoolean("space", false), Paper.valueOf(prefs.getString("paper", "Auto")!!)
    ))
        private set
    var look by mutableStateOf(Look.entries.firstOrNull { it.name == prefs.getString("look", null) } ?: Look.Lilt)
        private set
    var daylight by mutableStateOf(Daylight.entries.firstOrNull { it.name == prefs.getString("daylight", null) } ?: Daylight.Auto)
        private set
    var dressing by mutableStateOf(false)

    fun wear(chosen: Look, light: Daylight) {
        look = chosen
        daylight = light
        prefs.edit {
            putString("look", chosen.name)
            putString("daylight", light.name)
        }
    }

    var section by mutableStateOf(Section.Inbox)
    // One feed looked at for now, from its page in Feeds.
    var filter by mutableStateOf<String?>(null)
    // Left out of the Inbox until chosen again. Holding these, not the chosen, lets new feeds show up by themselves.
    private var hidden by mutableStateOf(prefs.getStringSet("hidden", null).orEmpty().toSet())
    var feeds by mutableStateOf<List<Feed>>(emptyList())
        private set
    var stories by mutableStateOf<List<Story>>(emptyList())
        private set
    val sources by derivedStateOf { feeds.associateBy { it.url } }
    val following by derivedStateOf { feeds.filter { it.followed } }
    val shown by derivedStateOf { filter?.let(::setOf) ?: following.map { it.url }.filterNotTo(LinkedHashSet()) { it in hidden } }
    val byId by derivedStateOf { stories.associateBy { it.id } }
    val inbox by derivedStateOf { stories.filter { sources[it.feedUrl]?.followed == true && belongsInInbox(it) } }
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
    private class Talk(val call: Deferred<Discussion>, val since: Long)
    private val conversations = object : LinkedHashMap<String, Talk>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Talk>?) = size > 8
    }

    // Survive closing the sheet or rotating the screen without repeating the API request.
    suspend fun discussion(id: String): Discussion = conversation(id).await()

    // Asked for as soon as the story opens, so the replies are there by the time they are wanted.
    private fun conversation(id: String, fresh: Boolean = false): Deferred<Discussion> {
        val now = System.currentTimeMillis()
        val known = conversations[id]?.takeUnless { it.call.isCancelled }
        if (known != null && (!fresh || now - known.since < 600_000)) return known.call
        val call = viewModelScope.async(Dispatchers.IO) { readDiscussion(id) }
        if (known == null) conversations[id] = Talk(call, now)
        // Replies we have beat an error message, so they stay until newer ones are here.
        else {
            conversations[id] = Talk(known.call, now)
            viewModelScope.launch { if (runCatching { call.await() }.isSuccess) conversations[id] = Talk(call, now) }
        }
        return known?.call ?: call
    }

    /** The replies if they have already arrived. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun arrived(id: String): Discussion? = conversations[id]?.call
        ?.takeIf { it.isCompleted && it.getCompletionExceptionOrNull() == null }?.getCompleted()

    private val asked = mutableSetOf<String>()
    private val unanswered = mutableSetOf<String>()
    private val lookers = Semaphore(3)
    private val doorbells = mutableMapOf<String, Mutex>()

    fun wantsPicture(s: Story) = s.image == null && !s.looked && fromHackerNews(s) && canRequestArticle(s.link)

    /**
     * Asks the linked page for its picture, once. Waits its turn for as long as the caller does, so a row that
     * scrolls away gives up its place. One request at a time per site, and three altogether.
     */
    suspend fun picture(s: Story) {
        val site = host(s.link)
        fun shut(where: String) = "noPicture:$where"
        val now = System.currentTimeMillis()
        fun welcome(link: String) =
            maxOf(prefs.getLong(shut(host(link)), 0L), prefs.getLong(door(link), 0L)) <= now && !resting(link, now)
        if (!welcome(s.link)) return
        val bell = doorbells.getOrPut(site) { Mutex() }
        bell.lock()
        try { lookers.acquire() } catch (e: CancellationException) { bell.unlock(); throw e }
        if (byId[s.id]?.let(::wantsPicture) != true || prefs.getLong(shut(site), 0L) > System.currentTimeMillis() || !asked.add(s.id)) {
            lookers.release()
            bell.unlock()
            return
        }
        // From here on it belongs to the app: a page once asked for is worth finishing.
        viewModelScope.launch {
            try {
                val found = try { withContext(Dispatchers.IO) { thumbnail(s.link, ::welcome) } } finally { lookers.release() }
                keepPicture(s.id, found)
            } catch (e: Exception) {
                when {
                    e is CancellationException -> throw e
                    // Turned away: leave the whole site alone for a day.
                    e is Refused && e.code in setOf(401, 403, 429, 451, 503) -> for (where in setOf(site, e.host.removePrefix("www.")))
                        if (where.isNotEmpty()) prefs.edit { putLong(shut(where), System.currentTimeMillis() + 86_400_000L) }
                    e is OffLimits || e is Unsafe || e is Refused && e.code < 500 -> keepPicture(s.id, null)
                    // Trouble on the way or at their end: ask again after the next refresh.
                    else -> unanswered += s.id
                }
            } finally {
                withContext(NonCancellable) { delay(1500) }
                bell.unlock()
            }
        }
    }

    private suspend fun keepPicture(id: String, found: String?) {
        withContext(disk) { archive.looked(id, found) }
        stories = stories.map { if (it.id == id) it.copy(image = it.image ?: found, looked = true) else it }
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
            putString("face", value.face.name)
            putBoolean("space", value.spacious)
            putString("paper", value.paper.name)
        }
    }

    fun tell(message: String) {
        Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
    }

    fun refresh() {
        asked -= unanswered
        unanswered.clear()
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
        var address = feed.url
        try {
            val known = (scouts[feed.url] ?: Scout(feed.url)).let {
                // Asked at one of two addresses, and neither knows what the other last said.
                if (inboxAddress(feed.url) != feed.url) it.copy(etag = "", modified = "") else it
            }
            val (parsed, page) = requests.withPermit {
                if (paused()) return true
                address = if (sources[feed.url]?.followed == true) inboxAddress(feed.url) else feed.url
                withContext(Dispatchers.IO) { revisit(known, address) }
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
        // Followed while it was being read for Discover.
        if (sources[feed.url]?.followed == true && address != inboxAddress(feed.url)) return sync(feed, showNow)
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

    /** Chooses which followed feeds the Inbox shows. The others are still followed and kept up to date. */
    fun choose(urls: Set<String>) {
        filter = null
        hide(following.map { it.url }.filterNotTo(HashSet()) { it in urls })
    }

    private fun hide(urls: Set<String>) {
        if (urls == hidden) return
        hidden = urls
        prefs.edit { putStringSet("hidden", urls) }
    }

    fun follow(feed: Feed) {
        val updated = feed.copy(followed = !feed.followed)
        feeds = feeds.map { if (it.url == updated.url) updated else it }
        if (!updated.followed && filter == updated.url) filter = null
        hide(hidden - updated.url)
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
                    hide(hidden - found)
                    filter = found
                    section = Section.Inbox
                    // What was just read is its everyday list, not the one followers get.
                    if (inboxAddress(found) != found) viewModelScope.launch { sync(feed) }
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
            if (thread != null) conversation(thread, fresh = true)
            val shown = updated.copy(html = passing[s.id] ?: html)
            expanded = full || s.id in passing
            needsPage = false
            article = shown
            // Opening a story that is only a teaser is asking for the rest: one page, as a browser would.
            if (!expanded && !s.preview && canRequestArticle(s.link)) {
                if (prefs.getLong(door(s.link), 0L) > now) needsPage = true
                else if (s.id in hopeless) needsPage = Jsoup.parse(html).text().length < 1500
                else if (Jsoup.parse(html).text().length < if (atHome(s)) 1500 else 140) expand(shown, asked = false)
            }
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
    // Text its publisher lets us show but not store. Gone when the app closes.
    private val passing = object : LinkedHashMap<String, String>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 12
    }

    /** The open story couldn't be read here, so the reader should offer its page instead. */
    var needsPage by mutableStateOf(false)
        private set

    // Sites that turned us away, by host: one feed may link to many sites.
    private fun door(link: String) = "pageOnly:" + runCatching { link.toHttpUrl().host.removePrefix("www.") }.getOrDefault("")
    private val hopeless = mutableSetOf<String>()

    private fun host(address: String) = runCatching { address.substringBefore('#').toHttpUrl().host.removePrefix("www.") }.getOrDefault("")

    /** Whether a story links to its publisher's own site, rather than to something they are writing about. */
    private fun atHome(s: Story): Boolean {
        val there = host(s.link)
        if (isPage(s.feedUrl) || there.split('.').takeLast(2) == host(s.feedUrl).split('.').takeLast(2)) return true
        val others = stories.filter { it.feedUrl == s.feedUrl && it.id != s.id }
        return others.size >= 4 && others.count { host(it.link) == there } * 2 > others.size
    }

    private suspend fun show(s: Story, found: FullText) {
        if (found.keep) withContext(disk) { archive.expand(s.id, found.html, found.image) } else passing[s.id] = found.html
        val illustrated = byId[s.id]?.takeIf { it.image == null && found.image != null }?.copy(image = found.image)
        if (illustrated != null) stories = stories.map { if (it.id == s.id) illustrated else it }
        if (article?.id == s.id) {
            article = article?.copy(html = found.html, image = article?.image ?: found.image)
            expanded = true
            needsPage = false
        }
    }

    /** Uses the text of the page the reader has in front of them. */
    fun use(s: Story, found: FullText) {
        viewModelScope.launch { show(s, found) }
    }

    /** [asked]: by the button, so say how it went. Opening a story that is only a teaser asks quietly. */
    fun expand(s: Story, asked: Boolean = true) {
        if (fetchingText == s.id) return
        expansion?.cancel()
        fetchingText = s.id
        expansion = viewModelScope.launch {
            fun refused(message: String, site: Boolean) {
                if (site) prefs.edit { putLong(door(s.link), System.currentTimeMillis() + 86_400_000L) }
                else hopeless += s.id
                if (article?.id != s.id) return
                needsPage = true
                if (asked) tell(message)
            }
            try {
                val found = withContext(Dispatchers.IO) {
                    var tries = 0
                    while (true) try { return@withContext fetchArticle(s.link, s.title) } catch (e: ReadDeclined) {
                        // Only our own spacing between requests to one site, or the next it leads to: wait it out.
                        if (e.wait == 0L || ++tries > 3) throw e
                        delay(e.wait + 50)
                    }
                    @Suppress("UNREACHABLE_CODE") null
                }
                val had = Jsoup.parse(s.html).text().length
                when {
                    found == null -> refused("Lilt can’t read this page. Open it instead.", false)
                    // A link blog's own words come first, then what they are about.
                    !atHome(s) && had > 140 -> show(s, FullText(s.html + "<hr>" + found.html, found.image, found.keep))
                    Jsoup.parse(found.html).text().length > had -> show(s, found)
                    Jsoup.parse(found.html).text().length < had * .7 -> refused("Lilt can’t read this page. Open it instead.", false)
                    // The feed already had it all.
                    else -> {
                        if (found.keep) withContext(disk) { archive.expand(s.id, s.html, found.image) } else hopeless += s.id
                        if (article?.id == s.id) {
                            expanded = true
                            if (asked) tell("That’s the whole story.")
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (e is ReadDeclined && e.wait == 0L || e is Refused) refused("This site doesn’t let apps read this story. Open the page instead.",
                    e is ReadDeclined && e.closed || e is Refused && e.code in setOf(401, 402, 403, 451))
                else if (article?.id == s.id && asked) tell("Couldn’t fetch the article. Check your connection.")
            } finally {
                if (fetchingText == s.id && expansion === coroutineContext[Job]) fetchingText = null
            }
        }
    }
}
