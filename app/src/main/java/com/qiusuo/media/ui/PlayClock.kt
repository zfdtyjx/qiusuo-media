package com.qiusuo.media.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.qiusuo.media.domain.ClockFormatPolicy
import java.util.Calendar
import kotlinx.coroutines.delay

/** 当前时间文案（"现在 HH:mm"）。格式化规则在 ClockFormatPolicy 里，有单测覆盖。 */
internal fun clockLabelNow(): String {
    val c = Calendar.getInstance()
    return ClockFormatPolicy.label(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}

/**
 * 播放页时钟状态：返回 "现在 HH:mm"，并且每分钟自动刷一次。
 *
 * 只在 [active] 为 true 时刷新——视频页控制层收起后就不该继续跑循环（省电），
 * 但已经取到的文案会保留，下次展开时立刻显示上次的值，再在下一分钟边界校正。
 */
@Composable
internal fun rememberClockLabel(active: Boolean = true): String {
    var text by remember { mutableStateOf(clockLabelNow()) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            text = clockLabelNow()
            val c = Calendar.getInstance()
            delay(ClockFormatPolicy.refreshDelayMs(c.get(Calendar.SECOND), c.get(Calendar.MILLISECOND)))
        }
    }
    return text
}
