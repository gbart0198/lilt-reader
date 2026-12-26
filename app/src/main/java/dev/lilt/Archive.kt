package dev.lilt

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction

// All access is serialized by Shelf. Bodies stay on disk until the story opens.
class Archive(context: Context) : SQLiteOpenHelper(context, "lilt.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE feeds(url TEXT PRIMARY KEY, name TEXT, topic TEXT, followed INTEGER)")
        db.execSQL("""CREATE TABLE stories(
            id TEXT PRIMARY KEY, feed TEXT, title TEXT, link TEXT, summary TEXT,
            html TEXT, image TEXT, author TEXT, published INTEGER, fetched INTEGER,
            readAt INTEGER DEFAULT 0, saved INTEGER DEFAULT 0, dismissed INTEGER DEFAULT 0,
            progress REAL DEFAULT 0, expanded INTEGER DEFAULT 0, liked INTEGER DEFAULT 0,
            openedAt INTEGER DEFAULT 0, seenAt INTEGER DEFAULT 0
        )""")
        db.execSQL("CREATE INDEX byfeed ON stories(feed, fetched DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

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

    fun stories(): List<Story> = buildList {
        readableDatabase.rawQuery("""SELECT id,feed,title,link,summary,image,author,published,
            readAt,saved,dismissed,progress,liked,openedAt,seenAt FROM stories
            ORDER BY CASE WHEN published > 0 THEN published ELSE fetched END DESC, rowid ASC""", null).use {
            while (it.moveToNext()) add(Story(
                id = it.getString(0), feedUrl = it.getString(1), title = it.getString(2),
                link = it.getString(3), summary = it.getString(4), image = it.getString(5),
                author = it.getString(6), published = it.getLong(7), readAt = it.getLong(8),
                saved = it.getInt(9) == 1, dismissed = it.getInt(10) == 1, progress = it.getFloat(11),
                liked = it.getInt(12) == 1, openedAt = it.getLong(13), seenAt = it.getLong(14)
            ))
        }
    }

    fun body(id: String): Pair<String, Boolean> =
        readableDatabase.rawQuery("SELECT html, expanded FROM stories WHERE id=?", arrayOf(id)).use {
            if (it.moveToFirst()) it.getString(0) to (it.getInt(1) == 1) else "" to false
        }

    fun expand(id: String, html: String) {
        writableDatabase.execSQL("UPDATE stories SET html=?, expanded=1 WHERE id=?", arrayOf(html, id))
    }

    fun flags(stories: List<Story>) {
        writableDatabase.transaction {
            compileStatement("UPDATE stories SET readAt=?, saved=?, dismissed=?, progress=?, liked=?, openedAt=?, seenAt=? WHERE id=?").use {
                for (s in stories) {
                    it.bindLong(1, s.readAt)
                    it.bindLong(2, if (s.saved) 1 else 0)
                    it.bindLong(3, if (s.dismissed) 1 else 0)
                    it.bindDouble(4, s.progress.toDouble())
                    it.bindLong(5, if (s.liked) 1 else 0)
                    it.bindLong(6, s.openedAt)
                    it.bindLong(7, s.seenAt)
                    it.bindString(8, s.id)
                    it.executeUpdateDelete()
                }
            }
        }
    }

    fun cache(url: String, stories: List<Story>) {
        val now = System.currentTimeMillis()
        writableDatabase.transaction {
            for (s in stories) {
                val record = ContentValues().apply {
                    put("id", s.id)
                    put("feed", url)
                    put("title", s.title)
                    put("link", s.link)
                    put("summary", s.summary)
                    put("image", s.image)
                    put("author", s.author)
                    put("published", s.published.takeIf { it in 0..(now + 86_400_000) } ?: 0L)
                    put("fetched", now)
                    put("html", s.html)
                }
                if (insertWithOnConflict("stories", null, record, SQLiteDatabase.CONFLICT_IGNORE) == -1L) {
                    // Syndication metadata may change. Never replace local flags or full-text copies.
                    record.remove("html")
                    update("stories", record, "id=?", arrayOf(s.id))
                    execSQL("UPDATE stories SET html=? WHERE id=? AND expanded=0", arrayOf(s.html, s.id))
                }
            }
            // Bound the rotating feed cache, but don't forget what the reader has acted on.
            execSQL("""DELETE FROM stories WHERE feed=? AND saved=0 AND liked=0 AND openedAt=0 AND readAt=0 AND dismissed=0
                AND rowid NOT IN (SELECT rowid FROM stories WHERE feed=? ORDER BY fetched DESC, published DESC LIMIT 80)""",
                arrayOf(url, url))
        }
    }
}
