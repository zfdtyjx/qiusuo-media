package com.qiusuo.media.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.qiusuo.media.domain.MediaClassifyPolicy
import com.qiusuo.media.domain.MediaDecodePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 本地扫描：MediaStore 双路（视频 + 音频）→ 元信息解析 → 归类打标 → 入库。
 * 权限不足时返回已扫到的部分，不抛异常；0 时长/0 宽高标记 PARTIAL 但仍入库，进“异常文件”可查。
 */
object Scanner {

    val videoExt = setOf("mp4", "m4v", "mkv", "webm", "avi", "mov", "wmv", "flv", "ts", "m2ts", "mts", "mpg", "mpeg", "vob", "3gp", "rmvb", "rm", "asf", "ogv", "f4v")
    val audioExt = setOf("mp3", "flac", "wav", "ape", "aac", "m4a", "ogg", "opus", "wma", "alac", "aiff", "wv", "tta", "dsf", "mka")

    suspend fun scan(context: Context, onProgress: (String) -> Unit = {}): Int = withContext(Dispatchers.IO) {
        val db = MediaDb(context)
        val all = mutableListOf<MediaItem>()
        val alivePaths = mutableSetOf<String>()

        onProgress("正在扫描视频…")
        all += scanVideos(context, alivePaths)
        onProgress("正在扫描音乐…")
        all += scanAudio(context, alivePaths)
        onProgress("正在写入媒体库…")
        db.upsertAll(all)
        db.removeMissingLocal(alivePaths)
        all.size
    }

    private fun scanVideos(context: Context, alive: MutableSet<String>): List<MediaItem> {
        val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.ARTIST, MediaStore.Video.Media.ALBUM, MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE, MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DATA
        )
        return collect(context, uri, projection, true, alive)
    }

    private fun scanAudio(context: Context, alive: MutableSet<String>): List<MediaItem> {
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DATA
        )
        return collect(context, uri, projection, false, alive)
    }

    private fun collect(
        context: Context,
        uri: android.net.Uri,
        projection: Array<String>,
        video: Boolean,
        alive: MutableSet<String>
    ): List<MediaItem> {
        val out = mutableListOf<MediaItem>()
        val cursor = try {
            context.contentResolver.query(uri, projection, null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")
        } catch (e: Exception) {
            null
        } ?: return out

        cursor.use { c ->
            val idIdx = c.getColumnIndex(MediaStore.MediaColumns._ID)
            val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val titleIdx = c.getColumnIndex(MediaStore.MediaColumns.TITLE)
            val artistIdx = c.getColumnIndex(MediaStore.MediaColumns.ARTIST)
            val albumIdx = c.getColumnIndex(MediaStore.MediaColumns.ALBUM)
            val durIdx = c.getColumnIndex(MediaStore.MediaColumns.DURATION)
            val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val widthIdx = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
            val heightIdx = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
            val dateIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
            val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)

            while (c.moveToNext()) {
                val id = if (idIdx >= 0) c.getLong(idIdx) else continue
                val display = if (nameIdx >= 0) c.getString(nameIdx) ?: "" else ""
                val ext = display.substringAfterLast('.', "").lowercase()
                if (ext.isNotEmpty()) {
                    if (video && ext !in videoExt) continue
                    if (!video && ext !in audioExt) continue
                }
                val dataPath = if (dataIdx >= 0) c.getString(dataIdx) ?: "" else ""
                if (dataPath.isNotEmpty() && !File(dataPath).exists()) continue
                val contentUri = ContentUris.withAppendedId(uri, id).toString()
                alive.add(contentUri)

                val rawTitle = if (titleIdx >= 0) c.getString(titleIdx) ?: "" else ""
                val title = if (rawTitle.isBlank() || rawTitle == "null") MediaClassifyPolicy.guessTitle(display) else rawTitle
                val artist = if (artistIdx >= 0) (c.getString(artistIdx) ?: "").let { if (it == "<unknown>" || it == "null") "" else it } else ""
                val album = if (albumIdx >= 0) (c.getString(albumIdx) ?: "").let { if (it == "null") "" else it } else ""
                val duration = if (durIdx >= 0) c.getLong(durIdx) else 0L
                val size = if (sizeIdx >= 0) c.getLong(sizeIdx) else 0L
                val width = if (widthIdx >= 0) c.getInt(widthIdx) else 0
                val height = if (heightIdx >= 0) c.getInt(heightIdx) else 0
                val addedSec = if (dateIdx >= 0) c.getLong(dateIdx) else 0L
                val folder = if (dataPath.isNotEmpty()) (File(dataPath).parentFile?.name ?: "") else ""

                val kind = if (video) MediaClassifyPolicy.KIND_VIDEO else MediaClassifyPolicy.KIND_AUDIO
                val container = MediaDecodePolicy.containerOf(display).name.lowercase()
                val subtitle = if (dataPath.isNotEmpty()) findSubtitle(dataPath) else ""
                val engine = MediaDecodePolicy.route(
                    MediaDecodePolicy.containerOf(display), "", "", false
                )

                out.add(
                    MediaItem(
                        kind = kind,
                        sourceType = 1,
                        title = title,
                        artist = artist,
                        album = album,
                        path = contentUri,
                        folder = folder,
                        size = size,
                        durationMs = duration,
                        width = width,
                        height = height,
                        container = container,
                        qualityTag = if (video) MediaClassifyPolicy.qualityTag(width, height) else "",
                        durationBucket = MediaClassifyPolicy.durationBucket(duration, kind),
                        lossless = !video && MediaClassifyPolicy.isLossless(ext),
                        engine = engine,
                        subtitlePath = subtitle,
                        parseStatus = if (duration <= 0) "PARTIAL" else "OK",
                        searchBlob = MediaClassifyPolicy.searchBlob(title, artist, album, folder, display)
                    )
                )
            }
        }
        return out
    }

    /** 同目录同名外挂字幕，优先 .srt → .ass → .vtt。 */
    private fun findSubtitle(videoPath: String): String {
        val f = File(videoPath)
        val dir = f.parentFile ?: return ""
        val base = f.nameWithoutExtension
        val exts = listOf("srt", "ass", "ssa", "vtt", "lrc", "smi", "sub")
        // 完全同名
        for (e in exts) {
            val c = File(dir, "$base.$e")
            if (c.exists()) return c.absolutePath
        }
        // 带语言后缀 xxx.zh.srt
        val candidates = dir.listFiles()?.filter { it.isFile && it.name.startsWith("$base.") } ?: return ""
        return candidates.firstOrNull { file ->
            val e = file.extension.lowercase()
            e in exts
        }?.absolutePath ?: ""
    }
}
