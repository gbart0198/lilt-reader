package dev.lilt

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction

// Writes are serialized by Shelf. Read-only coverage scans use their own cursor off the UI thread.
class Archive(context: Context) : SQLiteOpenHelper(context, "lilt.db", null, 6) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE feeds(url TEXT PRIMARY KEY, name TEXT, topic TEXT, followed INTEGER)")
        db.execSQL("""CREATE TABLE stories(
            id TEXT PRIMARY KEY, feed TEXT, title TEXT, link TEXT, summary TEXT,
            html TEXT, image TEXT, author TEXT, published INTEGER, fetched INTEGER,
            readAt INTEGER DEFAULT 0, saved INTEGER DEFAULT 0, dismissed INTEGER DEFAULT 0,
            progress REAL DEFAULT 0, expanded INTEGER DEFAULT 0, liked INTEGER DEFAULT 0,
            openedAt INTEGER DEFAULT 0, seenAt INTEGER DEFAULT 0, feedCopy TEXT,
            reactedAt INTEGER DEFAULT 0, tags TEXT, looked INTEGER DEFAULT 0, points INTEGER DEFAULT 0
        )""")
        db.execSQL("CREATE INDEX byfeed ON stories(feed, fetched DESC)")
        createScouts(db)
    }

    private fun createScouts(db: SQLiteDatabase) = db.execSQL("""CREATE TABLE scouts(url TEXT PRIMARY KEY,
        role INTEGER DEFAULT 0, checkedAt INTEGER DEFAULT 0, nextAt INTEGER DEFAULT 0, fails INTEGER DEFAULT 0,
        shown INTEGER DEFAULT 0, etag TEXT DEFAULT '', modified TEXT DEFAULT '')""")

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Preserve the feed's own links even when a reader fetches longer publisher text.
        if (oldVersion < 2) db.execSQL("ALTER TABLE stories ADD COLUMN feedCopy TEXT")
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE stories ADD COLUMN reactedAt INTEGER DEFAULT 0")
            db.execSQL("ALTER TABLE stories ADD COLUMN tags TEXT")
        }
        if (oldVersion < 4) {
            createScouts(db)
            // Stories already on disk count as looked at, so For You has something to show offline.
            db.execSQL("INSERT INTO scouts(url, checkedAt) SELECT DISTINCT feed, 1 FROM stories")
        }
        if (oldVersion < 5) db.execSQL("ALTER TABLE stories ADD COLUMN looked INTEGER DEFAULT 0")
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE stories ADD COLUMN points INTEGER DEFAULT 0")
            val votes = db.rawQuery("SELECT id, summary FROM stories WHERE feed=?", arrayOf(HACKER_NEWS)).use {
                buildMap { while (it.moveToNext()) put(it.getString(0), votes(it.getString(1).orEmpty())) }
            }
            for ((id, points) in votes) if (points > 0) db.execSQL("UPDATE stories SET points=? WHERE id=?", arrayOf<Any>(points, id))
        }
    }

    fun feeds(): List<Feed> {
        val all = catalog.associateBy { it.url }.toMutableMap()
        readableDatabase.rawQuery("SELECT * FROM feeds ORDER BY rowid", null).use {
            while (it.moveToNext()) {
                val url = it.getString(0)
                all[url] = Feed(url, it.getString(1), it.getString(2), it.getInt(3) == 1)
            }
        }
        return all.values.toList()
    }

    fun follow(feed: Feed) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO feeds VALUES(?,?,?,?)",
            arrayOf<Any>(feed.url, feed.name, feed.topic, if (feed.followed) 1 else 0))
    }

    fun scouts(): Map<String, Scout> = buildMap {
        readableDatabase.rawQuery("SELECT url,role,checkedAt,nextAt,fails,shown,etag,modified FROM scouts", null).use {
            while (it.moveToNext()) put(it.getString(0), Scout(it.getString(0), it.getInt(1), it.getLong(2), it.getLong(3),
                it.getInt(4), it.getInt(5), it.getString(6), it.getString(7)))
        }
    }

    fun scout(s: Scout) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO scouts VALUES(?,?,?,?,?,?,?,?)",
            arrayOf<Any>(s.url, s.role, s.checkedAt, s.nextAt, s.fails, s.shown, s.etag, s.modified))
    }

    /** Forgets what was fetched from these feeds before previews were told apart, except what the reader acted on. */
    fun recheck(feeds: Collection<String>) {
        writableDatabase.transaction {
            for (feed in feeds) {
                execSQL("UPDATE scouts SET etag='', modified='', nextAt=0 WHERE url=?", arrayOf(feed))
                execSQL("""DELETE FROM stories WHERE feed=? AND saved=0 AND liked=0 AND dismissed=0 AND openedAt=0 AND readAt=0
                    AND feed NOT IN (SELECT url FROM feeds WHERE followed=1)""", arrayOf(feed))
            }
        }
    }

    /** What stays in memory: followed feeds and whatever the reader acted on. For You's other stories stay on disk. */
    fun stories(): List<Story> = read("""WHERE feed IN (SELECT url FROM feeds WHERE followed=1)
        OR saved=1 OR liked=1 OR dismissed=1 OR openedAt>0 OR readAt>0
        ORDER BY CASE WHEN published > 0 THEN published ELSE fetched END DESC, rowid ASC""")

    /** The latest untouched stories of a few feeds, for one ranking. */
    fun candidates(feeds: List<String>, now: Long): List<Story> = feeds.flatMap { feed ->
        read("""WHERE feed=? AND saved=0 AND liked=0 AND dismissed=0 AND openedAt=0 AND readAt=0
            AND (tags IS NULL OR tags NOT LIKE '%$PREVIEW%') AND seenAt<${now - 3 * 86_400_000L} AND (published=0 OR published>${now - 120 * 86_400_000L})
            ORDER BY CASE WHEN published > 0 THEN published ELSE fetched END DESC LIMIT 8""", feed)
    }

    /** A few stories of each feed, touched or not, to tell its usual phrases from what one story is about. */
    fun samples(feeds: Collection<String>): List<Story> =
        feeds.flatMap { read("WHERE feed=? ORDER BY fetched DESC LIMIT 20", it) }

    private fun read(where: String, vararg args: String): List<Story> = buildList {
        readableDatabase.rawQuery("""SELECT id,feed,title,link,summary,image,author,published,
            readAt,saved,dismissed,progress,liked,openedAt,seenAt,reactedAt,tags,looked,points FROM stories $where""", args).use {
            while (it.moveToNext()) add(Story(
                id = it.getString(0), feedUrl = it.getString(1), title = it.getString(2),
                link = it.getString(3), summary = it.getString(4), image = it.getString(5),
                author = it.getString(6), published = it.getLong(7), readAt = it.getLong(8),
                saved = it.getInt(9) == 1, dismissed = it.getInt(10) == 1, progress = it.getFloat(11),
                liked = it.getInt(12) == 1, openedAt = it.getLong(13), seenAt = it.getLong(14),
                reactedAt = it.getLong(15), tags = it.getString(16).orEmpty(),
                looked = it.getInt(17) == 1,
                points = it.getInt(18)
            ))
        }
    }

    data class Content(val html: String, val expanded: Boolean, val original: String)

    fun body(id: String): Content? =
        readableDatabase.rawQuery("SELECT html, expanded, feedCopy FROM stories WHERE id=?", arrayOf(id)).use {
            if (!it.moveToFirst()) return null
            val expanded = it.getInt(1) == 1
            val html = it.getString(0)
            Content(html, expanded, if (expanded) it.getString(2).orEmpty() else html)
        }

    // Only the RSS payload (never downloaded webpages) supplies links to Social.
    // The cursor streams one body at a time; only the references survive the scan.
    fun coverage(inbox: List<Story>, checkActive: () -> Unit): List<Coverage> {
        val index = inbox.associateBy { it.id }
        if (index.isEmpty()) return emptyList()
        val found = mutableListOf<Pair<Story, List<PostRef>>>()
        readableDatabase.rawQuery("""SELECT id, CASE WHEN expanded=0 THEN html ELSE feedCopy END
            FROM stories WHERE feed IN (SELECT url FROM feeds WHERE followed=1)
            ORDER BY published DESC, fetched DESC""", null).use { cursor ->
            while (cursor.moveToNext()) {
                checkActive()
                val s = index[cursor.getString(0)] ?: continue
                val body = cursor.getString(1).orEmpty()
                val posts = findPosts(s.link, body, s.summary)
                if (posts.isNotEmpty()) found += s to posts
            }
        }
        return groupPosts(found)
    }

    /** Remembers the answer either way, so each page is asked once. */
    fun looked(id: String, image: String?) {
        writableDatabase.execSQL("UPDATE stories SET looked=1, image=COALESCE(image, ?) WHERE id=?", arrayOf(image, id))
    }

    fun expand(id: String, html: String, image: String?) {
        if (image != null) writableDatabase.execSQL("UPDATE stories SET image=? WHERE id=? AND image IS NULL", arrayOf(image, id))
        writableDatabase.execSQL("UPDATE stories SET feedCopy=html, html=?, expanded=1 WHERE id=? AND expanded=0", arrayOf(html, id))
    }

    fun flags(stories: List<Story>) {
        writableDatabase.transaction {
            compileStatement("UPDATE stories SET readAt=?, saved=?, dismissed=?, progress=?, liked=?, openedAt=?, seenAt=?, reactedAt=? WHERE id=?").use {
                for (s in stories) {
                    it.bindLong(1, s.readAt)
                    it.bindLong(2, if (s.saved) 1 else 0)
                    it.bindLong(3, if (s.dismissed) 1 else 0)
                    it.bindDouble(4, s.progress.toDouble())
                    it.bindLong(5, if (s.liked) 1 else 0)
                    it.bindLong(6, s.openedAt)
                    it.bindLong(7, s.seenAt)
                    it.bindLong(8, s.reactedAt)
                    it.bindString(9, s.id)
                    it.executeUpdateDelete()
                }
            }
        }
    }

    fun cache(url: String, stories: List<Story>, keep: Int = 80, deck: Collection<String> = emptyList()) {
        val now = System.currentTimeMillis()
        writableDatabase.transaction {
            // An index page rarely dates its stories. One listed above those we had is new.
            val known = if (!isPage(url)) emptySet() else rawQuery("SELECT id FROM stories WHERE feed=?", arrayOf(url)).use {
                buildSet { while (it.moveToNext()) add(it.getString(0)) }
            }
            val news = stories.indexOfFirst { it.id in known }
            for ((i, s) in stories.withIndex()) {
                val record = ContentValues().apply {
                    put("id", s.id)
                    put("feed", url)
                    put("title", s.title)
                    put("link", s.link)
                    put("summary", s.summary)
                    put("image", s.image)
                    put("author", s.author)
                    put("tags", s.tags)
                    put("points", s.points)
                    put("published", s.published.takeIf { it in 1..(now + 86_400_000) } ?: if (i < news) now else 0L)
                    put("fetched", now)
                    put("html", s.html)
                }
                if (insertWithOnConflict("stories", null, record, SQLiteDatabase.CONFLICT_IGNORE) == -1L) {
                    // Syndication metadata may change. Never replace local flags or full-text copies.
                    record.remove("html")
                    if (s.published == 0L) record.remove("published")
                    if (s.image == null) record.remove("image")
                    if (s.points == 0) record.remove("points")
                    update("stories", record, "id=?", arrayOf(s.id))
                    execSQL("""UPDATE stories SET html=CASE WHEN expanded=0 THEN ? ELSE html END,
                        feedCopy=CASE WHEN expanded=1 THEN ? ELSE NULL END WHERE id=?""",
                        arrayOf(s.html, s.html, s.id))
                }
            }
            // Bound the rotating feed cache, but don't forget what the reader has acted on.
            execSQL("""DELETE FROM stories WHERE feed=? AND saved=0 AND liked=0 AND openedAt=0 AND readAt=0 AND dismissed=0
                AND id NOT IN (${deck.joinToString(",") { "'$it'" }})
                AND rowid NOT IN (SELECT rowid FROM stories WHERE feed=? ORDER BY fetched DESC, published DESC LIMIT $keep)""",
                arrayOf(url, url))
        }
    }
}
