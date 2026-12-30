package com.qiusuo.media

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.IntentSender
import android.provider.MediaStore
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.qiusuo.media.data.BookFiles
import com.qiusuo.media.data.BookScanner
import com.qiusuo.media.data.Category
import com.qiusuo.media.data.MediaDb
import com.qiusuo.media.data.MediaItem
import com.qiusuo.media.data.OnlineTrack
import com.qiusuo.media.data.OnlineBooks
import com.qiusuo.media.data.BookHit
import com.qiusuo.media.data.PlayMode
import com.qiusuo.media.data.Scanner
import com.qiusuo.media.data.SortBy
import com.qiusuo.media.domain.ABRepeatPolicy
import com.qiusuo.media.domain.BookPolicy
import com.qiusuo.media.domain.BookSourcePolicy
import com.qiusuo.media.domain.AspectRatioPolicy
import com.qiusuo.media.domain.AudioEffectPolicy
import com.qiusuo.media.domain.CacheDownloadPolicy
import com.qiusuo.media.domain.MediaDeletePolicy
import com.qiusuo.media.domain.HttpResumable
import com.qiusuo.media.domain.MediaClassifyPolicy
import com.qiusuo.media.domain.MediaDecodePolicy
import com.qiusuo.media.domain.OnlineRecordPolicy
import com.qiusuo.media.domain.OverlayReadyPolicy
import com.qiusuo.media.domain.PlaybackLeavePolicy
import com.qiusuo.media.domain.QueueEditPolicy
import com.qiusuo.media.domain.SeriesEpisodePolicy
import com.qiusuo.media.domain.ResumePolicy
import com.qiusuo.media.domain.SleepTimerPolicy
import com.qiusuo.media.domain.SkipMarkPolicy
import com.qiusuo.media.domain.UrlSourcePolicy
import com.qiusuo.media.domain.UpdateGuard
import com.qiusuo.media.domain.UpdatePolicy
import com.qiusuo.media.domain.UpdateProgressPolicy
import com.qiusuo.media.online.ArchiveOrg
import com.qiusuo.media.playback.PlaybackService
import com.qiusuo.media.playback.VlcEngine
import com.qiusuo.media.update.Updater
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File
import java.util.Locale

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

    // ---------- 电子书 ----------
    /** 正在看的书（null = 没开阅读器）；开着的时候全屏盖在上面。 */
    var readingBook by mutableStateOf<MediaItem?>(null)
    /** 目录里点了「建议检索词」后要带进搜索框的词。 */
    var bookSearchSeed by mutableStateOf("")
    var bookScanMsg by mutableStateOf("")
    var bookScanning by mutableStateOf(false)

    fun openBook(item: MediaItem) {
        // 看书的时候别让视频在后台继续出声
        if (playingKind == 2 && isPlaying) runCatching { pauseVideoOnBackground() }
        readingBook = item
    }
    fun closeBook() { readingBook = null }

    /**
     * 阅读进度：纯文本/EPUB 存「章序号 × 100 万」，PDF 存页码；退出阅读器与切章/翻页时写。
     * 内存里那条一起改，书架上的百分比立刻跟上，不用整库重读。
     */
    fun saveBookProgress(id: Long, position: Long, force: Boolean) {
        if (id <= 0) return
        viewModelScope.launch(Dispatchers.IO) { runCatching { db.updatePosition(id, position) } }
        items = items.map { if (it.id == id) it.copy(lastPositionMs = position) else it }
    }

    /**
     * 用户用系统文件选择器挑了一个文件夹：把这棵树记下来（重启后还有效），
     * 立刻扫描并把书收进媒体库（kind=3）。
     */
    fun addBookFolder(treeUri: android.net.Uri) {
        val app = getApplication<Application>()
        runCatching {
            app.contentResolver.takePersistableUriPermission(
                treeUri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        Prefs.addBookTree(treeUri.toString())
        viewModelScope.launch {
            bookScanMsg = "正在找书…"
            val found = withContext(Dispatchers.IO) {
                runCatching { BookFiles.scanTree(app, treeUri) { m -> bookScanMsg = m } }
                    .getOrDefault(emptyList<MediaItem>())
            }
            bookScanMsg = ""
            if (found.isEmpty()) {
                toast = "这个文件夹里没找到 PDF / EPUB / TXT"
                return@launch
            }
            withContext(Dispatchers.IO) { db.upsertAll(found) }
            toast = "收进来 ${found.size} 本（含 epub/pdf/txt，其它格式也会列出来）"
            refresh()
        }
    }

    /** 「重新扫描本地」时把已授权的书籍文件夹一起重扫，用户新放进去的书不用再授权一次。 */
    private suspend fun rescanBookTrees(): Int {
        val app = getApplication<Application>()
        val trees = Prefs.bookTrees
        if (trees.isEmpty()) return 0
        var total = 0
        trees.forEach { t ->
            val uri = runCatching { android.net.Uri.parse(t) }.getOrNull() ?: return@forEach
            val found = withContext(Dispatchers.IO) {
                runCatching { BookFiles.scanTree(app, uri) { m -> bookScanMsg = m } }
                    .getOrDefault(emptyList<MediaItem>())
            }
            if (found.isNotEmpty()) {
                withContext(Dispatchers.IO) { db.upsertAll(found) }
                total += found.size
            }
        }
        bookScanMsg = ""
        return total
    }

    /** 书架：本地书 + 已删除校验（书籍不会被音视频那套「文件没了」清理带走，所以这里按需过滤）。 */
    fun bookList(): List<MediaItem> {
        var list = items.filter { it.kind == BookPolicy.KIND_BOOK }
        if (catDim != "all" && catValue.isNotEmpty()) {
            list = when (catDim) {
                "folder" -> list.filter { it.folder == catValue }
                "group" -> list.filter { it.album == catValue }
                "format" -> list.filter { it.container.equals(catValue, true) }
                else -> list
            }
        }
        if (searchQuery.isNotBlank()) list = list.filter { MediaClassifyPolicy.matchesAll(it.searchBlob, searchQuery) }
        list = when (sortBy) {
            SortBy.NAME -> list.sortedBy { it.title.lowercase() }
            SortBy.SIZE -> list.sortedByDescending { it.size }
            SortBy.PLAYED -> list.sortedByDescending { it.lastPlayed }
            else -> list.sortedByDescending { it.id }
        }
        return list
    }

    // ---------- 播放状态 ----------
    var controller by mutableStateOf<MediaController?>(null)
    var playingId by mutableStateOf(-1L)
    var playingTitle by mutableStateOf("")
    var playingKind by mutableStateOf(0)
    /**
     * 从通知/系统媒体卡片点进来时，播放器（MediaController）可能还没连上（应用刚冷启动）。
     * 以前直接 reopenCurrent 会拿到 controller=null，页面切过去了但什么都没播，看着像「点了没反应」。
     * 这里先记下意图，等 controller 连上再补一次。
     */
    private var pendingReopenPlayer = false
    var isPlaying by mutableStateOf(false)
    var position by mutableStateOf(0L)
    var duration by mutableStateOf(0L)
    var playMode by mutableStateOf(PlayMode.of(Prefs.defaultPlayMode))
    /** 视频自己的一档：true=单集循环，false=播完自动下一集。跟音乐页的 playMode 互不干扰。 */
    var videoLoopOne by mutableStateOf(Prefs.videoLoopOne)
    var queueItems by mutableStateOf<List<MediaItem>>(emptyList())
    var showVideo by mutableStateOf(false)
    var speed by mutableStateOf(1.0f)

    // ---------- 成熟播放器常用增强：A-B 复读 / 画面比例 / 睡眠定时 ----------
    /** A-B 复读阶段：0 关、1 已设 A 点、2 循环中（规则见 ABRepeatPolicy）。 */
    var abStage by mutableStateOf(ABRepeatPolicy.STAGE_OFF)
    var abA by mutableStateOf(0L)
    var abB by mutableStateOf(0L)
    /** 视频画面比例档位：0 适应、1 铺满、2 裁剪（规则见 AspectRatioPolicy）。 */
    var aspectIdx by mutableStateOf(AspectRatioPolicy.FIT)
    /** 当前视频真实画面宽高比（width/height，含像素比）；0 表示还没拿到。用来决定横屏默认裁剪还是适应。 */
    var videoAspect by mutableStateOf(0f)
    /** 睡眠定时：到点时间戳（毫秒，0=未设置）。 */
    var sleepEndAt by mutableStateOf(0L)
    /** 睡眠定时“播完当前首再停”：记住当前条目 id，换条即停；手动切歌会取消该标记。 */
    var sleepAtTrackEnd by mutableStateOf(false)
    private var sleepStopId = -1L
    var sleepRemainSec by mutableStateOf(0L)
    /** 当前选中的睡眠定时预设分钟数（0=没有分钟档位在跑）。 */
    var sleepPresetMin by mutableStateOf(0)

    // ---------- 智能跳过片头片尾：当前生效的标记点（0=未设，不自动跳） ----------
    var introMarkMs by mutableStateOf(0L)
    var outroMarkMs by mutableStateOf(0L)
    private var lastSkipItem = -1L

    // ---------- 音乐播放页 / 音效 ----------
    /** 全屏音乐播放页（点底部播放条打开）。 */
    var nowPlayingOpen by mutableStateOf(false)
    /** 当前音效预设：standard / vocal / zunxiang / bass / immersive。 */
    var audioEffect by mutableStateOf(AudioEffectPolicy.normalizeId(Prefs.audioEffect))
    private var fxSession = -1

    // 播放记录/续播：记播放次数、最近播放、当前进度（纯规则见 ResumePolicy）
    private var lastAutoCheckAt = SystemClock.elapsedRealtime()
    private var playCountedId = -1L
    private var lastSavedAt = 0L
    private var lastSavedPos = -1L

    // ---------- 删除 / 离线缓存管理 ----------
    /** 等待用户确认删除的条目（UI 弹确认框）。 */
    var pendingDelete by mutableStateOf<MediaItem?>(null)
    private var deletingItem: MediaItem? = null

    // ---------- 双引擎状态 ----------
    /** 当前这条是不是 VLC 开源兜底引擎在放（false = Media3 ExoPlayer）。 */
    var usingVlc by mutableStateOf(false)
    private var vlc: VlcEngine? = null
    private var vlcIndex = 0

    // ---------- 在线状态 ----------
    var onlineQuery by mutableStateOf("")
    var onlineVideo by mutableStateOf(true)
    var onlineResults by mutableStateOf<List<OnlineTrack>>(emptyList())
    var onlineLoading by mutableStateOf(false)
    var onlineError by mutableStateOf("")
    /** 在线页“自己贴地址”输入框内容。 */
    var onlineUrlInput by mutableStateOf("")

    // ---------- 更新/缓存面板 ----------
    var progress by mutableStateOf<ProgressUi?>(null)
    var newVersion by mutableStateOf<Updater.UpdateInfo?>(null)
    var cacheBusy by mutableStateOf(false)

    /**
     * 「检查更新」的可见状态。以前只靠 2.6 秒 toast 报告结果，检查要等几十秒、
     * 失败或"已是最新"都一闪而过，用户看到的就是"点了毫无反应"。
     * 现在设置页/关于页常驻显示这个状态，点完立刻能看到进展和结论。
     */
    sealed class CheckState {
        object Idle : CheckState()
        object Checking : CheckState()
        data class Latest(val version: String) : CheckState()
        data class Stale(val version: String) : CheckState()
        data class Failed(val reason: String) : CheckState()
        data class Found(val version: String) : CheckState()
    }

    var checkState by mutableStateOf<CheckState>(CheckState.Idle)
    var checkReport by mutableStateOf<Updater.CheckReport?>(null)
    var diagOpen by mutableStateOf(false)

    fun openDiag() { diagOpen = true }
    fun closeDiag() { diagOpen = false }

    private val future: ListenableFuture<MediaController>

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (usingVlc) return
            isPlaying = player.isPlaying
            duration = if (player.duration > 0) player.duration else 0L
            val md = player.currentMediaItem
            val newId = md?.mediaId?.toLongOrNull() ?: -1L
            // ExoPlayer 自动连播切到下一首时这里会先收到 id 变化：必须同步换标题/类型，
            // 否则 ticker 看到 id==playingId 就跳过，底部播放条与播放页一直停在第一首的歌名
            if (newId > 0 && newId != playingId) {
                playingId = newId
                val it0 = items.firstOrNull { it.id == newId } ?: queueItems.firstOrNull { it.id == newId }
                if (it0 != null) {
                    playingTitle = it0.title
                    playingKind = it0.kind
                    refreshSkipMarks(it0)
                }
                lastSkipItem = -1L
            } else {
                playingId = newId
            }
            // ExoPlayer 开始出声后音频会话号才>0，这里补挂一次音效
            val sid = PlaybackService.exoAudioSessionId()
            if (sid > 0 && sid != fxSession) applyAudioEffect()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val w = videoSize.width * videoSize.pixelWidthHeightRatio
            val h = videoSize.height.toFloat()
            if (w > 0f && h > 0f) videoAspect = w / h
        }

        /** ExoPlayer 运行时解码失败 → 按 MediaDecodePolicy.fallback 自动切 VLC 开源引擎续播。 */
        override fun onPlayerError(error: PlaybackException) {
            if (usingVlc) return
            val fb = MediaDecodePolicy.fallback(MediaDecodePolicy.ENGINE_EXO) ?: return
            val cur = queueItems.firstOrNull { it.id == playingId }
            if (cur == null) {
                toast = "播放失败：${error.errorCodeName}"
                return
            }
            val idx = queueItems.indexOf(cur).coerceAtLeast(0)
            toast = if (cur.sourceType == 3) "在线播放失败（${error.errorCodeName}）：源站不可达或链接失效，可左滑记录删除；正在尝试 VLC"
            else "ExoPlayer 解不了（${error.errorCodeName}），已自动切到 ${MediaDecodePolicy.engineLabel(fb)} 续播"
            startVlc(queueItems, idx)
        }
    }

    // 资源覆盖层状态（声明在 init 之前，避免初始化顺序错误）
    private var overlayStartAt = 0L
    private var uiReady = false

    init {
        // 框架第 6/11 条：覆盖层绑定安装包版本，APK 升级后旧覆盖层自动作废、内容版本回到安装包版本
        if (Prefs.overlayApkVersion != BuildConfig.VERSION_NAME) {
            Updater.clearOverlay(app)
            Prefs.webContentVersion = 0
            Prefs.webOverlayPending = false
            Prefs.overlayApkVersion = BuildConfig.VERSION_NAME
            Prefs.webContentVersionName = BuildConfig.VERSION_NAME
        }
        if (Prefs.webContentVersionName.isBlank()) Prefs.webContentVersionName = BuildConfig.VERSION_NAME
        if (Prefs.webOverlayPending) overlayStartAt = SystemClock.elapsedRealtime()
        refresh()
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull()
            controller = c
            c?.addListener(listener)
            applyPlayMode(playMode, forVideo = playingKind == 2)
            if (pendingReopenPlayer && c != null) {
                pendingReopenPlayer = false
                runCatching { reopenCurrent() }
            }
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
                Prefs.lastScanAt = System.currentTimeMillis()
                // 电子书：先自动翻手机里的文档，再补扫用户手动授权过的文件夹（两条路合并去重）
                val booksAuto = withContext(Dispatchers.IO) {
                    runCatching { BookScanner.autoScan(getApplication()) { m -> bookScanMsg = m } }
                        .getOrDefault(emptyList<MediaItem>())
                }
                val booksFresh = dedupeNewBooks(booksAuto)
                if (booksFresh.isNotEmpty()) withContext(Dispatchers.IO) { db.upsertAll(booksFresh) }
                val booksTree = rescanBookTrees()
                bookScanMsg = ""
                val books = booksFresh.size + booksTree
                toast = if (books > 0) "扫描完成：音视频 $n 个，电子书 $books 本" else "扫描完成，共 $n 个媒体文件"
                refresh()
            } catch (e: Exception) {
                toast = "扫描失败：${e.message}"
            } finally {
                scanning = false
            }
        }
    }

    /**
     * 自动扫描会给出 file:// 路径，之前手选文件夹收进来的是 content://（document）路径，
     * 同一个书在数据库里 path 不同就会被收成两条。这里按「书名＋大小」认同一本，库里已有的跳过。
     */
    private fun dedupeNewBooks(found: List<MediaItem>): List<MediaItem> {
        if (found.isEmpty()) return found
        val have = items.filter { it.kind == BookPolicy.KIND_BOOK }
            .map { it.title.lowercase() + "|" + it.size }.toSet()
        val seen = HashSet<String>()
        return found.filter { m ->
            val k = m.title.lowercase() + "|" + m.size
            !have.contains(k) && seen.add(k)
        }
    }

    /** 只扫书：自动翻手机里的 PDF/EPUB/TXT，不用手选文件夹。 */
    fun scanBooks() {
        if (bookScanning) return
        bookScanning = true
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                bookScanMsg = "正在翻手机里的书…"
                val auto = withContext(Dispatchers.IO) {
                    runCatching { BookScanner.autoScan(app) { m -> bookScanMsg = m } }
                        .getOrDefault(emptyList<MediaItem>())
                }
                val fresh = dedupeNewBooks(auto)
                if (fresh.isNotEmpty()) withContext(Dispatchers.IO) { db.upsertAll(fresh) }
                val tree = rescanBookTrees()
                bookScanMsg = ""
                val all = BookScanner.hasAllFilesAccess(app)
                toast = when {
                    fresh.size + tree == 0 && !all -> "没扫到书：安卓 13 起不给全盘权限就读不到别人的文档，点「开全盘权限」后我再扫一遍"
                    fresh.size + tree == 0 -> "扫完了，手机里没找到 PDF / EPUB / TXT"
                    !all -> "扫到 ${fresh.size + tree} 本（没全盘权限，只扫到系统索引里那部分）"
                    else -> "扫到 ${fresh.size + tree} 本"
                }
                refresh()
            } catch (e: Exception) {
                toast = "扫书失败：${e.message}"
            } finally {
                bookScanning = false
            }
        }
    }

    /** 安卓 11 起读别人的文档要「所有文件访问」：跳系统页让用户开一次，之后全自动。 */
    fun requestAllFiles() {
        val app = getApplication<Application>()
        if (Build.VERSION.SDK_INT >= 30) {
            val ok = runCatching {
                app.startActivity(
                    android.content.Intent(
                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        android.net.Uri.parse("package:${app.packageName}")
                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            }.getOrDefault(false)
            if (!ok) {
                runCatching {
                    app.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            toast = "在系统页里打开「允许访问所有文件」，回来点「自动扫描」"
        } else {
            toast = "安卓 10 及以下给一次存储权限就行，回来点「自动扫描」"
        }
    }

    fun allFilesGranted(): Boolean = BookScanner.hasAllFilesAccess(getApplication())

    fun notify(msg: String) { toast = msg }
    fun clearToast() { toast = "" }
    fun clearNewVersion() { newVersion = null }

    fun kindItems(): List<MediaItem> = items.filter { it.kind == kindTab }

    fun libraryList(): List<MediaItem> {
        // 本地库只放本地文件与离线缓存；在线播放记录（sourceType=3）不混进本地库
        var list = items.filter { it.kind == kindTab && OnlineRecordPolicy.belongsToLocalLibrary(it.sourceType) }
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
        val base = items.filter { it.kind == kindTab && OnlineRecordPolicy.belongsToLocalLibrary(it.sourceType) }
        val out = mutableListOf(Category("all", ""))
        if (kindTab == 3) {
            // 书籍先按「自动归类」分组（按书名猜主题 / 目录名），再按真实目录、格式
            base.map { it.album }.filter { it.isNotBlank() }.distinct().sorted().forEach { out.add(Category("group", it)) }
            base.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted().forEach { out.add(Category("folder", it)) }
            base.map { it.container }.filter { it.isNotBlank() }.distinct().sorted().forEach { out.add(Category("format", it)) }
            return out
        }
        base.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted().forEach { out.add(Category("folder", it)) }
        if (kindTab != 3) base.map { it.durationBucket }.filter { it.isNotBlank() }.distinct().forEach { out.add(Category("duration", it)) }
        if (kindTab == 2) {
            base.map { it.qualityTag }.filter { it.isNotBlank() }.distinct().forEach { out.add(Category("quality", it)) }
        }
        base.map { it.container }.filter { it.isNotBlank() }.distinct().sorted().forEach { out.add(Category("format", it)) }
        // 来源维度：本地文件 / 离线缓存 / 在线开源
        base.map { sourceLabel(it) }.distinct().forEach { out.add(Category("source", it)) }
        // web.json 的 categorySortPreset：按预设顺序排分类维度（"全部"永远第一，未列出的维度排最后）
        val order = Prefs.categoryPreset.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (order.isEmpty()) return out
        val all = out.filter { it.dim == "all" }
        val rest = out.filter { it.dim != "all" }.sortedBy { c ->
            val i = order.indexOf(c.dim)
            if (i < 0) Int.MAX_VALUE else i
        }
        return all + rest
    }

    fun sourceLabel(m: MediaItem): String = when (m.sourceType) {
        1 -> "本地文件"
        2 -> "离线缓存"
        else -> "在线开源"
    }

    fun toggleFavorite(item: MediaItem) {
        // 只回写这一条，并把内存里那条翻过来；以前是改完再 db.all() 全库重读，
        // 收藏一首歌要把几千条记录重新查一遍、整张列表重排。
        val now = !item.favorite
        items = items.map { if (it.id == item.id) it.copy(favorite = now) else it }
        queueItems = queueItems.map { if (it.id == item.id) it.copy(favorite = now) else it }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { db.setFavorite(item.id, now) }
        }
        toast = if (now) "已收藏：${item.title}" else "已取消收藏：${item.title}"
    }

    fun favorites(kind: Int): List<MediaItem> = items.filter { it.favorite && it.kind == kind }
    // 在线记录不参与“最近播放/继续播放”（在线流不续播）与本地库计数
    fun recents(kind: Int): List<MediaItem> = items.filter { it.lastPlayed > 0 && it.kind == kind && OnlineRecordPolicy.belongsToLocalLibrary(it.sourceType) }.sortedByDescending { it.lastPlayed }
    fun count(kind: Int): Int = items.count { it.kind == kind && OnlineRecordPolicy.belongsToLocalLibrary(it.sourceType) }
    fun abnormal(): List<MediaItem> = items.filter { it.parseStatus != "OK" && OnlineRecordPolicy.belongsToLocalLibrary(it.sourceType) }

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

    // ---------- 播放列表（队列）编辑：队列和引擎列表必须同时改，否则界面显示和实际播放会错位 ----------

    /** 这条在播放列表里排第几（1 起），没有在播返回 0。 */
    fun queuePositionOfPlaying(): Int {
        val i = queueItems.indexOfFirst { it.id == playingId }
        return if (i < 0) 0 else i + 1
    }

    fun queueTotalMs(): Long = queueItems.sumOf { if (it.durationMs > 0) it.durationMs else 0L }

    /** 上移/下移一格：引擎列表一起换位，正在播的那首不会被打断。 */
    fun queueMove(index: Int, delta: Int) {
        val q = queueItems
        val to = QueueEditPolicy.moveTarget(q.size, index, delta)
        if (to == QueueEditPolicy.NONE) {
            toast = when {
                q.isEmpty() -> "播放列表是空的"
                delta < 0 -> "已经在最上面了"
                else -> "已经在最下面了"
            }
            return
        }
        if (!usingVlc) {
            val c = controller
            if (c != null && c.mediaItemCount == q.size) runCatching { c.moveMediaItem(index, to) }
        }
        val next = q.toMutableList().also { java.util.Collections.swap(it, index, to) }
        queueItems = next
        vlcIndex = next.indexOfFirst { it.id == playingId }.coerceAtLeast(0)
        toast = "已${if (delta < 0) "上移" else "下移"}到第 ${to + 1} 位"
    }

    /** 从播放列表移除一条：只从列表里拿掉，不删文件。移的若是正在播的那首，就停下。 */
    fun queueRemove(index: Int) {
        val q = queueItems
        if (!QueueEditPolicy.canEdit(q.size, index)) return
        val gone = q[index]
        val cur = q.indexOfFirst { it.id == playingId }
        val next = q.toMutableList().also { it.removeAt(index) }
        if (!usingVlc) {
            val c = controller
            if (c != null && c.mediaItemCount == q.size) runCatching { c.removeMediaItem(index) }
        }
        queueItems = next
        if (QueueEditPolicy.currentAfterRemove(cur, index, q.size) == QueueEditPolicy.NONE && cur == index) {
            // 移除的正是当前播放项：必须真停，否则会出现"列表里没了、声音还在响"
            saveNow()
            stopPlaybackForDelete()
            toast = "已移除《${gone.title}》，播放已停止"
        } else {
            vlcIndex = next.indexOfFirst { it.id == playingId }.coerceAtLeast(0)
            toast = if (usingVlc) "已从播放列表移除（兼容引擎，下一首起按新顺序）" else "已从播放列表移除，文件没有删"
        }
    }

    /** 清空播放列表：停止播放并清掉引擎列表，本地文件一个不动。 */
    fun queueClear() {
        if (!QueueEditPolicy.canClear(queueItems.size)) {
            toast = "播放列表本来就是空的"
            return
        }
        val n = queueItems.size
        saveNow()
        stopPlaybackForDelete()
        runCatching { controller?.clearMediaItems() }
        queueItems = emptyList()
        vlcIndex = 0
        toast = "已清空播放列表（$n 条），本地文件都还在"
    }

    /**
     * 点开的是某部剧里的一集时，把「同一部剧」的集按集号排到当前这条后面。
     *
     * 以前连播就是「列表里的下一条」，而列表按添加时间排，第 1 集的下一集根本不在下一位，
     * 于是播完跳到别的片子，用户看到的就是「不会自动播下一集」。
     *
     * 注意这里是**重排**，不是把队列截成只剩这部剧：同剧的集整块插到当前条的位置，
     * 别的片子原相对顺序补在后面，队列总条数不变。以前那版直接把队列换成同剧集，
     * 用户点完一集再打开播放列表，几百条只剩十几条，看着就像“东西消失了”。
     */
    private fun orderForSeries(list: List<MediaItem>, current: MediaItem): List<MediaItem> {
        val curEp = SeriesEpisodePolicy.parse(current.title, current.folder)
        if (curEp.seriesKey.isEmpty() || !curEp.hasEpisode) return list
        val same = list.filter { m ->
            if (m.kind != current.kind) return@filter false
            val ep = SeriesEpisodePolicy.parse(m.title, m.folder)
            ep.hasEpisode && SeriesEpisodePolicy.sameSeries(curEp, ep)
        }
        if (same.size < 2) return list
        val sortedSame = same.sortedWith(Comparator { a, b ->
            val ea = SeriesEpisodePolicy.parse(a.title, a.folder)
            val eb = SeriesEpisodePolicy.parse(b.title, b.folder)
            val c = SeriesEpisodePolicy.compare(ea, eb)
            if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
        })
        // 以前这里还要求「同一文件夹」，于是 Download 里的第 5 集和 Movies 里的第 6 集不认同一部剧，
        // 队列只剩当前这一条 → 点上一集/播完都只能回片头。用户口径是「不管在哪打开都顺序播」，故改为只看剧名+集号。
        // 代价是两部同名不同片会被串；用「同一集号只留一份」兜住：优先留当前这条、其次留同目录的。
        val byEpisode = LinkedHashMap<Int, MediaItem>()
        for (m in sortedSame) {
            val ep = SeriesEpisodePolicy.parse(m.title, m.folder).episode
            val old = byEpisode[ep]
            if (old == null) { byEpisode[ep] = m; continue }
            val oldScore = (if (old.id == current.id) 2 else 0) + (if (current.folder.isNotBlank() && old.folder == current.folder) 1 else 0)
            val newScore = (if (m.id == current.id) 2 else 0) + (if (current.folder.isNotBlank() && m.folder == current.folder) 1 else 0)
            if (newScore > oldScore) byEpisode[ep] = m
        }
        val ordered = byEpisode.values.toList()
        val sameIds = ordered.mapTo(HashSet()) { it.id }
        val rest = list.filter { it.id !in sameIds }
        // 插回原来的位置：这样队列里“这一部剧”仍然待在用户点它的那个区域，不整体搬到最前面
        val at = list.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
        val insertAt = (at - list.take(at).count { it.id in sameIds }).coerceIn(0, rest.size)
        return rest.toMutableList().also { it.addAll(insertAt, ordered) }
    }

    /** 统一入口：按条目的 engine 字段（EXO / VLC）分派到两个引擎，队列锁定点播时的分类排序。 */
    fun playFrom(list: List<MediaItem>, index: Int) {
        if (list.isEmpty()) return
        val picked = list[index.coerceIn(0, list.size - 1)]
        // 同一部剧的集按集号顺序连播，不跟着「添加时间」乱跳；音乐不参与剧集重排（原声带里带「第3集」也不能被打乱）
        val ordered = if (picked.kind == 2) orderForSeries(list, picked) else list
        val safeIndex = ordered.indexOfFirst { it.id == picked.id }.let { if (it < 0) 0 else it }
        val item = ordered[safeIndex]
        // 在线记录：库里存的是当时的直链，可能过期或源站换文件；先重新解析，成功再播，失败给明确原因
        if (item.sourceType == 3 && UrlSourcePolicy.needsRehydrate(item.path)) {
            queueItems = ordered
            if (item.kind == 2) showVideo = false
            viewModelScope.launch {
                toast = "正在连接在线源：${item.title}"
                val fresh = rehydrateOnline(item)
                if (fresh == null) {
                    toast = "打不开：在线源解析失败（源站不可达或条目已下架）。可左滑这条记录删除"
                    return@launch
                }
                val newList = ordered.toMutableList().also { it[safeIndex] = fresh }
                queueItems = newList
                dispatchPlay(newList, safeIndex)
                if (fresh.kind == 2) showVideo = true
                toast = ""
            }
            return
        }
        queueItems = ordered
        dispatchPlay(ordered, safeIndex)
    }

    private fun dispatchPlay(list: List<MediaItem>, index: Int) {
        val item = list[index]
        if (MediaDecodePolicy.ENGINE_VLC == MediaDecodePolicy.engineOf(item.engine)) {
            startVlc(list, index)
        } else {
            startExo(list, index)
        }
    }

    /**
     * 按在线记录里保存的 archive.org 直链取回 identifier，重新向 Internet Archive 元数据接口解析最新可流播文件；
     * 成功后更新数据库与内存里的 path（重新播放就不会一直用过期直链）。解析不到返回 null。
     */
    private suspend fun rehydrateOnline(item: MediaItem): MediaItem? {
        val id = OnlineRecordPolicy.archiveIdentifier(item.path) ?: return null
        val resolved = ArchiveOrg.resolve(OnlineTrack(identifier = id, title = item.title, video = item.kind == 2)) ?: return null
        if (resolved.streamUrl.isBlank()) return null
        val fresh = item.copy(
            path = resolved.streamUrl,
            container = resolved.ext.ifBlank { item.container },
            durationMs = if (resolved.durationMs > 0) resolved.durationMs else item.durationMs
        )
        withContext(Dispatchers.IO) { db.updatePath(item.id, fresh.path) }
        items = items.map { if (it.id == item.id) fresh else it }
        return fresh
    }

    /**
     * 换了一条（上一集/下一集/自动连播）就把 A-B 复读清掉。
     * 不清的话：在第 3 集设的 A/B 点会套到第 4 集，播到第 4 集的 B 点时间就莫名跳回去，
     * 表现是「新的一集看几秒就自己往回跳」。对标 MX Player，换片即复位。
     */
    private fun resetABIfSwitchingTo(id: Long) {
        if (id == playingId) return
        if (abStage != ABRepeatPolicy.STAGE_OFF || abA != 0L || abB != 0L) {
            abStage = ABRepeatPolicy.STAGE_OFF
            abA = 0L
            abB = 0L
        }
    }

    private fun startExo(list: List<MediaItem>, index: Int) {
        val c = controller ?: run { toast = "播放器还没连上，稍后再试"; return }
        if (usingVlc) {
            usingVlc = false
            runCatching { vlc?.stop() }
        }
        val item = list[index]
        resetABIfSwitchingTo(item.id)
        refreshSkipMarks(item)
        val startPos = ResumePolicy.resumePosition(item.sourceType, item.lastPositionMs, item.durationMs)
        val mediaItems = list.map { toMedia3(it) }
        c.setMediaItems(mediaItems, index, startPos)
        applyPlayMode(playMode, forVideo = item.kind == 2)
        c.prepare()
        c.play()
        applyAudioEffect()
        playingId = item.id
        playingTitle = item.title
        playingKind = item.kind
        position = startPos
        trackStarted(item.id)
    }

    private fun startVlc(list: List<MediaItem>, index: Int) {
        val item = list[index]
        resetABIfSwitchingTo(item.id)
        refreshSkipMarks(item)
        usingVlc = true
        videoAspect = 0f
        vlcIndex = index
        runCatching { controller?.pause() }
        runCatching { controller?.clearMediaItems() }
        playingId = item.id
        playingTitle = item.title
        playingKind = item.kind
        position = 0L
        duration = if (item.durationMs > 0) item.durationMs else 0L
        try {
            val e = ensureVlc()
            e.setAudioEffect(audioEffect)
            e.play(item.path, item.subtitlePath)
            e.setRate(speed)
            // VLC 音量是独立的一套，不跟系统媒体流走；开播按系统音量比例设一次，
            // 否则从 ExoPlayer 切到 VLC 会突然变最大声，用户感觉“下一集音量变了”。
            e.setVolumePercent(systemVolumePercent())
            val startPos = ResumePolicy.resumePosition(item.sourceType, item.lastPositionMs, item.durationMs)
            if (startPos > 0) {
                position = startPos
                viewModelScope.launch {
                    delay(900)
                    if (usingVlc && playingId == item.id) {
                        vlc?.seekTo(startPos)
                        lastSavedPos = startPos
                        lastSavedAt = System.currentTimeMillis()
                    }
                }
            }
            trackStarted(item.id)
        } catch (t: Throwable) {
            usingVlc = false
            isPlaying = false
            toast = "VLC 引擎启动失败：${t.message}"
        }
    }

    /** 系统媒体流当前音量折成 0~100，给 VLC 那套独立音量对齐用。 */
    private fun systemVolumePercent(): Int {
        return runCatching {
            val am = getApplication<Application>().getSystemService(android.content.Context.AUDIO_SERVICE)
                as? android.media.AudioManager ?: return 100
            val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100 / max).coerceIn(0, 100)
        }.getOrDefault(100)
    }

    private fun ensureVlc(): VlcEngine {
        return vlc ?: VlcEngine(getApplication()).also { e ->
            e.callback = object : VlcEngine.Callback {
                override fun onPlayingChanged(playing: Boolean) {
                    if (usingVlc) isPlaying = playing
                }

                override fun onEnded() {
                    if (!usingVlc) return
                    isPlaying = false
                    if (sleepAtTrackEnd) {
                        sleepAtTrackEnd = false; sleepStopId = -1L; sleepEndAt = 0L; sleepRemainSec = 0L; sleepPresetMin = 0
                        toast = "已播完当前内容，睡眠定时停止播放"
                        return
                    }
                    vlcAdvance(auto = true)
                }

                override fun onError(message: String) {
                    if (!usingVlc) return
                    toast = message
                    isPlaying = false
                    if (currentLoopMode() != PlayMode.LOOP_ONE) vlcAdvance(auto = true)
                }
            }
            vlc = e
        }
    }

    /** VLC 引擎的“下一条”：照样遵守 顺序 / 列表循环 / 单曲循环 / 随机 四种播放模式。 */
    private fun vlcAdvance(auto: Boolean) {
        val q = queueItems
        if (q.isEmpty()) return
        val cur = vlcIndex.coerceIn(0, q.size - 1)
        val nextIdx: Int = when (currentLoopMode()) {
            PlayMode.LOOP_ONE -> if (auto) cur else (cur + 1) % q.size
            PlayMode.SHUFFLE -> if (q.size == 1) 0 else {
                var r = cur
                while (r == cur) r = (0 until q.size).random()
                r
            }
            PlayMode.LOOP_ALL -> (cur + 1) % q.size
            PlayMode.ORDER -> if (cur + 1 < q.size) cur + 1 else -1
        }
        if (nextIdx < 0) {
            runCatching { vlc?.stop() }
            isPlaying = false
            position = duration
            return
        }
        playFrom(q, nextIdx)
    }

    /** 视频页把 VLCVideoLayout 交给 VLC 引擎；切回 ExoPlayer 或离开页面时调用 detachVlcView。 */
    fun attachVlcView(layout: VLCVideoLayout) {
        vlc?.attachView(layout)
    }

    fun detachVlcView() {
        vlc?.detachView()
    }

    fun engineLabel(): String = if (usingVlc) "VLC 开源引擎" else "ExoPlayer"

    /**
     * 点开一条：**视频不管从哪个入口点开，都按「同一部剧的集号顺序」组队列**，播完自动下一集。
     *
     * 以前只有「本地库列表里点」才会带上整张列表，从首页「继续播放」、收藏页、上次播放恢复点进去
     * 都只拿单条，于是队列里只有这一集，播完就没了——用户看到的就是「在别处打开不会连播」。
     * 这里统一改成：视频去全库捞同剧集（只捞本地文件与离线缓存，在线记录是一条一条的，不参与），
     * 按集号排好，从点的那一集开始；音乐仍然只播这一首（音乐是单曲概念，不该被拖进剧集队列）。
     */
    fun playSingle(item: MediaItem) {
        if (item.kind == 2 && item.sourceType != 3) {
            val pool = items.filter { it.kind == 2 && it.sourceType != 3 }
            val ordered = orderForSeries(if (pool.any { it.id == item.id }) pool else pool + item, item)
            val idx = ordered.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
            playFrom(ordered, idx)
            showVideo = true
            return
        }
        // 音乐：点一首要带着「全部音乐」做队列，否则队列只有这一首，
        // 随机播放/顺序播放都只会在这一首里循环——用户看到的就是「点了随机还是一首歌来回放」。
        if (item.kind == 1) {
            val pool = items.filter { it.kind == 1 && OnlineRecordPolicy.belongsToLocalLibrary(it.sourceType) }
                .let { if (it.any { m -> m.id == item.id }) it else it + item }
            val at = pool.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
            playFrom(pool, at)
            return
        }
        playFrom(listOf(item), 0)
        if (item.kind == 2) showVideo = true
    }

    fun playQueueFromCurrent() {
        val list = libraryList()
        if (list.isEmpty()) { toast = "当前分类没有内容"; return }
        playFrom(list, 0)
        if (list[0].kind == 2) showVideo = true
    }

    /**
     * 视频正在播就暂停并保存进度（音乐不在此列，仍可后台继续播放）。
     * 返回是否真的执行了暂停，调用方据此决定要不要给提示。
     */
    fun pauseVideoOnBackground(): Boolean {
        if (playingKind != 2) return false
        val playing = if (usingVlc) vlc?.isPlaying() == true else controller?.isPlaying == true
        if (!playing) return false
        saveNow()
        if (usingVlc) runCatching { vlc?.toggle() } else controller?.pause()
        return true
    }

    fun togglePlay() {
        if (usingVlc) {
            if (vlc?.isPlaying() == true) saveNow()
            vlc?.toggle()
            return
        }
        val c = controller ?: return
        if (c.isPlaying) { saveNow(); c.pause() } else c.play()
    }

    fun next() {
        // 手动切歌：取消“播完当前首再停”标记（用户主动换歌，不再自动停）
        if (sleepAtTrackEnd) { sleepAtTrackEnd = false; sleepStopId = -1L }
        if (usingVlc) { vlcAdvance(auto = false); return }
        val c = controller ?: return
        val count = c.mediaItemCount
        if (count <= 0) return
        // 随机模式下点「下一首」必须跳到随机的那一首：以前一律 seekTo(idx+1) 走队列顺序，
        // 用户开了随机还是按顺序来，看着就是「随机没生效」。
        if (currentLoopMode() == PlayMode.SHUFFLE && count > 1) { c.seekToNextMediaItem(); return }
        val idx = c.currentMediaItemIndex.coerceIn(0, count - 1)
        // 手动点「下一个」必须真的换下一首：单曲循环下 seekToNextMediaItem() 会按循环模式留在当前首，不能依赖它
        if (idx + 1 < count) { c.seekTo(idx + 1, 0L); return }
        if (currentLoopMode() == PlayMode.ORDER) {
            // 顺序播放到最后一个：停住并把进度放到末尾
            saveNow()
            c.pause()
            val d = c.duration
            if (d > 0) { c.seekTo(d); position = d }
            toast = "已是最后一条"
        } else {
            c.seekTo(0, 0L)
        }
    }

    /**
     * 上一集：**一律真的切到前一条**，不再按「已播 3 秒就回本集开头」那套。
     * 以前播过 3 秒点上一集只是把当前这集拉回片头，用户看到的就是「我在第 3 集想回第 2 集，
     * 结果只跳到第 3 集片头」。回本集开头交给进度条/后退 10 秒，切集按钮只干切集的事。
     */
    fun previous() {
        if (sleepAtTrackEnd) { sleepAtTrackEnd = false; sleepStopId = -1L }
        if (usingVlc) {
            val q = queueItems
            if (q.isEmpty()) return
            if (q.size == 1) {
                vlc?.seekTo(0L)
                toast = "播放列表只有这一条，已回到片头"
                return
            }
            playFrom(q, (vlcIndex - 1 + q.size) % q.size)
            return
        }
        val c = controller ?: return
        val count = c.mediaItemCount
        if (count <= 0) return
        val idx = c.currentMediaItemIndex.coerceIn(0, count - 1)
        if (count == 1) {
            c.seekTo(0L)
            toast = "播放列表只有这一条，已回到片头"
            return
        }
        if (currentLoopMode() == PlayMode.SHUFFLE && count > 1) { c.seekToPreviousMediaItem(); return }
        // 已经是第一条：顺序播放没有「前一条」，给个明确提示，别默默拉回片头让人以为点了没反应
        if (idx == 0 && currentLoopMode() == PlayMode.ORDER) {
            c.seekTo(0L)
            toast = "这已是第一条"
            return
        }
        val prev = if (idx > 0) idx - 1 else count - 1
        c.seekTo(prev, 0L)
    }

    fun seekTo(ms: Long) {
        if (usingVlc) vlc?.seekTo(ms) else controller?.seekTo(ms)
    }

    fun usePlayMode(mode: PlayMode) {
        playMode = mode
        Prefs.defaultPlayMode = mode.name
        applyPlayMode(mode, forVideo = playingKind == 2)
    }

    /**
     * 视频不吃音乐那套模式：视频只认 videoLoopOne（自动下一集 / 单集循环），
     * 音乐页设的单曲循环、随机不会把视频的连播掐死。
     */
    private fun applyPlayMode(mode: PlayMode, forVideo: Boolean = false) {
        val c = controller ?: return
        if (forVideo) {
            c.shuffleModeEnabled = false
            c.repeatMode = if (videoLoopOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
            return
        }
        when (mode) {
            PlayMode.ORDER -> { c.repeatMode = Player.REPEAT_MODE_OFF; c.shuffleModeEnabled = false }
            PlayMode.LOOP_ALL -> { c.repeatMode = Player.REPEAT_MODE_ALL; c.shuffleModeEnabled = false }
            PlayMode.LOOP_ONE -> { c.repeatMode = Player.REPEAT_MODE_ONE; c.shuffleModeEnabled = false }
            PlayMode.SHUFFLE -> { c.repeatMode = Player.REPEAT_MODE_ALL; c.shuffleModeEnabled = true }
        }
    }

    /** 当前正在播的内容该用哪一档循环：视频看 videoLoopOne，音乐看 playMode。 */
    private fun currentLoopMode(): PlayMode =
        if (playingKind == 2) (if (videoLoopOne) PlayMode.LOOP_ONE else PlayMode.LOOP_ALL) else playMode

    /** 视频页那个「自动下一集 / 单集循环」开关，只改视频这一档。 */
    fun useVideoLoopOne(on: Boolean) {
        videoLoopOne = on
        Prefs.videoLoopOne = on
        if (playingKind == 2) applyPlayMode(playMode, forVideo = true)
        toast = if (on) "视频：播完只循环这一集" else "视频：播完自动播下一集"
    }

    /**
     * 本地库-音乐那一栏的按钮：点一下换一档播放顺序（顺序 → 列表循环 → 单曲循环 → 随机 → 顺序）。
     * 没在放音乐时顺手从头开播，避免点了只改模式、屏幕没动静。
     */
    fun cycleMusicMode() {
        cyclePlayMode()
        if (playingKind != 1) playQueueFromCurrent()
        toast = "音乐播放顺序：${playMode.label}"
    }

    /** 音乐播放页“播放模式”按钮：顺序 → 列表循环 → 单曲循环 → 随机 → 回到顺序。 */
    fun cyclePlayMode() {
        val all = PlayMode.values()
        usePlayMode(all[(playMode.ordinal + 1) % all.size])
    }

    /** 点底部迷你播放条/顶部小窗：视频回视频播放页，音乐开全屏音乐页；视频已播完则从当前条重播，避免点开是黑屏。 */
    fun reopenCurrent() {
        val isVideo = playingKind == 2 || queueItems.firstOrNull { it.id == playingId }?.kind == 2
        if (!isVideo) { openNowPlaying(); return }
        if (!usingVlc) {
            val c = controller
            if (c == null) {
                // 播放服务还没连上（冷启动点通知最常见）：记下来，等连上再回到播放页并续播
                pendingReopenPlayer = true
                showVideo = true
                return
            }
            if (c.playbackState == Player.STATE_ENDED && queueItems.isNotEmpty()) {
                val idx = queueItems.indexOfFirst { it.id == playingId }.coerceAtLeast(0)
                playFrom(queueItems, idx)
            }
        }
        showVideo = true
        if (PlaybackLeavePolicy.resumeOnReopen(playingKind)) resumeVideoIfPaused()
    }

    fun openNowPlaying() {
        if (playingId > 0) nowPlayingOpen = true
    }

    fun closeNowPlaying() { nowPlayingOpen = false }

    /** 切换音效预设：写偏好 + 立刻作用到当前引擎（ExoPlayer 用系统 audiofx，VLC 用自带均衡器）。 */
    fun useAudioEffect(id: String) {
        val norm = AudioEffectPolicy.normalizeId(id)
        audioEffect = norm
        Prefs.audioEffect = norm
        val ok = applyAudioEffect()
        toast = when {
            !AudioEffectPolicy.isEnabled(norm) -> "音效：标准（原声）"
            ok -> "音效：${AudioEffectPolicy.label(norm)}"
            else -> "当前播放引擎或本机不支持该音效，已保持原声"
        }
    }

    /** 把当前预设应用到正在使用的引擎；返回是否至少启用了一项实际音效（标准预设返回 true）。 */
    private fun applyAudioEffect(): Boolean {
        val id = AudioEffectPolicy.normalizeId(audioEffect)
        if (usingVlc) {
            vlc?.setAudioEffect(id)
            return true
        }
        if (controller == null) return !AudioEffectPolicy.isEnabled(id)
        if (!AudioEffectPolicy.isEnabled(id)) return PlaybackService.applyAudioEffect(id)
        val sid = PlaybackService.exoAudioSessionId()
        if (sid <= 0) return false
        fxSession = sid
        return PlaybackService.applyAudioEffect(id)
    }

    fun useSpeed(v: Float) {
        speed = v
        if (usingVlc) vlc?.setRate(v) else controller?.setPlaybackSpeed(v)
    }

    private fun fmtMs(ms: Long): String =
        String.format(java.util.Locale.US, "%02d:%02d", (ms / 60000L).coerceAtLeast(0), ((ms / 1000L) % 60).coerceAtLeast(0))

    /** A-B 复读按钮：关 → 记 A 点 → 记 B 点并循环 → 关（对标 VLC / MX Player）。 */
    fun cycleABRepeat() {
        val next = ABRepeatPolicy.nextStage(abStage)
        when (next) {
            ABRepeatPolicy.STAGE_A_SET -> {
                abA = position; abB = 0L; abStage = next
                toast = "A 点已设在 ${fmtMs(abA)}，播到终点再点一次设 B 点"
            }
            ABRepeatPolicy.STAGE_ACTIVE -> {
                if (!ABRepeatPolicy.isValidRange(abA, position)) {
                    toast = "B 点要晚于 A 点至少 1 秒（A=${fmtMs(abA)}，当前=${fmtMs(position)}）"
                    return
                }
                abB = position; abStage = next
                toast = "A-B 复读：${fmtMs(abA)} ~ ${fmtMs(abB)}（再点取消）"
            }
            else -> {
                abStage = ABRepeatPolicy.STAGE_OFF; abA = 0L; abB = 0L
                toast = "已取消 A-B 复读"
            }
        }
    }

    /** 直接指定画面比例档位（只改本次显示，不写设置；写设置走 setAspectManual）。 */
    fun setAspect(idx: Int) {
        aspectIdx = idx.coerceIn(0, AspectRatioPolicy.COUNT - 1)
    }

    /** 用户固定下来的画面比例（-1 自动 / 0 适应 / 1 铺满 / 2 裁剪）；跟随 Prefs，重启仍在。 */
    var aspectManual by mutableStateOf(Prefs.aspectManual)

    /**
     * 固定画面比例：写内存 + 写 Prefs + 立刻生效。
     * 传 AspectRatioPolicy.MANUAL_NONE 就是恢复自动。
     */
    fun fixAspectManual(idx: Int) {
        val m = AspectRatioPolicy.clampManual(idx)
        aspectManual = m
        Prefs.aspectManual = m
        if (m != AspectRatioPolicy.MANUAL_NONE) setAspect(m)
        notify(if (m == AspectRatioPolicy.MANUAL_NONE) "画面比例已恢复自动" else "画面比例已固定：${AspectRatioPolicy.label(m)}")
    }

    /** 点「比例·…」：切到下一档并固定下来，以后启动、换片、转屏都用这一档。 */
    fun cycleAspect() {
        val nextIdx = AspectRatioPolicy.next(aspectIdx)
        aspectManual = nextIdx
        Prefs.aspectManual = nextIdx
        aspectIdx = nextIdx
        toast = AspectRatioPolicy.cycleToast(nextIdx, usingVlc)
    }

    /** 睡眠定时：min>0 到点暂停；min=0 关闭。 */
    fun setSleepMinutes(min: Int) {
        if (min <= 0) {
            sleepEndAt = 0L; sleepAtTrackEnd = false; sleepStopId = -1L; sleepRemainSec = 0L; sleepPresetMin = 0
            toast = "睡眠定时已关闭"
        } else {
            sleepEndAt = System.currentTimeMillis() + min * 60_000L
            sleepAtTrackEnd = false; sleepStopId = -1L; sleepRemainSec = min * 60L; sleepPresetMin = min
            toast = "睡眠定时：$min 分钟后暂停播放"
        }
    }

    /** 睡眠定时：播完当前这一条就停（对标 One Player“播完当前首”）。 */
    fun setSleepAtTrackEnd() {
        if (playingId <= 0) { toast = "当前没有在播放的内容"; return }
        sleepAtTrackEnd = true; sleepEndAt = 0L; sleepRemainSec = 0L; sleepPresetMin = 0; sleepStopId = playingId
        toast = "睡眠定时：播完当前这${if (playingKind == 2) "个视频" else "首"}后暂停"
    }

    fun sleepLabel(): String = SleepTimerPolicy.label(sleepEndAt, System.currentTimeMillis(), sleepAtTrackEnd)

    // ---------- 智能跳过片头片尾：取当前生效标记 / 记片头 / 记片尾 / 清除 ----------

    /** 取当前条目的生效标记：本片标记优先，其次同文件夹剧集共用标记；没设过=0（不自动跳）。 */
    private fun refreshSkipMarks(item: MediaItem?) {
        lastSkipItem = -1L
        if (item == null || item.kind != 2) { introMarkMs = 0L; outroMarkMs = 0L; return }
        introMarkMs = SkipMarkPolicy.effectiveIntro(Prefs.itemIntro(item.id), Prefs.seriesIntro(item.folder))
        outroMarkMs = SkipMarkPolicy.effectiveOutro(Prefs.itemOutro(item.id), Prefs.seriesOutro(item.folder))
    }

    /** 把当前进度记为片头结束点：本片记住，同时写入同文件夹剧集共用标记。 */
    fun markIntroHere() {
        val item = currentItem()
        if (item == null || item.kind != 2) { toast = "只有视频能设片头片尾"; return }
        if (!SkipMarkPolicy.canMarkIntro(position, duration)) {
            toast = "当前位置不能设片头：至少播到 1 秒，且离结尾还要有 5 秒以上"; return
        }
        introMarkMs = position
        if (outroMarkMs > 0 && !SkipMarkPolicy.validOutro(outroMarkMs, introMarkMs, duration)) outroMarkMs = 0L
        Prefs.setItemIntro(item.id, position)
        Prefs.setSeriesIntro(item.folder, position)
        lastSkipItem = item.id   // 当前这一条刚手动定的位置，不再自动往前跳
        toast = "已记住片头结束点 ${fmtMs(position)}（同文件夹剧集共用）"
    }

    /** 把当前进度记为片尾开始点：本片记住，同时写入同文件夹剧集共用标记。 */
    fun markOutroHere() {
        val item = currentItem()
        if (item == null || item.kind != 2) { toast = "只有视频能设片头片尾"; return }
        if (!SkipMarkPolicy.canMarkOutro(position, introMarkMs, duration)) {
            toast = "当前位置不能设片尾：要在片头结束点之后至少 10 秒，且离结尾还要有 5 秒以上（片头=${if (introMarkMs > 0) fmtMs(introMarkMs) else "未设"}）"; return
        }
        outroMarkMs = position
        Prefs.setItemOutro(item.id, position)
        Prefs.setSeriesOutro(item.folder, position)
        toast = "已记住片尾开始点 ${fmtMs(position)}，播到这里自动跳下一条"
    }

    /** 清除当前条目及同文件夹的片头片尾标记（恢复不自动跳）。 */
    fun clearSkipMarksHere() {
        val item = currentItem() ?: return
        Prefs.clearSkipMarks(item.id, item.folder)
        introMarkMs = 0L; outroMarkMs = 0L; lastSkipItem = -1L
        toast = "已清除本片和同文件夹的片头片尾标记，不再自动跳过"
    }

    fun currentItem(): MediaItem? = items.firstOrNull { it.id == playingId }

    /**
     * 退出视频播放页（返回键、左上角关闭、点底部页签）。
     * 规矩：视频只要离开播放界面就暂停并存进度，不允许退到别的页面还在放；
     * 音乐不吃这条，音乐退到后台继续听是正常用法。
     */
    fun closeVideo() {
        showVideo = false
        if (PlaybackLeavePolicy.pauseOnLeave(playingKind) && pauseVideoOnBackground()) {
            toast = PlaybackLeavePolicy.leaveHint(playingKind)
        }
    }

    /** 底部页签切换：切页就停视频（页签本身在播放页之外，用同一规则）。 */
    fun onTabSwitch() {
        if (PlaybackLeavePolicy.pauseOnTabSwitch(playingKind)) pauseVideoOnBackground()
    }

    /** 视频暂停状态下点回播放页/小窗：接着播，不从头上开始。 */
    private fun resumeVideoIfPaused() {
        if (playingKind != 2) return
        if (usingVlc) {
            if (vlc?.isPlaying() != true) runCatching { vlc?.toggle() }
        } else {
            controller?.takeIf { it.playbackState != Player.STATE_ENDED }?.play()
        }
    }

    private fun startTicker() {
        viewModelScope.launch {
            while (true) {
                delay(400)
                checkWebOverlayTimeout()
                // 框架第 5 条：定时自查更新/资源（6 小时一次，与启动自查同一互斥守卫）
                val mono = SystemClock.elapsedRealtime()
                if (Prefs.autoCheckUpdate && mono - lastAutoCheckAt >= AUTO_CHECK_INTERVAL_MS) {
                    lastAutoCheckAt = mono
                    checkUpdate(manual = false)
                }
                // A-B 复读（音乐/视频通用，两引擎通用）：播到 B 点跳回 A 点
                if (ABRepeatPolicy.shouldLoop(abStage, position, abA, abB)) seekTo(abA)
                // 睡眠定时：到点暂停
                if (sleepEndAt > 0L) {
                    val nowWall = System.currentTimeMillis()
                    val rem = SleepTimerPolicy.remainSec(sleepEndAt, nowWall)
                    if (sleepRemainSec != rem) sleepRemainSec = rem
                    if (SleepTimerPolicy.shouldFire(sleepEndAt, nowWall)) {
                        sleepEndAt = 0L; sleepRemainSec = 0L; sleepPresetMin = 0
                        if (isPlaying) togglePlay()
                        toast = "睡眠定时到，已暂停播放"
                    }
                }
                // 睡眠定时“播完当前首”：ExoPlayer 自动切到下一条时暂停（手动切歌已在 next/previous 里清掉标记）
                if (sleepAtTrackEnd && sleepStopId > 0 && playingId > 0 && playingId != sleepStopId) {
                    sleepAtTrackEnd = false; sleepStopId = -1L; sleepPresetMin = 0
                    if (usingVlc) runCatching { if (vlc?.isPlaying() == true) vlc?.toggle() } else controller?.pause()
                    toast = "已播完当前内容，睡眠定时停止播放"
                }
                if (usingVlc) {
                    val v = vlc ?: continue
                    position = v.positionMs()
                    val len = v.durationMs()
                    if (len > 0) duration = len
                    val playingNow = v.isPlaying()
                    if (isPlaying != playingNow) isPlaying = playingNow
                    if (playingNow) maybeSavePosition(position, duration)
                    // 片头片尾跳过（VLC 引擎路径，规则同 ExoPlayer）
                    if (Prefs.skipEnabled && playingNow && playingKind == 2 && duration > 0) {
                        if (SkipMarkPolicy.shouldSkipIntro(position, introMarkMs, duration, lastSkipItem == playingId)) {
                            v.seekTo(introMarkMs)
                            lastSkipItem = playingId
                            toast = "已跳过片头到 ${fmtMs(introMarkMs)}"
                        } else if (SkipMarkPolicy.shouldSkipOutro(position, outroMarkMs, introMarkMs, duration)) {
                            vlcAdvance(auto = true)
                            lastSkipItem = -1L
                        }
                    }
                    continue
                }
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
                        refreshSkipMarks(it0)
                    }
                    lastSkipItem = -1L
                    // ExoPlayer 自动切到下一首时，也要记播放次数/最近播放
                    if (c.isPlaying) trackStarted(id)
                }
                if (c.isPlaying) maybeSavePosition(position, duration)
                // 片头片尾跳过（只对视频、只在播放中）
                if (Prefs.skipEnabled && c.isPlaying && playingKind == 2 && duration > 0) {
                    val curPos = c.currentPosition
                    if (SkipMarkPolicy.shouldSkipIntro(curPos, introMarkMs, duration, lastSkipItem == id)) {
                        c.seekTo(introMarkMs)
                        lastSkipItem = id
                        toast = "已跳过片头到 ${fmtMs(introMarkMs)}"
                    } else if (SkipMarkPolicy.shouldSkipOutro(curPos, outroMarkMs, introMarkMs, duration)) {
                        saveNow()
                        c.seekToNextMediaItem()
                        lastSkipItem = -1L
                    }
                }
            }
        }
    }

    // ---------- 播放记录 / 续播 ----------

    /** 一条开始播放：播放次数 +1、记最近播放时间，内存同步刷新（不整表重查）。 */
    private fun trackStarted(id: Long) {
        if (id <= 0 || id == playCountedId) return
        playCountedId = id
        lastSavedAt = 0L
        lastSavedPos = -1L
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.markPlayed(id) }
            val now = System.currentTimeMillis()
            items = items.map {
                if (it.id == id) it.copy(playCount = it.playCount + 1, lastPlayed = now, lastPositionMs = 0L) else it
            }
        }
    }

    /** 播放中每 3 秒且进度变了 1.2 秒以上，记一次进度（供“继续播放”和续播用）。 */
    private fun maybeSavePosition(pos: Long, dur: Long) {
        val id = playingId
        if (id <= 0) return
        val now = System.currentTimeMillis()
        if (now - lastSavedAt < 3000L) return
        if (lastSavedPos >= 0 && kotlin.math.abs(pos - lastSavedPos) < 1200L) return
        lastSavedAt = now
        lastSavedPos = pos
        val toSave = ResumePolicy.positionToSave(pos, dur)
        viewModelScope.launch { withContext(Dispatchers.IO) { db.updatePosition(id, toSave) } }
    }

    /** 立刻把当前进度写库（暂停、顺序播到末尾、退出时调用）。 */
    private fun saveNow() {
        val id = playingId
        if (id <= 0) return
        val pos = if (usingVlc) (vlc?.positionMs() ?: 0L) else (controller?.currentPosition ?: 0L)
        val dur = if (usingVlc) (vlc?.durationMs() ?: 0L) else (controller?.duration ?: 0L)
        lastSavedAt = System.currentTimeMillis()
        lastSavedPos = pos
        val toSave = ResumePolicy.positionToSave(pos, dur)
        viewModelScope.launch { withContext(Dispatchers.IO) { db.updatePosition(id, toSave) } }
    }

    // ---------- 资源覆盖层（框架第 10 条：appReady 握手 + 10 秒超时回滚） ----------


    /** UI 首帧就绪握手；10 秒内调用则确认 web.json 覆盖层生效。 */
    fun appReady() {
        uiReady = true
        if (!Prefs.webOverlayPending) return
        if (OverlayReadyPolicy.shouldMarkReady(true, true)) confirmOverlayReady()
    }

    private fun confirmOverlayReady() {
        val cfg = runCatching { Updater.webConfig(getApplication()) }.getOrNull()
        val ver = cfg?.optInt("version", 0) ?: 0
        Prefs.webContentVersion = ver
        Prefs.webContentVersionName = cfg?.optString("versionName")?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
        Prefs.overlayApkVersion = BuildConfig.VERSION_NAME
        Prefs.webOverlayPending = false
        if (cfg != null) applyWebConfig(cfg)
    }

    /**
     * 覆盖层握手成功后才把 web.json 的参数真正用到运行时（轻量更新落地）：
     * playDefaults（片头片尾/默认播放模式/默认倍速）、categorySortPreset（分类维度顺序）、mediaSources（在线源地址）。
     */
    private fun applyWebConfig(cfg: JSONObject) {
        try {
            cfg.optJSONObject("playDefaults")?.let { pd ->
                if (pd.has("introSkipSeconds")) Prefs.introSkipSec = pd.optInt("introSkipSeconds", Prefs.introSkipSec)
                if (pd.has("outroSkipSeconds")) Prefs.outroSkipSec = pd.optInt("outroSkipSeconds", Prefs.outroSkipSec)
                if (pd.has("defaultPlayMode")) {
                    val m = PlayMode.of(pd.optString("defaultPlayMode"))
                    playMode = m
                    Prefs.defaultPlayMode = m.name
                    applyPlayMode(m)
                }
                if (pd.has("defaultSpeed")) {
                    val sp = pd.optDouble("defaultSpeed", speed.toDouble()).toFloat().coerceIn(0.5f, 2.0f)
                    useSpeed(sp)
                }
            }
            cfg.optJSONArray("categorySortPreset")?.let { arr ->
                val dims = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { d -> d.isNotBlank() } }
                if (dims.isNotEmpty()) Prefs.categoryPreset = dims.joinToString(",")
            }
            cfg.optJSONArray("mediaSources")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optBoolean("enabled", true) && o.optString("id") == "archive_org") ArchiveOrg.applySourceConfig(o)
                }
            }
        } catch (_: Exception) { }
    }

    private fun checkWebOverlayTimeout() {
        if (!Prefs.webOverlayPending) return
        val elapsed = SystemClock.elapsedRealtime() - overlayStartAt
        if (OverlayReadyPolicy.shouldRollback(true, false, elapsed)) {
            val restored = Updater.rollbackWebConfig(getApplication())
            Prefs.webOverlayPending = false
            Prefs.webOverlayRollbacks = Prefs.webOverlayRollbacks + 1
            if (restored != null) {
                Prefs.webContentVersion = restored.optInt("version", 0)
                Prefs.webContentVersionName = restored.optString("versionName").takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
                toast = "资源覆盖层 10 秒内未就绪，已回滚到上一版资源"
            } else {
                Prefs.webContentVersion = 0
                Prefs.webContentVersionName = BuildConfig.VERSION_NAME
                toast = "资源覆盖层 10 秒内未就绪，已回滚到内置配置"
            }
        }
    }

    // ---------- 在线开源 ----------

    // ---------- 开源网络书库（在线页第三个页签） ----------

    /** 在线页是不是切到「书库」：true 时下面的音视频列表不显示。 */
    var booksMode by mutableStateOf(false)
    var bookQuery by mutableStateOf("")
    var bookResults by mutableStateOf<List<BookHit>>(emptyList())
    var bookLoading by mutableStateOf(false)
    var bookError by mutableStateOf("")
    /** 本次哪几家书库没连上：如实显示，不装作全网都有。 */
    var bookFailedSources by mutableStateOf<List<String>>(emptyList())

    fun switchOnlineBooks(on: Boolean) {
        if (booksMode == on) return
        booksMode = on
        if (on && bookResults.isEmpty() && !bookLoading) searchBooks(bookQuery)
    }

    fun searchBooks(query: String) {
        bookQuery = query
        bookLoading = true
        bookError = ""
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.IO) { OnlineBooks.search(query) }
                bookResults = r.hits
                bookFailedSources = r.failed
                if (r.hits.isEmpty()) {
                    bookError = if (r.failed.isEmpty()) "三家书库都没搜到，换个词试试（书名、作者、朝代）"
                    else "这次所有书库都没连上，换网络或过会儿再试"
                }
            } catch (e: Exception) {
                bookError = "搜书失败：${e.message}"
                bookResults = emptyList()
                bookFailedSources = emptyList()
            } finally {
                bookLoading = false
            }
        }
    }

    /**
     * 点一本书：下过的直接打开；没下过就下载（带进度）→ 记进本地书架 → 打开阅读器。
     * 只认公有领域/CC 的书库，不碰任何盗版站和网盘分享。
     */
    fun openOnlineBook(hit: BookHit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val prefix = BookSourcePolicy.safeName(hit.title) + "-" + hit.sourceId + "-"
            val existing = withContext(Dispatchers.IO) {
                File(app.filesDir, "online-books").listFiles()
                    ?.firstOrNull { it.isFile && it.name.startsWith(prefix) && !it.name.endsWith(".part") && it.length() > 1024 }
            }
            if (existing != null) {
                val path = "file://" + existing.absolutePath
                val old = withContext(Dispatchers.IO) { db.findByPath(path) }
                if (old != null) {
                    toast = "这本已经下过，直接打开"
                    openBook(old)
                    return@launch
                }
                withContext(Dispatchers.IO) { db.upsertAll(listOf(bookItemOf(existing, hit))) }
                refresh()
                val saved = withContext(Dispatchers.IO) { db.findByPath(path) }
                if (saved != null) openBook(saved)
                return@launch
            }
            if (progress != null) {
                toast = "正在下另一本，等这个完成"
                return@launch
            }
            progress = ProgressUi(title = "下载：${hit.title}", line = "正在连 ${hit.sourceLabel}")
            try {
                val f = OnlineBooks.download(app, hit) { done, total ->
                    withContext(Dispatchers.Main) {
                        progress = progress?.copy(
                            line = if (total > 0) "${sizeText(done)} / ${sizeText(total)}" else "已下 ${sizeText(done)}",
                            permille = if (total > 0) ((done * 1000) / total).toInt().coerceIn(0, 1000) else 0
                        )
                    }
                }
                val item = bookItemOf(f, hit)
                withContext(Dispatchers.IO) { db.upsertAll(listOf(item)) }
                refresh()
                val saved = withContext(Dispatchers.IO) { db.findByPath(item.path) } ?: item
                progress = progress?.copy(permille = 1000, done = true, line = "已存到本地书架（${sizeText(f.length())}）")
                delay(700)
                progress = null
                openBook(saved)
            } catch (e: Exception) {
                progress = null
                val msg = e.message ?: "未知错误"
                toast = "下载失败：$msg"
                bookError = "「${hit.title}」没下来：$msg"
            }
        }
    }

    /** 下载完的书按「本地文件（sourceType=1）」入本地书架，folder 标明来自哪家书库。 */
    private fun bookItemOf(f: File, hit: BookHit): MediaItem {
        val ext = f.extension.lowercase()
        return MediaItem(
            kind = 3,
            sourceType = 1,
            title = hit.title,
            artist = hit.author.ifBlank { "作者未标注" },
            album = hit.sourceLabel,
            path = "file://" + f.absolutePath,
            folder = "在线书库·${BookSourcePolicy.label(hit.sourceId)}",
            size = f.length(),
            container = ext,
            searchBlob = MediaClassifyPolicy.searchBlob(hit.title, hit.author),
            parseStatus = if (BookPolicy.canOpen(ext)) "OK" else "NO_PARSER"
        )
    }

    private fun sizeText(bytes: Long): String = when {
        bytes <= 0 -> "0B"
        bytes < 1024 -> "${bytes}B"
        bytes < 1024 * 1024 -> String.format(Locale.ROOT, "%.0fKB", bytes / 1024.0)
        else -> String.format(Locale.ROOT, "%.1fMB", bytes / 1024.0 / 1024.0)
    }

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
        if (onlineVideo == video && (onlineResults.isNotEmpty() || onlineLoading)) return
        onlineVideo = video
        onlineResults = emptyList()
        onlineError = ""
        onlineSearch(onlineQuery)
    }

    /** 首次进在线页自动拉一批热门开源条目（空查询按下载量排）。 */
    fun ensureOnlineLoaded() {
        if (onlineLoading || onlineResults.isNotEmpty() || onlineError.isNotBlank()) return
        onlineSearch(onlineQuery)
    }

    /**
     * 自己贴地址直接播：软件不猜源站结构，地址给什么就用 VLC 兼容引擎播什么。
     * 支持 http/https 直链、HLS(m3u8)、RTSP/RTMP 与局域网地址；播放记录按在线条目存一条，可删。
     */
    fun playOnlineUrl(raw: String) {
        val url = raw.trim()
        if (!UrlSourcePolicy.isValid(url)) {
            toast = "地址不对：要用 http:// https:// rtsp:// rtmp:// 开头，中间不能有空格"
            return
        }
        val kind = if (UrlSourcePolicy.looksVideo(url)) 2 else 1
        val title = UrlSourcePolicy.titleOf(url)
        val host = UrlSourcePolicy.hostOf(url)
        val m = MediaItem(
            kind = kind,
            sourceType = 3,
            title = title,
            artist = host,
            album = "自定义地址",
            path = url,
            container = UrlSourcePolicy.containerOf(url),
            durationBucket = MediaClassifyPolicy.durationBucket(0L, kind),
            // 协议/封装没人保证 Exo 都能吃，统一交给 VLC
            engine = MediaDecodePolicy.ENGINE_VLC,
            searchBlob = MediaClassifyPolicy.searchBlob(title, host)
        )
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val exist = db.findByPath(url)
                if (exist != null) {
                    exist
                } else {
                    db.upsertAll(listOf(m))
                    db.findByPath(url) ?: m
                }
            }
            refresh()
            val one = listOf(saved)
            queueItems = one
            dispatchPlay(one, 0)
            if (saved.kind == 2) showVideo = true
            toast = "正在用兼容引擎打开：$title"
        }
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
                durationMs = resolved.durationMs,
                durationBucket = MediaClassifyPolicy.durationBucket(resolved.durationMs, if (resolved.video) 2 else 1),
                engine = MediaDecodePolicy.route(MediaDecodePolicy.containerOf("x." + resolved.ext), "", "", false),
                searchBlob = MediaClassifyPolicy.searchBlob(resolved.title, resolved.creator)
            )
            val saved = withContext(Dispatchers.IO) {
                db.upsertAll(listOf(m))
                db.findByPath(m.path)
            }
            if (saved != null) {
                refresh()
                // 刚解析出来的是最新直链，直接播，不再二次解析
                val one = listOf(saved)
                queueItems = one
                dispatchPlay(one, 0)
                if (saved.kind == 2) showVideo = true
            }
            toast = ""
        }
    }

    /** 缓存到本地：断点续传 → 大小校验 → 入库（sourceType=2），离线可检索播放。 */
    fun cacheOnline(track: OnlineTrack) {
        // 规则：在线内容只有开源音乐允许下载，视频一律只在线播放
        if (!CacheDownloadPolicy.canDownload(track.video)) {
            toast = CacheDownloadPolicy.denyReason(track.video)
            return
        }
        if (cacheBusy) { toast = "已有缓存在进行中"; return }
        cacheBusy = true
        progress = ProgressUi(title = "缓存：${track.title}", line = "正在解析直链…")
        viewModelScope.launch {
            try {
                val resolved = ArchiveOrg.resolve(track) ?: throw java.io.IOException("解析直链失败")
                if (!CacheDownloadPolicy.canDownload(resolved.video)) throw java.io.IOException(CacheDownloadPolicy.denyReason(resolved.video))
                val app = getApplication<Application>()
                val dir = File(cacheDirForDisplay()).apply { mkdirs() }
                // 文件名 = 标题 + 标识后 10 位，避免同名条目互相覆盖
                val idSuffix = safeName(track.identifier).takeLast(10)
                val fileName = safeName(resolved.title) + (if (idSuffix.isNotBlank()) "-$idSuffix" else "") + "." + resolved.ext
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
                // 下载是阻塞 IO（HttpURLConnection）：以前直接在 viewModelScope（主线程）里跑，
                // 一首歌几十 MB 会把界面卡住、进度也不刷新。这里整体挪到 IO 线程。
                try {
                    withContext(Dispatchers.IO) {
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
                        if (!part.renameTo(target)) throw java.io.IOException("缓存文件落盘失败")
                    }
                } catch (e: Exception) {
                    // 失败不留半截 .part，免得下次续传拿错长度
                    runCatching { part.delete() }
                    throw e
                }
                val m = MediaItem(
                    kind = if (resolved.video) 2 else 1,
                    sourceType = 2,
                    title = resolved.title,
                    artist = resolved.creator,
                    album = resolved.license,
                    path = target.absolutePath,
                    size = target.length(),
                    container = resolved.ext,
                    durationMs = resolved.durationMs,
                    durationBucket = MediaClassifyPolicy.durationBucket(resolved.durationMs, if (resolved.video) 2 else 1),
                    engine = MediaDecodePolicy.route(MediaDecodePolicy.containerOf(target.name), "", "", false),
                    searchBlob = MediaClassifyPolicy.searchBlob(resolved.title, resolved.creator, "离线缓存")
                )
                val evicted = withContext(Dispatchers.IO) {
                    db.upsertAll(listOf(m))
                    enforceCacheBudget(target.absolutePath)
                }
                refresh()
                progress = progress?.copy(permille = 1000, done = true, line = "已缓存：" + UpdateProgressPolicy.humanSize(target.length()))
                delay(UpdateProgressPolicy.MIN_COMPLETION_HOLD_MS)
                progress = null
                toast = "缓存完成，可在「离线缓存」里找到" +
                    if (evicted > 0) "；超出 ${Prefs.cacheMaxMb}MB 上限，已按最久未用清理 $evicted 个旧缓存" else ""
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

    /** 缓存上限清理：超出设置上限时按“最久未用”删旧缓存文件（跳过刚下的和正在播的），须在 IO 线程调用。 */
    private fun enforceCacheBudget(keepPath: String): Int {
        val limit = Prefs.cacheMaxMb.toLong() * 1024L * 1024L
        val cached = db.all().filter { it.sourceType == 2 }.sortedWith(compareBy({ it.lastPlayed }, { it.id }))
        var total = cached.sumOf { it.size }
        if (total <= limit) return 0
        val dir = cacheDirForDisplay()
        var n = 0
        for (m in cached) {
            if (total <= limit) break
            if (m.path == keepPath || m.id == playingId) continue
            if (MediaDeletePolicy.isSafeCacheFile(dir, m.path)) runCatching { File(m.path).delete() }
            db.remove(m.id)
            total -= m.size
            n++
        }
        return n
    }

    // ---------- 离线缓存管理 / 删除 ----------

    /** 离线缓存存放目录的绝对路径（展示给用户看）。 */
    fun cacheDirForDisplay(): String = CacheDownloadPolicy.cacheDir(getApplication<Application>().filesDir.absolutePath)

    /** 已下载到本地的离线内容（只有音乐能下载，全部为 sourceType=2）。 */
    fun cachedItems(): List<MediaItem> = items.filter { it.sourceType == 2 }.sortedByDescending { it.id }

    fun cachedTotalBytes(): Long = cachedItems().sumOf { it.size }

    /** 点删除按钮：先挂起，由 UI 弹确认框。本地视频也走这条路，真删由系统弹窗确认。 */
    fun askDelete(item: MediaItem) {
        if (!MediaDeletePolicy.canDelete(item.kind, item.sourceType)) {
            toast = "这条不能从 App 里删"
            return
        }
        pendingDelete = item
    }

    fun cancelDelete() { pendingDelete = null }

    /**
     * 确认删除：
     * - 本地媒体库条目（content://）→ 返回系统删除确认的 IntentSender，由界面拉起；用户同意后回调 finishSystemDelete(true)
     * - 离线缓存（filesDir/cache_media 下的文件）→ 校验在缓存目录内后直接删文件 + 删库，返回 null
     * - 在线播放记录（仅 http 地址，无本地文件）→ 只删库，返回 null
     */
    fun confirmDelete(item: MediaItem): IntentSender? {
        pendingDelete = null
        deletingItem = item
        val app = getApplication<Application>()
        // 电子书是 SAF 文档（系统「打开文件夹」授权来的），不能塞给 MediaStore 删：
        // 书架上的删除只把这条记录移除，手机里的文件原样不动，想删文件去文件管理器。
        if (item.kind == BookPolicy.KIND_BOOK) {
            viewModelScope.launch(Dispatchers.IO) { runCatching { db.remove(item.id) } }
            items = items.filter { it.id != item.id }
            deletingItem = null
            toast = "已从书架移除（文件还在手机里）"
            return null
        }
        return when (MediaDeletePolicy.modeOf(item.sourceType, item.path)) {
            MediaDeletePolicy.MODE_SYSTEM_REQUEST -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching {
                        MediaStore.createDeleteRequest(app.contentResolver, listOf(Uri.parse(item.path))).intentSender
                    }.getOrElse {
                        deletingItem = null
                        toast = "系统不接受删除请求：${it.message}"
                        null
                    }
                } else {
                    // Android 10 及以下：有存储权限时直接让 MediaStore 删
                    val deleted = runCatching {
                        app.contentResolver.delete(Uri.parse(item.path), null, null) > 0
                    }.getOrDefault(false)
                    if (deleted) finishDelete(item) else {
                        deletingItem = null
                        toast = "系统拒绝删除该文件"
                    }
                    null
                }
            }
            MediaDeletePolicy.MODE_FILE -> {
                val f = File(item.path.removePrefix("file://"))
                val allowed = if (item.sourceType == 2) {
                    MediaDeletePolicy.isSafeCacheFile(cacheDirForDisplay(), f.absolutePath)
                } else {
                    true
                }
                if (!allowed) {
                    deletingItem = null
                    toast = "该文件不在离线缓存目录内，已拒绝删除"
                    return null
                }
                val gone = runCatching { !f.exists() || f.delete() }.getOrDefault(false)
                if (gone) finishDelete(item) else {
                    deletingItem = null
                    toast = "文件删除失败（可能被占用或没有权限）"
                }
                null
            }
            else -> {
                finishDelete(item)
                null
            }
        }
    }

    /** 系统删除确认弹窗返回（RESULT_OK = 用户同意删了）。 */
    fun finishSystemDelete(approved: Boolean) {
        val item = deletingItem
        deletingItem = null
        if (item == null) return
        if (!approved) { toast = "已取消删除"; return }
        finishDelete(item)
    }

    private fun finishDelete(item: MediaItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.remove(item.id) }
            if (playingId == item.id) stopPlaybackForDelete()
            queueItems = queueItems.filter { it.id != item.id }
            items = withContext(Dispatchers.IO) { db.all() }
            toast = "已删除：${item.title}"
        }
    }

    /** 正在播的条目被删了：停播并清掉底部播放条/视频页/音乐页。 */
    private fun stopPlaybackForDelete() {
        if (usingVlc) {
            runCatching { vlc?.stop() }
        } else {
            runCatching { controller?.stop() }
            runCatching { controller?.clearMediaItems() }
        }
        usingVlc = false
        isPlaying = false
        playingId = -1
        playingTitle = ""
        playingKind = 0
        position = 0L
        duration = 0L
        nowPlayingOpen = false
        showVideo = false
    }

    // ---------- 更新 ----------

    fun checkUpdate(manual: Boolean) {
        if (!updateGuard.tryEnter(UpdateGuard.CHECKING)) {
            if (manual) {
                toast = updateGuard.busyLabel() + "，请稍等"
                if (checkState is CheckState.Idle) checkState = CheckState.Checking
            }
            return
        }
        checkState = CheckState.Checking
        if (manual) toast = "正在检查更新（6 个源并行）…"
        viewModelScope.launch {
            try {
                val current = BuildConfig.VERSION_CODE
                val report = Updater.checkLatestReport(current)
                checkReport = report
                val info = report.best
                checkState = when {
                    info == null -> CheckState.Failed(report.summary)
                    info.versionCode > current -> CheckState.Found(info.version)
                    report.stale -> CheckState.Stale(info.version)
                    else -> CheckState.Latest(info.version)
                }
                if (info != null && info.versionCode > current) {
                    newVersion = info
                } else {
                    // 手动点却没新版：把六个源的真实结果摊开给用户看，不再只留一条一闪而过的 toast
                    if (manual) diagOpen = true
                    if (manual) toast = report.summary
                }
                if (info == null) return@launch
                // 资源热更新（源配置/分类/默认参数）：只拉解释型 JSON，写入后标记 pending
                val webVer = Updater.syncWebConfig(
                    getApplication(), Prefs.webContentVersion, Prefs.webContentVersionName,
                    BuildConfig.VERSION_NAME, info.version
                )
                if (webVer != null && webVer > Prefs.webContentVersion) {
                    Prefs.webOverlayPending = true
                    overlayStartAt = SystemClock.elapsedRealtime()
                    if (uiReady) confirmOverlayReady()   // UI 已就绪，直接握手成功；否则等 appReady()，10 秒不握手就回滚
                    else toast = "已拉取资源热更新 v$webVer"
                }
            } catch (e: Exception) {
                checkState = CheckState.Failed(e.message ?: e.javaClass.simpleName)
                if (manual) {
                    diagOpen = true
                    toast = "检查更新失败：${e.message}"
                }
            } finally {
                updateGuard.exit(UpdateGuard.CHECKING)
            }
        }
    }

    /** 手机连不上 GitHub 系域名时的兜底：用系统浏览器打开发布页手动下载。 */
    fun openReleasePage() {
        runCatching {
            val i = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://github.com/zfdtyjx/qiusuo-media-releases/releases")
            )
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(i)
        }.onFailure { toast = "没有可用的浏览器，手动访问 github.com/zfdtyjx/qiusuo-media-releases" }
    }

    /** 设置页/关于页那一行的状态小字，UI 直接读这个字符串。 */
    fun checkStateText(): String {
        val auto = if (Prefs.autoCheckUpdate) "自动检查已开" else "自动检查已关"
        return when (val s = checkState) {
            is CheckState.Idle -> "当前 ${BuildConfig.VERSION_NAME} · $auto"
            is CheckState.Checking -> "正在检查（6 个源并行，最多约 6 秒）…"
            is CheckState.Latest -> "已是最新 ${s.version} · 点此再查"
            is CheckState.Stale -> "源只返回 ${s.version}（比本机旧）· 点此看详情"
            is CheckState.Failed -> "检查失败 · 点此看每个源的原因"
            is CheckState.Found -> "发现新版本 ${s.version} · 点此安装"
        }
    }

    /**
     * 下载并安装更新。
     * 必须由调用方显式传 info：旧代码是 UpdateDialog 先 clearNewVersion() 再调 downloadUpdate()，
     * 而 downloadUpdate() 取 newVersion 时已经是 null，直接 return —— 于是点了「下载并安装」
     * 既不弹进度、也不发请求，用户看到的就是"整个更新毫无反应"。
     */
    fun downloadUpdate(info: Updater.UpdateInfo? = newVersion) {
        val target = info ?: run {
            toast = "没有可下载的版本信息，请重新点「检查更新」"
            return
        }
        if (!updateGuard.tryEnter(UpdateGuard.DOWNLOADING)) {
            toast = updateGuard.busyLabel() + "，请稍等"
            return
        }
        progress = ProgressUi(title = "下载新版本 ${target.version}", line = "正在连接…")
        viewModelScope.launch {
            try {
                val apk = Updater.download(getApplication(), target) { p, line ->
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
        if (Prefs.webOverlayPending) return "资源覆盖层待握手"
        val o = Updater.webConfig(getApplication()) ?: return "资源为内置默认（未拉取过覆盖层）"
        val rb = if (Prefs.webOverlayRollbacks > 0) " · 已回滚 ${Prefs.webOverlayRollbacks} 次" else ""
        val name = o.optString("versionName").takeIf { it.isNotBlank() }
        return "资源版本 ${if (name != null) name else "v" + o.optInt("version", 0)}（绑定安装包 ${Prefs.overlayApkVersion.ifBlank { BuildConfig.VERSION_NAME }}）$rb"
    }

    fun suggestionFor(model: String): String = MediaClassifyPolicy.guessTitle(model)

    private fun safeName(s: String): String =
        s.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80).ifBlank { "media" }

    override fun onCleared() {
        // 这里是主线程：以前直接 db.updatePosition 写 SQLite，库大或机器忙时会卡住退出/转场（ANR 边缘）。
        // 改成抓完进度就丢到后台线程写，写的是同一个 .part 之外的普通行，不会影响退出。
        runCatching {
            val id = playingId
            if (id > 0) {
                val pos = if (usingVlc) (vlc?.positionMs() ?: 0L) else (controller?.currentPosition ?: 0L)
                val dur = if (usingVlc) (vlc?.durationMs() ?: 0L) else (controller?.duration ?: 0L)
                val toSave = ResumePolicy.positionToSave(pos, dur)
                Thread { runCatching { db.updatePosition(id, toSave) } }.start()
            }
        }
        super.onCleared()
        runCatching { PlaybackService.releaseAudioEffect() }
        runCatching { vlc?.release() }
        runCatching { controller?.release() }
        runCatching { future.cancel(true) }
    }

    companion object {
        /** 定时自查更新/资源的间隔（6 小时）。 */
        private const val AUTO_CHECK_INTERVAL_MS = 6L * 3600L * 1000L

        /** 判定“已缓存过”的最小字节数，避免把残片当成品。 */
        private const val MIN_CACHED_BYTES = 64L * 1024
    }
}
