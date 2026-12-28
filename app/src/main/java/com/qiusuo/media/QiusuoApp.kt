package com.qiusuo.media

import android.app.Application
import android.content.Context
import android.content.SharedPreferences

class QiusuoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
        // 每次启动清掉上次留下的历史安装包（cacheDir/update 下每版一个 60~70MB，装完不删会一路累积）
        Thread {
            runCatching { com.qiusuo.media.update.Updater.cleanOldPackages(this) }
        }.apply { isDaemon = true }.start()
    }

    companion object {
        lateinit var instance: QiusuoApp
            private set
    }
}

/** 设置项集中存放，UI 与数据层都只通过这里读写（DataStore 的简化实现，自用足够）。 */
object Prefs {
    private const val FILE = "qiusuo_prefs"
    private lateinit var sp: SharedPreferences

    const val KEY_INTRO = "intro_skip_sec"
    const val KEY_OUTRO = "outro_skip_sec"
    const val KEY_SKIP_ENABLED = "skip_enabled"
    const val KEY_PLAY_MODE = "default_play_mode"
    const val KEY_VIDEO_LOOP_ONE = "video_loop_one"
    const val KEY_CACHE_MAX_MB = "cache_max_mb"
    const val KEY_AUTO_UPDATE = "auto_check_update"
    const val KEY_WEB_VERSION = "web_content_version"
    const val KEY_WEB_PENDING = "web_overlay_pending"
    const val KEY_WEB_ROLLBACKS = "web_overlay_rollbacks"
    const val KEY_AUDIO_EFFECT = "audio_effect_preset"
    const val KEY_WEB_VERSION_NAME = "web_content_version_name"
    const val KEY_OVERLAY_APK = "overlay_apk_version"
    const val KEY_CATEGORY_PRESET = "category_preset"
    const val KEY_LAST_SCAN = "last_scan_at"
    const val KEY_ASPECT_MANUAL = "aspect_manual"
    const val KEY_PLAYER_BRIGHTNESS = "player_brightness"
    const val KEY_READER_FONT = "reader_font_sp"
    const val KEY_BOOK_TREES = "book_trees"

    fun init(context: Context) {
        sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    var introSkipSec: Int
        get() = sp.getInt(KEY_INTRO, 15)
        set(v) = sp.edit().putInt(KEY_INTRO, v.coerceIn(0, 600)).apply()

    var outroSkipSec: Int
        get() = sp.getInt(KEY_OUTRO, 10)
        set(v) = sp.edit().putInt(KEY_OUTRO, v.coerceIn(0, 600)).apply()

    var skipEnabled: Boolean
        get() = sp.getBoolean(KEY_SKIP_ENABLED, true)
        set(v) = sp.edit().putBoolean(KEY_SKIP_ENABLED, v).apply()

    var defaultPlayMode: String
        get() = sp.getString(KEY_PLAY_MODE, "LOOP_ALL") ?: "LOOP_ALL"
        set(v) = sp.edit().putString(KEY_PLAY_MODE, v).apply()

    /**
     * 视频播完是「自动下一集」还是「单集循环」，与音乐页的单曲循环/随机彻底分开。
     * 以前视频页的「自动下一集/单集循环」直接改全局 playMode，用户在音乐页点过单曲循环，
     * 视频播完就原地重播，表现就是「继续播放点了不接下一集」。
     */
    var videoLoopOne: Boolean
        get() = sp.getBoolean(KEY_VIDEO_LOOP_ONE, false)
        set(v) = sp.edit().putBoolean(KEY_VIDEO_LOOP_ONE, v).apply()

    /** 音效预设 id（standard/vocal/zunxiang/bass/immersive），默认标准。 */
    var audioEffect: String
        get() = sp.getString(KEY_AUDIO_EFFECT, "standard") ?: "standard"
        set(v) = sp.edit().putString(KEY_AUDIO_EFFECT, v).apply()

    var cacheMaxMb: Int
        get() = sp.getInt(KEY_CACHE_MAX_MB, 8192)
        set(v) = sp.edit().putInt(KEY_CACHE_MAX_MB, v.coerceIn(256, 65536)).apply()

    var autoCheckUpdate: Boolean
        get() = sp.getBoolean(KEY_AUTO_UPDATE, true)
        set(v) = sp.edit().putBoolean(KEY_AUTO_UPDATE, v).apply()

    /**
     * 用户固定下来的画面比例（0 适应 / 1 铺满 / 2 裁剪，-1 = 没设过按自动）。
     * 以前这个值只活在播放页的 remember 里，每次进播放页、每次启动都被自动档盖回去，用户调好的铺满白调。
     */
    var aspectManual: Int
        get() = com.qiusuo.media.domain.AspectRatioPolicy.clampManual(sp.getInt(KEY_ASPECT_MANUAL, com.qiusuo.media.domain.AspectRatioPolicy.MANUAL_NONE))
        set(v) = sp.edit().putInt(KEY_ASPECT_MANUAL, com.qiusuo.media.domain.AspectRatioPolicy.clampManual(v)).apply()

    /**
     * 播放页亮度（-1 = 跟随系统，0.01~1 = 用户自己滑到的值）。
     * 以前只写在窗口属性上，切下一集、重进播放页就回系统默认，亮度白调。
     */
    /** 阅读器字号（sp）：用户调过就记住，下次打开还是这个大小。 */
    var readerFontSp: Int
        get() = sp.getInt(KEY_READER_FONT, 18).coerceIn(12, 32)
        set(v) = sp.edit().putInt(KEY_READER_FONT, v.coerceIn(12, 32)).apply()

    /**
     * 授权过的书籍文件夹（SAF 目录树 URI）。
     * Android 13 起普通权限读不到 PDF/EPUB/TXT，只能让用户自己挑文件夹授权；
     * 记下来是为了「重新扫描本地」时能把新放进去的书一次收进来。
     */
    var bookTrees: Set<String>
        get() = sp.getStringSet(KEY_BOOK_TREES, emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet(KEY_BOOK_TREES, v).apply()

    fun addBookTree(uri: String) {
        if (uri.isBlank()) return
        bookTrees = bookTrees + uri
    }

    var playerBrightness: Float
        get() = com.qiusuo.media.domain.ScreenBrightnessPolicy.clamp(sp.getFloat(KEY_PLAYER_BRIGHTNESS, com.qiusuo.media.domain.ScreenBrightnessPolicy.FOLLOW_SYSTEM))
        set(v) = sp.edit().putFloat(KEY_PLAYER_BRIGHTNESS, com.qiusuo.media.domain.ScreenBrightnessPolicy.clamp(v)).apply()


    var webContentVersion: Int
        get() = sp.getInt(KEY_WEB_VERSION, 0)
        set(v) = sp.edit().putInt(KEY_WEB_VERSION, v).apply()

    /** 资源覆盖层已写入、还没等到 UI 的 appReady 握手（框架第 10 条）。 */
    var webOverlayPending: Boolean
        get() = sp.getBoolean(KEY_WEB_PENDING, false)
        set(v) = sp.edit().putBoolean(KEY_WEB_PENDING, v).apply()

    /** 当前生效的资源内容版本名（X.Y.Z；没有覆盖层时等于安装包版本）。 */
    var webContentVersionName: String
        get() = sp.getString(KEY_WEB_VERSION_NAME, "") ?: ""
        set(v) = sp.edit().putString(KEY_WEB_VERSION_NAME, v).apply()

    /** 覆盖层绑定的安装包版本（APK 升级后与此不一致 → 旧覆盖层作废）。 */
    var overlayApkVersion: String
        get() = sp.getString(KEY_OVERLAY_APK, "") ?: ""
        set(v) = sp.edit().putString(KEY_OVERLAY_APK, v).apply()

    // ---- 智能跳过片头片尾标记：本片标记 + 同文件夹剧集共用标记（没设过=0，不瞎跳）----
    private const val MARK_PREFIX = "skip_mark_"
    private fun folderKey(folder: String) = Integer.toHexString(folder.hashCode())
    fun itemIntro(id: Long): Long = sp.getLong("${MARK_PREFIX}item_intro_$id", 0L)
    fun itemOutro(id: Long): Long = sp.getLong("${MARK_PREFIX}item_outro_$id", 0L)
    fun seriesIntro(folder: String): Long = if (folder.isBlank()) 0L else sp.getLong("${MARK_PREFIX}series_intro_${folderKey(folder)}", 0L)
    fun seriesOutro(folder: String): Long = if (folder.isBlank()) 0L else sp.getLong("${MARK_PREFIX}series_outro_${folderKey(folder)}", 0L)
    fun setItemIntro(id: Long, ms: Long) { sp.edit().putLong("${MARK_PREFIX}item_intro_$id", ms).apply() }
    fun setItemOutro(id: Long, ms: Long) { sp.edit().putLong("${MARK_PREFIX}item_outro_$id", ms).apply() }
    fun setSeriesIntro(folder: String, ms: Long) { if (folder.isNotBlank()) sp.edit().putLong("${MARK_PREFIX}series_intro_${folderKey(folder)}", ms).apply() }
    fun setSeriesOutro(folder: String, ms: Long) { if (folder.isNotBlank()) sp.edit().putLong("${MARK_PREFIX}series_outro_${folderKey(folder)}", ms).apply() }
    fun clearSkipMarks(id: Long, folder: String) {
        val e = sp.edit().remove("${MARK_PREFIX}item_intro_$id").remove("${MARK_PREFIX}item_outro_$id")
        if (folder.isNotBlank()) e.remove("${MARK_PREFIX}series_intro_${folderKey(folder)}").remove("${MARK_PREFIX}series_outro_${folderKey(folder)}")
        e.apply()
    }
    fun clearAllSkipMarks() {
        val e = sp.edit()
        sp.all.keys.filter { it.startsWith(MARK_PREFIX) }.forEach { e.remove(it) }
        e.apply()
    }

    /** 上次成功扫描本地媒体的时间（0=从没扫过）：只有首次启动才自动扫一遍，之后不再每次进 App 都扫。 */
    var lastScanAt: Long
        get() = sp.getLong(KEY_LAST_SCAN, 0L)
        set(v) = sp.edit().putLong(KEY_LAST_SCAN, v).apply()

    /** web.json 下发的分类维度顺序（逗号分隔，如 folder,duration,quality,format,source）。 */
    var categoryPreset: String
        get() = sp.getString(KEY_CATEGORY_PRESET, "") ?: ""
        set(v) = sp.edit().putString(KEY_CATEGORY_PRESET, v).apply()

    /** 覆盖层 10 秒未就绪被回滚的累计次数。 */
    var webOverlayRollbacks: Int
        get() = sp.getInt(KEY_WEB_ROLLBACKS, 0)
        set(v) = sp.edit().putInt(KEY_WEB_ROLLBACKS, v).apply()
}
