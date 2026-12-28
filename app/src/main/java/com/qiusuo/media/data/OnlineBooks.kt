package com.qiusuo.media.data

import android.content.Context
import com.qiusuo.media.domain.BookSourcePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.TimeUnit

/** 网络书库里的一条书：只放能判断「要不要下、下得到吗」的字段。 */
data class BookHit(
    val id: String,
    val sourceId: Int,
    val title: String,
    val author: String = "",
    val lang: String = "",
    val format: String = "",
    val url: String = "",
    val pageUrl: String = "",
    val year: String = "",
    val note: String = ""
) {
    val sourceLabel: String get() = BookSourcePolicy.label(sourceId)
    val langLabel: String get() = BookSourcePolicy.langLabel(lang)
    val formatLabel: String get() = BookSourcePolicy.formatLabel(format)
    val readable: Boolean get() = BookSourcePolicy.isReadable(format)
}

/** 一次搜索的结果：书 + 哪几家源这次没连上（要如实告诉用户，不能装作全网都有）。 */
data class BookSearchResult(
    val hits: List<BookHit> = emptyList(),
    val failed: List<String> = emptyList()
)

/**
 * 开源网络书库：只碰公有领域 / CC 授权的书，绝对不接盗版站、不接网盘分享。
 * 四家里本期实装三家（中文维基文库、Project Gutenberg、Internet Archive 图书），
 * Standard Ebooks 的目录是 OPDS/Atom，等有需要再补，现在不在列表里出现，避免「有入口没货」。
 */
object OnlineBooks {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private fun get(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "QiusuoMedia/1.12 (+personal reader; contact: local)")
            .header("Accept", "*/*")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: ""
        }
    }

    // ---------------- 搜索 ----------------

    suspend fun search(query: String, sources: IntArray = BookSourcePolicy.defaultSources()): BookSearchResult =
        withContext(Dispatchers.IO) {
            val hits = ArrayList<BookHit>()
            val failed = ArrayList<String>()
            for (src in sources) {
                try {
                    val part = when (src) {
                        BookSourcePolicy.SRC_GUTENBERG -> searchGutenberg(query)
                        BookSourcePolicy.SRC_ARCHIVE_TEXTS -> searchArchive(query)
                        BookSourcePolicy.SRC_WIKISOURCE_ZH -> searchWikisource(query)
                        else -> emptyList()
                    }
                    hits.addAll(part)
                } catch (e: Exception) {
                    failed.add("${BookSourcePolicy.label(src)}：${e.message ?: "连不上"}")
                }
            }
            BookSearchResult(hits = dedupe(hits), failed = failed)
        }

    /** 同一本书可能既在 Gutenberg 又在 Archive，按「书名+作者」去重，保留先到的源。 */
    private fun dedupe(list: List<BookHit>): List<BookHit> {
        val seen = HashSet<String>()
        val out = ArrayList<BookHit>(list.size)
        for (h in list) {
            val key = (h.title.lowercase(Locale.ROOT).trim() + "|" + h.author.lowercase(Locale.ROOT).trim())
            if (seen.add(key)) out.add(h)
        }
        return out
    }

    /** Gutendex（社区给 Project Gutenberg 做的公开 JSON 接口）：formats 里直接给 EPUB / 纯文本直链。 */
    private fun searchGutenberg(query: String): List<BookHit> {
        val body = get(BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_GUTENBERG, query))
        val arr = JSONObject(body).optJSONArray("results") ?: JSONArray()
        val out = ArrayList<BookHit>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optInt("id", 0)
            if (id <= 0) continue
            val title = stripGutenbergTitle(o.optString("title"))
            if (title.isBlank()) continue
            val authors = o.optJSONArray("authors")
            val author = if (authors != null && authors.length() > 0) {
                (0 until authors.length())
                    .mapNotNull { authors.optJSONObject(it)?.optString("name")?.trim() }
                    .filter { it.isNotBlank() }
                    .joinToString(" / ")
            } else ""
            val langs = o.optJSONArray("languages")
            val lang = if (langs != null && langs.length() > 0) langs.optString(0) else ""
            val formats = o.optJSONObject("formats")
            var epub = ""
            var txt = ""
            var html = ""
            if (formats != null) {
                val keys = formats.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val u = formats.optString(k)
                    if (u.isBlank()) continue
                    when (BookSourcePolicy.extOfMime(k)) {
                        "epub" -> if (epub.isBlank()) epub = u
                        "txt" -> if (txt.isBlank()) txt = u
                        "html" -> if (html.isBlank()) html = u
                        else -> Unit
                    }
                }
            }
            val (fmt, url) = when {
                epub.isNotBlank() -> "epub" to epub
                txt.isNotBlank() -> "txt" to txt
                html.isNotBlank() -> "html" to html
                else -> "" to ""
            }
            out.add(
                BookHit(
                    id = "gutenberg-$id",
                    sourceId = BookSourcePolicy.SRC_GUTENBERG,
                    title = title,
                    author = author,
                    lang = lang,
                    format = fmt,
                    url = url,
                    pageUrl = "https://www.gutenberg.org/ebooks/$id",
                    note = if (url.isBlank()) "该条目没有 EPUB/文本版（多为有声书），换别的版本" else ""
                )
            )
        }
        return out
    }

    /** Gutenberg 标题带副标题和换行，压成一行，太长的截断。 */
    private fun stripGutenbergTitle(raw: String): String {
        val s = raw.replace("\n", " ").replace(Regex("\\s+"), " ").trim()
        return if (s.length > 80) s.substring(0, 80).trim() else s
    }

    /** Internet Archive 的 texts 集合：只查带公有领域/CC 许可字段的。 */
    private fun searchArchive(query: String): List<BookHit> {
        val body = get(BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_ARCHIVE_TEXTS, query))
        val docs = JSONObject(body).optJSONObject("response")?.optJSONArray("docs") ?: JSONArray()
        val out = ArrayList<BookHit>(docs.length())
        for (i in 0 until docs.length()) {
            val o = docs.optJSONObject(i) ?: continue
            val id = o.optString("identifier").trim()
            if (id.isBlank()) continue
            val title = o.optString("title").ifBlank { id }
            out.add(
                BookHit(
                    id = "archive-$id",
                    sourceId = BookSourcePolicy.SRC_ARCHIVE_TEXTS,
                    title = title.replace(Regex("\\s+"), " ").trim().take(80),
                    author = firstOf(o.opt("creator")),
                    lang = firstOf(o.opt("language")),
                    format = "",             // 真实格式要等点下载时查元数据，这里不猜
                    url = "",
                    pageUrl = "https://archive.org/details/$id",
                    year = firstOf(o.opt("year")),
                    note = "点开时才确认有没有 EPUB"
                )
            )
        }
        return out
    }

    /** Archive 字段可能是字符串或数组。 */
    private fun firstOf(v: Any?): String = when (v) {
        null -> ""
        is JSONArray -> (0 until v.length()).map { v.optString(it).trim() }.firstOrNull { it.isNotBlank() } ?: ""
        else -> v.toString().trim()
    }

    /** 中文维基文库：搜条目，正文等点开时按条目名取。 */
    private fun searchWikisource(query: String): List<BookHit> {
        val body = get(BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_WIKISOURCE_ZH, query))
        val q = JSONObject(body).optJSONObject("query") ?: return emptyList()
        val list = q.optJSONArray("search") ?: q.optJSONArray("random") ?: JSONArray()
        val out = ArrayList<BookHit>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val title = o.optString("title").trim()
            if (title.isBlank()) continue
            out.add(
                BookHit(
                    id = "wikisource-$title",
                    sourceId = BookSourcePolicy.SRC_WIKISOURCE_ZH,
                    title = title,
                    author = "",
                    lang = "zh",
                    format = "html",         // 取 HTML 正文洗成纯文本，阅读器按章切
                    url = BookSourcePolicy.wikisourceParseUrl(title),
                    pageUrl = "https://zh.wikisource.org/wiki/" + BookSourcePolicy.encode(title),
                    note = "取正文转纯文本（维基文库无 EPUB）"
                )
            )
        }
        return out
    }

    // ---------------- 下载 ----------------

    /**
     * 把一本书落到本地：返回文件，扩展名就是实际能读的格式。
     * 进度回调是 suspend 的，调用方在主线程更新 UI 更顺手。
     */
    suspend fun download(
        ctx: Context,
        hit: BookHit,
        onProgress: suspend (done: Long, total: Long) -> Unit = { _, _ -> }
    ): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.filesDir, "online-books").apply { mkdirs() }
        val base = BookSourcePolicy.safeName(hit.title) + "-" + hit.sourceId + "-" + hit.id.takeLast(8).replace(Regex("[^0-9A-Za-z]"), "")
        when (hit.sourceId) {
            BookSourcePolicy.SRC_WIKISOURCE_ZH -> downloadWikisource(dir, base, hit, onProgress)
            BookSourcePolicy.SRC_ARCHIVE_TEXTS -> downloadArchive(dir, base, hit, onProgress)
            else -> downloadDirect(dir, base, hit, onProgress)
        }
    }

    private suspend fun downloadWikisource(
        dir: File,
        base: String,
        hit: BookHit,
        onProgress: suspend (Long, Long) -> Unit
    ): File {
        onProgress(0, 0)
        val body = get(BookSourcePolicy.wikisourceParseUrl(hit.title))
        val html = JSONObject(body).optJSONObject("parse")?.optString("text").orEmpty()
        if (html.isBlank()) throw IOException("维基文库没返回正文（条目名不对，或该站在你的网络被挡）")
        val text = BookSourcePolicy.stripHtml(html)
        if (text.length < 80) throw IOException("维基文库返回的正文太短（可能是目录页/消歧义页）")
        val f = File(dir, "$base.txt")
        f.writeText(text, Charsets.UTF_8)
        onProgress(f.length(), f.length())
        return f
    }

    private suspend fun downloadArchive(
        dir: File,
        base: String,
        hit: BookHit,
        onProgress: suspend (Long, Long) -> Unit
    ): File {
        val identifier = hit.id.removePrefix("archive-")
        onProgress(0, 0)
        val meta = get(BookSourcePolicy.archiveMetaUrl(identifier))
        val files = JSONObject(meta).optJSONArray("files") ?: JSONArray()
        var epub = ""
        var djvuTxt = ""
        var plainTxt = ""
        var pdf = ""
        for (i in 0 until files.length()) {
            val o = files.optJSONObject(i) ?: continue
            val name = o.optString("name").trim()
            if (name.isBlank()) continue
            val lower = name.lowercase(Locale.ROOT)
            val format = o.optString("format").lowercase(Locale.ROOT)
            val size = o.optString("size").toLongOrNull() ?: 0L
            if (!BookSourcePolicy.withinLimit(size)) continue
            when {
                lower.endsWith(".epub") -> if (epub.isBlank()) epub = name
                lower.endsWith("_djvu.txt") -> if (djvuTxt.isBlank()) djvuTxt = name
                lower.endsWith(".pdf") -> if (pdf.isBlank()) pdf = name
                lower.endsWith(".txt") -> if (plainTxt.isBlank()) plainTxt = name
            }
        }
        // 优先文本（EPUB/TXT 体积小、能切章），PDF 放最后（扫描图册又大又不能全文搜）
        val fileName = epub.ifBlank { djvuTxt.ifBlank { plainTxt.ifBlank { pdf } } }
        if (fileName.isBlank()) throw IOException("这个条目没有 EPUB/文本文件（可能只有扫描图或音频）")
        val ext = BookSourcePolicy.extOfUrl(fileName).ifBlank { "txt" }
        if (!BookSourcePolicy.isReadable(ext)) throw IOException("这个条目只有 ${ext.uppercase()}，本机打不开")
        val url = BookSourcePolicy.archiveDownloadUrl(identifier, fileName)
        return saveStream(url, File(dir, "$base.$ext"), onProgress)
    }

    private suspend fun downloadDirect(
        dir: File,
        base: String,
        hit: BookHit,
        onProgress: suspend (Long, Long) -> Unit
    ): File {
        val url = hit.url.ifBlank {
            // Gutenberg 偶尔 formats 里只有 html/有声书：按官方直链兜底
            val num = hit.id.removePrefix("gutenberg-").toIntOrNull()
            if (num != null) BookSourcePolicy.gutenbergEpubUrl(num) else ""
        }
        if (url.isBlank()) throw IOException("这条没有可下载地址")
        val ext = hit.format.ifBlank { BookSourcePolicy.extOfUrl(url) }
        if (!BookSourcePolicy.isReadable(ext)) throw IOException("${BookSourcePolicy.formatLabel(ext)} 本机打不开")
        return saveStream(url, File(dir, "$base.$ext"), onProgress)
    }

    private suspend fun saveStream(
        url: String,
        target: File,
        onProgress: suspend (Long, Long) -> Unit
    ): File {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 45_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "QiusuoMedia/1.12 (+personal reader)")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("下载失败 HTTP $code")
            val total = conn.contentLengthLong
            if (!BookSourcePolicy.withinLimit(total)) throw IOException(BookSourcePolicy.tooLargeReason(total))
            val part = File(target.parentFile, target.name + ".part")
            var done = 0L
            var lastEmit = 0L
            conn.inputStream.use { input ->
                FileOutputStream(part).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - lastEmit > 256 * 1024) {
                            lastEmit = done
                            onProgress(done, total)
                        }
                        if (done > BookSourcePolicy.MAX_BOOK_BYTES) {
                            throw IOException(BookSourcePolicy.tooLargeReason(done))
                        }
                    }
                }
            }
            if (done <= 0) throw IOException("下载到 0 字节")
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            onProgress(target.length(), target.length())
            return target
        } finally {
            conn.disconnect()
        }
    }
}
