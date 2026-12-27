package com.qiusuo.media.playback

import android.content.Context
import android.net.Uri
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import com.qiusuo.media.domain.AudioEffectPolicy
import java.io.File

/**
 * VLC 开源兜底引擎（VideoLAN libVLC 3.6.5，LGPL-2.1+，Maven Central: org.videolan.android:libvlc-all）。
 *
 * 只在 ExoPlayer 吃不下的容器/编码上启用：AVI、WMV/ASF、RM/RMVB、APE、带图形字幕（PGS/VobSub）的片子，
 * 以及 ExoPlayer 运行时解码失败自动回退的条目。所有方法都在主线程调用（ViewModel / Compose 均为主线程）。
 */
class VlcEngine(context: Context) {

    interface Callback {
        fun onPlayingChanged(playing: Boolean)
        fun onEnded()
        fun onError(message: String)
    }

    var callback: Callback? = null

    private val appContext = context.applicationContext
    private val libVlc: LibVLC = LibVLC(
        appContext,
        arrayListOf("--audio-time-stretch", "--network-caching=1500")
    )
    private var player: MediaPlayer? = null
    private var media: Media? = null
    private var view: VLCVideoLayout? = null
    private var viewsAttached = false
    private var lastRate = 1.0f
    private var released = false
    private var effectId = AudioEffectPolicy.PRESET_STANDARD

    private val events = MediaPlayer.EventListener { ev ->
        when (ev.type) {
            MediaPlayer.Event.Playing -> callback?.onPlayingChanged(true)
            MediaPlayer.Event.Paused -> callback?.onPlayingChanged(false)
            MediaPlayer.Event.Stopped -> callback?.onPlayingChanged(false)
            MediaPlayer.Event.EndReached -> callback?.onEnded()
            MediaPlayer.Event.EncounteredError -> callback?.onError("VLC 也解不了这个文件（编码损坏或不支持）")
        }
    }

    /** 播放一个条目；path 支持 content:// URI、绝对路径、http(s) 直链。 */
    fun play(path: String, subtitlePath: String = "") {
        if (released) return
        val p = player ?: MediaPlayer(libVlc).also {
            it.setEventListener(events)
            player = it
        }
        stopInternal()
        media?.release()
        val m = buildMedia(path, subtitlePath)
        media = m
        p.setMedia(m)
        p.setRate(lastRate)
        applyEffectTo(p)
        attachIfNeeded()
        p.play()
    }

    private fun buildMedia(path: String, subtitlePath: String): Media {
        val m = if (path.startsWith("content://")) {
            Media(libVlc, Uri.parse(path))
        } else {
            Media(libVlc, path)
        }
        runCatching { m.setHWDecoderEnabled(true, false) }
        if (subtitlePath.isNotBlank()) {
            runCatching {
                val sf = File(subtitlePath)
                if (sf.exists()) {
                    m.addSlave(IMedia.Slave(IMedia.Slave.Type.Subtitle, 4, Uri.fromFile(sf).toString()))
                }
            }
        }
        return m
    }

    /** 视频画面挂到 VLCVideoLayout 上；音频播放不用调用。 */
    fun attachView(layout: VLCVideoLayout) {
        if (view === layout && viewsAttached) return
        detachView()
        view = layout
        attachIfNeeded()
    }

    private fun attachIfNeeded() {
        val p = player ?: return
        val v = view ?: return
        if (viewsAttached) return
        runCatching {
            p.attachViews(v, null, true, false)
            viewsAttached = true
        }
    }

    fun detachView() {
        view = null
        if (viewsAttached) {
            runCatching { player?.detachViews() }
            viewsAttached = false
        }
    }

    /**
     * 给 VLC 引擎设音效预设（APE/RMVB 等走 VLC 的条目也能用音效）。
     * 用 libVLC 自带均衡器按频段映射三段增益，标准＝关闭均衡器；不依赖 Android audiofx 会话。
     */
    fun setAudioEffect(presetId: String) {
        effectId = AudioEffectPolicy.normalizeId(presetId)
        player?.let { applyEffectTo(it) }
    }

    private fun applyEffectTo(p: MediaPlayer) {
        runCatching {
            val id = AudioEffectPolicy.normalizeId(effectId)
            if (!AudioEffectPolicy.isEnabled(id)) {
                p.setEqualizer(null)
                return
            }
            val eq = MediaPlayer.Equalizer.create() ?: return
            val bands = MediaPlayer.Equalizer.getBandCount()
            for (i in 0 until bands) {
                val freq = MediaPlayer.Equalizer.getBandFrequency(i).toInt()
                val mb = AudioEffectPolicy.gainMbForFrequencyHz(id, freq)
                // millibel → dB，夹在 ±9dB，避免小声卡破音
                eq.setAmp(i, (mb / 100f).coerceIn(-9f, 9f))
            }
            p.setEqualizer(eq)
        }
    }

    fun isPlaying(): Boolean = runCatching { player?.isPlaying == true }.getOrDefault(false)

    fun positionMs(): Long = runCatching { player?.getTime() ?: 0L }.getOrDefault(0L).coerceAtLeast(0L)

    fun durationMs(): Long = runCatching { player?.getLength() ?: 0L }.getOrDefault(0L).coerceAtLeast(0L)

    fun toggle() {
        val p = player ?: return
        if (runCatching { p.isPlaying }.getOrDefault(false)) {
            runCatching { p.pause() }
        } else {
            val len = durationMs()
            if (len > 0 && positionMs() >= len - 400) runCatching { p.setTime(0L) }
            runCatching { p.play() }
        }
    }

    fun seekTo(ms: Long) {
        runCatching { player?.setTime(ms.coerceAtLeast(0L)) }
    }

    fun setRate(rate: Float) {
        lastRate = rate
        runCatching { player?.setRate(rate) }
    }

    /**
     * VLC 的音量是自己一套（0~100，默认满值），不受系统媒体流音量控制。
     * 从 ExoPlayer 切过来时会突然变最大声，所以开播时按系统音量比例设一次。
     */
    fun setVolumePercent(percent: Int) {
        runCatching { player?.volume = percent.coerceIn(0, 100) }
    }

    fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        runCatching { player?.stop() }
        if (viewsAttached) {
            runCatching { player?.detachViews() }
            viewsAttached = false
        }
    }

    fun release() {
        if (released) return
        released = true
        stopInternal()
        view = null
        runCatching { media?.release() }
        runCatching { player?.release() }
        runCatching { libVlc.release() }
        media = null
        player = null
    }
}