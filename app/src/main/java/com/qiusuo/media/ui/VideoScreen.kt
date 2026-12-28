package com.qiusuo.media.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.videolan.libvlc.util.VLCVideoLayout
import com.qiusuo.media.AppViewModel
import com.qiusuo.media.Prefs
import com.qiusuo.media.data.PlayMode
import com.qiusuo.media.domain.ABRepeatPolicy
import com.qiusuo.media.domain.AspectRatioPolicy
import com.qiusuo.media.domain.ClockFormatPolicy
import com.qiusuo.media.domain.ScreenBrightnessPolicy
import com.qiusuo.media.domain.ScreenOrientationPolicy
import com.qiusuo.media.domain.VideoGesturePolicy
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 视频播放页：底部控制条、倍速、片头片尾跳过开关、横屏播放。
 * 画面两种引擎二选一：ExoPlayer（PlayerView）或 VLC 开源兜底引擎（VLCVideoLayout）；
 * 外挂字幕在 ExoPlayer 走 Media3 SubtitleConfiguration，在 VLC 走 addSlave。
 * 横屏：顶栏“横屏/竖屏”按钮切方向（规则见 ScreenOrientationPolicy），横屏时隐藏状态栏/导航栏并收紧控制栏；
 * 退出播放页恢复跟随系统方向。
 * 手势（对标 VLC for Android / MX Player，规则见 VideoGesturePolicy）：
 * 左侧竖滑=亮度、右侧竖滑=音量、横滑=快进快退（松手才跳）、双击=播放/暂停。
 * 画面比例：适应/铺满/裁剪（ExoPlayer resizeMode）；A-B 复读、睡眠定时与音乐页共用一套 VM 状态。
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoScreen(vm: AppViewModel, onOpenQueue: (() -> Unit)? = null) {
    BackHandler { vm.closeVideo() }
    var showSpeed by remember { mutableStateOf(false) }
    var showTimer by remember { mutableStateOf(false) }
    // 片头片尾那排低频按钮默认收起，点「设 ›」才展开，省底下那一行的高度
    var marksOpen by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("") }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    // 控制层自动隐藏（对标 VLC/MX Player）：播放中 3.5 秒无操作自动收起，点画面再唤出；暂停时常显
    var controlsVisible by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    // 顶栏时钟：横屏全屏时状态栏是隐藏的，点画面唤出控制层就能看到现在几点，不用退出播放
    val clockText = rememberClockLabel(controlsVisible)
    val dur = if (vm.duration > 0) vm.duration else 1L

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioMgr = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val compact = ScreenOrientationPolicy.compactControls(isLandscape)
    val immersive = ScreenOrientationPolicy.shouldUseImmersive(
        if (isLandscape) ScreenOrientationPolicy.MODE_LANDSCAPE else ScreenOrientationPolicy.MODE_FOLLOW_SYSTEM
    )

    fun currentBrightness(): Float {
        val b = activity?.window?.attributes?.screenBrightness ?: -1f
        if (b >= 0f) return b
        // 窗口没设过就接上次用户自己那一档，手势从上次的位置继续，不从 50% 重新起
        val saved = Prefs.playerBrightness
        return if (ScreenBrightnessPolicy.isUserSet(saved)) saved else 0.5f
    }
    // 拖动过程中只改窗口，松手才落盘，避免一秒几十次写 SharedPreferences
    val pendingBrightness = remember { mutableStateOf(ScreenBrightnessPolicy.FOLLOW_SYSTEM) }
    fun applyBrightnessWindow(v: Float) {
        val w = activity?.window ?: return
        val lp = w.attributes
        lp.screenBrightness = v
        w.attributes = lp
    }
    fun applyBrightness(v: Float) {
        val fixed = ScreenBrightnessPolicy.fromGesture(v)
        applyBrightnessWindow(fixed)
        pendingBrightness.value = fixed
    }
    fun volumeRatio(): Float {
        val m = audioMgr ?: return 0f
        val max = m.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return m.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }
    fun applyVolume(v: Float) {
        val m = audioMgr ?: return
        val max = m.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        m.setStreamVolume(AudioManager.STREAM_MUSIC, (VideoGesturePolicy.clamp(v) * max).roundToInt().coerceIn(0, max), 0)
    }

    // 画面比例：用户点过「比例·…」或设置里选过，就一律用他固定那一档（存在 Prefs，换片/转屏/重启都不变）；
    // 从没固定过才按“方向 + 视频真实画幅”自动定（见 AspectRatioPolicy.defaultMode）：
    // 竖屏：适应（完整显示不裁局部）；横屏：横向画幅视频(16:9/4:3)默认铺满（填满屏幕不留黑边、不裁切、不遮字幕），
    // 竖屏视频(9:16)横看用适应不放大裁剪。
    LaunchedEffect(isLandscape, vm.playingId, vm.videoAspect, vm.aspectManual) {
        vm.setAspect(AspectRatioPolicy.resolve(vm.aspectManual, isLandscape, vm.videoAspect))
    }

    // 亮度/画面比例这类“用户自己调过”的东西：进播放页、切下一集、转屏后都要重新套回去，
    // 否则窗口一换就回系统默认（用户看到的“调最大，下一集又变六十多”就是这个）。
    LaunchedEffect(vm.playingId, isLandscape) {
        val saved = Prefs.playerBrightness
        if (ScreenBrightnessPolicy.isUserSet(saved)) {
            applyBrightnessWindow(ScreenBrightnessPolicy.resolveForWindow(saved))
        }
    }

    // 播放中 3.5 秒无任何操作（换条/点按钮/拖手势都会 bump tick）→ 自动隐藏顶栏、进度条和底部按钮
    LaunchedEffect(controlsVisible, tick, showSpeed, showTimer, vm.isPlaying, vm.playingId) {
        if (controlsVisible) {
            delay(3500)
            if (vm.isPlaying && !showSpeed && !showTimer) controlsVisible = false
        }
    }

    // 横屏沉浸式：隐藏状态栏、导航栏，用户从边缘滑入时临时显示
    DisposableEffect(immersive) {
        val window = activity?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, window.decorView) else null
        if (immersive) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (immersive) controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // 视频播放期间保持屏幕常亮（FLAG_KEEP_SCREEN_ON），避免看着看着自动锁屏；暂停或退出播放页即放开，交还系统息屏
    DisposableEffect(vm.showVideo, vm.isPlaying) {
        val w = activity?.window
        val keep = vm.showVideo && vm.isPlaying
        if (w != null && keep) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (w != null && keep) w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // 退出播放页（关闭按钮/返回键）恢复跟随系统方向、恢复系统亮度，不把横屏锁定带到音乐页
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                activity?.requestedOrientation =
                    ScreenOrientationPolicy.toAndroidRequestedOrientation(ScreenOrientationPolicy.onExit())
                val w = activity?.window
                if (w != null) {
                    val lp = w.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    w.attributes = lp
                    w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
    }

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
                update = { view ->
                    view.player = vm.controller
                    view.resizeMode = when (vm.aspectIdx) {
                        AspectRatioPolicy.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        AspectRatioPolicy.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // 手势层：双击播放/暂停；左侧竖滑亮度、右侧竖滑音量、横滑快进快退（松手才 seek）
        Box(
            Modifier.fillMaxSize()
                .onSizeChanged { boxSize = it }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible; tick++ },
                        onDoubleTap = { vm.togglePlay(); tick++ }
                    )
                }
                .pointerInput(Unit) {
                    var mode = 0
                    var totalDx = 0f
                    var totalDy = 0f
                    var startX = 0f
                    var startLevel = 0f
                    var startPos = 0L
                    detectDragGestures(
                        onDragStart = { off ->
                            tick++
                            mode = 0; totalDx = 0f; totalDy = 0f
                            startX = off.x
                            startPos = vm.position
                        },
                        onDrag = { change, drag ->
                            change.consume()
                            totalDx += drag.x
                            totalDy += drag.y
                            val w = boxSize.width.toFloat()
                            val h = boxSize.height.toFloat()
                            if (mode == 0 && (kotlin.math.abs(totalDx) > 24f || kotlin.math.abs(totalDy) > 24f)) {
                                mode = VideoGesturePolicy.decide(totalDx, totalDy, startX, w)
                                startLevel = when (mode) {
                                    VideoGesturePolicy.BRIGHTNESS -> currentBrightness()
                                    VideoGesturePolicy.VOLUME -> volumeRatio()
                                    else -> 0f
                                }
                            }
                            when (mode) {
                                VideoGesturePolicy.BRIGHTNESS -> {
                                    val v = VideoGesturePolicy.adjustLevel(startLevel, totalDy, h)
                                    applyBrightness(v)
                                    hint = "亮度 ${VideoGesturePolicy.levelPercent(v)}"
                                }
                                VideoGesturePolicy.VOLUME -> {
                                    val v = VideoGesturePolicy.adjustLevel(startLevel, totalDy, h)
                                    applyVolume(v)
                                    hint = "音量 ${VideoGesturePolicy.levelPercent(v)}"
                                }
                                VideoGesturePolicy.SEEK -> {
                                    val target = VideoGesturePolicy.seekTarget(startPos, totalDx, w, vm.duration)
                                    val delta = target - startPos
                                    hint = (if (delta >= 0) "快进 +" else "快退 ") + fmtDuration(kotlin.math.abs(delta)) + " → " + fmtDuration(target)
                                }
                            }
                        },
                        onDragEnd = {
                            if (mode == VideoGesturePolicy.SEEK) {
                                val target = VideoGesturePolicy.seekTarget(startPos, totalDx, boxSize.width.toFloat(), vm.duration)
                                vm.seekTo(target)
                            }
                            // 亮度松手才落盘：切下一集、下次进播放页还是这一档
                            if (mode == VideoGesturePolicy.BRIGHTNESS && ScreenBrightnessPolicy.isUserSet(pendingBrightness.value)) {
                                Prefs.playerBrightness = pendingBrightness.value
                            }
                            hint = ""; mode = 0; totalDx = 0f; totalDy = 0f
                        },
                        onDragCancel = { hint = ""; mode = 0; totalDx = 0f; totalDy = 0f }
                    )
                }
        )

        // 手势/操作提示浮层
        if (hint.isNotBlank()) {
            Surface(
                color = Color(0xCC000000), shape = RoundedCornerShape(10.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(hint, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }

        // 顶栏（随控制层自动隐藏；触摸任意位置会重置 3.5 秒计时）
        if (controlsVisible) Row(
            Modifier.fillMaxWidth().background(Color(0x99000000))
                .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(); tick++ } } }
                .padding(horizontal = 8.dp, vertical = if (compact) 0.dp else 6.dp),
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
                    "引擎 ${vm.engineLabel()} · 智能跳过" + (if (Prefs.skipEnabled) "开" else "关") +
                        " · 片头 " + (if (vm.introMarkMs > 0) fmtDuration(vm.introMarkMs) else "未设") +
                        " · 片尾 " + (if (vm.outroMarkMs > 0) fmtDuration(vm.outroMarkMs) else "未设"),
                    color = Color(0xFFBDBDBD), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (!compact) Text(
                    "手势：左侧竖滑亮度 · 右侧竖滑音量 · 横滑快进快退 · 双击暂停",
                    color = Color(0xFF9E9E9E), fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = { vm.cycleAspect() }) {
                Text("比例·${AspectRatioPolicy.label(vm.aspectIdx)}", color = Color.White, fontSize = 11.sp)
            }
            TextButton(onClick = {
                val next = ScreenOrientationPolicy.toggle(isLandscape)
                activity?.requestedOrientation = ScreenOrientationPolicy.toAndroidRequestedOrientation(next)
            }) {
                Text(
                    ScreenOrientationPolicy.buttonLabel(isLandscape),
                    color = Color.White, fontSize = 12.sp
                )
            }
            TextButton(onClick = { Prefs.skipEnabled = !Prefs.skipEnabled }) {
                Text(if (Prefs.skipEnabled) "跳过开" else "跳过关", color = Color(0xFFFFCDD2), fontSize = 11.sp)
            }
            // 当前时间：点一下画面唤出控制层就能看到，横屏全屏（状态栏隐藏）时尤其有用
            Surface(
                color = Color(0x66000000), shape = RoundedCornerShape(6.dp),
                modifier = Modifier.padding(start = 4.dp, end = 2.dp)
            ) {
                Text(
                    clockText, color = Color.White,
                    fontSize = if (compact) 13.sp else 15.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        // 底栏（进度条+按钮，播放中 3.5 秒无操作自动隐藏）
        if (controlsVisible) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color(0x99000000))
                .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(); tick++ } } }
                .padding(horizontal = 12.dp, vertical = if (compact) 2.dp else 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(fmtDuration(vm.position), color = Color.White, fontSize = 10.sp)
                Slider(
                    value = vm.position.coerceIn(0L, dur).toFloat(),
                    onValueChange = { vm.seekTo(it.toLong()) },
                    valueRange = 0f..dur.toFloat(),
                    // 横屏时把进度条自身高度压下来：默认 48dp 的触摸区在横屏里太占画面
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        .height(if (compact) 26.dp else 40.dp)
                )
                Text(fmtDuration(vm.duration), color = Color.White, fontSize = 10.sp)
            }
            // 主控与工具分成两块：主控（切集/快退/播放/快进）永远居中，倍速·A-B·定时靠右，
            // 免得「快进 10 秒」和「下一集」挤在一起点错——两者图标以前都是三角+竖线，几乎分不出。
            if (compact) {
                Box(Modifier.fillMaxWidth()) {
                    PlaybackMainRowFor(vm, dur, Modifier.align(Alignment.Center), compact = true)
                    PlaybackToolRowFor(
                        vm, Modifier.align(Alignment.CenterEnd),
                        onSpeed = { showSpeed = !showSpeed },
                        onTimer = { showTimer = !showTimer }
                    )
                }
            } else {
                PlaybackMainRowFor(vm, dur, Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    PlaybackToolRowFor(
                        vm, Modifier,
                        onSpeed = { showSpeed = !showSpeed },
                        onTimer = { showTimer = !showTimer }
                    )
                }
            }
            // 智能片头片尾：播到片头结束点「设片头」、播到片尾开始点「设片尾」，同文件夹剧集共用；没设过不自动跳。
            // 这组是低频操作，靠左紧凑排，不再铺满整行跟主控抢注意力。
            // 片头片尾是低频操作，平时收成一行小字按钮（只占 22dp 高），点开才露出设片头/设片尾/清标记，
            // 以前整行常驻要把底部垫高一大截。
            Row(
                Modifier.fillMaxWidth().height(if (compact) 24.dp else 30.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val introStr = if (vm.introMarkMs > 0) fmtDuration(vm.introMarkMs) else "未设"
                val outroStr = if (vm.outroMarkMs > 0) fmtDuration(vm.outroMarkMs) else "未设"
                if (!marksOpen) {
                    TextButton(
                        onClick = { marksOpen = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(22.dp)
                    ) {
                        Text("片头片尾 $introStr / $outroStr · 设 ›", color = Color(0xFFBDBDBD), fontSize = 10.sp)
                    }
                } else {
                    TextButton(
                        onClick = { marksOpen = false },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(22.dp)
                    ) {
                        Text("收起 ‹", color = Color(0xFF9E9E9E), fontSize = 10.sp)
                    }
                    TextButton(onClick = { vm.markIntroHere(); tick++ }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.height(22.dp)) { Text("设片头", color = Color(0xFFB3E5FC), fontSize = 11.sp) }
                    TextButton(onClick = { vm.markOutroHere(); tick++ }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.height(22.dp)) { Text("设片尾", color = Color(0xFFB3E5FC), fontSize = 11.sp) }
                    TextButton(onClick = { vm.clearSkipMarksHere(); tick++ }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.height(22.dp)) { Text("清标记", color = Color(0xFFBDBDBD), fontSize = 11.sp) }
                    Text(
                        "片头 $introStr / 片尾 $outroStr",
                        color = Color(0xFFBDBDBD), fontSize = 10.sp, maxLines = 1
                    )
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
            if (showTimer) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(2.dp)) {
                        FilterChip(
                            selected = vm.sleepEndAt == 0L && !vm.sleepAtTrackEnd,
                            onClick = { vm.setSleepMinutes(0); showTimer = false },
                            label = { Text("关", fontSize = 10.sp) }
                        )
                    }
                    listOf(15, 30, 45, 60).forEach { m ->
                        Box(Modifier.padding(2.dp)) {
                            FilterChip(
                                selected = vm.sleepPresetMin == m,
                                onClick = { vm.setSleepMinutes(m); showTimer = false },
                                label = { Text("${m}分", fontSize = 10.sp) }
                            )
                        }
                    }
                    Box(Modifier.padding(2.dp)) {
                        FilterChip(
                            selected = vm.sleepAtTrackEnd,
                            onClick = { vm.setSleepAtTrackEnd(); showTimer = false },
                            label = { Text("播完当前", fontSize = 10.sp) }
                        )
                    }
                }
            }
            if (!compact) {
                // 连播方式是两档可切换的小胶囊：默认「自动下一集」，想看单集就切「单集循环」。
                // 以前这里是整行一段文字，用户压根看不出能点，还以为 App 不会连播。
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("播完", color = Color(0xFFBDBDBD), fontSize = 10.sp)
                        Spacer(Modifier.width(6.dp))
                        ModePill("自动下一集", !vm.videoLoopOne) { vm.useVideoLoopOne(false) }
                        Spacer(Modifier.width(4.dp))
                        ModePill("单集循环", vm.videoLoopOne) { vm.useVideoLoopOne(true) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onOpenQueue != null) {
                            Text(
                                "播放列表 ${vm.queueItems.size} 条 ›",
                                color = Color(0xFF90CAF9), fontSize = 10.sp,
                                modifier = Modifier.clickable { onOpenQueue() }
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Text("外挂字幕自动加载（同名 .srt/.ass/.vtt）", color = Color(0xFF9E9E9E), fontSize = 9.sp)
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

/** 播放页底部那种“选一个”的小胶囊（连播方式用）。 */
@Composable
private fun ModePill(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) Color(0xFFE53935) else Color(0x33FFFFFF),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            text,
            color = Color.White,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

/** 从 Compose 的 Context 里找到宿主 Activity（用于切屏幕方向和沉浸式）。 */
private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
/**
 * 播放主控：切集在最外、快进快退在内、播放键居中并加大成圆形底。
 * 快进快退用 Replay10 / Forward10（图标自带数字 10），跟切集的 Skip 三角+竖线一眼能分开，不会再点错。
 */
@Composable
private fun PlaybackMainRowFor(vm: AppViewModel, dur: Long, modifier: Modifier = Modifier, compact: Boolean = false) {
    // 横屏（compact）把整排按钮收一档：38dp 触摸框 + 22/26dp 图标、播放键 42dp。
    // 竖屏仍是原来的大尺寸，手指更好点。
    val tap = if (compact) 38.dp else 48.dp
    val sideIcon = if (compact) 20.dp else 24.dp
    val jumpIcon = if (compact) 24.dp else 28.dp
    val playBox = if (compact) 42.dp else 50.dp
    val playIcon = if (compact) 28.dp else 34.dp
    Row(modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.previous() }, modifier = Modifier.size(tap)) {
            Icon(Icons.Filled.SkipPrevious, "上一集", tint = Color(0xFFE0E0E0), modifier = Modifier.size(sideIcon))
        }
        IconButton(onClick = { vm.seekTo((vm.position - 10_000).coerceAtLeast(0)) }, modifier = Modifier.size(tap)) {
            Icon(Icons.Filled.Replay10, "后退10秒", tint = Color.White, modifier = Modifier.size(jumpIcon))
        }
        Spacer(Modifier.width(if (compact) 2.dp else 4.dp))
        Box(
            Modifier.size(playBox).clip(CircleShape).background(Color(0x33FFFFFF)).clickable { vm.togglePlay() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                "播放/暂停", tint = Color.White, modifier = Modifier.size(playIcon)
            )
        }
        Spacer(Modifier.width(if (compact) 2.dp else 4.dp))
        IconButton(onClick = { vm.seekTo((vm.position + 10_000).coerceAtMost(dur)) }, modifier = Modifier.size(tap)) {
            Icon(Icons.Filled.Forward10, "前进10秒", tint = Color.White, modifier = Modifier.size(jumpIcon))
        }
        IconButton(onClick = { vm.next() }, modifier = Modifier.size(tap)) {
            Icon(Icons.Filled.SkipNext, "下一集", tint = Color(0xFFE0E0E0), modifier = Modifier.size(sideIcon))
        }
    }
}

/** 播放工具：倍速 / A-B 复读 / 睡眠定时。横屏贴右、竖屏单独一行，不和切集按钮混在一起。 */
@Composable
private fun PlaybackToolRowFor(
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    onSpeed: () -> Unit,
    onTimer: () -> Unit
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onSpeed, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) {
            Text(String.format(Locale.US, "%.2fx", vm.speed).trimEnd('0').trimEnd('.'), color = Color.White, fontSize = 12.sp)
        }
        TextButton(onClick = { vm.cycleABRepeat() }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) {
            Text(ABRepeatPolicy.stageLabel(vm.abStage), color = if (vm.abStage != 0) Color(0xFFFFCDD2) else Color.White, fontSize = 11.sp)
        }
        TextButton(onClick = onTimer, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) {
            Text("定时·${vm.sleepLabel()}", color = Color.White, fontSize = 11.sp)
        }
    }
}
