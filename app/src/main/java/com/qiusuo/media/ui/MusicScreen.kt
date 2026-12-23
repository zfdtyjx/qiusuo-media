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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiusuo.media.AppViewModel
import com.qiusuo.media.data.PlayMode
import com.qiusuo.media.domain.AudioEffectPolicy

/**
 * 全屏音乐播放页（点底部迷你播放条打开）：
 * - 播放模式：顺序 / 列表循环 / 单曲循环 / 随机（按钮循环切 + 四个标签直接点）；
 * - 音效：标准 / 人声增强 / 臻享 / 动感低音 / 全景环绕（规则见 AudioEffectPolicy）；
 * - 上一首 / 播放暂停 / 下一首 / 进度拖动。
 */
@Composable
fun MusicScreen(vm: AppViewModel) {
    BackHandler { vm.closeNowPlaying() }
    val dur = if (vm.duration > 0) vm.duration else 1L
    val cur = vm.currentItem()
    val effectLabel = AudioEffectPolicy.label(vm.audioEffect)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 顶栏
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.closeNowPlaying() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = MaterialTheme.colorScheme.onBackground)
            }
            Column(Modifier.weight(1f)) {
                Text("正在播放", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "引擎 ${vm.engineLabel()} · 音效 $effectLabel · ${vm.playMode.label}",
                    fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 封面占位
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(200.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(92.dp))
            }
        }

        // 标题与信息
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Text(
                vm.playingTitle.ifBlank { "未在播放" },
                fontSize = 19.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            val sub = buildString {
                cur?.let { m ->
                    if (m.artist.isNotBlank()) append(m.artist).append(" · ")
                    if (m.album.isNotBlank()) append(m.album).append(" · ")
                    if (m.qualityTag.isNotBlank()) append(m.qualityTag).append(" · ")
                    if (m.folder.isNotBlank()) append(m.folder).append(" · ")
                    append(vm.sourceLabel(m))
                }
            }
            if (sub.isNotBlank()) {
                Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // 进度条
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
            Slider(
                value = vm.position.coerceIn(0L, dur).toFloat(),
                onValueChange = { vm.seekTo(it.toLong()) },
                valueRange = 0f..dur.toFloat()
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmtDuration(vm.position), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(fmtDuration(vm.duration), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // 主控制行：播放模式（点击循环切）｜上一首｜播放/暂停｜下一首｜音效（点击循环切）
        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { vm.cyclePlayMode() }) { Text(vm.playMode.label, fontSize = 12.sp) }
            IconButton(onClick = { vm.previous() }) {
                Icon(Icons.Filled.SkipPrevious, "上一首", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(32.dp))
            }
            Box(
                Modifier.size(62.dp).background(MaterialTheme.colorScheme.primary, CircleShape).clickable { vm.togglePlay() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    "播放/暂停", tint = Color.White, modifier = Modifier.size(36.dp)
                )
            }
            IconButton(onClick = { vm.next() }) {
                Icon(Icons.Filled.SkipNext, "下一首", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(32.dp))
            }
            TextButton(onClick = { vm.useAudioEffect(AudioEffectPolicy.next(vm.audioEffect)) }) {
                Text("音效·$effectLabel", fontSize = 12.sp)
            }
        }

        // 播放模式：四个直接点
        LazyRow(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text("播放模式", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }
            items(PlayMode.values().toList()) { m ->
                FilterChip(selected = vm.playMode == m, onClick = { vm.usePlayMode(m) }, label = { Text(m.label, fontSize = 11.sp) })
            }
        }

        // 音效预设
        LazyRow(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text("音效", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }
            items(AudioEffectPolicy.PRESET_IDS.toList()) { id ->
                FilterChip(
                    selected = vm.audioEffect == id,
                    onClick = { vm.useAudioEffect(id) },
                    label = { Text(AudioEffectPolicy.label(id), fontSize = 11.sp) }
                )
            }
        }
        Text(
            AudioEffectPolicy.summary(vm.audioEffect),
            fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
        )
        Spacer(Modifier.height(14.dp))
    }
}