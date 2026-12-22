package com.qiusuo.media

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.qiusuo.media.data.Category
import com.qiusuo.media.data.MediaDb
import com.qiusuo.media.data.MediaItem
import com.qiusuo.media.data.OnlineTrack
import com.qiusuo.media.data.PlayMode
import com.qiusuo.media.data.Scanner
import com.qiusuo.media.data.SortBy
import com.qiusuo.media.domain.HttpResumable
import com.qiusuo.media.domain.MediaClassifyPolicy
import com.qiusuo.media.domain.MediaDecodePolicy
import com.qiusuo.media.domain.UpdateGuard
import com.qiusuo.media.domain.UpdatePolicy
import com.qiusuo.media.domain.UpdateProgressPolicy
import com.qiusuo.media.online.ArchiveOrg
import com.qiusuo.media.playback.PlaybackService
import com.qiusuo.media.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 更新/缓存进度面板状态。 */
data class ProgressUi(
    val title: String,
    val line: String = "正在连接…",
    val permille: Int = 0,
    val done: Boolean = false,
    val error: String = ""
) {
    val percentText: String get() = UpdateProgressPolicy.percent(permille)
}

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val db = MediaDb(app)
    private val updateGuard = UpdateGuard()

    // ---------- 媒体库状态 ----------
    var items by mutableStateOf<List<MediaItem>>(emptyList())
    var kindTab by mutableStateOf(2)                       // 2 视频 1 音乐
    var catDim by mutableStateOf("all")
    var catValue by mutableStateOf("")
    var sortBy by mutableStateOf(SortBy.ADDED)
    var searchQuery by mutableStateOf("")
    var scanning by mutableStateOf(false)
    var scanMsg by mutableStateOf("")
    var toast by mutableStateOf("")

    // ---------- 播放状态 ----------
    var controller by mutableStateOf<MediaController?>(null)
    var playingId by mutableStateOf(-1L)
    var playingTitle by mutableStateOf("")
    var playingKind by mutableStateOf(0)
    var isPlaying by mutableStateOf(false)
    var position by mutableStateOf(0L)
    var duration by mutableStateOf(0L)
    var playMode by mutableStateOf(PlayMode.of(Prefs.defaultPlayMode))
    var queueItems by mutableStateOf<List<MediaItem>>(emptyList())
    var showVideo by mutableStateOf(false)
    var speed by mutableStateOf(1.0f)

    // ---------- 在线状态 ----------
    var onlineQuery by mutableStateOf("")
    var onlineVideo by mutableStateOf(true)
    var onlineResults by mutableStateOf<List<OnlineTrack>>(emptyList())
    var onlineLoading by mutableStateOf(false)
    var onlineError by mutableStateOf("")

    // ---------- 更新/缓存面板 ----------
    var progress by mutableStateOf<ProgressUi?>(null)
    var newVersion by mutableStateOf<Updater.UpdateInfo?>(null)
    var cacheBusy by mutableStateOf(false)

    private val future: ListenableFuture<MediaController>

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            isPlaying = player.isPlaying
            duration = if (player.duration > 0) player.duration else 0L
            val md = player.currentMediaItem
            playingId = md?.mediaId?.toLongOrNull() ?: -1L
        }
    }

    init {
        refresh()
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull()
            controller = c
            c?.addListener(listener)
            applyPlayMode(playMode)
        }, ContextCompat.getMainExecutor(app))
        startTicker()
        if (Prefs.autoCheckUpdate) viewModelScope.launch { checkUpdate(manual = false) }
    }

    // ---------- 媒体库 ----------

    fun refresh() {
        viewModelScope.launch {
            items = withContext(Dispatchers.IO) { db.all() }
        }
    }

    fun scan() {
        if (scanning) return
        scanning = true
        viewModelScope.launch {
            try {
                val n = Scanner.scan(getApplication()) { msg -> scanMsg = msg }
                scanMsg = ""
                toast = "扫描完成，共 $n 个媒体文件"
                refresh()
            } catch (e: Exception) {
                toast = "扫描失败：${e.message}"
            } finally {
                scanning = false
            }
        }
    }

    fun notify(msg: String) { toast = msg }
    fun clearToast() { toast = "" }
    fun clearNewVersion() { newVersion = null }

    fun kindItems(): List<MediaItem> = items.filter { it.kind == kindTab }

    fun libraryList(): List<MediaItem> {
        var list = items.filter { it.kind == kindTab }
        if (catDim != "all" && catValue.isNotEmpty()) {
            list = when (catDim) {
                "folder" -> list.filter { it.folder == catValue }
                "duration" -> list.filter { it.durationBucket == catValue }
                "quality" -> list.filter { it.qualityTag == catValue }
                "format" -> list.filter { it.container.equals(catValue, true) }
                "source" -> list.filter { sourceLabel(it) == catValue }
                else -> list
            }
        }
        if (searchQuery.isNotBlank()) {
            list = list.filter { MediaClassifyPolicy.matchesAll(it.searchBlob, searchQuery) }
        }
        list = when (sortBy) {
            SortBy.NAME -> list.sortedBy { it.title.lowercase() }
            SortBy.DURATION -> list.sortedByDescending { it.durationMs }
            SortBy.SIZE -> list.sortedByDescending { it.size }
            SortBy.ADDED -> list.sortedByDescending { it.id }
            SortBy.PLAYED -> list.sortedByDescending { it.lastPlayed }
        }
        return list
    }

    fun categories(): List<Category> {
        val base = items.filter { it.kind == kindTab }
        val out = mutableListOf(Category("all", ""))
        base.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted().forEach { out.add(Category("folder", it)) }
        base.map { it.durationBucket }.filter { it.isNotBlank() }.distinct().forEach { out.add(Category("duration", it)) }
        if (kindTab == 2) {
            base.map { it.qualityTag }.filter { it.isNotBlank() }.distinct().forEach { out.add(Category("quality", it)) }
        }
        base.map { it.container }.filter { it.isNotBlank() }.distinct().sorted().forEach { out.add(Category("format", it)) }
        return out
    }

    fun sourceLabel(m: MediaItem): String = when (m.sourceType) {
        1 -> "本地文件"
        2 -> "离线缓存"
        else -> "在线开源"
    }

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            db.setFavorite(item.id, !item.favorite)
            items = db.all()
        }
    }

    fun favorites(kind: Int): List<MediaItem> = items.filter { it.favorite && it.kind == kind }
    fun recents(kind: Int): List<MediaItem> = items.filter { it.lastPlayed > 0 && it.kind == kind }.sortedByDescending { it.lastPlayed }
    fun count(kind: Int): Int = items.count { it.kind == kind }
    fun abnormal(): List<MediaItem> = items.filter { it.parseStatus != "OK" }

    // ---------- 播放 ----------

    private fun toMedia3(m: MediaItem): androidx.media3.common.MediaItem {
        val builder = androidx.media3.common.MediaItem.Builder()
            .setMediaId(m.id.toString())
            .setUri(Uri.parse(m.path))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(m.title)
                    .setArtist(if (m.artist.isBlank()) sourceLabel(m) else m.artist)
                    .setAlbumTitle(m.album)
                    .build()
            )
        if (m.subtitlePath.isNotBlank()) {
            val f = File(m.subtitlePath)
            if (f.exists()) {
                val mime = when (f.extension.lowercase()) {
                    "srt" -> MimeTypes.APPLICATION_SUBRIP
                    "ass", "ssa" -> MimeTypes.TEXT_SSA
                    "vtt" -> MimeTypes.TEXT_VTT
                    else -> MimeTypes.APPLICATION_SUBRIP
                }
                val sub = androidx.media3.common.MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f))
                    .setMimeType(mime)
                    .setLanguage("zh")
                    .setLabel("外挂字幕")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
                builder.setSubtitleConfigurations(listOf(sub))
            }
        }
        return builder.build()
    }

    fun playFrom(list: List<MediaItem>, index: Int) {
        val c = controller ?: run { toast = "播放器还没连上，稍后再试"; return }
        if (list.isEmpty()) return
        val safeIndex = index.coerceIn(0, list.size - 1)
        queueItems = list
        val mediaItems = list.map { toMedia3(it) }
        c.setMediaItems(mediaItems, safeIndex, 0L)
        applyPlayMode(playMode)
        c.prepare()
        c.play()
        playingTitle = list[safeIndex].title
        playingKind = list[safeIndex].kind
    }

    fun playSingle(item: MediaItem) {
        playFrom(listOf(item), 0)
        if (item.kind == 2) showVideo = true
    }

    fun playQueueFromCurrent() {
        val list = libraryList()
        if (list.isEmpty()) { toast = "当前分类没有内容"; return }
        playFrom(list, 0)
        if (list[0].kind == 2) showVideo = true
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.seekToPreviousMediaItem() }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }

    fun usePlayMode(mode: PlayMode) {
        playMode = mode
        Prefs.defaultPlayMode = mode.name
        applyPlayMode(mode)
    }

    private fun applyPlayMode(mode: PlayMode) {
        val c = controller ?: return
        when (mode) {
            PlayMode.ORDER -> { c.repeatMode = Player.REPEAT_MODE_OFF; c.shuffleModeEnabled = false }
            PlayMode.LOOP_ALL -> { c.repeatMode = Player.REPEAT_MODE_ALL; c.shuffleModeEnabled = false }
            PlayMode.LOOP_ONE -> { c.repeatMode = Player.REPEAT_MODE_ONE; c.shuffleModeEnabled = false }
            PlayMode.SHUFFLE -> { c.repeatMode = Player.REPEAT_MODE_ALL; c.shuffleModeEnabled = true }
        }
    }

    fun useSpeed(v: Float) {
        speed = v
        controller?.setPlaybackSpeed(v)
    }

    fun currentItem(): MediaItem? = items.firstOrNull { it.id == playingId }

    fun closeVideo() { showVideo = false; }

    private fun startTicker() {
        viewModelScope.launch {
            var lastSkipItem = -1L
            while (true) {
                delay(400)
                val c = controller ?: continue
                position = if (c.currentPosition > 0) c.currentPosition else 0L
                duration = if (c.duration > 0) c.duration else 0L
                val md = c.currentMediaItem
                val id = md?.mediaId?.toLongOrNull() ?: -1L
                if (id != playingId && id > 0) {
                    playingId = id
                    val it0 = items.firstOrNull { it.id == id }
                    if (it0 != null) {
                        playingTitle = it0.title
                        playingKind = it0.kind
                    }
                    lastSkipItem = -1L
                }
                // 片头片尾跳过（只对视频、只在播放中）
                if (Prefs.skipEnabled && c.isPlaying && playingKind == 2 && duration > 0) {
                    val intro = Prefs.introSkipSec * 1000L
                    val outro = Prefs.outroSkipSec * 1000L
                    if (intro > 0 && position < intro && lastSkipItem != id && c.currentPosition < intro) {
                        c.seekTo(intro)
                        lastSkipItem = id
                    } else if (outro > 0 && duration - position <= outro && duration > intro + outro) {
                        c.seekToNextMediaItem()
                    }
                }
            }
        }
    }

    // ---------- 在线开源 ----------

    fun onlineSearch(query: String) {
        onlineQuery = query
        onlineLoading = true
        onlineError = ""
        viewModelScope.launch {
            try {
                val r = ArchiveOrg.search(query, onlineVideo)
                onlineResults = r
                if (r.isEmpty()) onlineError = "没有找到符合 CC/公共领域许可的条目"
            } catch (e: Exception) {
                onlineError = "搜索失败：${e.message}"
                onlineResults = emptyList()
            } finally {
                onlineLoading = false
            }
        }
    }

    fun switchOnlineType(video: Boolean) {
        onlineVideo = video
        if (onlineQuery.isNotBlank()) onlineSearch(onlineQuery)
    }

    /** 在线播放：先解析直链，解析成功立刻入队播放。 */
    fun playOnline(track: OnlineTrack) {
        viewModelScope.launch {
            toast = "正在解析：${track.title}"
            val resolved = ArchiveOrg.resolve(track)
            if (resolved == null || resolved.streamUrl.isBlank()) {
                toast = "解析失败：该条目没有可流播文件"
                return@launch
            }
            val m = MediaItem(
                kind = if (resolved.video) 2 else 1,
                sourceType = 3,
                title = resolved.title,
                artist = resolved.creator,
                album = resolved.license,
                path = resolved.streamUrl,
                container = resolved.ext,
                durationBucket = MediaClassifyPolicy.durationBucket(0, if (resolved.video) 2 else 1),
                engine = MediaDecodePolicy.ENGINE_EXO,
                searchBlob = MediaClassifyPolicy.searchBlob(resolved.title, resolved.creator)
            )
            val saved = withContext(Dispatchers.IO) {
                db.upsertAll(listOf(m))
                db.all().firstOrNull { it.path == m.path }
            }
            if (saved != null) {
                refresh()
                playFrom(listOf(saved), 0)
                if (saved.kind == 2) showVideo = true
            }
            toast = ""
        }
    }

    /** 缓存到本地：断点续传 → 大小校验 → 入库（sourceType=2），离线可检索播放。 */
    fun cacheOnline(track: OnlineTrack) {
        if (cacheBusy) { toast = "已有缓存在进行中"; return }
        cacheBusy = true
        progress = ProgressUi(title = "缓存：${track.title}", line = "正在解析直链…")
        viewModelScope.launch {
            try {
                val resolved = ArchiveOrg.resolve(track) ?: throw java.io.IOException("解析直链失败")
                val app = getApplication<Application>()
                val dir = File(app.filesDir, "cache_media").apply { mkdirs() }
                val fileName = safeName(resolved.title) + "." + resolved.ext
                val target = File(dir, fileName)
                if (target.exists() && target.length() > MIN_CACHED_BYTES) {
                    toast = "已缓存过该条目"
                    progress = null
                    cacheBusy = false
                    return@launch
                }
                val part = File(dir, "$fileName.part")
                val started = System.currentTimeMillis()
                var lastEmit = 0L
                HttpResumable.fetch(resolved.streamUrl, part, 0, "QiusuoMedia/1.0", object : HttpResumable.Cb {
                    override fun cancelled(): Boolean = false
                    override fun progress(got: Long, total: Long, resumedFrom: Long) {
                        val now = System.currentTimeMillis()
                        if (!UpdateProgressPolicy.shouldEmit(lastEmit, now, got, total)) return
                        lastEmit = now
                        progress = progress?.copy(
                            permille = UpdateProgressPolicy.permille(got, total),
                            line = UpdateProgressPolicy.stageLine(
                                "正在缓存", got, total,
                                UpdateProgressPolicy.speed(got - resumedFrom, now - started)
                            )
                        )
                    }
                })
                if (target.exists()) target.delete()
                part.renameTo(target)
                val m = MediaItem(
                    kind = if (resolved.video) 2 else 1,
                    sourceType = 2,
                    title = resolved.title,
                    artist = resolved.creator,
                    album = resolved.license,
                    path = target.absolutePath,
                    size = target.length(),
                    container = resolved.ext,
                    durationBucket = MediaClassifyPolicy.durationBucket(0, if (resolved.video) 2 else 1),
                    engine = MediaDecodePolicy.route(MediaDecodePolicy.containerOf(target.name), "", "", false),
                    searchBlob = MediaClassifyPolicy.searchBlob(resolved.title, resolved.creator, "离线缓存")
                )
                withContext(Dispatchers.IO) { db.upsertAll(listOf(m)) }
                refresh()
                progress = progress?.copy(permille = 1000, done = true, line = "已缓存：" + UpdateProgressPolicy.humanSize(target.length()))
                delay(UpdateProgressPolicy.MIN_COMPLETION_HOLD_MS)
                progress = null
                toast = "缓存完成，可在本地库“离线缓存”里找到"
            } catch (e: Exception) {
                progress = progress?.copy(error = "缓存失败：${e.message}")
                delay(1500)
                progress = null
                toast = "缓存失败：${e.message}"
            } finally {
                cacheBusy = false
            }
        }
    }

    // ---------- 更新 ----------

    fun checkUpdate(manual: Boolean) {
        if (!updateGuard.tryEnter(UpdateGuard.CHECKING)) {
            if (manual) toast = updateGuard.busyLabel()
            return
        }
        viewModelScope.launch {
            try {
                val info = Updater.checkLatest()
                if (info == null) {
                    if (manual) toast = "检查更新失败：拿不到版本清单（网络或仓库不可达）"
                    return@launch
                }
                val current = BuildConfig.VERSION_CODE
                if (info.versionCode > current) {
                    newVersion = info
                } else {
                    if (manual) toast = "已是最新版本 ${BuildConfig.VERSION_NAME}"
                }
                // 资源热更新（源配置/分类/默认参数）
                val webVer = Updater.syncWebConfig(getApplication())
                if (webVer != null && webVer > Prefs.webContentVersion) {
                    Prefs.webContentVersion = webVer
                }
            } catch (e: Exception) {
                if (manual) toast = "检查更新失败：${e.message}"
            } finally {
                updateGuard.exit(UpdateGuard.CHECKING)
            }
        }
    }

    fun downloadUpdate() {
        val info = newVersion ?: return
        if (!updateGuard.tryEnter(UpdateGuard.DOWNLOADING)) {
            toast = updateGuard.busyLabel()
            return
        }
        progress = ProgressUi(title = "下载新版本 ${info.version}", line = "正在连接…")
        viewModelScope.launch {
            try {
                val apk = Updater.download(getApplication(), info) { p, line ->
                    progress = progress?.copy(permille = p, line = line)
                }
                progress = progress?.copy(permille = 1000, done = true, line = "校验通过，准备安装")
                delay(UpdateProgressPolicy.MIN_COMPLETION_HOLD_MS)
                progress = null
                Updater.install(getApplication(), apk)
            } catch (e: Exception) {
                progress = progress?.copy(error = "下载失败：${e.message}")
                delay(1800)
                progress = null
                toast = "下载失败：${e.message}"
            } finally {
                updateGuard.exit(UpdateGuard.DOWNLOADING)
            }
        }
    }

    fun dismissProgress() { progress = null }

    fun webConfigNote(): String {
        val o = Updater.webConfig(getApplication()) ?: return "未拉取过资源包"
        return "资源版本 ${o.optInt("version", 0)}"
    }

    fun suggestionFor(model: String): String = MediaClassifyPolicy.guessTitle(model)

    private fun safeName(s: String): String =
        s.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80).ifBlank { "media" }

    override fun onCleared() {
        super.onCleared()
        runCatching { controller?.release() }
        runCatching { future.cancel(true) }
    }

    companion object {
        /** 判定“已缓存过”的最小字节数，避免把残片当成品。 */
        private const val MIN_CACHED_BYTES = 64L * 1024
    }
}
