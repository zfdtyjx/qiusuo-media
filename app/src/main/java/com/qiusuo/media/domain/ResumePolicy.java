package com.qiusuo.media.domain;

/**
 * 续播 / 播放位置记忆规则（纯 Java，可单测）。
 * 看过的条目下次点播从上次位置接着播；在线流（sourceType=3）地址会过期，不续播。
 */
public final class ResumePolicy {
    private ResumePolicy() { }

    /** 少于 15 秒不值得续播，从头开始。 */
    public static final long MIN_RESUME_MS = 15_000L;
    /** 离结尾不足 10 秒当作已看完，从头重播。 */
    public static final long TAIL_GUARD_MS = 10_000L;

    /**
     * 点播某条时从哪开始（毫秒，0 = 从头）。
     * sourceType：1 本地文件、2 离线缓存、3 在线流。
     */
    public static long resumePosition(int sourceType, long lastPositionMs, long durationMs) {
        if (sourceType == 3) return 0L;
        if (lastPositionMs < MIN_RESUME_MS) return 0L;
        if (durationMs > 0 && lastPositionMs > durationMs - TAIL_GUARD_MS) return 0L;
        return lastPositionMs;
    }

    /** 该把哪个位置写进数据库：快到结尾（最后 500ms）视为播完，归 0。 */
    public static long positionToSave(long positionMs, long durationMs) {
        if (positionMs < 0) return 0L;
        if (durationMs > 0 && positionMs >= durationMs - 500L) return 0L;
        return positionMs;
    }

    /** “继续播放”卡片上的进度千分比（0..1000）；没什么可续播时返回 -1。 */
    public static int progressPermille(long lastPositionMs, long durationMs) {
        if (lastPositionMs < MIN_RESUME_MS || durationMs <= 0) return -1;
        long v = lastPositionMs * 1000L / durationMs;
        if (v > 1000) v = 1000;
        return (int) v;
    }
}