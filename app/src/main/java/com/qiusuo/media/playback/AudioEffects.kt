package com.qiusuo.media.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import com.qiusuo.media.domain.AudioEffectPolicy

/**
 * ExoPlayer 音频会话上的系统音效（Android 自带 API，无第三方依赖）：
 * Equalizer（三段均衡）+ BassBoost（低音增强）+ Virtualizer（虚拟环绕）。
 * 预设数值全部来自纯 Java 的 AudioEffectPolicy；设备不支持某一项就跳过，不会崩也不会静音。
 */
class AudioEffects {

    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null

    /** 对指定音频会话应用预设；返回是否至少启用了一项系统音效。 */
    fun apply(audioSessionId: Int, presetId: String): Boolean {
        release()
        val id = AudioEffectPolicy.normalizeId(presetId)
        if (audioSessionId <= 0 || !AudioEffectPolicy.isEnabled(id)) return false
        var ok = false

        val gains = AudioEffectPolicy.bandGainsMb(id)
        runCatching {
            val e = Equalizer(0, audioSessionId)
            val range = e.bandLevelRange
            val lo = range[0].toInt()
            val hi = range[1].toInt()
            val bands = e.numberOfBands.toInt()
            for (i in 0 until bands) {
                val freqHz = e.getCenterFreq(i.toShort()) / 1000
                val mb = AudioEffectPolicy.gainMbForFrequencyHz(gains[0], gains[1], gains[2], freqHz)
                e.setBandLevel(i.toShort(), mb.coerceIn(lo, hi).toShort())
            }
            e.enabled = true
            eq = e
            ok = true
        }

        val bs = AudioEffectPolicy.bassBoostStrength(id)
        if (bs > 0) {
            runCatching {
                val b = BassBoost(0, audioSessionId)
                if (b.strengthSupported) {
                    b.setStrength(bs.coerceIn(0, AudioEffectPolicy.MAX_STRENGTH).toShort())
                    b.enabled = true
                    bass = b
                    ok = true
                } else {
                    b.release()
                }
            }
        }

        val vs = AudioEffectPolicy.virtualizerStrength(id)
        if (vs > 0) {
            runCatching {
                val v = Virtualizer(0, audioSessionId)
                if (v.strengthSupported) {
                    v.setStrength(vs.coerceIn(0, AudioEffectPolicy.MAX_STRENGTH).toShort())
                    v.enabled = true
                    virt = v
                    ok = true
                } else {
                    v.release()
                }
            }
        }
        return ok
    }

    fun release() {
        runCatching { eq?.enabled = false; eq?.release() }
        eq = null
        runCatching { bass?.enabled = false; bass?.release() }
        bass = null
        runCatching { virt?.enabled = false; virt?.release() }
        virt = null
    }
}