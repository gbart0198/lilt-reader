# Lilt

A native RSS and Atom reader for Android 8.0 and up. Kotlin, Jetpack Compose and a local SQLite archive. No account, recommendation server, ads or analytics.

[**Download the signed Android APK**](https://github.com/gbart0198/lilt-reader/releases/latest/download/Lilt.apk) · [Release notes and checksums](https://github.com/gbart0198/lilt-reader/releases)

<img src="docs/welcome.png" alt="Lilt topic selection, with an illustrated sunset over a lake" width="300">

## Reading in Lilt

- **Inbox** starts with one publication for each interest you choose. Pull down to refresh, search by story or publisher, or switch to Unread. Tap *All feeds* to choose which feeds it shows: leave one out, or pick a few. Those left out stay followed and unread. Long-press a story for actions. The check marks mean read; a dot means unread.
- **Feeds** lets you follow any of about 560 catalog sources or add any blog, news site or public HTTPS RSS/Atom URL, to your inbox or only to For You. Tap a source, or use the switch above the list, to choose what For You may draw on. Paste a website and Lilt looks for its feed. If it has none, link the page that lists its articles and Lilt reads that list instead, such as an engineering blog. For a Substack, its name or any link to it will do, and the *Substack* chip lists the more than 100 newsletters built in. Free posts arrive whole. Posts for paying subscribers are marked *Preview* and stay out of For You; if you subscribe, sign in through *View as published*. Tap a followed publication to read its stories.
- **Reader** marks a story read on open. Adjust type size, spacing, typeface and paper from the type button. The app remembers your place and caches feed text, including any longer version successfully fetched. Tap a photograph to open it and pinch to zoom. Captions, tables, code, formulas and inline SVG charts are kept. Charts from services such as Datawrapper and Flourish load in place when you tap them. Anything a page draws with its own script is named and opens on the page as published, inside the app.
- **Saved** separates bookmarks, likes and history. Bookmarking keeps a story for later. A heart tells Discover what you want to see more of. Marking unread doesn't erase your history.
- **Discover → For you** is a vertical deck of stories from publications outside your subscriptions. Swipe up, follow the source, tap to read, or tap the crossed-out eye, **Not interested**, for fewer stories on that subject. Tap *For you* to see how ranking works.
- **Discover → Social** finds X and Reddit links in the feeds you follow, including links in the article snippets supplied over RSS. It groups mentions by post ID and puts the posts covered by the most feeds first. Read the feed’s coverage, see all the related stories or open the original post externally. This is **not** a global trends list: it works offline from the current feed archive, doesn’t contact either platform to find posts, and won’t resolve opaque short links. Direct X and Reddit sites and feeds are external only.
- **Hacker News** posts far more than most feeds, so your inbox gets only its stories with 300 points or more, about 15 a day. They keep the time they were posted, so one that took a while to get there appears further down.
- **Hacker News** stories with a thread link have a *Read HN discussion* button. Opening the story already asks [HN Search](https://hn.algolia.com/api) for a snapshot of the conversation (up to 120 replies displayed) and Hacker News for its order, so the top comments are usually there when you tap. These stories show the picture of the page they link to. Lilt asks each page once, while its row is on screen, one at a time per site, follows robots.txt, and leaves a site that refuses alone for a day. Threads stay in memory for the session. Tap a comment or its heading to fold it and its replies. The visible lines fold in place over 450 ms: if you’re halfway down a comment, its heading slides in without scrolling back to the first line. Long-press the text to select it. The count includes the folded comment itself. Tap again to unfold; nested folds are preserved while you read that story. The ↗ button opens the individual comment on HN.

## Themes

The palette in the Inbox opens six themes, each in light and dark, following the phone or fixed. Besides Lilt's own, five draw on the design principles of others: **Primary** (Google), **Clay** (Claude), **Plain** (OpenAI), **Signal** (Anomaly) and **Orbit** (Linear). A theme sets colors, letters, corners and the [drawn art](app/src/main/java/dev/lilt/Theme.kt) that stands in for missing photographs. Lilt isn't affiliated with any of them, and uses no logos or proprietary typefaces.

## How recommendations work

[Discovery.kt](app/src/main/java/dev/lilt/Discovery.kt) ranks recent entries from a built-in [catalog](app/src/main/java/dev/lilt/Catalog.kt) of about 560 sources and any you add. This is not a web search or a model trained on other readers.

A like contributes **6** units of interest, a bookmark **2** and an open **1**. Only the strongest signal on a story counts. Bulk marking changes unread state, not interests. Subscriptions contribute topic preferences. Custom feeds also lend words from recent headlines. Topic, publisher and keyword evidence has diminishing returns, so liking something is deliberately stronger than opening it, not a guarantee of six times as many recommendations. Ranking includes freshness, novelty, duplicate suppression, and a penalty for recently seen cards. It mixes sources rather than showing one publisher in a run.

It never loads them all. Each visit, [Scout.kt](app/src/main/java/dev/lilt/Scout.kt) picks up to 24 feeds that are due: about two thirds where your interest is, the rest rotating through the other topics so new interests can turn up. Nearing the end of the deck fetches another batch. No more than eight Substack newsletters are asked in a batch, and all of them wait an hour if Substack says to slow down. A feed is asked again after 2 to 48 hours depending on how often it publishes, with a conditional request that costs almost nothing when it has nothing new. Feeds that are shown often without you opening anything, or that cover subjects you turned down, rest for up to a month. For You keeps the latest 12 stories of a feed on disk and reads only a shortlist of feeds into memory to rank them.

**Not interested** is about the kind of story, never the feed. [Subjects.kt](app/src/main/java/dev/lilt/Subjects.kt) works out what a story covers (politics, space, food and about thirty more) from its headline, summary, the publisher’s own categories and the section in its address. Turning down a political story makes political stories rarer from every source, more so with each press. It doesn’t count against the publisher or its topic, so its other stories stay where they were. If a story covers two subjects and you usually enjoy one, the other takes most of the blame. Reactions are weighed in order: liking, saving or opening stories on that subject afterwards brings it back. A message names the subject it learned and offers *Undo*. The word lists are English; elsewhere, or when no subject stands out, Lilt goes by the words the stories share.

## Privacy and limits

Subscriptions, preferences and reading activity live on the device. There is no sync service. Opening the app refreshes followed feeds; visiting Discover requests a few other catalog feeds. Publishers and image hosts receive ordinary HTTPS requests, including your IP address. Fetching full text requests the linked page. External links open in your browser. Only use feed addresses you trust.

A site without a feed is read from its own list of articles, at most every couple of hours, and only if its robots.txt allows it. The article itself is requested when you open it. Lilt runs a page's scripts only when you tap an interactive chart or choose *View as published*.

Lilt accepts public HTTPS feeds on the standard port. A publisher may provide only a summary. Full-text requests happen only when you open a story or ask for its text. A story whose feed has only a teaser fetches its page when you open it, one request like a browser’s. If a publisher asks not to have copies kept, the text is shown but not stored. If a site refuses apps, *Open the full story* shows its page inside Lilt, and *Read it in Lilt* turns the page you’re looking at into plain reading. That leaves out anything the page hides from you, and stops at a paywall. They use the publisher’s visible HTML, and do not run JavaScript, log in or bypass subscriptions. Lilt checks redirects, spaces requests per site, honors Retry-After and pauses after refusals or bot challenges. Blocked pages, scripts, and some publishers (including ScienceAlert) may need *Open original*. No client can guarantee every site will accept a request. Images may be unavailable offline. The rotating cache keeps recent feed entries plus stories you interacted with; uninstalling or clearing app data removes local history.

## Build

Use JDK 21, Android SDK Platform 37.2 and Build Tools 36.0.0. Point `ANDROID_HOME` at your SDK. The Gradle wrapper is included. On Windows use `gradlew.bat`.

```sh
./gradlew test lintRelease assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`./gradlew assembleRelease` builds a minified unsigned APK. Sign your own builds with your own Android signing key. The published app ID is `io.github.gbart0198.lilt`; Android only permits in-place updates from the same signer. No signing material is part of this repository.

Tests cover feed parsing and discovery, index pages and robots.txt, choosing which feeds to ask, HTML cleanup and article extraction, URL handling, and ranking (including likes versus opens, bulk marking, custom subscriptions, and subjects you turned down).

## Credits

Original Lilt illustrations and launcher mark. The app uses Newsreader, DM Sans, Google Sans Flex, Inter, Geist, JetBrains Mono, Hanken Grotesk, Source Serif 4 (reduced and renamed), Lucide, jsoup, Coil, OkHttp and AndroidX, among other dependencies. See the [third-party notices](app/src/main/assets/licenses/Notices.txt) and [license texts](app/src/main/assets/licenses/). Articles and photographs belong to their respective publishers.
