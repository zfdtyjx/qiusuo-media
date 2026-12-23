package com.qiusuo.media.domain;

/**
 * 智能跳过片头片尾规则（纯 Java，可单测）。
 * 不靠“固定 15 秒/最后 10 秒”瞎切：按“本片标记 → 同文件夹剧集共用标记”取生效点；
 * 没设过标记就不跳（用户可随时在视频页点“设片头/设片尾”记一次，同文件夹后续剧集自动复用）。
 */
public final class SkipMarkPolicy {
    private SkipMarkPolicy() { }

    /** 生效片头结束点：本片标记优先，其次同文件夹标记，都没有返回 0（=不跳）。 */
    public static long effectiveIntro(long itemMarkMs, long seriesMarkMs) {
        if (itemMarkMs > 0L) return itemMarkMs;
        if (seriesMarkMs > 0L) return seriesMarkMs;
        return 0L;
    }

    /** 生效片尾开始点：本片标记优先，其次同文件夹标记，都没有返回 0（=不跳）。 */
    public static long effectiveOutro(long itemMarkMs, long seriesMarkMs) {
        if (itemMarkMs > 0L) return itemMarkMs;
        if (seriesMarkMs > 0L) return seriesMarkMs;
        return 0L;
    }

    /** 片头结束点是否可用：要小于时长至少 5 秒（防把整部片当片头跳掉）。 */
    public static boolean validIntro(long introEndMs, long durationMs) {
        return introEndMs > 0L && durationMs > 0L && introEndMs < durationMs - 5000L;
    }

    /** 片尾开始点是否可用：必须在片头之后至少 10 秒，且离结尾至少 5 秒。 */
    public static boolean validOutro(long outroStartMs, long introEndMs, long durationMs) {
        return outroStartMs > 0L && durationMs > 0L && outroStartMs >= introEndMs + 10_000L && outroStartMs < durationMs - 5000L;
    }

    /** 当前进度还在片头区间内、且这一条还没跳过 → 跳到片头结束点。 */
    public static boolean shouldSkipIntro(long posMs, long introEndMs, long durationMs, boolean alreadySkipped) {
        return !alreadySkipped && validIntro(introEndMs, durationMs) && posMs < introEndMs;
    }

    /** 播到片尾开始点及以后 → 跳下一条；只在片尾点合法时生效。 */
    public static boolean shouldSkipOutro(long posMs, long outroStartMs, long introEndMs, long durationMs) {
        return validOutro(outroStartMs, introEndMs, durationMs) && posMs >= outroStartMs;
    }

    /** 设片头时的合法性：当前位置至少 1 秒且离结尾还有 5 秒以上。 */
    public static boolean canMarkIntro(long posMs, long durationMs) {
        return posMs >= 1000L && (durationMs <= 0L || posMs < durationMs - 5000L);
    }

    /** 设片尾时的合法性：当前位置必须在片头之后至少 10 秒、离结尾至少 5 秒。 */
    public static boolean canMarkOutro(long posMs, long introEndMs, long durationMs) {
        return posMs > 0L && (durationMs <= 0L || posMs < durationMs - 5000L) && posMs >= introEndMs + 10_000L;
    }
}
