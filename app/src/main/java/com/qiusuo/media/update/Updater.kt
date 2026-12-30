package com.qiusuo.media.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.qiusuo.media.domain.CacheBudgetPolicy
import com.qiusuo.media.domain.DeltaPatch
import com.qiusuo.media.domain.HttpResumable
import com.qiusuo.media.domain.UpdatePolicy
import com.qiusuo.media.domain.WebOverlayPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
    const val WEB_URL = "https://raw.githubusercontent.com/$OWNER_REPO/main/web.json"
    /** 轻量清单的逐文件校验侧车：{"sha256":"64位hex","size":字节数}（框架第 11 条）。 */
    const val WEB_SHA_URL = "https://raw.githubusercontent.com/$OWNER_REPO/main/web.json.sha256"
    /**
     * 镜像源：raw 有 CDN 缓存延迟时，正文与侧车一起走 jsDelivr 再校验一遍。
     * 注意不能带 @main——带 @main 会命中 jsDelivr 分支级长缓存，实测返回过 1.1.0/1.6.0 的陈旧清单。
     */
    const val WEB_MIRROR_URL = "https://cdn.jsdelivr.net/gh/$OWNER_REPO/web.json"
    const val WEB_SHA_MIRROR_URL = "https://cdn.jsdelivr.net/gh/$OWNER_REPO/web.json.sha256"

    data class VersionSource(val name: String, val url: String)

    /**
     * 版本清单源：六个并行，全部实测能返回最新清单。
     * jsDelivr 一律用不带 @main 的路径（实测带 @main 返回 1.1.0/1.6.0 陈旧内容，
     * 会让「发现 1.8.4」被误判成「已是最新」，表现为点了检查更新毫无反应）。
     */
    val VERSION_SOURCES = listOf(
        VersionSource("GitHub raw", VERSION_URL),
        VersionSource("jsDelivr cdn", "https://cdn.jsdelivr.net/gh/$OWNER_REPO/version.json"),
        VersionSource("jsDelivr fastly", "https://fastly.jsdelivr.net/gh/$OWNER_REPO/version.json"),
        VersionSource("jsDelivr gcore", "https://gcore.jsdelivr.net/gh/$OWNER_REPO/version.json"),
        VersionSource("gh-proxy", "https://gh-proxy.com/https://raw.githubusercontent.com/$OWNER_REPO/main/version.json"),
        VersionSource("ghproxy.net", "https://ghproxy.net/https://raw.githubusercontent.com/$OWNER_REPO/main/version.json")
    )

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 清单/轻量配置等小文本请求：短超时快速失败，避免源被拦截时按钮长时间"没反应"。 */
    private val metaHttp = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    data class DeltaInfo(
        val fromVersion: String,
        val fromSha256: String,
        val url: String,
        val size: Long,
        val sha256: String
    )

    data class UpdateInfo(
        val version: String,
        val versionCode: Int,
        val apkUrl: String,
        val size: Long,
        val sha256: String,
        val notes: String,
        val minAppVersion: String = "1.0.0",
        val deltas: List<DeltaInfo> = emptyList()
    )

    private fun fetchText(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", "QiusuoMedia/1.0").build()
        metaHttp.newCall(req).execute().use { resp ->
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
            minAppVersion = o.optString("minAppVersion", "1.0.0"),
            deltas = parseDeltas(o)
        )
    } catch (e: Exception) {
        null
    }

    private fun parseDeltas(o: JSONObject): List<DeltaInfo> {
        val arr = o.optJSONArray("deltas") ?: return emptyList()
        val out = ArrayList<DeltaInfo>(arr.length())
        for (i in 0 until arr.length()) {
            try {
                val d = arr.getJSONObject(i)
                val u = d.optString("url")
                val from = d.optString("fromVersion")
                val fromSha = d.optString("fromSha256")
                if (u.isNotBlank() && from.isNotBlank() && fromSha.length == 64) {
                    out.add(DeltaInfo(from, fromSha, u, d.optLong("size", 0), d.optString("sha256", "")))
                }
            } catch (_: Exception) { }
        }
        return out
    }

    /** 单个源的检查结果：让「检查更新」能把每个源的真实结果摊开给用户看。 */
    data class SourceOutcome(
        val name: String,
        val url: String,
        val ok: Boolean,
        val info: UpdateInfo? = null,
        val costMs: Long = 0,
        val error: String = ""
    ) {
        val version: String get() = info?.version ?: ""
        val versionCode: Int get() = info?.versionCode ?: 0
    }

    /** 一次检查的完整报告：best 为空 = 全都失败；stale = 都通了但返回的比本机旧（镜像缓存没刷新）。 */
    data class CheckReport(
        val outcomes: List<SourceOutcome>,
        val best: UpdateInfo?,
        val currentCode: Int
    ) {
        val okCount: Int get() = outcomes.count { it.ok }
        val stale: Boolean get() = best != null && best.versionCode < currentCode
        val summary: String
            get() = when {
                best == null -> "6 个源都没拿到版本清单（手机网络到 GitHub 系域名不通或被拦截）"
                stale -> "所有源都返回比本机更旧的版本 ${best.version}（镜像缓存未刷新，稍后重试）"
                best.versionCode > currentCode -> "发现新版本 ${best.version}"
                else -> "已是最新版本 ${best.version}"
            }
    }

    /**
     * 多源「并行」取最高版本。
     * 旧实现是 for 循环串行，四源各 4s 连接 + 6s 读取，最坏要 40 秒才有结果，
     * 用户点一下后只看到 2.6 秒的 toast，剩下几十秒界面毫无变化，感知就是「点了没反应」。
     * 现在六源并行，最坏约 6 秒出结果，并且把每个源的成败/版本/耗时都带回来。
     */
    suspend fun checkLatestReport(currentCode: Int): CheckReport = withContext(Dispatchers.IO) {
        val outcomes = VERSION_SOURCES.map { src ->
            async {
                val t0 = System.currentTimeMillis()
                try {
                    val info = parseInfo(fetchText(src.url))
                    val cost = System.currentTimeMillis() - t0
                    if (info == null) SourceOutcome(src.name, src.url, false, null, cost, "返回内容解析失败")
                    else SourceOutcome(src.name, src.url, true, info, cost, "")
                } catch (e: Exception) {
                    SourceOutcome(src.name, src.url, false, null, System.currentTimeMillis() - t0, e.message ?: e.javaClass.simpleName)
                }
            }
        }.awaitAll()
        CheckReport(outcomes, outcomes.mapNotNull { it.info }.maxByOrNull { it.versionCode }, currentCode)
    }

    suspend fun checkLatest(currentCode: Int = 0): UpdateInfo? = checkLatestReport(currentCode).best

    /**
     * 资源热更新（框架第 3/10/11 条）：
     * 1) HTTPS 拉侧车 web.json.sha256 与正文 web.json，逐文件校验字节数 + SHA-256，不符整包拒绝；
     * 2) 白名单键 + 禁路径穿越 + 64KB 上限；
     * 3) UpdatePolicy.canUseWebUpdate：清单版本 ≥ 最新安装包、基线 = 当前内容版本、满足 minAppVersion 才走轻量；
     * 4) 覆盖前把当前版本备份为 web.json.bak（只留上一版），写 .pending → 重新校验 → rename 落盘。
     * 写入成功后由调用方置 pending，等 UI appReady 握手；10 秒不握手自动回滚。
     */
    suspend fun syncWebConfig(
        context: Context,
        currentVersion: Int,
        currentContentVersion: String,
        installedVersion: String,
        latestApkVersion: String
    ): Int? = withContext(Dispatchers.IO) {
        return@withContext try {
            // 双源交叉校验：正文和侧车在 CDN 上各自有缓存周期，同一源的"正文新、侧车旧"会让整包被拒，
            // 表现就是用户明明发了新版、客户端却永远收不到轻量更新。这里把两个源的正文与两个源的侧车
            // 交叉配对，任一组 sha 对得上就采用——校验强度不变，只是不再被单文件的旧缓存卡死。
            val bodies = mutableListOf<String>()
            val sides = mutableListOf<String>()
            for (u in listOf(WEB_URL, WEB_MIRROR_URL)) {
                try { if (WebOverlayPolicy.isHttps(u)) bodies.add(fetchText(u)) } catch (_: Exception) { }
            }
            for (su in listOf(WEB_SHA_URL, WEB_SHA_MIRROR_URL)) {
                try { if (WebOverlayPolicy.isHttps(su)) sides.add(fetchText(su)) } catch (_: Exception) { }
            }
            var text = ""
            var verified = false
            for (b in bodies) {
                for (sc in sides) {
                    if (WebOverlayPolicy.verifySidecar(b, sc)) { text = b; verified = true; break }
                }
                if (verified) break
            }
            if (!verified) return@withContext null
            if (!WebOverlayPolicy.isAcceptable(WEB_URL, text)) return@withContext null
            val o = JSONObject(text)
            val keys = o.keys()
            while (keys.hasNext()) {
                if (!WebOverlayPolicy.isAllowedKey(keys.next())) return@withContext null
            }
            val ver = o.optInt("version", 0)
            if (ver <= currentVersion) return@withContext null
            val versionName = o.optString("versionName")
            val baseline = o.optString("baselineVersion")
            val minApp = o.optString("minAppVersion", "1.0.0")
            val fileCount = countOverlayEntries(o)
            if (!UpdatePolicy.canUseWebUpdate(versionName, baseline, minApp, currentContentVersion, installedVersion, latestApkVersion, fileCount)) {
                return@withContext null
            }
            val dir = File(context.filesDir, "content").apply { mkdirs() }
            val target = File(dir, "web.json")
            val bak = File(dir, "web.json.bak")
            // 只留上一版：当前已确认的版本先备份（覆盖后仍校验失败的兜底）
            if (target.exists()) {
                if (bak.exists()) bak.delete()
                target.copyTo(bak, overwrite = true)
            }
            val tmp = File(dir, "web.json.pending")
            tmp.writeText(text)
            // 落盘后重新读回，再按同一份侧车重新校验一遍并解析，确认不是坏文件
            val reread = tmp.readText()
            if (reread != text) {
                tmp.delete()
                return@withContext null
            }
            JSONObject(tmp.readText())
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

    /** 覆盖层里真正改了的东西有几项（playDefaults 的键 + categorySortPreset 项 + mediaSources 项）。 */
    private fun countOverlayEntries(o: JSONObject): Int {
        var n = 0
        o.optJSONObject("playDefaults")?.let { n += it.length() }
        o.optJSONArray("categorySortPreset")?.let { n += it.length() }
        o.optJSONArray("mediaSources")?.let { n += it.length() }
        return n
    }

    /**
     * 覆盖层超时未就绪：优先恢复上一版备份 web.json.bak，没有备份就删掉，退回 APK 内置默认配置（框架第 10 条）。
     * 返回恢复后的配置对象；没有可用备份返回 null。
     */
    fun rollbackWebConfig(context: Context): JSONObject? {
        return try {
            val dir = File(context.filesDir, "content")
            val target = File(dir, "web.json")
            val bak = File(dir, "web.json.bak")
            if (target.exists()) target.delete()
            if (!bak.exists()) return null
            val text = bak.readText()
            if (!WebOverlayPolicy.isAcceptable(WEB_URL, text)) { bak.delete(); return null }
            val o = JSONObject(text)
            val keys = o.keys()
            while (keys.hasNext()) {
                if (!WebOverlayPolicy.isAllowedKey(keys.next())) { bak.delete(); return null }
            }
            if (!bak.renameTo(target)) { bak.delete(); return null }
            o
        } catch (e: Exception) {
            null
        }
    }

    /** APK 升级后旧覆盖层自动作废（框架第 6/11 条）：清掉 web.json、上一版备份与残留临时文件。 */
    fun clearOverlay(context: Context) {
        runCatching {
            val dir = File(context.filesDir, "content")
            for (name in listOf("web.json", "web.json.bak", "web.json.pending")) {
                val f = File(dir, name)
                if (f.exists()) f.delete()
            }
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
        // 下新版前先把别的版本的残留包清掉，别让 1.8.4 的 68MB 陪 1.8.5 一起躺着
        dir.listFiles()?.forEach { f -> if (f.isFile && !f.name.contains(info.version)) f.delete() }
        val part = File(dir, "qiusuo-${info.version}.apk.part")
        val target = File(dir, "qiusuo-${info.version}.apk")
        if (target.exists() && target.length() == info.size) return@withContext target

        // 省流量更新：本机旧安装包 + 补丁本地合成新包；不匹配/不划算/失败都回退完整包
        if (tryDeltaDownload(context, info, dir, target, onProgress)) return@withContext target

        val started = System.currentTimeMillis()
        var lastEmit = 0L
        val cb = object : HttpResumable.Cb {
            override fun cancelled(): Boolean = false
            override fun progress(got: Long, total: Long, resumedFrom: Long) {
                val now = System.currentTimeMillis()
                if (!com.qiusuo.media.domain.UpdateProgressPolicy.shouldEmit(lastEmit, now, got, total)) return
                lastEmit = now
                val p = com.qiusuo.media.domain.UpdateProgressPolicy.permille(got, total)
                val speed = com.qiusuo.media.domain.UpdateProgressPolicy.speed(got - resumedFrom, now - started)
                onProgress(p, com.qiusuo.media.domain.UpdateProgressPolicy.stageLine("正在下载", got, total, speed))
            }
        }
        // 完整包同样走多源：GitHub raw 在手机上经常连不通，失败自动换 gh-proxy / ghproxy.net 续传
        val candidates = listOf(
            info.apkUrl,
            "https://gh-proxy.com/" + info.apkUrl,
            "https://ghproxy.net/" + info.apkUrl
        ).distinct()
        var lastErr: Exception? = null
        var fetched = false
        for ((idx, url) in candidates.withIndex()) {
            try {
                onProgress(0, "正在连接下载源 ${idx + 1}/${candidates.size}…")
                HttpResumable.fetch(url, part, info.size, "QiusuoMedia/1.0", cb)
                fetched = true
                break
            } catch (e: Exception) {
                lastErr = e
                onProgress(0, "下载源 ${idx + 1} 失败（${e.message ?: "网络错误"}），换源重试…")
            }
        }
        if (!fetched) {
            part.delete()
            throw java.io.IOException(lastErr?.message ?: "所有下载源都失败")
        }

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

    /**
     * 省流量差分：仅当本机安装包真实 SHA-256 匹配补丁基线、且补丁确实省流量时才下载补丁，
     * 本地合成后校验新包大小/SHA-256；任何一步失败返回 false，由调用方回退完整包。
     */
    private fun tryDeltaDownload(
        context: Context,
        info: UpdateInfo,
        dir: File,
        target: File,
        onProgress: (permille: Int, line: String) -> Unit
    ): Boolean {
        if (info.deltas.isEmpty() || info.size <= 0 || !CacheBudgetPolicy.isValidSha256(info.sha256)) return false
        return try {
            val appInfo = context.packageManager.getApplicationInfo(context.packageName, 0)
            val oldApk = File(appInfo.sourceDir)
            if (!oldApk.exists()) return false
            val installedVer = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
            val installedSha = sha256(oldApk)
            val delta = info.deltas.firstOrNull {
                UpdatePolicy.matchesDeltaBase(it.fromVersion, it.fromSha256, installedVer, installedSha)
            } ?: return false
            if (!UpdatePolicy.shouldUseDelta(delta.size, info.size)) return false

            val patch = File(dir, "qiusuo-${info.version}.osdelta.part")
            val merged = File(dir, "qiusuo-${info.version}.apk.delta")
            try {
                val started = System.currentTimeMillis()
                var lastEmit = 0L
                val cb = object : HttpResumable.Cb {
                    override fun cancelled(): Boolean = false
                    override fun progress(got: Long, total: Long, resumedFrom: Long) {
                        val now = System.currentTimeMillis()
                        if (!com.qiusuo.media.domain.UpdateProgressPolicy.shouldEmit(lastEmit, now, got, total)) return
                        lastEmit = now
                        val p = Math.min(999, com.qiusuo.media.domain.UpdateProgressPolicy.permille(got, total))
                        val speed = com.qiusuo.media.domain.UpdateProgressPolicy.speed(got - resumedFrom, now - started)
                        onProgress(p, com.qiusuo.media.domain.UpdateProgressPolicy.stageLine("正在下载省流量补丁", got, total, speed))
                    }
                }
                onProgress(0, "正在下载省流量补丁…")
                HttpResumable.fetch(delta.url, patch, delta.size, "QiusuoMedia/1.0", cb)
                if (delta.size > 0 && patch.length() != delta.size) throw java.io.IOException("补丁大小不符")
                if (CacheBudgetPolicy.isValidSha256(delta.sha256) && !delta.sha256.equals(sha256(patch), ignoreCase = true))
                    throw java.io.IOException("补丁 SHA-256 不符")
                onProgress(999, "补丁下载完成，正在本地合成安装包…")
                if (merged.exists()) merged.delete()
                DeltaPatch.apply(oldApk, patch, merged)
                if (merged.length() != info.size) throw java.io.IOException("合成安装包大小不符")
                if (!info.sha256.equals(sha256(merged), ignoreCase = true)) throw java.io.IOException("合成安装包 SHA-256 不符")
                if (target.exists()) target.delete()
                if (!merged.renameTo(target)) throw java.io.IOException("保存合成安装包失败")
                patch.delete()
                onProgress(1000, "省流量更新包已合成")
                true
            } catch (e: Exception) {
                patch.delete(); merged.delete()
                onProgress(0, "差量补丁不可用（${e.message ?: "校验失败"}），改下完整包…")
                false
            }
        } catch (e: Exception) {
            false
        }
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

    /** 安装包存放目录：cacheDir/update，每版一个 60~70MB 的 apk，装完必须清，否则一路累积。 */
    fun packageDir(context: Context): File = File(context.cacheDir, "update")

    /**
     * 清理历史安装包（含没下完的 .part）。
     * 原实现每版留一个 qiusuo-<版本>.apk 在私有缓存里永不删除，装过几个版本就白占几百 MB。
     * 现在启动就清空这个目录——它只放待安装包，清掉不影响功能，下次要更新会重新下。
     * 只动 App 自己的缓存目录，不碰系统 Download 里用户手动下载的文件（系统权限也不允许）。
     * 返回释放的字节数。
     */
    fun cleanOldPackages(context: Context): Long {
        val dir = packageDir(context)
        if (!dir.exists()) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { f ->
            if (f.isFile) {
                val len = f.length()
                if (f.delete()) freed += len
            }
        }
        return freed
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
