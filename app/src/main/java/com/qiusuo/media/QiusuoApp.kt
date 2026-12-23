package com.qiusuo.media

import android.app.Application
import android.content.Context
import android.content.SharedPreferences

class QiusuoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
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
    const val KEY_WIFI_ONLY = "wifi_only_cache"
    const val KEY_CACHE_MAX_MB = "cache_max_mb"
    const val KEY_AUTO_UPDATE = "auto_check_update"
    const val KEY_WEB_VERSION = "web_content_version"
    const val KEY_WEB_PENDING = "web_overlay_pending"
    const val KEY_WEB_ROLLBACKS = "web_overlay_rollbacks"
    const val KEY_AUDIO_EFFECT = "audio_effect_preset"
    const val KEY_WEB_VERSION_NAME = "web_content_version_name"
    const val KEY_OVERLAY_APK = "overlay_apk_version"
    const val KEY_CATEGORY_PRESET = "category_preset"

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

    /** 音效预设 id（standard/vocal/zunxiang/bass/immersive），默认标准。 */
    var audioEffect: String
        get() = sp.getString(KEY_AUDIO_EFFECT, "standard") ?: "standard"
        set(v) = sp.edit().putString(KEY_AUDIO_EFFECT, v).apply()

    var wifiOnlyCache: Boolean
        get() = sp.getBoolean(KEY_WIFI_ONLY, true)
        set(v) = sp.edit().putBoolean(KEY_WIFI_ONLY, v).apply()

    var cacheMaxMb: Int
        get() = sp.getInt(KEY_CACHE_MAX_MB, 8192)
        set(v) = sp.edit().putInt(KEY_CACHE_MAX_MB, v.coerceIn(256, 65536)).apply()

    var autoCheckUpdate: Boolean
        get() = sp.getBoolean(KEY_AUTO_UPDATE, true)
        set(v) = sp.edit().putBoolean(KEY_AUTO_UPDATE, v).apply()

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

    /** web.json 下发的分类维度顺序（逗号分隔，如 folder,duration,quality,format,source）。 */
    var categoryPreset: String
        get() = sp.getString(KEY_CATEGORY_PRESET, "") ?: ""
        set(v) = sp.edit().putString(KEY_CATEGORY_PRESET, v).apply()

    /** 覆盖层 10 秒未就绪被回滚的累计次数。 */
    var webOverlayRollbacks: Int
        get() = sp.getInt(KEY_WEB_ROLLBACKS, 0)
        set(v) = sp.edit().putInt(KEY_WEB_ROLLBACKS, v).apply()
}
