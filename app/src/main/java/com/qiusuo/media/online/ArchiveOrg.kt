package com.qiusuo.media.online

import com.qiusuo.media.data.OnlineTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import com.qiusuo.media.domain.WebOverlayPolicy
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 开源在线源：Internet Archive（免费、无需 key、条目自带许可证字段）。
 * 只收许可证字段含 creativecommons / publicdomain 的条目，绝不把非 CC/PD 内容拉进库。
 */
object ArchiveOrg {

    // 源地址默认 Internet Archive；web.json 的 mediaSources 下发后可从覆盖层改（只接受 https 的 archive.org 域）
    @Volatile private var searchApi = "https://archive.org/advancedsearch.php"
    @Volatile private var metaApi = "https://archive.org/metadata/"
    @Volatile private var downloadBase = "https://archive.org/download/"

    /** 应用 web.json 里 mediaSources（id=archive_org）的地址；不合规的地址直接忽略，保留默认。 */
    fun applySourceConfig(cfg: JSONObject?) {
        if (cfg == null) return
        cfg.optString("searchApi").takeIf { WebOverlayPolicy.isAllowedArchiveUrl(it) }?.let { searchApi = it.trim().trimEnd('?') }
        cfg.optString("metaApi").takeIf { WebOverlayPolicy.isAllowedArchiveUrl(it) }?.let { metaApi = it.trim().trimEnd('/') + "/" }
        cfg.optString("downloadBase").takeIf { WebOverlayPolicy.isAllowedArchiveUrl(it) }?.let { downloadBase = it.trim().trimEnd('/') + "/" }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun get(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", "QiusuoMedia/1.0").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: ""
        }
    }

    suspend fun search(query: String, video: Boolean, rows: Int = 30): List<OnlineTrack> = withContext(Dispatchers.IO) {
        val q = buildString {
            if (query.isNotBlank()) append(query.trim()).append(" AND ")
            append("mediatype:").append(if (video) "movies" else "audio")
            append(" AND (licenseurl:*creativecommons* OR licenseurl:*publicdomain*)")
        }
        val url = searchApi.trimEnd('?') + "?q=" + enc(q) +
                "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&fl%5B%5D=licenseurl&fl%5B%5D=downloads" +
                "&sort%5B%5D=downloads+desc&rows=$rows&page=1&output=json"
        val json = JSONObject(get(url))
        val docs = json.optJSONObject("response")?.optJSONArray("docs") ?: return@withContext emptyList()
        val out = mutableListOf<OnlineTrack>()
        for (i in 0 until docs.length()) {
            val d = docs.optJSONObject(i) ?: continue
            val id = d.optString("identifier")
            if (id.isBlank()) continue
            val creator = when (val c = d.opt("creator")) {
                null -> ""
                is org.json.JSONArray -> if (c.length() > 0) c.optString(0) else ""
                else -> c.toString()
            }
            val title = when (val t = d.opt("title")) {
                null -> id
                is org.json.JSONArray -> if (t.length() > 0) t.optString(0) else id
                else -> t.toString()
            }
            val license = when (val l = d.opt("licenseurl")) {
                null -> ""
                is org.json.JSONArray -> if (l.length() > 0) l.optString(0) else ""
                else -> l.toString()
            }
            if (!isFreeLicense(license)) continue
            out.add(
                OnlineTrack(
                    identifier = id,
                    title = title,
                    creator = creator,
                    license = license,
                    video = video,
                    downloads = d.optLong("downloads", 0)
                )
            )
        }
        out
    }

    /** 解析可播放直链：视频优先 MPEG4/h.264，音频优先 VBR MP3，其次 Flac/Ogg。 */
    suspend fun resolve(track: OnlineTrack): OnlineTrack? = withContext(Dispatchers.IO) {
        val meta = try {
            JSONObject(get(metaApi + track.identifier))
        } catch (e: Exception) {
            return@withContext null
        }
        val files = meta.optJSONArray("files") ?: return@withContext null
        val videoFormats = listOf("h.264 ia", "h.264", "MPEG4", "512Kb MPEG4", "Ogg Video", "WebM")
        val audioFormats = listOf("VBR MP3", "MP3", "128Kbps MP3", "Flac", "Ogg Vorbis")
        val prefer = if (track.video) videoFormats else audioFormats
        var bestName: String? = null
        var bestFmt = ""
        var bestSize = 0L
        var bestLenMs = 0L
        for (fmt in prefer) {
            for (i in 0 until files.length()) {
                val f = files.optJSONObject(i) ?: continue
                if (!f.optString("format").equals(fmt, ignoreCase = true)) continue
                val name = f.optString("name")
                if (name.isBlank()) continue
                // 跳过衍生小文件
                val size = f.optString("size").toLongOrNull() ?: 0L
                if (size in 1..200_000L) continue
                bestName = name; bestFmt = fmt; bestSize = size
                bestLenMs = parseLengthMs(f.optString("length"))
                break
            }
            if (bestName != null) break
        }
        val name = bestName ?: return@withContext null
        val ext = name.substringAfterLast('.', "mp4").lowercase()
        val url = downloadBase + track.identifier + "/" + enc(name).replace("+", "%20")
        track.copy(streamUrl = url, ext = ext, durationMs = bestLenMs)
    }

    /** Internet Archive 的 length 可能是秒数（"182.35"）或时分秒（"3:02" / "1:02:03"）。 */
    private fun parseLengthMs(raw: String): Long {
        val t = raw.trim()
        if (t.isEmpty()) return 0L
        t.toDoubleOrNull()?.let { return if (it > 0) (it * 1000).toLong() else 0L }
        val parts = t.split(":").mapNotNull { it.trim().toDoubleOrNull() }
        if (parts.isEmpty()) return 0L
        var sec = 0.0
        for (p in parts) sec = sec * 60 + p
        return if (sec > 0) (sec * 1000).toLong() else 0L
    }

    private fun isFreeLicense(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val s = url.lowercase()
        return s.contains("creativecommons.org") || s.contains("publicdomain")
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
