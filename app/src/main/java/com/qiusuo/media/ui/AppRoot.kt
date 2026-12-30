package com.qiusuo.media.ui

import kotlinx.coroutines.launch
import com.qiusuo.media.domain.BookSourcePolicy
import com.qiusuo.media.domain.QueueEditPolicy
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.lazy.rememberLazyListState
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.qiusuo.media.AppViewModel
import com.qiusuo.media.BuildConfig
import com.qiusuo.media.Prefs
import com.qiusuo.media.ProgressUi
import com.qiusuo.media.domain.AudioEffectPolicy
import com.qiusuo.media.domain.AspectRatioPolicy
import com.qiusuo.media.domain.MediaDeletePolicy
import com.qiusuo.media.domain.OnlineRecordPolicy
import com.qiusuo.media.domain.ResumePolicy
import com.qiusuo.media.domain.MediaDecodePolicy
import com.qiusuo.media.domain.MediaTagPolicy
import com.qiusuo.media.data.BookHit
import com.qiusuo.media.data.MediaItem
import com.qiusuo.media.data.PlayMode
import com.qiusuo.media.data.SortBy
import com.qiusuo.media.update.Updater
import kotlinx.coroutines.delay
import java.util.Locale

// 主界面只留四个页签：播放列表不再是常驻页签（点开某集就按剧集顺序自动连播，不需要先去看列表），
// 列表功能保留在「我的 → 播放列表」和播放页底栏那一行。
private val tabs = listOf("首页", "本地库", "在线", "我的")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: AppViewModel) {
    var tab by remember { mutableStateOf(0) }
    var settingsOpen by remember { mutableStateOf(false) }
    var cacheOpen by remember { mutableStateOf(false) }
    var favOpen by remember { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }

    // 本地音乐（MediaStore content://）删除要系统弹窗确认：拉起系统删除请求，回来再回调
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        vm.finishSystemDelete(res.resultCode == Activity.RESULT_OK)
    }

    // 电子书：Android 13 起普通权限读不到 PDF/EPUB/TXT，只能让用户用系统文件选择器挑一个文件夹授权
    val bookPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addBookFolder(uri)
    }

    // 框架第 10 条：UI 首帧就绪握手，10 秒内调用则确认 web.json 覆盖层生效
    LaunchedEffect(Unit) { vm.appReady() }

    BackHandler(enabled = vm.showVideo) { vm.closeVideo() }
    BackHandler(enabled = !vm.showVideo && settingsOpen) { settingsOpen = false }
    BackHandler(enabled = !vm.showVideo && !settingsOpen && cacheOpen) { cacheOpen = false }
    BackHandler(enabled = !vm.showVideo && !settingsOpen && !cacheOpen && favOpen) { favOpen = false }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column {
                MiniPlayer(vm, onOpen = { vm.reopenCurrent() })
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    tabs.forEachIndexed { i, label ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { vm.onTabSwitch(); tab = i },
                            icon = {
                                Icon(
                                    when (i) {
                                        0 -> Icons.Filled.Home
                                        1 -> Icons.Filled.VideoLibrary
                                        2 -> Icons.Filled.Public
                                        else -> Icons.Filled.Person
                                    },
                                    contentDescription = label
                                )
                            },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (tab) {
                0 -> HomeScreen(vm, onGoLibrary = { vm.onTabSwitch(); tab = 1 }, onGoOnline = { vm.onTabSwitch(); tab = 2 }, onOpenCache = { cacheOpen = true })
                1 -> LibraryScreen(vm) { bookPicker.launch(null) }
                2 -> OnlineScreen(vm)
                else -> MineScreen(
                    vm,
                    onOpenSettings = { settingsOpen = true },
                    onOpenCache = { cacheOpen = true },
                    onOpenFavorites = { favOpen = true },
                    onOpenQueue = { queueOpen = true }
                )
            }
        }
    }

    if (vm.showVideo) VideoScreen(vm, onOpenQueue = { queueOpen = true })
    // 阅读器：全屏盖在上面，返回键先关阅读器
    vm.readingBook?.let { book ->
        BackHandler { vm.closeBook() }
        ReaderScreen(vm, book) { vm.closeBook() }
    }
    if (vm.nowPlayingOpen && vm.playingKind != 2) MusicScreen(vm)
    if (settingsOpen) SettingsScreen(vm) { settingsOpen = false }
    // 播放列表是盖在最上层的一层（播放页里也能点开），返回键先关它。
    // 注册位置放在 VideoScreen 之后，后注册的回调优先，否则在播放页里按返回会直接退出视频。
    if (queueOpen) BackHandler { queueOpen = false }
    if (queueOpen) QueueScreen(vm) { queueOpen = false }
    if (cacheOpen) CacheScreen(vm) { cacheOpen = false }
    if (favOpen) FavoritesScreen(vm) { favOpen = false }
    // 删除确认弹窗（本地音乐/缓存音乐/在线记录，按来源显示不同后果）
    vm.pendingDelete?.let { item ->
        DeleteConfirmDialog(
            item = item,
            onDismiss = { vm.cancelDelete() },
            onConfirm = {
                val sender = vm.confirmDelete(item)
                if (sender != null) {
                    runCatching { deleteLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
                        .onFailure { vm.finishSystemDelete(false) }
                }
            }
        )
    }
    vm.progress?.let { ProgressDialog(it) }
    vm.newVersion?.let { UpdateDialog(vm, it) }
    if (vm.diagOpen) UpdateDiagDialog(vm)

    val t = vm.toast
    if (t.isNotBlank()) {
        LaunchedEffect(t) {
            delay(2600)
            vm.clearToast()
        }
        Box(Modifier.fillMaxSize().padding(bottom = 96.dp).zIndex(30f), contentAlignment = Alignment.BottomCenter) {
            Surface(
                color = Color(0xE6202020),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.padding(horizontal = 24.dp)
            ) {
                Text(
                    t,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }

    if (vm.scanning && !vm.showVideo) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.padding(top = 12.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(vm.scanMsg.ifBlank { "正在扫描…" }, fontSize = 12.sp)
                }
            }
        }
    }
}

// ---------------- 首页 ----------------

@Composable
private fun HomeScreen(vm: AppViewModel, onGoLibrary: () -> Unit, onGoOnline: () -> Unit, onOpenCache: () -> Unit) {
    val videos = vm.count(2)
    val audios = vm.count(1)
    val recents = remember(vm.items) { (vm.recents(2) + vm.recents(1)).sortedByDescending { it.lastPlayed }.take(12) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("求索影音", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("本地视频 · 本地音乐 · 开源在线 · 离线缓存", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onGoOnline) { Text("在线资源") }
            }
        }
        item {
            Card(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatCell("视频", "$videos", Modifier.weight(1f))
                    StatCell("音乐", "$audios", Modifier.weight(1f))
                    StatCell("缓存", "${vm.items.count { it.sourceType == 2 }}", Modifier.weight(1f))
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { vm.scan() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Filled.Refresh, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("扫描本地")
                }
                Button(onClick = onGoLibrary, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Filled.VideoLibrary, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("本地库")
                }
            }
        }
        if (recents.isNotEmpty()) {
            item { SectionTitle("继续播放") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recents, key = { it.id }) { m ->
                        ContinueCard(m) { vm.playSingle(m) }
                    }
                }
            }
        }
        item { SectionTitle("功能入口") }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(14.dp)) {
                Column {
                    MenuRow(if (vm.kindTab == 2) Icons.Filled.VideoLibrary else Icons.Filled.MusicNote,
                        "本地视频 / 音乐", "按时长、清晰度、格式分类，分类内顺序连播", onGoLibrary)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuRow(Icons.Filled.Public, "开源在线资源", "Internet Archive 的 CC/公共领域条目", onGoOnline)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuRow(Icons.Filled.Cloud, "离线缓存", "已下载 ${vm.cachedItems().size} 个 · 看存放地址、删除文件", onOpenCache)
                }
            }
        }
        item {
            Text(
                "只收录明确标注 Creative Commons / 公共领域的开源内容；缓存仅供个人离线收听收看，不提供导出分享。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ContinueCard(m: MediaItem, onClick: () -> Unit) {
    Card(
        Modifier.width(160.dp).clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(if (m.isVideo) "视频" else "音乐", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
            Text(m.title, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Text(fmtDuration(m.durationMs), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val pct = ResumePolicy.progressPermille(m.lastPositionMs, m.durationMs)
            if (pct >= 0) {
                LinearProgressIndicator(
                    progress = { pct / 1000f },
                    modifier = Modifier.fillMaxWidth().height(3.dp).padding(top = 4.dp)
                )
            }
        }
    }
}

// ---------------- 本地库 ----------------

@OptIn(ExperimentalMaterial3Api::class)
/** 本地库顶部的小页签：比默认 FilterChip 窄一圈，三个排完还能给右边的排序留位置。 */
@Composable
private fun TabChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, fontSize = 12.sp, maxLines = 1, softWrap = false) },
        shape = RoundedCornerShape(50),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderWidth = 1.dp,
            borderColor = MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.height(30.dp)
    )
}

@Composable
private fun LibraryScreen(vm: AppViewModel, onAddBookFolder: () -> Unit) {
    val isBook = vm.kindTab == 3
    // 以前这里是直接调 vm.libraryList()：每次重组都把全库（几千条）过滤+排序一遍，
    // 大库滚动、搜索时都会卡。现在按「库内容/分类/搜索词/排序」缓存住，只有这些变了才重算。
    val list = remember(vm.items, vm.kindTab, vm.catDim, vm.catValue, vm.searchQuery, vm.sortBy) {
        if (isBook) vm.bookList() else vm.libraryList()
    }
    var sortMenu by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // 页签用紧凑尺寸：以前默认尺寸一屏刚好铺满，右边「排序：添加时间」被挤成一列竖字。
            TabChip("视频", vm.kindTab == 2) { vm.kindTab = 2; vm.catDim = "all"; vm.catValue = "" }
            Spacer(Modifier.width(6.dp))
            TabChip("音乐", vm.kindTab == 1) { vm.kindTab = 1; vm.catDim = "all"; vm.catValue = "" }
            Spacer(Modifier.width(6.dp))
            TabChip("电子书", isBook) { vm.kindTab = 3; vm.catDim = "all"; vm.catValue = "" }
            Spacer(Modifier.weight(1f))
            Box {
                // 只显示当前排序名 + 小箭头，不再写「排序：」三个字，一行放得下也不会竖排
                TextButton(
                    onClick = { sortMenu = true },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                ) {
                    Text("${vm.sortBy.label} ▾", fontSize = 11.sp, maxLines = 1, softWrap = false)
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    SortBy.values().forEach { s ->
                        DropdownMenuItem(text = { Text(s.label) }, onClick = { vm.sortBy = s; sortMenu = false })
                    }
                }
            }
        }

        OutlinedTextField(
            value = vm.searchQuery,
            onValueChange = { vm.searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = {
                Text(
                    if (isBook) "搜书名、文件夹（支持中文单字）" else "搜索标题、歌手、专辑、文件夹（支持中文单字）",
                    fontSize = 12.sp
                )
            },
            singleLine = true
        )

        LazyRow(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val cats = vm.categories()
            items(cats) { c ->
                FilterChip(
                    selected = vm.catDim == c.dim && vm.catValue == c.value,
                    onClick = { vm.catDim = c.dim; vm.catValue = c.value },
                    label = { Text(c.label, fontSize = 11.sp) }
                )
            }
        }

        if (isBook) {
            // 以前统计文字和「自动扫描 / 开全盘权限 / 指定文件夹」全挤在同一行：
            // 文字一长，右边那个「指定文件夹」就被压成一列竖排的红字，很难看。
            // 现在分两层：上面一行只放统计/进度文字（最多两行、超出省略），下面一行单独放操作按钮，横向排、可左右滑。
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(
                    vm.bookScanMsg.ifBlank { "${list.size} 本 · 点书名开始读 · 左滑可移除" },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { vm.scanBooks() }) { Text("自动扫描", fontSize = 11.sp) }
                    if (!vm.allFilesGranted()) {
                        TextButton(onClick = { vm.requestAllFiles() }) { Text("开全盘权限", fontSize = 11.sp) }
                    }
                    TextButton(onClick = onAddBookFolder) { Text("选文件夹", fontSize = 11.sp) }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${list.size} 个 · 左滑可删", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                if (vm.kindTab == 1) {
                    // 音乐这一栏：原来写死的「从头连播」改成播放顺序开关，点一下换一档
                    // （顺序播放 → 列表循环 → 单曲循环 → 随机播放 → 顺序播放），一眼看得出当前是什么模式
                    TextButton(
                        onClick = { vm.cycleMusicMode() },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("${vm.playMode.label} ▾", fontSize = 11.sp, maxLines = 1, softWrap = false)
                    }
                } else {
                    TextButton(onClick = { vm.playQueueFromCurrent() }) { Text("从头连播") }
                }
            }
        }

        if (isBook && list.isNotEmpty() && !vm.allFilesGranted()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "没开全盘权限，只扫到系统索引里的一部分书",
                    fontSize = 10.sp, color = MaterialTheme.colorScheme.outline, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { vm.requestAllFiles() }) { Text("去开", fontSize = 11.sp) }
            }
        }

        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 28.dp)) {
                    if (isBook) {
                        Text("还没有电子书", fontSize = 14.sp)
                        Text(
                            "点下面「自动扫描」，App 自己去翻手机里的 PDF、EPUB、TXT、MD，按书名自动归类排好，不用你挑文件夹。\n" +
                                "安卓 11 起系统不让 App 随便读别人放的文档：先点「开全盘权限」，在系统页里打开开关，回来再扫一次就全了。",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { vm.scanBooks() }) { Text("自动扫描") }
                        Spacer(Modifier.height(6.dp))
                        if (!vm.allFilesGranted()) {
                            OutlinedButton(onClick = { vm.requestAllFiles() }) { Text("开全盘权限（推荐）") }
                            Spacer(Modifier.height(6.dp))
                        }
                        TextButton(onClick = onAddBookFolder) { Text("也可以只指定一个文件夹", fontSize = 11.sp) }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "支持 PDF / EPUB / TXT / MD / HTML 直接读；mobi、azw3、cbz、djvu、chm 会列出来但打不开",
                            fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text("这里还是空的", fontSize = 14.sp)
                        Text("点“扫描本地”把手机里的音视频收进来", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { vm.scan() }) { Text("开始扫描") }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                // 书架在「全部」视图下按自动归类分组显示：同主题/同系列的书排在一起，组头写分类名。
                // 真目录名、格式另有 chip 可切，用户不用手动建分类。
                if (isBook && (vm.catDim == "all" || vm.catValue.isBlank())) {
                    list.groupBy { it.album.ifBlank { "未分类" } }.forEach { (group, books) ->
                        item(key = "g_$group") {
                            Text(
                                group + " · ${books.size} 本",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                    .padding(horizontal = 16.dp, vertical = 5.dp)
                            )
                        }
                        items(books, key = { it.id }) { m ->
                            BookRow(vm, m) { vm.openBook(m) }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                        }
                    }
                    item { Spacer(Modifier.height(12.dp)) }
                } else {
                itemsIndexed(list, key = { _, it -> it.id }) { index, m ->
                    if (isBook) {
                        BookRow(vm, m) { vm.openBook(m) }
                    } else {
                        MediaRow(
                            vm = vm,
                            m = m,
                            onClick = {
                                // 视频统一走 playSingle：它会去全库捞同剧集、按集号排好再播，
                                // 这样就算当前分类里只筛出一集，也能接着播下一集
                                if (m.kind == 2) vm.playSingle(m) else vm.playFrom(list, index)
                            }
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                }
                item { Spacer(Modifier.height(12.dp)) }
                }
            }
        }
    }
}

/**
 * 书架一行：类型徽标 + 书名 + 文件夹/大小/阅读进度。
 * 左滑可移除（与音视频一致）：书只从书架撤这条记录，手机里的原文件不动，所以不走系统删除弹窗。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookRow(vm: AppViewModel, m: MediaItem, onClick: () -> Unit) {
    val canDel = com.qiusuo.media.domain.MediaDeletePolicy.canDelete(m.kind, m.sourceType)
    if (!canDel) {
        BookRowContent(vm, m, onClick)
        return
    }
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            if (v == SwipeToDismissBoxValue.EndToStart) vm.askDelete(m)
            false
        }
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.error).padding(horizontal = 22.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text("移除", color = MaterialTheme.colorScheme.onError, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    ) {
        BookRowContent(vm, m, onClick)
    }
}

@Composable
private fun BookRowContent(vm: AppViewModel, m: MediaItem, onClick: () -> Unit) {
    val typeLabel = com.qiusuo.media.domain.BookPolicy.typeLabel(m.title + "." + m.container)
    val canOpen = com.qiusuo.media.domain.BookPolicy.canOpen(m.title + "." + m.container)
    val pct = if (m.lastPositionMs > 0) "· 读过" else ""
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(typeLabel, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(m.title, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = buildString {
                append(fmtSize(m.size))
                if (m.folder.isNotBlank()) append(" · ").append(m.folder)
                if (!canOpen) append(" · 打不开（没内置解析器）") else append(" · ").append(typeLabel)
                if (pct.isNotBlank()) append(" ").append(pct)
            }
            Text(sub, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

private fun fmtSize(bytes: Long): String = when {
    bytes <= 0 -> "大小未知"
    bytes < 1024 -> "${bytes} B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaRow(vm: AppViewModel, m: MediaItem, onClick: () -> Unit) {
    val canDel = MediaDeletePolicy.canDelete(m.kind, m.sourceType)
    val row: @Composable () -> Unit = { MediaRowContent(vm, m, onClick, canDel) }
    if (canDel) {
        // 左滑出现红色“删除”，松手弹确认框（由 vm.askDelete 挂起）；确认框关闭前条目自动弹回原位
        val dismissState = rememberSwipeToDismissBoxState(
            confirmValueChange = { v ->
                if (v == SwipeToDismissBoxValue.EndToStart) vm.askDelete(m)
                false
            }
        )
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = false,
            backgroundContent = {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.error).padding(horizontal = 22.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.onError, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        ) { row() }
    } else {
        row()
    }
}

@Composable
private fun MediaRowContent(vm: AppViewModel, m: MediaItem, onClick: () -> Unit, canDel: Boolean) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (m.isVideo) Icons.Filled.VideoLibrary else Icons.Filled.MusicNote,
                null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(m.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = buildString {
                if (m.artist.isNotBlank()) append(m.artist).append(" · ")
                if (m.qualityTag.isNotBlank()) append(m.qualityTag).append(" · ")
                append(fmtDuration(m.durationMs))
                if (m.folder.isNotBlank()) append(" · ").append(m.folder)
                append(" · ").append(vm.sourceLabel(m))
                if (MediaDecodePolicy.engineOf(m.engine) == MediaDecodePolicy.ENGINE_VLC) append(" · VLC 引擎")
            }
            Text(sub, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // 离线缓存显示存放地址、在线记录显示当时存的直链，方便核对与删除
            if (OnlineRecordPolicy.showStoredLink(m.sourceType) && m.path.isNotBlank()) {
                Text(
                    OnlineRecordPolicy.linkLabel(m.sourceType) + m.path,
                    fontSize = 9.sp, color = MaterialTheme.colorScheme.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = { vm.toggleFavorite(m) }) {
            Icon(
                if (m.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                "收藏", tint = if (m.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        // 可删的才给删除按钮：音乐（本地/缓存/在线）、离线缓存、在线记录（含视频）；本地视频文件不在这里删
        if (canDel) {
            IconButton(onClick = { vm.askDelete(m) }) {
                Icon(
                    Icons.Filled.Delete, "删除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

// ---------------- 在线 ----------------

@Composable
private fun OnlineScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !vm.booksMode && vm.onlineVideo,
                onClick = { vm.switchOnlineBooks(false); vm.switchOnlineType(true) },
                label = { Text("老电影·纪录片") }
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = !vm.booksMode && !vm.onlineVideo,
                onClick = { vm.switchOnlineBooks(false); vm.switchOnlineType(false) },
                label = { Text("老唱片·广播") }
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = vm.booksMode,
                onClick = { vm.switchOnlineBooks(true) },
                label = { Text("开源书库") }
            )
        }
        if (vm.booksMode) BookLibrarySection(vm) else OnlineMediaSection(vm)
    }
}

/** 开源网络书库：搜书 → 下载 → 进本地书架阅读。只碰公有领域 / CC 授权的书库。 */
@Composable
private fun BookLibrarySection(vm: AppViewModel) {
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = vm.bookQuery,
            onValueChange = { vm.bookQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("书名或作者：红楼梦 / 论语 / Dickens", fontSize = 12.sp) },
            singleLine = true,
            trailingIcon = {
                TextButton(onClick = { vm.searchBooks(vm.bookQuery) }) { Text("搜书") }
            }
        )
        Text(
            "三个都是公有领域/开源授权的书库：中文维基文库（中文古籍原文）、Project Gutenberg、Internet Archive 图书。" +
                "点一本书就下载到手机（EPUB 优先，没有就纯文本；维基文库取正文转纯文本），自动记进本地库「电子书」页签，下完离线可看、能切章、能全文搜。",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        if (vm.bookFailedSources.isNotEmpty()) {
            Text(
                "这次没连上：" + vm.bookFailedSources.joinToString("；"),
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }
        if (vm.bookLoading) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }
        if (vm.bookError.isNotBlank()) {
            Text(
                vm.bookError, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (vm.bookResults.isEmpty() && !vm.bookLoading) {
                item {
                    Text(
                        "输入书名后点「搜书」；不输直接点，会给你各库首页的推荐书目。",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            items(vm.bookResults, key = { it.id }) { hit -> BookResultRow(vm, hit) }
        }
    }
}

@Composable
private fun BookResultRow(vm: AppViewModel, hit: BookHit) {
    Column(
        Modifier.fillMaxWidth().clickable { vm.openOnlineBook(hit) }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                hit.title, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            // 认不出来的格式直接写「打不开」，别让用户白下一趟
            val fmtColor = if (hit.format.isBlank() || hit.readable) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline
            Text(hit.formatLabel, fontSize = 9.sp, color = fmtColor)
        }
        val meta = listOf(hit.author, hit.langLabel, hit.year, hit.sourceLabel)
            .filter { it.isNotBlank() }.joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                meta, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)
            )
        }
        if (hit.note.isNotBlank()) {
            Text(
                hit.note, fontSize = 9.sp, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Text(
            "许可：" + BookSourcePolicy.license(hit.sourceId),
            fontSize = 9.sp, color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
}

@Composable
private fun OnlineMediaSection(vm: AppViewModel) {
    Column(Modifier.fillMaxSize()) {
        // 自己贴地址：软件只负责把地址交给 VLC，不猜源站结构（HLS/RTSP/局域网全走这条路）
        Card(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("自己贴地址播放", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(6.dp))
                    Text("统一走 VLC", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { vm.playOnlineUrl(vm.onlineUrlInput) }) {
                        Text("播放", fontSize = 13.sp)
                    }
                }
                OutlinedTextField(
                    value = vm.onlineUrlInput,
                    onValueChange = { vm.onlineUrlInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("直链 / .m3u8 / rtsp:// / 192.168.1.10:8096/...", fontSize = 11.sp) },
                    singleLine = true
                )
                Text(
                    "给什么地址就播什么：HLS 直播、局域网媒体库、RTSP 摄像头都吃，不挑容器；播过的会在「我的」里留一条在线记录，可左滑删。",
                    fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        OutlinedTextField(
            value = vm.onlineQuery,
            onValueChange = { vm.onlineQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("搜英文字母/单词，如 western、jazz、Chaplin", fontSize = 12.sp) },
            singleLine = true,
            trailingIcon = {
                TextButton(onClick = { vm.onlineSearch(vm.onlineQuery) }) { Text("搜索") }
            }
        )
        LaunchedEffect(vm.onlineVideo) { vm.ensureOnlineLoaded() }
        Text(
            "这里只有 Internet Archive 的公共领域 / CC 授权老片（1920~1980 年代为主），不是当下新剧；" +
                "每行显示封面、年份、中文类型、时长和简介，先看明白再点播放。视频只在线看，音乐可下载到本地。",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        if (vm.onlineLoading) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
        }
        if (vm.onlineError.isNotBlank()) {
            Text(vm.onlineError, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(vm.onlineResults, key = { it.identifier }) { t ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.playOnline(t) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // 封面：Archive 自带缩略图服务；没有就画占位，绝不显示空白
                    Box(
                        Modifier.size(width = 104.dp, height = 62.dp).clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        // 占位图标垫在底层：封面加载失败时露出图标，不会显示成一块空白
                        Icon(
                            if (t.video) Icons.Filled.VideoLibrary else Icons.Filled.MusicNote,
                            null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)
                        )
                        if (t.thumbUrl.isNotBlank()) {
                            AsyncImage(
                                model = t.thumbUrl,
                                contentDescription = t.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(t.title, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val meta = MediaTagPolicy.metaLine(t.year, t.subjects, t.durationMs, t.creator)
                        if (meta.isNotBlank()) {
                            Text(
                                meta, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        val preview = MediaTagPolicy.preview(t.desc, 78)
                        if (preview.isNotBlank()) {
                            Text(
                                preview, fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)
                            )
                        } else {
                            Text(
                                "没有简介，点开就是原片", fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Text(licenseShort(t.license), fontSize = 9.sp, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 2.dp))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = { vm.playOnline(t) }) { Icon(Icons.Filled.PlayArrow, "播放", tint = MaterialTheme.colorScheme.primary) }
                        if (!t.video) {
                            IconButton(onClick = { vm.cacheOnline(t) }) { Icon(Icons.Filled.Cloud, "下载到本地", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
            }
        }
    }
}

private fun licenseShort(license: String): String {
    if (license.isBlank()) return "许可见原站"
    if (license.contains("publicdomain")) return "公共领域"
    val tail = license.substringAfter("licenses/", "by")
    return "CC " + tail.uppercase(Locale.US).replace("/", " ").trim()
}

// ---------------- 播放列表（原来的“队列”） ----------------

@Composable
private fun QueueScreen(vm: AppViewModel, onBack: () -> Unit) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val cur = vm.queueItems.indexOfFirst { it.id == vm.playingId }
    var confirmClear by remember { mutableStateOf(false) }

    // 进来就停在正在播的那首附近，不用从第 1 条往下翻几百条
    LaunchedEffect(Unit) {
        if (cur > 2) listState.scrollToItem(cur - 2)
    }

    // 必须给不透明底色：播放列表是盖在播放页/主页之上的覆盖层，没底色会把后面的视频画面透出来，
    // 看上去像「列表里夹了一段视频」的黑白错乱。设置页、收藏页早就这么干了，这里之前漏了。
    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.Close, "返回", modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("播放列表", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    QueueEditPolicy.summary(vm.queueItems.size, vm.queueTotalMs()) +
                        if (cur >= 0) " · 正在播第 ${cur + 1} 条" else "",
                    fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (cur >= 0) {
                TextButton(onClick = { scope.launch { listState.animateScrollToItem((cur - 2).coerceAtLeast(0)) } }) {
                    Text("定位播放中", fontSize = 12.sp)
                }
            }
            if (vm.queueItems.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }) {
                    Text("清空", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        LazyRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(PlayMode.values().toList()) { m ->
                FilterChip(selected = vm.playMode == m, onClick = { vm.usePlayMode(m) }, label = { Text(m.label, fontSize = 11.sp) })
            }
        }

        Text(
            "这张列表就是你点播时的那整张清单，顺序由当时的分类排序决定。点某一条可直接从它开始播；右边 ⋮ 能上移下移或从列表里拿掉，文件不会被删。",
            fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (vm.queueItems.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.QueueMusic, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(44.dp))
                    Text("还没有播放列表", fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                    Text("在本地库或在线随便点一首，整张清单就排在这里", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                itemsIndexed(vm.queueItems, key = { _, it -> it.id }) { i, m ->
                    val playing = m.id == vm.playingId
                    var menu by remember(m.id) { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (playing) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                            .clickable { vm.playFrom(vm.queueItems, i) }
                            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (playing) "▸" else "${i + 1}",
                            fontSize = 11.sp,
                            color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(28.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                m.title, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "${if (m.isVideo) "视频" else "音乐"} · ${fmtDuration(m.durationMs)}" +
                                    if (playing && vm.isPlaying) " · 正在播放" else if (playing) " · 已暂停" else "",
                                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box {
                            IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.MoreVert, "更多", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("立即播放这首", fontSize = 13.sp) }, onClick = {
                                    menu = false; vm.playFrom(vm.queueItems, i)
                                })
                                DropdownMenuItem(text = { Text("上移一格", fontSize = 13.sp) }, onClick = {
                                    menu = false; vm.queueMove(i, -1)
                                })
                                DropdownMenuItem(text = { Text("下移一格", fontSize = 13.sp) }, onClick = {
                                    menu = false; vm.queueMove(i, 1)
                                })
                                DropdownMenuItem(text = { Text("从列表里拿掉（不删文件）", fontSize = 13.sp) }, onClick = {
                                    menu = false; vm.queueRemove(i)
                                })
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空播放列表？", fontSize = 16.sp) },
            text = { Text("会停止当前播放并把列表清空（${vm.queueItems.size} 条）。本地文件、收藏、缓存都不会动，文件想删要去本地库左滑删。", fontSize = 12.sp) },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; vm.queueClear() }) {
                    Text("清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } }
        )
    }
}

// ---------------- 我的 ----------------

@Composable
private fun MineScreen(vm: AppViewModel, onOpenSettings: () -> Unit, onOpenCache: () -> Unit, onOpenFavorites: () -> Unit, onOpenQueue: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("我的", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("求索影音 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column {
                    MenuRow(Icons.Filled.VideoLibrary, "本地媒体", "视频 ${vm.count(2)} 个 · 音乐 ${vm.count(1)} 首", { vm.scan() })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuRow(Icons.Filled.Favorite, "收藏", "视频 ${vm.favorites(2).size} · 音乐 ${vm.favorites(1).size} · 点击查看并播放", onOpenFavorites)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuRow(Icons.Filled.QueueMusic, "播放列表", "${vm.queueItems.size} 条 · 播放顺序、上移下移、从列表拿掉", onOpenQueue)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuRow(Icons.Filled.Cloud, "离线缓存", "已下载 ${vm.cachedItems().size} 个 · ${com.qiusuo.media.domain.UpdateProgressPolicy.humanSize(vm.cachedTotalBytes())} · 看存放地址、删除", onOpenCache)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuRow(Icons.Filled.CheckCircle, "异常文件", "${vm.abnormal().size} 个（解析不完整）", {
                        val ab = vm.abnormal()
                        vm.notify(if (ab.isEmpty()) "没有异常文件，全部解析正常" else "异常文件：" + ab.take(3).joinToString("、") { it.title } + if (ab.size > 3) " 等 ${ab.size} 个" else "")
                    })
                }
            }
        }
        item {
            Card(
                Modifier.fillMaxWidth().padding(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column {
                    CheckUpdateRow(vm)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuRow(Icons.Filled.Settings, "设置", "片头片尾跳过、播放模式、缓存", onOpenSettings)
                }
            }
        }
        item {
            Text(
                "开源许可：AndroidX Media3（Apache-2.0）· VideoLAN libVLC 3.6.5（LGPL-2.1+）· OkHttp（Apache-2.0）· Coil（Apache-2.0）\n在线内容版权归原作者，许可证以原站为准。",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp)
            )
        }
    }
}

// ---------------- 设置 ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    BackHandler { onBack() }
    // 必须给不透明底色：设置页是盖在主页之上的覆盖层，没底色会把「我的」页透出来造成画面重叠
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text("设置", fontSize = 16.sp) },
            navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
        )
        LazyColumn(Modifier.fillMaxSize()) {
            item { GroupTitle("视频片头片尾跳过") }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("启用自动跳过", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(checked = Prefs.skipEnabled, onCheckedChange = { Prefs.skipEnabled = it; vm.notify("已" + if (it) "开启" else "关闭") })
                    }
                    Text(
                        "智能跳过：不再按固定 15 秒/最后 10 秒瞎切。在视频播放页播到片头结束处点「设片头」、播到片尾开始处点「设片尾」，本片记住并写入同文件夹剧集共用；没设过标记的视频不会自动跳。",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text("已记住的片头片尾标记", fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { Prefs.clearAllSkipMarks(); vm.notify("已清除所有片头片尾标记") }) { Text("全部清除", fontSize = 12.sp) }
                    }
                }
            }
            item { GroupTitle("播放") }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("默认播放模式", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        items(PlayMode.values().toList()) { m ->
                            FilterChip(selected = vm.playMode == m, onClick = { vm.usePlayMode(m) }, label = { Text(m.label, fontSize = 11.sp) })
                        }
                    }
                    Text("倍速：${String.format(Locale.US, "%.1f", vm.speed)}x", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(
                        value = vm.speed,
                        onValueChange = { vm.useSpeed((it * 4).toInt() / 4f) },
                        valueRange = 0.5f..2.0f
                    )
                }
            }
            item { GroupTitle("音效") }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        items(AudioEffectPolicy.PRESET_IDS.toList()) { id ->
                            FilterChip(selected = vm.audioEffect == id, onClick = { vm.useAudioEffect(id) }, label = { Text(AudioEffectPolicy.label(id), fontSize = 11.sp) })
                        }
                    }
                    Text("当前：${AudioEffectPolicy.label(vm.audioEffect)} —— ${AudioEffectPolicy.summary(vm.audioEffect)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("标准＝原声；其余预设走系统均衡器/低音增强/虚拟环绕（VLC 引擎用自带均衡器），手机不支持时自动保持原声。", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
                }
            }
            item { GroupTitle("画面") }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            vm.fixAspectManual(AspectRatioPolicy.nextManual(vm.aspectManual))
                        }
                    ) {
                        Text("画面比例", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("点这里换", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(AspectRatioPolicy.manualLabel(vm.aspectManual), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "在播放页点「比例·…」切档，会一直记住（换片、转屏、重启都不变）；想交回自动判断就点上面这一行切回「自动」。",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                    )
                }
            }
            item { GroupTitle("缓存") }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("缓存上限：${Prefs.cacheMaxMb} MB（超出按最久未用清理旧缓存）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(
                        value = Prefs.cacheMaxMb.toFloat(),
                        onValueChange = { Prefs.cacheMaxMb = it.toInt() },
                        valueRange = 256f..16384f
                    )
                }
            }
            item { GroupTitle("更新") }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("启动时自动检查更新", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(checked = Prefs.autoCheckUpdate, onCheckedChange = { Prefs.autoCheckUpdate = it })
                    }
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("当前版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）· ${vm.webConfigNote()}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.checkUpdate(true) }, enabled = vm.checkState !is AppViewModel.CheckState.Checking) {
                            Text(if (vm.checkState is AppViewModel.CheckState.Checking) "检查中…" else "检查更新")
                        }
                    }
                    Text(
                        vm.checkStateText(),
                        fontSize = 11.sp,
                        color = when (vm.checkState) {
                            is AppViewModel.CheckState.Failed, is AppViewModel.CheckState.Stale -> Color(0xFFC62828)
                            is AppViewModel.CheckState.Found -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }
            item { GroupTitle("关于") }
            item {
                Text(
                    "求索影音 " + BuildConfig.VERSION_NAME + " · 音视频一体播放器\n" +
                        "双引擎：ExoPlayer（硬解优先）+ libVLC 3.6.5（杂格式兜底，Exo 解不了自动切）\n" +
                        "手势：左侧竖滑亮度、右侧竖滑音量、横滑快进快退、双击播放暂停\n" +
                        "亮度、画面比例、播放模式改过就记住，换集和重启都不清零",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp)
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

// ---------------- 通用组件 ----------------

@Composable
private fun MiniPlayer(vm: AppViewModel, onOpen: () -> Unit) {
    if (vm.playingId <= 0 || vm.playingTitle.isBlank()) return
    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.fillMaxWidth().height(56.dp).clickable { onOpen() }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                Icon(if (vm.playingKind == 2) Icons.Filled.VideoLibrary else Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(vm.playingTitle, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    fmtDuration(vm.position) + " / " + fmtDuration(vm.duration) + " · " + vm.playMode.label +
                        if (vm.playingKind == 2) "" else " · " + AudioEffectPolicy.label(vm.audioEffect),
                    fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { vm.togglePlay() }) {
                Icon(if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "播放/暂停", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { vm.next() }) { Icon(Icons.Filled.SkipNext, "下一个") }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
}

@Composable
private fun GroupTitle(text: String) {
    Text(text, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp))
}

@Composable
private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 14.sp)
            if (subtitle.isNotBlank()) Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(18.dp))
    }
}

/**
 * 「我的」页的检查更新行：点一下立刻进入可见的检查状态（转圈 + 小字），
 * 查完把结果常驻写在小字里，不再依赖 2.6 秒就消失的 toast。
 */
@Composable
private fun CheckUpdateRow(vm: AppViewModel) {
    val checking = vm.checkState is AppViewModel.CheckState.Checking
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = !checking) { vm.checkUpdate(true) }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Refresh, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text("检查更新", fontSize = 14.sp)
            Text(
                vm.checkStateText(),
                fontSize = 10.sp,
                color = when (vm.checkState) {
                    is AppViewModel.CheckState.Failed, is AppViewModel.CheckState.Stale -> Color(0xFFC62828)
                    is AppViewModel.CheckState.Found -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        if (checking) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        else if (vm.checkState is AppViewModel.CheckState.Latest ||
            vm.checkState is AppViewModel.CheckState.Stale ||
            vm.checkState is AppViewModel.CheckState.Failed
        ) {
            TextButton(onClick = { vm.openDiag() }) { Text("详情", fontSize = 11.sp) }
        } else {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * 检查更新详情：把六个源各自的成败、返回版本、耗时摊开。
 * 手机到 GitHub 系域名不通时，这里能直接看出是"全都连不上"还是"通了但缓存旧"。
 */
@Composable
private fun UpdateDiagDialog(vm: AppViewModel) {
    val report = vm.checkReport
    val scroll = rememberScrollState()
    AlertDialog(
        onDismissRequest = { vm.closeDiag() },
        title = { Text("检查更新详情", fontSize = 15.sp) },
        text = {
            Column(Modifier.verticalScroll(scroll)) {
                Text("当前版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）", fontSize = 12.sp)
                Text(
                    report?.summary ?: "还没检查过",
                    fontSize = 11.sp,
                    color = if (report?.best == null) Color(0xFFC62828) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
                report?.outcomes?.forEach { o ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                        Text(if (o.ok) "✓" else "✗", fontSize = 11.sp, color = if (o.ok) Color(0xFF2E7D32) else Color(0xFFC62828))
                        Column(Modifier.weight(1f).padding(start = 6.dp)) {
                            Text(o.name, fontSize = 11.sp)
                            Text(
                                if (o.ok) "${o.version} · ${o.costMs}ms" else "失败 · ${o.costMs}ms · ${o.error.take(40)}",
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "六个源并行查，单源 4 秒连接 / 6 秒读取，全部超时说明手机网络到 GitHub 系域名不通。可换网络重试，或点下面「浏览器打开」到发布页手动下载。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.closeDiag(); vm.checkUpdate(true) }) { Text("重试") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.openReleasePage() }) { Text("浏览器打开", fontSize = 12.sp) }
                TextButton(onClick = { vm.closeDiag() }) { Text("关闭") }
            }
        }
    )
}

@Composable
private fun ProgressDialog(p: ProgressUi) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text(p.title, fontSize = 15.sp) },
        text = {
            Column {
                LinearProgressIndicator(
                    progress = { p.permille / 1000f },
                    modifier = Modifier.fillMaxWidth().height(8.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text(p.percentText, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(if (p.error.isNotBlank()) p.error else p.line, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { }
    )
}

@Composable
private fun UpdateDialog(vm: AppViewModel, info: Updater.UpdateInfo) {
    AlertDialog(
        onDismissRequest = { vm.clearNewVersion() },
        title = { Text("发现新版本 ${info.version}", fontSize = 15.sp) },
        text = {
            Column {
                Text("当前 ${BuildConfig.VERSION_NAME} → ${info.version}", fontSize = 12.sp)
                Text("大小：" + com.qiusuo.media.domain.UpdateProgressPolicy.humanSize(info.size), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (info.notes.isNotBlank()) Text(info.notes, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                if (info.sha256.isNotBlank()) Text("SHA-256：" + info.sha256.take(16) + "…", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            // 先带着 info 启动下载，再关弹窗；顺序反过来会丢掉 info，点了没反应
            TextButton(onClick = { vm.downloadUpdate(info); vm.clearNewVersion() }) { Text("下载并安装") }
        },
        dismissButton = { TextButton(onClick = { vm.clearNewVersion() }) { Text("以后再说") } }
    )
}

fun fmtDuration(ms: Long): String {
    if (ms <= 0) return "--:--"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

/** 删除确认弹窗：按条目来源显示不同后果（本地音乐文件 / 离线缓存文件 / 在线记录）。 */
@Composable
private fun DeleteConfirmDialog(item: MediaItem, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val isBook = item.kind == com.qiusuo.media.domain.BookPolicy.KIND_BOOK
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isBook) "从书架移除《${item.title}》？" else "删除《${item.title}》？", fontSize = 15.sp) },
        text = {
            Column {
                val src = when {
                    isBook -> "书架上的文档（手机里的文件不动）"
                    item.kind == 2 -> "本地视频文件"
                    item.sourceType == 1 -> "本地音乐文件"
                    item.sourceType == 2 -> "离线缓存文件"
                    else -> "在线播放记录"
                }
                Text("类型：$src", fontSize = 12.sp)
                if (item.path.isNotBlank()) {
                    Text(
                        OnlineRecordPolicy.linkLabel(item.sourceType) + item.path,
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Text(
                    MediaDeletePolicy.confirmHint(item.sourceType, item.kind),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(if (item.kind == com.qiusuo.media.domain.BookPolicy.KIND_BOOK) "移除" else "删除", color = MaterialTheme.colorScheme.primary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 收藏页：视频 + 音乐收藏，点播即播；可删条目左滑或点垃圾桶删除，在线记录/缓存在行内显示链接/存放地址。 */
@Composable
private fun FavoritesScreen(vm: AppViewModel, onBack: () -> Unit) {
    BackHandler { onBack() }
    val list = remember(vm.items) { (vm.favorites(2) + vm.favorites(1)).sortedByDescending { it.lastPlayed } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("返回") }
            Column(Modifier.weight(1f)) {
                Text("我的收藏", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("视频 ${vm.favorites(2).size} 个 · 音乐 ${vm.favorites(1).size} 首", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("还没有收藏，在本地库列表点心形按钮即可收藏", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(list, key = { _, it -> it.id }) { index, m ->
                    // 收藏页同理：视频走 playSingle 组同剧集队列，音乐才按收藏列表顺序播
                    MediaRow(vm, m, onClick = {
                        if (m.kind == 2) vm.playSingle(m) else vm.playFrom(list, index)
                    })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}
