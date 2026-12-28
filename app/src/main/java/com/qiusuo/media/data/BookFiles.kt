package com.qiusuo.media.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.qiusuo.media.domain.BookPolicy
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/** 一本书里的一章（EPUB 的 spine 项，或纯文本切出来的章节）。 */
data class BookChapter(val title: String, val href: String, val index: Int)

/** 解析好的 EPUB：解压到 cacheDir，目录来自 nav/ncx，没有目录就按 spine 顺序标「第N章」。 */
data class EpubBook(
    val title: String,
    val chapters: List<BookChapter>,
    val rootDir: File,
    val warning: String = ""
)

/**
 * 电子书读写。
 *
 * 为什么要 SAF：Android 13 起 READ_MEDIA_* 只覆盖图片/视频/音频，PDF、EPUB、TXT 这类文档
 * 系统根本不给读权限。所以电子书改成「用户自己挑一个文件夹授权」，走系统文件选择器，
 * 拿到的是持久化的目录授权，重启后还有效。MediaStore 里能读到的（Android 12 及以下）也照样收。
 */
object BookFiles {

    const val MAX_FILES = 1500
    const val MAX_DEPTH = 8

    /** 遍历一个已授权的目录树，把书收成 MediaItem（kind=3）。 */
    suspend fun scanTree(
        context: Context,
        treeUri: Uri,
        onProgress: (String) -> Unit = {}
    ): List<MediaItem> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val out = mutableListOf<MediaItem>()
        val stack = ArrayDeque<Triple<DocumentFile, Int, String>>()
        stack.addLast(Triple(root, 0, root.name ?: ""))
        var visited = 0
        while (stack.isNotEmpty() && out.size < MAX_FILES) {
            val (dir, depth, dirName) = stack.removeLast()
            if (depth > MAX_DEPTH) continue
            val children = try {
                dir.listFiles()
            } catch (e: Exception) {
                continue
            }
            for (f in children) {
                visited++
                if (out.size >= MAX_FILES) break
                if (f.isDirectory) {
                    stack.addLast(Triple(f, depth + 1, f.name ?: dirName))
                    continue
                }
                val name = f.name ?: continue
                if (!BookPolicy.isBook(name)) continue
                if (f.length() <= 0 || f.length() > BookPolicy.MAX_OPEN_BYTES) continue
                val ext = BookPolicy.extOf(name)
                val folder = dirName
                val uriString = f.uri.toString()
                out.add(
                    MediaItem(
                        kind = BookPolicy.KIND_BOOK,
                        sourceType = 1,
                        title = BookPolicy.titleOf(name),
                        artist = BookPolicy.typeLabel(name),
                        album = folder,
                        path = uriString,
                        folder = folder,
                        size = f.length(),
                        container = ext,
                        durationBucket = "",
                        engine = "",
                        searchBlob = (BookPolicy.titleOf(name) + " " + folder + " " + BookPolicy.typeLabel(name)).trim()
                    )
                )
                if (out.size % 8 == 0) onProgress("已找到 ${out.size} 本…")
            }
        }
        return out
    }

    // ---------- 纯文本 ----------

    /** 读文本文件并猜编码；超过上限只读前 8MB，避免整本塞爆内存。 */
    fun readText(context: Context, uri: Uri): String {
        val bytes = openStream(context, uri)?.use { input ->
            val limit = BookPolicy.MAX_TEXT_BYTES
            val buf = ByteArray(limit.toInt())
            var total = 0
            while (total < buf.size) {
                val n = input.read(buf, total, buf.size - total)
                if (n <= 0) break
                total += n
            }
            buf.copyOf(total)
        } ?: return ""
        if (bytes.isEmpty()) return ""
        val charsetName = BookPolicy.guessCharset(bytes.copyOf(minOf(bytes.size, 65536)))
        val safe = if (BookPolicy.charsetAvailable(charsetName)) charsetName else "UTF-8"
        return String(bytes, charsetOf(safe)).trimStart('\uFEFF')
    }

    private fun charsetOf(name: String): java.nio.charset.Charset = try {
        java.nio.charset.Charset.forName(name)
    } catch (e: Exception) {
        Charsets.UTF_8
    }

    private fun openStream(context: Context, uri: Uri): InputStream? = try {
        // 在线书库下载下来的书在 App 私有目录里，路径是 file://；ContentResolver 打不开 file 方案，
        // 这里必须自己分流，否则「下载成功但一打开就是空白」。
        if (uri.scheme == "file") {
            val p = uri.path
            if (p.isNullOrBlank()) null else java.io.File(p).inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }
    } catch (e: Exception) {
        null
    }

    /** 目录：纯文本按「第X章 / Chapter N / 序言」切，切不出来就按每 20 万字的块给个「第N部分」。 */
    fun chaptersOf(fileName: String, text: String): List<BookChapter> {
        val raw = BookPolicy.splitChapters(text)
        val list = mutableListOf<BookChapter>()
        if (raw.size > 1) {
            raw.forEachIndexed { i, pair ->
                list.add(BookChapter(pair[0], pair[1], i))
            }
            // 第一项「开头」如果后面紧跟真正的第一章，就去掉这个占位，目录更干净
            if (list.size > 1 && list[0].title == "开头" && (list[1].href.toLongOrNull() ?: 0L) < 200) {
                list.removeAt(0)
                return list.mapIndexed { i, c -> c.copy(index = i) }
            }
            return list
        }
        val size = text.length
        if (size == 0) return listOf(BookChapter("（空文件）", "0", 0))
        val chunk = 200_000
        val n = BookPolicy.chunkCount(size, chunk).coerceAtLeast(1)
        for (i in 0 until n) list.add(BookChapter("第 ${i + 1} 部分", (i * chunk).toString(), i))
        return list
    }

    // ---------- EPUB ----------

    /**
     * 解压并解析 EPUB。返回 null 表示这文件不是合法 EPUB（或解压失败），界面上要如实提示。
     * 目录优先级：EPUB3 nav（<nav epub:type="toc">）→ EPUB2 toc.ncx → spine 顺序。
     */
    suspend fun openEpub(context: Context, uri: Uri, cacheKey: String): EpubBook? {
        val root = File(context.cacheDir, "books/$cacheKey")
        val marker = File(root, ".unpacked")
        if (!marker.exists()) {
            root.deleteRecursively()
            root.mkdirs()
            val tmp = File(root, "_book.epub")
            val src = openStream(context, uri) ?: return null
            src.use { input -> tmp.outputStream().use { output -> input.copyTo(output) } }
            try {
                ZipFile(tmp).use { zip ->
                    zip.entries().asSequence().forEach { e ->
                        if (e.isDirectory) return@forEach
                        val out = File(root, e.name)
                        // 防路径穿越：解析后的路径必须还在 root 里
                        if (!out.canonicalPath.startsWith(root.canonicalPath + File.separator)) return@forEach
                        out.parentFile?.mkdirs()
                        zip.getInputStream(e).use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                    }
                }
            } catch (e: Exception) {
                root.deleteRecursively()
                return null
            }
            tmp.delete()
            marker.writeText("1")
        }

        val container = File(root, "META-INF/container.xml")
        var opfPath = ""
        if (container.exists()) {
            runCatching {
                val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(container)
                val nodes = doc.getElementsByTagName("rootfile")
                if (nodes.length > 0) {
                    opfPath = nodes.item(0).attributes.getNamedItem("full-path")?.nodeValue ?: ""
                }
            }
        }
        if (opfPath.isEmpty()) {
            val guess = root.walkTopDown().firstOrNull { it.isFile && it.extension.lowercase() == "opf" }
            opfPath = guess?.relativeTo(root)?.path ?: return null
        }
        val opf = File(root, opfPath)
        if (!opf.exists()) return null
        val opfDir = opf.parentFile ?: root

        val manifest = LinkedHashMap<String, String>()   // id -> href(相对 opf)
        val spine = mutableListOf<String>()              // 顺序的 href
        var bookTitle = ""
        var navHref = ""
        var ncxHref = ""
        runCatching {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(opf)
            val meta = doc.getElementsByTagName("dc:title")
            if (meta.length > 0) bookTitle = meta.item(0).textContent?.trim() ?: ""
            val items = doc.getElementsByTagName("item")
            for (i in 0 until items.length) {
                val el = items.item(i)
                val id = el.attributes.getNamedItem("id")?.nodeValue ?: continue
                val href = el.attributes.getNamedItem("href")?.nodeValue ?: continue
                manifest[id] = href
                val props = el.attributes.getNamedItem("properties")?.nodeValue ?: ""
                if (props.contains("nav")) navHref = href
            }
            val itemrefs = doc.getElementsByTagName("itemref")
            for (i in 0 until itemrefs.length) {
                val idref = itemrefs.item(i).attributes.getNamedItem("idref")?.nodeValue ?: continue
                manifest[idref]?.let { spine.add(it) }
            }
            val spineEl = doc.getElementsByTagName("spine").item(0)
            if (spineEl != null) {
                ncxHref = spineEl.attributes.getNamedItem("toc")?.nodeValue ?: ""
                if (ncxHref.isNotEmpty()) ncxHref = manifest[ncxHref] ?: ""
            }
        }
        if (spine.isEmpty()) return null

        val toc = LinkedHashMap<String, String>() // 归一化后的 href(相对 opf) -> 标题
        if (navHref.isNotEmpty()) parseNav(File(opfDir, navHref), toc)
        if (toc.isEmpty() && ncxHref.isNotEmpty()) parseNcx(File(opfDir, ncxHref), toc)

        val chapters = spine.mapIndexed { i, href ->
            val key = normalizeHref(href)
            val title = toc[key] ?: toc[stripAnchor(href)] ?: "第 ${i + 1} 章"
            BookChapter(title, href, i)
        }
        val warning = if (toc.isEmpty()) "这本书没有目录（EPUB 里缺 nav/ncx），已按正文顺序列出" else ""
        return EpubBook(
            title = bookTitle.ifBlank { BookPolicy.titleOf(File(opfPath).name) },
            chapters = chapters,
            rootDir = File(opfDir, "").absoluteFile,
            warning = warning
        )
    }

    private fun parseNav(file: File, out: MutableMap<String, String>) {
        if (!file.exists()) return
        runCatching {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val links = doc.getElementsByTagName("a")
            for (i in 0 until links.length) {
                val a = links.item(i)
                val href = a.attributes.getNamedItem("href")?.nodeValue ?: continue
                val text = a.textContent?.trim() ?: ""
                if (text.isEmpty()) continue
                val key = normalizeHref(href)
                if (!out.containsKey(key)) out[key] = text
            }
        }
    }

    private fun parseNcx(file: File, out: MutableMap<String, String>) {
        if (!file.exists()) return
        runCatching {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val navPoints = doc.getElementsByTagName("navPoint")
            for (i in 0 until navPoints.length) {
                val np = navPoints.item(i)
                val textNodes = np.childNodes
                var title = ""
                var href = ""
                for (k in 0 until textNodes.length) {
                    val child = textNodes.item(k)
                    if (child.nodeName == "navLabel") title = child.textContent?.trim() ?: ""
                    if (child.nodeName == "content") href = child.attributes?.getNamedItem("src")?.nodeValue ?: ""
                }
                if (title.isEmpty() || href.isEmpty()) continue
                val key = normalizeHref(href)
                if (!out.containsKey(key)) out[key] = title
            }
        }
    }

    /** 目录里的 href 和 spine 里的 href 常带不同编码/锚点，统一成「去掉锚点、../ 抹平」再比。 */
    private fun normalizeHref(href: String): String = stripAnchor(href).replace("./", "").replace("\\", "/")

    private fun stripAnchor(href: String): String {
        val cut = href.indexOf('#')
        return if (cut >= 0) href.substring(0, cut) else href
    }

    fun clearCache(context: Context) {
        runCatching { File(context.cacheDir, "books").deleteRecursively() }
    }
}
