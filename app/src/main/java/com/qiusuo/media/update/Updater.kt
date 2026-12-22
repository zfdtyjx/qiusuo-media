package com.qiusuo.media.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.qiusuo.media.domain.CacheBudgetPolicy
import com.qiusuo.media.domain.HttpResumable
import com.qiusuo.media.domain.WebOverlayPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * 更新链路（遵循统一 12 条）：多源取最高版 → 完整包断点续传 → 大小 + SHA-256 校验 → 系统安装。
 * 资源类配置（源列表、分类、默认片头片尾）走 web.json 热更新，不下发原生代码。
 */
object Updater {

    private const val OWNER_REPO = "zfdtyjx/qiusuo-media-releases"
    const val VERSION_URL = "https://raw.githubusercontent.com/$OWNER_REPO/main/version.json"
    const val MIRROR_URL = "https://cdn.jsdelivr.net/gh/$OWNER_REPO@main/version.json"
    const val WEB_URL = "https://raw.githubusercontent.com/$OWNER_REPO/main/web.json"

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    data class UpdateInfo(
        val version: String,
        val versionCode: Int,
        val apkUrl: String,
        val size: Long,
        val sha256: String,
        val notes: String,
        val minAppVersion: String = "1.0.0"
    )

    private fun fetchText(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", "QiusuoMedia/1.0").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: ""
        }
    }

    private fun parseInfo(text: String): UpdateInfo? = try {
        val o = JSONObject(text)
        val v = o.optString("version")
        val url = o.optString("apkUrl")
        if (v.isBlank() || url.isBlank()) null else UpdateInfo(
            version = v,
            versionCode = o.optInt("versionCode", 0),
            apkUrl = url,
            size = o.optLong("size", 0),
            sha256 = o.optString("sha256", ""),
            notes = o.optString("notes", ""),
            minAppVersion = o.optString("minAppVersion", "1.0.0")
        )
    } catch (e: Exception) {
        null
    }

    /** 多源并行取最高版本，单源失败不影响；都没有返回 null。 */
    suspend fun checkLatest(): UpdateInfo? = withContext(Dispatchers.IO) {
        val results = mutableListOf<UpdateInfo>()
        for (u in listOf(VERSION_URL, MIRROR_URL)) {
            try {
                parseInfo(fetchText(u))?.let { results.add(it) }
            } catch (_: Exception) {
            }
        }
        results.maxByOrNull { it.versionCode }
    }

    /**
     * 资源热更新（框架第 10/11 条）：HTTPS → 大小/穿越/键白名单校验 → 写临时文件 → 重新解析确认 → 落盘。
     * 只在 version 大于 currentVersion 时覆盖；写入成功后由调用方置 pending，等 UI appReady 握手，10 秒不握手回滚。
     */
    suspend fun syncWebConfig(context: Context, currentVersion: Int): Int? = withContext(Dispatchers.IO) {
        return@withContext try {
            if (!WebOverlayPolicy.isHttps(WEB_URL)) return@withContext null
            val text = fetchText(WEB_URL)
            if (!WebOverlayPolicy.isAcceptable(WEB_URL, text)) return@withContext null
            val o = JSONObject(text)
            val keys = o.keys()
            while (keys.hasNext()) {
                if (!WebOverlayPolicy.isAllowedKey(keys.next())) return@withContext null
            }
            val ver = o.optInt("version", 0)
            if (ver <= currentVersion) return@withContext null
            val dir = File(context.filesDir, "content").apply { mkdirs() }
            val tmp = File(dir, "web.json.pending")
            tmp.writeText(text)
            JSONObject(tmp.readText())            // 落盘后重新解析一遍，确认不是坏文件
            val target = File(dir, "web.json")
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                return@withContext null
            }
            ver
        } catch (e: Exception) {
            null
        }
    }

    /** 覆盖层超时未就绪：删掉 web.json，退回 APK 内置默认配置（框架第 10 条回滚）。 */
    fun rollbackWebConfig(context: Context) {
        runCatching {
            val f = File(context.filesDir, "content/web.json")
            if (f.exists()) f.delete()
        }
    }

    /** 读取已热更新的 web.json（没有就用空对象）。 */
    fun webConfig(context: Context): JSONObject? = try {
        val f = File(context.filesDir, "content/web.json")
        if (f.exists()) JSONObject(f.readText()) else null
    } catch (e: Exception) {
        null
    }

    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (permille: Int, line: String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        val part = File(dir, "qiusuo-${info.version}.apk.part")
        val target = File(dir, "qiusuo-${info.version}.apk")
        if (target.exists() && target.length() == info.size) return@withContext target

        val started = System.currentTimeMillis()
        var lastEmit = 0L
        HttpResumable.fetch(info.apkUrl, part, info.size, "QiusuoMedia/1.0", object : HttpResumable.Cb {
            override fun cancelled(): Boolean = false
            override fun progress(got: Long, total: Long, resumedFrom: Long) {
                val now = System.currentTimeMillis()
                if (!com.qiusuo.media.domain.UpdateProgressPolicy.shouldEmit(lastEmit, now, got, total)) return
                lastEmit = now
                val p = com.qiusuo.media.domain.UpdateProgressPolicy.permille(got, total)
                val speed = com.qiusuo.media.domain.UpdateProgressPolicy.speed(got - resumedFrom, now - started)
                onProgress(p, com.qiusuo.media.domain.UpdateProgressPolicy.stageLine("正在下载", got, total, speed))
            }
        })

        val actualSize = part.length()
        onProgress(1000, "正在校验安装包…")
        val actualSha = sha256(part)
        val ok = if (CacheBudgetPolicy.isValidSha256(info.sha256)) {
            CacheBudgetPolicy.verifyCompleted(info.size, info.sha256, actualSize, actualSha)
        } else {
            info.size <= 0 || actualSize == info.size
        }
        if (!ok) {
            part.delete()
            throw java.io.IOException("安装包校验失败（大小或 SHA-256 不一致）")
        }
        if (target.exists()) target.delete()
        part.renameTo(target)
        target
    }

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun install(context: Context, apk: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val settings = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                    .setData(Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(settings) }
                return
            }
        }
        context.startActivity(intent)
    }
}
