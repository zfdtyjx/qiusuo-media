package com.qiusuo.media.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.Closeable

/**
 * PDF 逐页渲染。用系统自带的 PdfRenderer（android.graphics.pdf），不引第三方依赖。
 *
 * 有些文件选择器（云盘、网盘 App）给的 URI 打不开文件描述符，这时把整本复制到 cache 再用，
 * 速度慢一点但能读；复制失败就抛出，由界面提示「打不开」。
 */
class PdfBook private constructor(
    private val renderer: PdfRenderer,
    private val pfd: ParcelFileDescriptor?,
    private val temp: File?
) : Closeable {

    val pageCount: Int get() = renderer.pageCount

    /** 渲染第 index 页（0 起）到指定宽度；高度按页面比例算。 */
    fun render(index: Int, widthPx: Int): Bitmap? {
        val i = index.coerceIn(0, pageCount - 1)
        return try {
            renderer.openPage(i).use { page ->
                val w = widthPx.coerceAtLeast(320)
                val h = (page.height.toFloat() / page.width.toFloat() * w).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        } catch (e: Exception) {
            null
        }
    }

    override fun close() {
        runCatching { renderer.close() }
        runCatching { pfd?.close() }
        runCatching { temp?.delete() }
    }

    companion object {
        /** 打开失败抛异常，由调用方 try/catch 转成界面提示。 */
        fun open(context: Context, uri: Uri): PdfBook {
            // file:// （在线书库下载到私有目录的书）走本地 fd；其余走 ContentResolver
            val pfd = if (uri.scheme == "file") {
                runCatching {
                    ParcelFileDescriptor.open(File(requireNotNull(uri.path)), ParcelFileDescriptor.MODE_READ_ONLY)
                }.getOrNull()
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")
            }
            if (pfd != null) {
                return PdfBook(PdfRenderer(pfd), pfd, null)
            }
            // 退路：复制到 cache 再打开
            val tmp = File(context.cacheDir, "pdf/${System.currentTimeMillis()}.pdf")
            tmp.parentFile?.mkdirs()
            val input = if (uri.scheme == "file") File(requireNotNull(uri.path)).inputStream()
            else context.contentResolver.openInputStream(uri)
            input.use { src ->
                requireNotNull(src) { "读不到文件" }
                tmp.outputStream().use { out -> src.copyTo(out) }
            }
            require(tmp.length() > 0) { "文件是空的" }
            val pfd2 = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
            return PdfBook(PdfRenderer(pfd2), pfd2, tmp)
        }
    }
}
