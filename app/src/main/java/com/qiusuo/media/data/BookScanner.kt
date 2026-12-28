package com.qiusuo.media.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.qiusuo.media.domain.BookPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 电子书自动扫描：不用用户再手选文件夹，直接翻手机里已有的文档。
 *
 * 两条路：
 * 1) 有「所有文件访问」权限（Android 11+ 的 MANAGE_EXTERNAL_STORAGE，或低版本的读存储权限）→ 直接走文件系统，
 *    最全，连 Download/微信/QQ 收到的 PDF 都能捞到；
 * 2) 没这个权限 → 退回 MediaStore.Files，按 display_name 后缀筛 pdf/epub/txt/md 等。Android 13 起系统不给
 *    App 读别人写的文档，这一路只能拿到自己能看到的那些，所以界面会明说「没给全盘权限，只扫到 N 本」。
 *
 * 归类全部按文件名＋所在目录自动算（BookPolicy.groupOf），用户不用手动分类。
 */
object BookScanner {

    private const val MAX_FILES = 4000
    private const val MAX_DEPTH = 7

    /** 扫描时整棵跳过的目录：系统缓存、回收站、应用私有数据，翻进去只会拖慢还可能报错。 */
    private val skipDirs = setOf(
        "android", "lost.dir", "dcim", "movies", "music", "pictures", "notifications",
        "miui", "coloros", "huawei", "backups", "cache", ".thumbnails"
    )

    fun hasAllFilesAccess(context: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    } catch (e: Exception) {
        false
    }

    /**
     * 全自动扫书。返回去重后的书单，按「分类 → 书名」排好。
     * 不抛异常：某一层读不了就跳过，能扫到多少算多少。
     */
    suspend fun autoScan(context: Context, onProgress: (String) -> Unit = {}): List<MediaItem> =
        withContext(Dispatchers.IO) {
            // 同一本书（名字＋大小相同）只留一条：文件系统和 MediaStore 会各报一遍
            val byKey = LinkedHashMap<String, MediaItem>()

            if (hasAllFilesAccess(context)) {
                onProgress("正在翻手机里的文档…")
                scanFileTree(context, byKey, onProgress)
            } else {
                onProgress("没有全盘权限，先用系统索引找…")
            }
            onProgress("正在查系统文件索引…")
            scanMediaStore(context, byKey)

            onProgress("正在归类…")
            val list = byKey.values
                .filter { it.size in 1..BookPolicy.MAX_OPEN_BYTES }
                .sortedWith(compareBy({ it.album }, { it.title.lowercase() }))
            onProgress("")
            list
        }

    /**
     * 文件系统直扫：从内部存储根目录往下走，限深度、限总数，跳过媒体目录和应用私有目录。
     * 只在有全盘权限时才会被调到。
     */
    private fun scanFileTree(
        context: Context,
        out: MutableMap<String, MediaItem>,
        onProgress: (String) -> Unit
    ) {
        val root = Environment.getExternalStorageDirectory() ?: return
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.addLast(root to 0)
        var visited = 0
        while (stack.isNotEmpty()) {
            if (out.size >= MAX_FILES) break
            val (dir, depth) = stack.removeLast()
            if (depth > MAX_DEPTH) continue
            val children = try {
                dir.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue
            for (f in children) {
                if (out.size >= MAX_FILES) break
                visited++
                if (visited % 400 == 0) onProgress("已翻 $visited 个文件，找到 ${out.size} 本…")
                val name = f.name ?: continue
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (name.lowercase() in skipDirs) continue
                    stack.addLast(f to depth + 1)
                } else {
                    if (!BookPolicy.isBook(name)) continue
                    val size = try {
                        f.length()
                    } catch (e: Exception) {
                        0L
                    }
                    if (size <= 0L) continue
                    addOne(
                        out,
                        name = name,
                        size = size,
                        folder = f.parentFile?.name ?: "",
                        uri = Uri.fromFile(f)
                    )
                }
            }
        }
        onProgress("文件系统里找到 ${out.size} 本…")
    }

    /** MediaStore.Files 兜底：按 display_name 后缀筛，SQL 层先筛掉绝大多数，避免把几万条记录全拉回来。 */
    private fun scanMediaStore(context: Context, out: MutableMap<String, MediaItem>) {
        val uri = MediaStore.Files.getContentUri("external")
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            if (Build.VERSION.SDK_INT >= 29) add(MediaStore.MediaColumns.RELATIVE_PATH)
            add(MediaStore.MediaColumns.DATA)
        }.toTypedArray()
        // 用后缀过滤；SQLite 的 LIKE 对英文字母不区分大小写
        val exts = listOf("pdf", "epub", "txt", "md", "html", "htm", "mobi", "azw3", "azw", "cbz", "cbr", "djvu", "chm", "rtf", "doc", "docx", "odt", "fb2")
        val selection = exts.joinToString(" OR ") { "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.$it'" }

        val cursor = try {
            context.contentResolver.query(uri, projection, selection, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")
        } catch (e: Exception) {
            null
        } ?: return

        cursor.use { c ->
            val idIdx = c.getColumnIndex(MediaStore.MediaColumns._ID)
            val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val relIdx = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
            while (c.moveToNext()) {
                val id = if (idIdx >= 0) c.getLong(idIdx) else continue
                val name = if (nameIdx >= 0) c.getString(nameIdx) ?: "" else ""
                if (!BookPolicy.isBook(name)) continue
                val size = if (sizeIdx >= 0) c.getLong(sizeIdx) else 0L
                if (size <= 0L) continue
                val rel = if (relIdx >= 0) (c.getString(relIdx) ?: "") else ""
                val data = if (dataIdx >= 0) (c.getString(dataIdx) ?: "") else ""
                val folder = when {
                    rel.isNotBlank() -> rel.trimEnd('/').substringAfterLast('/')
                    data.isNotEmpty() -> File(data).parentFile?.name ?: ""
                    else -> ""
                }
                // 文件系统已经拿到的（同一名字＋大小）就不重复记 MediaStore 那条
                addOne(
                    out,
                    name = name,
                    size = size,
                    folder = folder,
                    uri = ContentUris.withAppendedId(uri, id)
                )
            }
        }
    }

    private fun addOne(
        out: MutableMap<String, MediaItem>,
        name: String,
        size: Long,
        folder: String,
        uri: Uri
    ) {
        val key = name.lowercase() + "|" + size
        if (out.containsKey(key)) return
        val title = BookPolicy.titleOf(name)
        val type = BookPolicy.typeLabel(name)
        // 分类名放 album，真实目录名留 folder：书架按 album 分组，检索仍能按目录名搜
        val group = BookPolicy.groupOf(name, folder)
        out[key] = MediaItem(
            kind = BookPolicy.KIND_BOOK,
            sourceType = 1,
            title = title,
            artist = type,
            album = group,
            path = uri.toString(),
            folder = folder,
            size = size,
            container = BookPolicy.extOf(name),
            parseStatus = if (BookPolicy.canOpen(name)) "OK" else "UNSUPPORTED",
            searchBlob = (title + " " + folder + " " + type + " " + group + " " + BookPolicy.seriesKey(name)).trim()
        )
    }
}
