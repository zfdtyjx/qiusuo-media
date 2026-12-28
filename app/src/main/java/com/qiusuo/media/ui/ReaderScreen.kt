package com.qiusuo.media.ui

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.qiusuo.media.AppViewModel
import com.qiusuo.media.Prefs
import com.qiusuo.media.data.BookChapter
import com.qiusuo.media.data.BookFiles
import com.qiusuo.media.data.EpubBook
import com.qiusuo.media.data.MediaItem
import com.qiusuo.media.data.PdfBook
import com.qiusuo.media.domain.BookPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val CHUNK = 3000
private const val POS_UNIT = 1_000_000L

private enum class BookKind { TXT, EPUB, PDF, HTML, UNSUPPORTED }

private fun kindOf(item: MediaItem): BookKind = when (item.container.lowercase()) {
    "pdf" -> BookKind.PDF
    "epub" -> BookKind.EPUB
    "txt", "md", "markdown" -> BookKind.TXT
    "html", "htm", "xhtml" -> BookKind.HTML
    else -> BookKind.UNSUPPORTED
}

/**
 * 阅读器。三种真能读的：纯文本（TXT/MD，含章节与全文检索）、EPUB（解压后按章用 WebView 显示，
 * 目录来自 nav/ncx）、PDF（系统 PdfRenderer 逐页渲染）。其它格式（mobi/azw3/cbz/djvu/chm…）
 * 如实显示「这台机器上没有内置解析器，打不开」，不假装能读。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(vm: AppViewModel, item: MediaItem, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val kind = kindOf(item)

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var fontSize by remember { mutableIntStateOf(Prefs.readerFontSp) }

    // 纯文本
    var text by remember { mutableStateOf("") }
    var chapters by remember { mutableStateOf<List<BookChapter>>(emptyList()) }
    var chapterIndex by remember { mutableIntStateOf(0) }

    // EPUB
    var epub by remember { mutableStateOf<EpubBook?>(null) }

    // PDF
    var pdf by remember { mutableStateOf<PdfBook?>(null) }
    var page by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var tocOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()

    // 建议检索词：目录标题 + 正文高频词，没有目录也有
    val suggestKeys = remember(text, chapters, epub, item.id) {
        val sample = when (kind) {
            BookKind.TXT, BookKind.HTML -> text
            else -> ""
        }
        val heads = when (kind) {
            BookKind.EPUB -> epub?.chapters?.map { arrayOf(it.title, "0") } ?: emptyList()
            else -> chapters.map { arrayOf(it.title, it.href) }
        }
        BookPolicy.suggestKeys(item.title, heads, sample)
    }

    LaunchedEffect(item.id) {
        loading = true
        error = ""
        when (kind) {
            BookKind.TXT, BookKind.HTML -> {
                val pair = withContext(Dispatchers.IO) {
                    val t = runCatching { BookFiles.readText(ctx, Uri.parse(item.path)) }.getOrDefault("")
                    t to runCatching { BookFiles.chaptersOf(item.title, t) }.getOrDefault(emptyList())
                }
                text = pair.first
                chapters = pair.second
                if (text.isBlank()) error = "这个文件是空的，或系统没给读权限"
                chapterIndex = ((item.lastPositionMs / POS_UNIT).toInt()).coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            }
            BookKind.EPUB -> {
                val book = withContext(Dispatchers.IO) {
                    runCatching { BookFiles.openEpub(ctx, Uri.parse(item.path), "b${item.id}") }.getOrNull()
                }
                epub = book
                if (book == null) error = "这本 EPUB 打不开（文件损坏，或不是标准 EPUB）"
                chapterIndex = ((item.lastPositionMs / POS_UNIT).toInt()).coerceIn(0, (book?.chapters?.size ?: 1) - 1)
            }
            BookKind.PDF -> {
                val b = withContext(Dispatchers.IO) {
                    runCatching { PdfBook.open(ctx, Uri.parse(item.path)) }.getOrNull()
                }
                pdf = b
                if (b == null) error = "这个 PDF 打不开（可能加密，或文件已损坏）"
                page = item.lastPositionMs.toInt().coerceIn(0, (b?.pageCount ?: 1) - 1)
            }
            BookKind.UNSUPPORTED -> error = "「${item.container.uppercase()}」这台机器上没有内置解析器，打不开。\n想看的话把它转成 PDF / EPUB / TXT 再放进来。"
        }
        loading = false
    }

    DisposableEffect(item.id) {
        onDispose {
            runCatching { pdf?.close() }
            runCatching { vm.saveBookProgress(item.id, 0, force = false) }
        }
    }

    // 进度回写（切章、翻页时；每章/每页一次，不按滚动像素狂写）
    LaunchedEffect(chapterIndex, kind) {
        if (!loading) vm.saveBookProgress(item.id, chapterIndex * POS_UNIT, force = true)
    }
    LaunchedEffect(page, kind) {
        if (!loading && kind == BookKind.PDF) vm.saveBookProgress(item.id, page.toLong(), force = true)
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column {
                        Text(item.title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = when (kind) {
                            BookKind.EPUB -> epub?.chapters?.getOrNull(chapterIndex)?.title ?: ""
                            BookKind.PDF -> if (pdf != null) "${page + 1} / ${pdf!!.pageCount} 页" else ""
                            BookKind.TXT, BookKind.HTML -> chapters.getOrNull(chapterIndex)?.title ?: ""
                            else -> BookPolicy.typeLabel(item.title + "." + item.container)
                        }
                        if (sub.isNotEmpty()) {
                            Text(sub, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") }
                },
                actions = {
                    if (kind != BookKind.UNSUPPORTED) {
                        IconButton(onClick = { tocOpen = true }) { Icon(Icons.Filled.Menu, "目录") }
                        if (kind == BookKind.TXT || kind == BookKind.HTML || kind == BookKind.EPUB) {
                            IconButton(onClick = { searchOpen = true }) { Icon(Icons.Filled.Search, "搜书内") }
                        }
                    }
                    TextButton(onClick = { fontSize = (fontSize - 1).coerceAtLeast(12); Prefs.readerFontSp = fontSize }) { Text("A-", fontSize = 12.sp) }
                    TextButton(onClick = { fontSize = (fontSize + 1).coerceAtMost(32); Prefs.readerFontSp = fontSize }) { Text("A+", fontSize = 12.sp) }
                }
            )
        }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                error.isNotEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onBack) { Text("返回书架") }
                    }
                }
                kind == BookKind.TXT || kind == BookKind.HTML -> {
                    TextBody(text, chapters, chapterIndex, fontSize, listState, onBoundary = { dir ->
                        val next = chapterIndex + dir
                        if (next in chapters.indices) chapterIndex = next
                    })
                }
                kind == BookKind.EPUB -> {
                    epub?.let { EpubMedia(it, chapterIndex, fontSize) { idx ->
                        chapterIndex = idx.coerceIn(0, it.chapters.size - 1)
                    } }
                }
                kind == BookKind.PDF -> {
                    PdfBody(pdf, page, onPage = { page = it })
                }
            }
        }
    }

    if (tocOpen) {
        BookListSheet(
            title = "目录 · ${suggestKeys.size} 个建议检索词",
            onDismiss = { tocOpen = false }
        ) {
            if (suggestKeys.isNotEmpty()) {
                LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(suggestKeys) { k ->
                        FilterChip(selected = false, onClick = { tocOpen = false; searchOpen = true; vm.bookSearchSeed = k }, label = { Text(k, fontSize = 11.sp) })
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
            }
            val heads: List<Pair<String, Int>> = when (kind) {
                BookKind.EPUB -> epub?.chapters?.map { it.title to it.index } ?: emptyList()
                BookKind.PDF -> (0 until (pdf?.pageCount ?: 0)).map { "第 ${it + 1} 页" to it }
                else -> chapters.map { it.title to it.index }
            }
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(heads) { i, (t, idx) ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            tocOpen = false
                            if (kind == BookKind.PDF) page = idx else chapterIndex = idx
                        }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(t, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        val active = if (kind == BookKind.PDF) idx == page else idx == chapterIndex
                        if (active) Text("在读", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    if (searchOpen) {
        val initial = vm.bookSearchSeed.also { vm.bookSearchSeed = "" }
        SearchSheet(
            initial = initial,
            onDismiss = { searchOpen = false },
            onSearch = { q ->
                withContextSearch(ctx, item, kind, text, epub, q)
            },
            onJump = { idx ->
                searchOpen = false
                chapterIndex = idx
            },
            canSearch = kind != BookKind.PDF,
            pdfNote = "PDF 只做了按页翻，没法全文检索（系统渲染器不提供取字）"
        )
    }
}

// ---------------- 纯文本 ----------------

@Composable
private fun TextBody(
    text: String,
    chapters: List<BookChapter>,
    chapterIndex: Int,
    fontSize: Int,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onBoundary: (Int) -> Unit
) {
    val chapter = chapters.getOrNull(chapterIndex)
    val start = chapter?.href?.toLongOrNull()?.toInt() ?: 0
    val end = chapters.getOrNull(chapterIndex + 1)?.href?.toLongOrNull()?.toInt() ?: text.length
    val body = if (text.isNotEmpty() && end > start) text.substring(start.coerceIn(0, text.length), end.coerceIn(0, text.length)) else text
    val blocks = remember(body) { if (body.isEmpty()) emptyList() else body.chunked(CHUNK) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp), state = listState) {
        itemsIndexed(blocks) { i, b ->
            Text(
                b,
                fontSize = fontSize.sp,
                lineHeight = (fontSize * 1.7f).sp,
                fontFamily = FontFamily.Serif,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(10.dp))
            if (i == blocks.lastIndex && chapterIndex < chapters.size - 1) {
                TextButton(onClick = { onBoundary(1) }, modifier = Modifier.fillMaxWidth()) { Text("下一章：${chapters[chapterIndex + 1].title}") }
            }
        }
    }
}

// ---------------- EPUB ----------------

@Composable
private fun EpubMedia(book: EpubBook, chapterIndex: Int, fontSize: Int, onPick: (Int) -> Unit) {
    val chapter = book.chapters.getOrNull(chapterIndex) ?: return
    val file = remember(book, chapterIndex) {
        runCatching { File(book.rootDir, chapter.href).canonicalFile }.getOrNull()
            ?.takeIf { it.exists() }
    }
    var web by remember { mutableStateOf<WebView?>(null) }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = true
                    settings.allowContentAccess = true
                    // EPUB 章节里的 <img src="Images/x.jpg"> 是从 file 页面再读 file，
                    // 不开这个开关图片全白块（只放开同源文件访问，不放开跨域请求）
                    settings.allowFileAccessFromFileURLs = true
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.textZoom = 100 + (fontSize - 18) * 8
                    setBackgroundColor(android.graphics.Color.WHITE)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.scrollTo(0, 0)
                        }
                    }
                    web = this
                }
            },
            update = { v ->
                v.settings.textZoom = 100 + (fontSize - 18) * 8
            }
        )
        // 章节切换时加载新章节文件（图片走相对路径，file:// 能直接带上）
        LaunchedEffect(file, chapterIndex) {
            val f = file ?: return@LaunchedEffect
            web?.loadUrl("file://${f.absolutePath}")
        }
        // 上下拖动到底部/顶部时翻章：用一条透明点击区，避免误翻
        Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(8.dp)) {
            TextButton(onClick = { if (chapterIndex > 0) onPick(chapterIndex - 1) }) { Text("上一章", fontSize = 12.sp) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { if (chapterIndex < book.chapters.size - 1) onPick(chapterIndex + 1) }) { Text("下一章", fontSize = 12.sp) }
        }
    }
}

// ---------------- PDF ----------------

@Composable
private fun PdfBody(pdf: PdfBook?, page: Int, onPage: (Int) -> Unit) {
    if (pdf == null) return
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }.toInt()
        var bmp by remember(page, widthPx) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(page, widthPx) {
            bmp = withContext(Dispatchers.IO) { pdf.render(page, widthPx) }
        }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.White), contentAlignment = Alignment.Center) {
                val b = bmp
                if (b == null) CircularProgressIndicator() else
                    Image(b.asImageBitmap(), "第 ${page + 1} 页", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { if (page > 0) onPage(page - 1) }) { Text("上一页", fontSize = 12.sp) }
                Slider(
                    value = page.toFloat(),
                    onValueChange = { onPage(it.toInt().coerceIn(0, pdf.pageCount - 1)) },
                    valueRange = 0f..(pdf.pageCount - 1).coerceAtLeast(1).toFloat(),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { if (page < pdf.pageCount - 1) onPage(page + 1) }) { Text("下一页", fontSize = 12.sp) }
                Spacer(Modifier.width(4.dp))
                Text("${page + 1}/${pdf.pageCount}", fontSize = 11.sp)
            }
        }
    }
}

// ---------------- 抽屉组件 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookListSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().padding(bottom = 12.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            content()
        }
    }
}

// ---------------- 书内检索 ----------------

private data class Hit(val chapter: Int, val chapterTitle: String, val snippet: String)

private suspend fun withContextSearch(
    ctx: android.content.Context,
    item: MediaItem,
    kind: BookKind,
    text: String,
    epub: EpubBook?,
    query: String
): List<Hit> = withContext(Dispatchers.IO) {
    val q = query.trim()
    if (q.isEmpty()) return@withContext emptyList()
    val out = mutableListOf<Hit>()
    when (kind) {
        BookKind.TXT, BookKind.HTML -> {
            val chapters = BookFiles.chaptersOf(item.title, text)
            var from = 0
            while (out.size < 200) {
                val i = text.indexOf(q, from, ignoreCase = true)
                if (i < 0) break
                val ci = chapters.indexOfLast { (it.href.toLongOrNull() ?: 0L) <= i }.coerceAtLeast(0)
                out.add(Hit(ci, chapters.getOrNull(ci)?.title ?: "", BookPolicy.snippet(text, i, 40)))
                from = i + q.length.coerceAtLeast(1)
            }
        }
        BookKind.EPUB -> {
            epub?.chapters?.forEach { ch ->
                if (out.size >= 200) return@forEach
                val f = runCatching { File(epub.rootDir, ch.href) }.getOrNull() ?: return@forEach
                if (!f.exists()) return@forEach
                val raw = runCatching { f.readText() }.getOrNull() ?: return@forEach
                val plain = raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s{2,}"), " ")
                val i = plain.indexOf(q, ignoreCase = true)
                if (i >= 0) out.add(Hit(ch.index, ch.title, BookPolicy.snippet(plain, i, 40)))
            }
        }
        else -> Unit
    }
    out
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchSheet(
    initial: String,
    onDismiss: () -> Unit,
    onSearch: suspend (String) -> List<Hit>,
    onJump: (Int) -> Unit,
    canSearch: Boolean,
    pdfNote: String
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var q by remember { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var hits by remember { mutableStateOf<List<Hit>>(emptyList()) }
    var done by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = q,
                onValueChange = { q = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("书里找一段话（支持中文单字）", fontSize = 12.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { })
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (!canSearch) pdfNote else if (busy) "正在找…" else if (done) "找到 ${hits.size} 处" else "输入关键词后点「找」",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                )
                TextButton(enabled = canSearch && !busy && q.isNotBlank(), onClick = {
                    scope.launch {
                        busy = true
                        done = false
                        hits = onSearch(q)
                        busy = false
                        done = true
                    }
                }) { Text("找") }
            }
            if (!canSearch) return@Column
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(hits) { _, h ->
                    Column(Modifier.fillMaxWidth().clickable { onJump(h.chapter) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(h.chapterTitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        Text(h.snippet, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                }
            }
        }
    }
}
