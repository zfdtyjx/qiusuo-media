package com.qiusuo.media.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** 媒体库（SQLiteOpenHelper，避免额外注解处理器依赖；表结构与设计方案第 11 节一致的精简版）。 */
class MediaDb(context: Context) : SQLiteOpenHelper(context, "qiusuo_media.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE media(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              kind INTEGER NOT NULL,
              sourceType INTEGER NOT NULL DEFAULT 1,
              title TEXT NOT NULL,
              artist TEXT,
              album TEXT,
              path TEXT NOT NULL UNIQUE,
              folder TEXT,
              size INTEGER DEFAULT 0,
              durationMs INTEGER DEFAULT 0,
              width INTEGER DEFAULT 0,
              height INTEGER DEFAULT 0,
              container TEXT,
              qualityTag TEXT,
              durationBucket TEXT,
              lossless INTEGER DEFAULT 0,
              engine TEXT,
              coverPath TEXT,
              subtitlePath TEXT,
              favorite INTEGER DEFAULT 0,
              lastPlayed INTEGER DEFAULT 0,
              playCount INTEGER DEFAULT 0,
              lastPositionMs INTEGER DEFAULT 0,
              parseStatus TEXT DEFAULT 'OK',
              searchBlob TEXT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_media_kind ON media(kind)")
        db.execSQL("CREATE INDEX idx_media_folder ON media(folder)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { }

    fun upsertAll(items: List<MediaItem>): Int {
        if (items.isEmpty()) return 0
        val db = writableDatabase
        var changed = 0
        db.beginTransaction()
        try {
            items.forEach { m ->
                val cv = ContentValues().apply {
                    put("kind", m.kind)
                    put("sourceType", m.sourceType)
                    put("title", m.title)
                    put("artist", m.artist)
                    put("album", m.album)
                    put("path", m.path)
                    put("folder", m.folder)
                    put("size", m.size)
                    put("durationMs", m.durationMs)
                    put("width", m.width)
                    put("height", m.height)
                    put("container", m.container)
                    put("qualityTag", m.qualityTag)
                    put("durationBucket", m.durationBucket)
                    put("lossless", if (m.lossless) 1 else 0)
                    put("engine", m.engine)
                    put("coverPath", m.coverPath)
                    put("subtitlePath", m.subtitlePath)
                    put("parseStatus", m.parseStatus)
                    put("searchBlob", m.searchBlob)
                }
                val existing = db.rawQuery("SELECT id FROM media WHERE path=?", arrayOf(m.path))
                val exists = existing.moveToFirst()
                existing.close()
                if (exists) {
                    db.update("media", cv, "path=?", arrayOf(m.path))
                } else {
                    db.insert("media", null, cv)
                }
                changed++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return changed
    }

    fun all(): List<MediaItem> = queryWhere(null, null)

    fun byKind(kind: Int): List<MediaItem> = queryWhere("kind=?", arrayOf(kind.toString()))

    fun favorites(): List<MediaItem> = queryWhere("favorite=1", null)

    fun recents(limit: Int = 30): List<MediaItem> =
        queryWhere("lastPlayed>0", null, "lastPlayed DESC", limit.toString())

    fun byId(id: Long): MediaItem? = queryWhere("id=?", arrayOf(id.toString())).firstOrNull()

    fun setFavorite(id: Long, fav: Boolean) {
        writableDatabase.execSQL(
            "UPDATE media SET favorite=? WHERE id=?",
            arrayOf(if (fav) 1 else 0, id)
        )
    }

    /** 一条开始播放：播放次数 +1，记最近播放时间，进度从 0 重新记。 */
    fun markPlayed(id: Long) {
        writableDatabase.execSQL(
            "UPDATE media SET lastPlayed=?, playCount=playCount+1, lastPositionMs=0 WHERE id=?",
            arrayOf(System.currentTimeMillis(), id)
        )
    }

    /** 记住当前播放进度（不增加播放次数）。 */
    fun updatePosition(id: Long, position: Long) {
        writableDatabase.execSQL(
            "UPDATE media SET lastPositionMs=?, lastPlayed=? WHERE id=?",
            arrayOf(position, System.currentTimeMillis(), id)
        )
    }

    fun savePosition(id: Long, position: Long) {
        writableDatabase.execSQL(
            "UPDATE media SET lastPositionMs=?, lastPlayed=?, playCount=playCount+1 WHERE id=?",
            arrayOf(position, System.currentTimeMillis(), id)
        )
    }

    fun remove(id: Long) {
        writableDatabase.execSQL("DELETE FROM media WHERE id=?", arrayOf(id))
    }

    /** 在线记录重新解析出新的直链后更新路径（path 有 UNIQUE 约束，冲突时放弃更新，不崩）。 */
    fun updatePath(id: Long, path: String) {
        runCatching { writableDatabase.execSQL("UPDATE media SET path=? WHERE id=?", arrayOf(path, id)) }
    }

    fun removeMissingLocal(existingPaths: Set<String>) {
        val db = writableDatabase
        val c = db.rawQuery("SELECT id, path FROM media WHERE sourceType=1", null)
        val ids = mutableListOf<Long>()
        while (c.moveToNext()) {
            if (!existingPaths.contains(c.getString(1))) ids.add(c.getLong(0))
        }
        c.close()
        ids.forEach { db.execSQL("DELETE FROM media WHERE id=?", arrayOf(it)) }
    }

    fun count(kind: Int): Int {
        val c = readableDatabase.rawQuery("SELECT COUNT(*) FROM media WHERE kind=?", arrayOf(kind.toString()))
        val n = if (c.moveToFirst()) c.getInt(0) else 0
        c.close()
        return n
    }

    private fun queryWhere(
        where: String?,
        args: Array<String>?,
        orderBy: String = "title COLLATE NOCASE ASC",
        limit: String? = null
    ): List<MediaItem> {
        val sql = buildString {
            append("SELECT id,kind,sourceType,title,artist,album,path,folder,size,durationMs,width,height,")
            append("container,qualityTag,durationBucket,lossless,engine,coverPath,subtitlePath,favorite,")
            append("lastPlayed,playCount,lastPositionMs,parseStatus,searchBlob FROM media")
            if (where != null) append(" WHERE ").append(where)
            append(" ORDER BY ").append(orderBy)
            if (limit != null) append(" LIMIT ").append(limit)
        }
        val list = mutableListOf<MediaItem>()
        val c = readableDatabase.rawQuery(sql, args)
        while (c.moveToNext()) {
            list.add(
                MediaItem(
                    id = c.getLong(0),
                    kind = c.getInt(1),
                    sourceType = c.getInt(2),
                    title = c.getString(3) ?: "",
                    artist = c.getString(4) ?: "",
                    album = c.getString(5) ?: "",
                    path = c.getString(6) ?: "",
                    folder = c.getString(7) ?: "",
                    size = c.getLong(8),
                    durationMs = c.getLong(9),
                    width = c.getInt(10),
                    height = c.getInt(11),
                    container = c.getString(12) ?: "",
                    qualityTag = c.getString(13) ?: "",
                    durationBucket = c.getString(14) ?: "",
                    lossless = c.getInt(15) == 1,
                    engine = c.getString(16) ?: "EXO",
                    coverPath = c.getString(17) ?: "",
                    subtitlePath = c.getString(18) ?: "",
                    favorite = c.getInt(19) == 1,
                    lastPlayed = c.getLong(20),
                    playCount = c.getInt(21),
                    lastPositionMs = c.getLong(22),
                    parseStatus = c.getString(23) ?: "OK",
                    searchBlob = c.getString(24) ?: ""
                )
            )
        }
        c.close()
        return list
    }
}
