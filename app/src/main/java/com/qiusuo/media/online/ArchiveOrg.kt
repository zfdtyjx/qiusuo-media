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

    /** 条目封面：Internet Archive 官方缩略图服务，不需要 key；没有封面时返回空串由界面画占位。 */
    private fun thumbOf(id: String): String {
        val base = searchApi.substringBefore("//").let { scheme -> if (scheme.startsWith("http")) scheme else "https:" } + "//" + searchApi.substringAfter("//").substringBefore("/")
        return "$base/services/img/$id"
    }

    /** 字段可能是字符串、数组或对象，统一取第一个非空值。 */
    private fun firstString(v: Any?): String = when (v) {
        null -> ""
        is org.json.JSONArray -> (0 until v.length()).map { v.optString(it) }.firstOrNull { it.isNotBlank() } ?: ""
        is JSONObject -> v.optString("name").ifBlank { v.toString() }
        else -> v.toString()
    }

    private fun stringList(v: Any?): List<String> = when (v) {
        null -> emptyList()
        is org.json.JSONArray -> (0 until v.length()).map { v.optString(it).trim() }.filter { it.isNotBlank() }
        else -> firstString(v).split(",", ";").map { it.trim() }.filter { it.isNotBlank() }
    }

    /** 条目时长：Archive 的 runtime 有 "1:36:00" / "96:00" / "96 min" 几种写法，统一成毫秒，解析不了返回 0。 */
    private fun parseRuntime(raw: String): Long {
        val s = raw.trim().lowercase()
        if (s.isBlank()) return 0L
        s.toDoubleOrNull()?.let { return (it * 60_000).toLong() }
        val digits = s.replace(Regex("[^0-9:]"), "")
        if (digits.isBlank()) return 0L
        val parts = digits.split(":").mapNotNull { it.toLongOrNull() }
        if (parts.isEmpty()) return 0L
        val sec = when (parts.size) {
            1 -> parts[0] * 60
            2 -> parts[0] * 60 + parts[1]
            else -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        }
        return if (sec in 1..86_400) sec * 1000 else 0L
    }

    suspend fun search(query: String, video: Boolean, rows: Int = 30): List<OnlineTrack> = withContext(Dispatchers.IO) {
        val q = buildString {
            if (query.isNotBlank()) append(query.trim()).append(" AND ")
            append("mediatype:").append(if (video) "movies" else "audio")
            append(" AND (licenseurl:*creativecommons* OR licenseurl:*publicdomain*)")
        }
        val url = searchApi.trimEnd('?') + "?q=" + enc(q) +
                "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&fl%5B%5D=licenseurl&fl%5B%5D=downloads" +
                "&fl%5B%5D=description&fl%5B%5D=year&fl%5B%5D=subject&fl%5B%5D=runtime" +
                "&sort%5B%5D=downloads+desc&rows=$rows&page=1&output=json"
        val json = JSONObject(get(url))
        val docs = json.optJSONObject("response")?.optJSONArray("docs") ?: return@withContext emptyList()
        val out = mutableListOf<OnlineTrack>()
        for (i in 0 until docs.length()) {
            val d = docs.optJSONObject(i) ?: continue
            val id = d.optString("identifier")
            if (id.isBlank()) continue
            val creator = firstString(d.opt("creator"))
            val title = firstString(d.opt("title")).ifBlank { id }
            val license = firstString(d.opt("licenseurl"))
            if (!isFreeLicense(license)) continue
            val desc = firstString(d.opt("description"))
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            out.add(
                OnlineTrack(
                    identifier = id,
                    title = title,
                    creator = creator,
                    license = license,
                    video = video,
                    downloads = d.optLong("downloads", 0),
                    durationMs = parseRuntime(firstString(d.opt("runtime"))),
                    desc = desc.take(600),
                    year = firstString(d.opt("year")),
                    subjects = stringList(d.opt("subject")),
                    thumbUrl = thumbOf(id)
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
