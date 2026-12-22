package com.qiusuo.media.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.videolan.libvlc.util.VLCVideoLayout
import com.qiusuo.media.AppViewModel
import com.qiusuo.media.Prefs
import java.util.Locale

/**
 * 视频播放页：底部控制条、倍速、片头片尾跳过开关。
 * 画面两种引擎二选一：ExoPlayer（PlayerView）或 VLC 开源兜底引擎（VLCVideoLayout）；
 * 外挂字幕在 ExoPlayer 走 Media3 SubtitleConfiguration，在 VLC 走 addSlave。
 */
@Composable
fun VideoScreen(vm: AppViewModel) {
    BackHandler { vm.closeVideo() }
    var showSpeed by remember { mutableStateOf(false) }
    val dur = if (vm.duration > 0) vm.duration else 1L

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (vm.usingVlc) {
            AndroidView(
                factory = { ctx -> VLCVideoLayout(ctx).also { vm.attachVlcView(it) } },
                update = { layout -> vm.attachVlcView(layout) },
                onRelease = { vm.detachVlcView() },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    }
                },
                update = { view -> view.player = vm.controller },
                modifier = Modifier.fillMaxSize()
            )
        }

        // 顶栏
        Row(
            Modifier.fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.closeVideo() }) {
                Icon(Icons.Filled.Close, "关闭", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    vm.playingTitle.ifBlank { "正在播放" },
                    color = Color.White, fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "引擎 ${vm.engineLabel()} · 跳过片头 ${Prefs.introSkipSec}s / 片尾 ${Prefs.outroSkipSec}s " + if (Prefs.skipEnabled) "已开启" else "已关闭",
                    color = Color(0xFFBDBDBD), fontSize = 10.sp
                )
            }
            TextButton(onClick = { Prefs.skipEnabled = !Prefs.skipEnabled }) {
                Text(if (Prefs.skipEnabled) "跳过开" else "跳过关", color = Color(0xFFFFCDD2), fontSize = 11.sp)
            }
        }

        // 底栏
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color(0x99000000)).padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(fmtDuration(vm.position), color = Color.White, fontSize = 10.sp)
                Slider(
                    value = vm.position.coerceIn(0L, dur).toFloat(),
                    onValueChange = { vm.seekTo(it.toLong()) },
                    valueRange = 0f..dur.toFloat(),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
                Text(fmtDuration(vm.duration), color = Color.White, fontSize = 10.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.seekTo((vm.position - 10_000).coerceAtLeast(0)) }) {
                    Icon(Icons.Filled.FastRewind, "-10s", tint = Color.White)
                }
                IconButton(onClick = { vm.previous() }) {
                    Icon(Icons.Filled.SkipNext, "上一个", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { vm.togglePlay() }) {
                    Icon(
                        if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        "播放/暂停", tint = Color.White, modifier = Modifier.size(34.dp)
                    )
                }
                IconButton(onClick = { vm.seekTo((vm.position + 10_000).coerceAtMost(dur)) }) {
                    Icon(Icons.Filled.FastForward, "+10s", tint = Color.White)
                }
                IconButton(onClick = { vm.next() }) {
                    Icon(Icons.Filled.SkipNext, "下一个", tint = Color.White)
                }
                TextButton(onClick = { showSpeed = true }) {
                    Text(String.format(Locale.US, "%.2fx", vm.speed).trimEnd('0').trimEnd('.'), color = Color.White, fontSize = 12.sp)
                }
            }
            if (showSpeed) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { s ->
                        Box(Modifier.padding(2.dp)) {
                            FilterChip(
                                selected = vm.speed == s,
                                onClick = { vm.useSpeed(s); showSpeed = false },
                                label = { Text("${s}x", fontSize = 10.sp) }
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "队列 ${vm.queueItems.size} 条 · ${vm.playMode.label}",
                    color = Color(0xFFBDBDBD), fontSize = 10.sp,
                    modifier = Modifier.clickable { vm.closeVideo() }
                )
                Spacer(Modifier.width(8.dp))
                Text("外挂字幕自动加载（同名 .srt/.ass/.vtt）", color = Color(0xFF9E9E9E), fontSize = 9.sp)
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
