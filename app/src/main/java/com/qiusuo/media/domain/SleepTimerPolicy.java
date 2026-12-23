package com.qiusuo.media.domain;

/** 睡眠定时规则（纯 Java，可单测）：对标 VLC / One Player 的睡眠定时与“播完当前首再停”。 */
public final class SleepTimerPolicy {
    private SleepTimerPolicy() { }

    /** 常用预设（分钟）；0 表示关闭。 */
    public static final int[] PRESETS_MIN = { 15, 30, 45, 60, 90 };

    /** 距停止还剩多少秒（向上取整；未设置或已到点返回 0）。 */
    public static long remainSec(long endAtMs, long nowMs) {
        if (endAtMs <= 0L || nowMs >= endAtMs) return 0L;
        return (endAtMs - nowMs + 999L) / 1000L;
    }

    public static boolean shouldFire(long endAtMs, long nowMs) {
        return endAtMs > 0L && nowMs >= endAtMs;
    }

    public static String formatRemain(long remainSec) {
        if (remainSec <= 0L) return "00:00";
        long s = remainSec;
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        if (h > 0) return String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec);
        return String.format(java.util.Locale.US, "%02d:%02d", m, sec);
    }

    /** 定时标签：关闭 / 剩 MM:SS / 播完当前首。 */
    public static String label(long endAtMs, long nowMs, boolean atTrackEnd) {
        if (atTrackEnd) return "播完当前首";
        long r = remainSec(endAtMs, nowMs);
        return r > 0L ? formatRemain(r) : "关";
    }
}
