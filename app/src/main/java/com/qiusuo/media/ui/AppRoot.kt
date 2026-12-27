package com.qiusuo.media.ui

import kotlinx.coroutines.launch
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
                1 -> LibraryScreen(vm)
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
    val recents = (vm.recents(2) + vm.recents(1)).sortedByDescending { it.lastPlayed }.take(12)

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
                    items(recents) { m ->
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
@Composable
private fun LibraryScreen(vm: AppViewModel) {
    val list = vm.libraryList()
    var sortMenu by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = vm.kindTab == 2, onClick = { vm.kindTab = 2; vm.catDim = "all"; vm.catValue = "" }, label = { Text("视频") })
            Spacer(Modifier.width(8.dp))
            FilterChip(selected = vm.kindTab == 1, onClick = { vm.kindTab = 1; vm.catDim = "all"; vm.catValue = "" }, label = { Text("音乐") })
            Spacer(Modifier.weight(1f))
            Box {
                TextButton(onClick = { sortMenu = true }) { Text("排序：${vm.sortBy.label}", fontSize = 12.sp) }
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
            placeholder = { Text("搜索标题、歌手、专辑、文件夹（支持中文单字）", fontSize = 12.sp) },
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

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${list.size} 个 · ${vm.playMode.label} · 左滑可删", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.playQueueFromCurrent() }) { Text("从头连播") }
        }

        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("这里还是空的", fontSize = 14.sp)
                    Text("点“扫描本地”把手机里的音视频收进来", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { vm.scan() }) { Text("开始扫描") }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(list) { index, m ->
                    MediaRow(
                        vm = vm,
                        m = m,
                        onClick = {
                            vm.playFrom(list, index)
                            if (m.kind == 2) vm.showVideo = true
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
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
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = vm.onlineVideo, onClick = { vm.switchOnlineType(true) }, label = { Text("老电影·纪录片") })
            Spacer(Modifier.width(8.dp))
            FilterChip(selected = !vm.onlineVideo, onClick = { vm.switchOnlineType(false) }, label = { Text("老唱片·广播") })
        }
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
            items(vm.onlineResults) { t ->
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

    Column(Modifier.fillMaxSize()) {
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
                itemsIndexed(vm.queueItems) { i, m ->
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("只在 Wi-Fi 下缓存", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(checked = Prefs.wifiOnlyCache, onCheckedChange = {
                            Prefs.wifiOnlyCache = it
                            vm.notify("已" + if (it) "开启仅 Wi-Fi 缓存" else "允许移动网络缓存")
                        })
                    }
                    Text("缓存上限：${Prefs.cacheMaxMb} MB（超出按最久未用清理非固定条目）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    "求索影音 " + BuildConfig.VERSION_NAME + " · 音视频一体播放器\n双引擎：Media3 ExoPlayer（硬解优先）+ VideoLAN libVLC 3.6.5（开源兜底：AVI/WMV/ASF/RM/RMVB/APE、图形字幕、ExoPlayer 解码失败自动切换）\n视频横屏播放：顶栏「横屏/竖屏」一键切换，锁定传感器横屏（正/反横屏都行），横屏自动隐藏状态栏导航栏，退出播放页恢复跟随系统\n音乐播放：全屏播放页（点底部播放条打开），顺序/列表循环/单曲循环/随机四种播放模式一键切换，音效五档：标准/人声增强/臻享/动感低音/全景环绕（系统均衡器+低音增强+虚拟环绕，VLC 引擎走自带均衡器）\n下载与删除：在线视频只支持在线播放不提供下载，只有开源音乐可下载到本地；离线缓存管理页显示完整存放地址并可逐条删除；本地库只显示本地文件与离线缓存，在线播放记录不再混进本地库；可删条目（音乐、离线缓存、在线记录）都支持左滑出现红色“删除”或点行尾垃圾桶，确认后删除，行内第二、三行显示存放地址/链接；点播放过的在线记录会先按 archive.org 重新解析最新直链，解析失败明确提示原因而不是黑屏\n播放记录与续播：自动记录播放次数、最近播放、播放进度，首页「继续播放」与最近播放排序实时生效；看过的本地/缓存条目下次点播从上次位置接着播（不足 15 秒或离结尾不足 10 秒从头播，在线流不续播）\n其他优化：分类维度补齐「来源」（本地文件/离线缓存/在线开源）；设置里的「只在 Wi-Fi 下缓存」「缓存上限」真正生效（超出按最久未用清理旧缓存）；在线页首次进入自动加载热门开源条目；「我的→收藏」可查看并播放收藏内容；在线条目解析真实时长\n成熟播放器对标增强（1.8.0）：视频手势——左侧竖滑亮度、右侧竖滑音量、横滑快进快退（松手才跳）、双击播放暂停；横屏/竖屏播放中控制层（顶栏+进度条+按钮）3.5 秒无操作自动隐藏，点画面唤出；画面比例适应/铺满/裁剪三档；智能跳过片头片尾——不再按固定 15 秒/最后 10 秒瞎切，播放页点「设片头」「设片尾」记住本片并写入同文件夹剧集共用，没设过标记不自动跳，播到片头/片尾标记自动跳并提示；点底部迷你播放条/视频小窗可恢复视频播放（视频已播完则从当前条重播）；音乐/视频通用 A-B 复读（关→设A→设B循环）与睡眠定时（15/30/45/60/90 分钟倒计时、播完当前首再停）；音乐页加倍速 0.5x~2x；启动不再每次自动扫描（首次装好扫一遍，之后手动点「扫描本地」或「本地媒体」刷新），扫描提示不再盖在视频上\n1.8.1~1.8.4 修复：视频播放中保持屏幕常亮不自动锁屏（暂停/退出即恢复系统息屏）；画面比例默认按方向和视频画幅自动定——竖屏一律「适应」完整显示不裁局部；横屏看横向画幅视频默认「铺满」填满屏幕不留黑边且不裁切不遮字幕，竖屏短视频横看用「适应」不放大裁剪；顶栏「比例·…」可手动切适应/铺满/裁剪；切到其他软件或回桌面时正在播放的视频自动暂停（音乐仍可后台播放）；修复播放列表自动连播切到下一首后底部播放条/播放页歌名不跟着切的问题（同步更新当前曲目标题、类型与片头片尾标记）；修复单曲循环模式下点「下一个/上一个」不换歌的问题（手动切歌不受循环模式限制，播超 3 秒点上一个是回本首开头）；VLC 引擎开播时清空上一部 Exo 视频的画幅记录，避免默认比例判断用错数据；关于页版本号同步显示当前版本\n1.8.6 改进（在线源看不出是什么）：在线条目改成带封面的卡片——左侧 Internet Archive 官方缩略图（加载失败自动退回类型图标），标题下面新增一行中文小字「年份 · 中文类型 · 时长 · 作者」，再下面两行简介预览（没简介就写明「没有简介，点开就是原片」）；英文主题词用离线词表翻成中文（恐怖/默片/黑色电影/新闻纪录片/爵士/乡村/广播…约 80 个词，含包含匹配取最长，比如 Film Noir 不会误标成默片），不做联网翻译——实测 MyMemory 当日额度 429、Google 翻译接口连不通，硬挂上去只会变成「点了没反应」；「在线」页标签改成「老电影·纪录片」「老唱片·广播」，并写明这是公共领域老片库不是当下新剧。\n1.8.7 改进（播放列表）：底部「队列」改名为「播放列表」，并且真的能用了——顶部显示总条数与总时长、正在播第几条，进页面自动定位到正在播放的那一首，右侧「定位播放中」随时跳回；每条右边 ⋮ 可「立即播放这首」「上移一格」「下移一格」「从列表里拿掉（不删文件）」；右上「清空」带确认，会停播并清空列表，本地文件、收藏、缓存一律不动；正在播放的那首用主色高亮，并显示「正在播放/已暂停」。改列表时 ExoPlayer 的播放列表同步换位或删项，不会出现「列表里没了、声音还在响」；VLC 兼容引擎下改动从下一首起按新顺序生效。\n1.8.7 补充（1.8.8）：视频播放页左下角原来还印着「队列 N 条」，统一改叫「播放列表 N 条」，全应用不再出现「队列」这个行话。\n1.9.0 改进（自己贴地址就能播）：在线页顶部新增「自己贴地址播放」——把 http 直链、.m3u8 直播、rtsp:// 摄像头、局域网媒体库地址（如 192.168.1.10:8096/...）粘进去点播放就行，软件不猜源站结构，统一交给 VLC 兼容引擎，不挑容器格式；标题自动取地址最后一段（去扩展名、下划线空格化），类型按扩展名判音乐/视频，播过的在「我的」里留一条在线记录可删；只有 Internet Archive 的 /download/ 直链才会在播放前重新解析（别家地址原样播，不再被误当成 archive 条目去解析）。\n1.9.1 修复（轻量更新偶尔收不到）：正文 web.json 与侧车 web.json.sha256 在 CDN 上各自有缓存周期，同源「正文已新、侧车还旧」时整包会被校验拒绝，表现出来就是发了新版但手机上永远等不到增量。现在改成两个源的正文与两个源的侧车交叉配对校验，任一组 sha 对得上就采用——校验强度不变，只是不再被单个文件的旧缓存卡死。\n1.8.5 修复（手机端点「检查更新」毫无反应）：根因两条——① 版本清单的 jsDelivr 镜像用了 @main 路径，命中它的分支级长缓存，实测返回 1.1.0/1.6.0 这类旧清单，GitHub raw 在手机侧不通时就被旧清单判成「已是最新」；② 四个源是 for 循环串行请求，每源 4 秒连接 + 6 秒读取，最坏要 40 秒才有结果，而提示只有 2.6 秒 toast，点完之后界面几十秒没有任何变化。现在：六个源并行查（GitHub raw + jsDelivr 三节点 + gh-proxy + ghproxy.net，jsDelivr 全部改不带 @main 的路径），最坏约 6 秒出结果；「我的」页检查更新行与设置页更新分组常驻显示状态（检查中转圈 / 已是最新 / 发现新版本 / 失败），查完自动弹出六源明细（每源成败、返回版本、耗时、错误），失败时多一个「浏览器打开」直接跳发布页手动下载；读完的清单若还比本机旧，明确提示「镜像缓存未刷新」而不是假装已是最新；轻量配置 web.json 的镜像地址同样去掉 @main。另外修掉安装包残留：更新下载的 APK 原来每版一个存在 App 私有缓存里永不删除，装几次就白占几百 MB，现在每次启动自动清空该目录、下载新版前也先清掉别版残留（只清 App 自己的缓存，系统「下载」目录里手动下的文件不动）。\n1.9.2 新增（播放页看时间）：视频播放时点一下画面唤出控制层，顶栏最右侧直接显示「现在 14:07」，横屏全屏（状态栏隐藏）也不用退出去看手机状态栏；音乐全屏播放页顶栏右上角常显同一个时钟。时钟只在整分钟那一刻刷新一次（不是每秒轮询，省电），控制层收起后停止刷新，展开立刻显示上次取到的时间。时间格式化与刷新间隔规则抽成纯策略类 ClockFormatPolicy，248 项单测全过。\n1.9.3 修复（画面比例记不住）：以前「比例·适应/铺满/裁剪」只记在播放页内存里，每次进播放页、换片、转屏、重启都被自动判断盖回去，调好的铺满等于白调。现在点过就写进设置固定住——换片、转屏、重启都还是那一档，提示也写明「已记住」；设置页新增「画面」分组，点一下在「自动 → 固定适应 → 固定铺满 → 固定裁剪」之间切换，想交回自动判断就切回自动。自动档原有的判断规则保留（竖屏适应、横屏宽片铺满、横屏竖片适应），只有从没固定过才用它。规则抽成 AspectRatioPolicy 并有 6 项单测覆盖，全量 254 项全过。\n1.9.4 修复（同名剧不按集连播）：以前连播只认「列表里的下一条」，而列表按添加时间排，第 1 集的下一集根本不在下一位，播完就跳到别的片子。现在点开某部剧的一集，会先把同一部剧的集按集号排成连播序列（第1集→第2集→第3集…），集号认 第3集 / 第三集 / S01E02 / EP12 / E12 / 结尾裸数字（如「尚公主 12」）几种写法，标题只有集号时用所在文件夹当剧名，年份不会被当成集号（「尚公主 2024」不会变成第 2024 集），认不出剧名就保持原列表绝不乱塞。另外播放页底栏那行现在能点：显示「列表循环（播完自动下一集）· 点这切换」，若当前是单曲循环会标红写明「播完重播本集」，点一下直接切成连播——以前这行是关掉播放页，明明在单曲循环却以为 App 不会连播。规则抽成 SeriesEpisodePolicy 并加 11 项单测，全量 265 项全过。\n1.9.5 修复（退出播放页视频还在放）：以前按返回键或点关闭，只是把播放页收起来，视频声音照旧在后台响，换到别的页面还能听见。现在规矩改成——视频只要离开播放界面就暂停并把进度存好（返回键、左上角关闭、切底部页签、去首页点「在线资源」都算），底部小窗会显示已暂停，点小窗回到播放页自动从原来的位置接着放，不从头上开始；提示写明「视频已暂停，点底部小窗继续播放」。音乐不吃这条规矩，退到后台继续听是正常用法。切到别的软件、回桌面照旧暂停（1.8.x 已做）。规则抽成 PlaybackLeavePolicy 并加 5 项单测，全量 270 项全过。\n1.9.6 两处：① 视频也能删了——以前只有音乐行有垃圾桶、能左滑删除，本地视频被写死成「请去系统相册删」，等于没有删除功能。现在本地视频、视频离线缓存、视频在线记录同样有行尾垃圾桶和左滑删除，确认框里写明「该视频文件」而不是串成音乐；点确认后由系统自带的删除确认弹窗接手，用户点同意才真删，App 不会静默删文件；删的正好是正在播的那条时自动停播并收掉播放条。② 通知栏/锁屏那条播放卡片点了没反应——以前 MediaSession 没设 sessionActivity，点它只操作播放不回 App。现在补上，点卡片直接回到求索影音正在播的那一页。全量 272 项单测全过。\n更新链路：GitHub 双仓（源码仓 + 发布仓），版本清单 version.json 六源并行取最高版；完整包断点续传 + 大小/SHA-256 校验；轻量更新 web.json：侧车 web.json.sha256 逐文件校验大小与 SHA-256、版本三条件（清单版本≥最新包 / 基线=当前内容版本 / 满足 minAppVersion）判定、只留上一版、appReady 握手 10 秒未就绪自动回滚到上一版、APK 升级后旧覆盖层自动作废；握手成功后片头片尾/默认播放模式/默认倍速/分类维度顺序/在线源地址真正生效；启动自查 + 每 6 小时定时自查。",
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除《${item.title}》？", fontSize = 15.sp) },
        text = {
            Column {
                val src = when (item.sourceType) {
                    1 -> "本地音乐文件"
                    2 -> "离线缓存文件"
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
        confirmButton = { TextButton(onClick = onConfirm) { Text("删除", color = MaterialTheme.colorScheme.primary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 收藏页：视频 + 音乐收藏，点播即播；可删条目左滑或点垃圾桶删除，在线记录/缓存在行内显示链接/存放地址。 */
@Composable
private fun FavoritesScreen(vm: AppViewModel, onBack: () -> Unit) {
    BackHandler { onBack() }
    val list = (vm.favorites(2) + vm.favorites(1)).sortedByDescending { it.lastPlayed }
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
                itemsIndexed(list) { index, m ->
                    MediaRow(vm, m, onClick = {
                        vm.playFrom(list, index)
                        if (m.kind == 2) vm.showVideo = true
                    })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}
