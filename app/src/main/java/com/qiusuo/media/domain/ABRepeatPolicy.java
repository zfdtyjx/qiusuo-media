package com.qiusuo.media.domain;

/** A-B 重复规则（纯 Java，可单测）：对标 VLC / MX Player 的 A-B 复读，音乐和视频通用。 */
public final class ABRepeatPolicy {
    private ABRepeatPolicy() { }

    public static final int STAGE_OFF = 0;
    public static final int STAGE_A_SET = 1;
    public static final int STAGE_ACTIVE = 2;

    /** 点一次循环换阶段：关 → 记 A 点 → 记 B 点并生效 → 关。 */
    public static int nextStage(int stage) {
        if (stage == STAGE_OFF) return STAGE_A_SET;
        if (stage == STAGE_A_SET) return STAGE_ACTIVE;
        return STAGE_OFF;
    }

    /** B 点必须晚于 A 点（至少 1 秒），否则不算合法区间。 */
    public static boolean isValidRange(long aMs, long bMs) {
        return aMs >= 0L && bMs > aMs && (bMs - aMs) >= 1000L;
    }

    /** 生效中且播到/超过 B 点 → 跳回 A 点。 */
    public static boolean shouldLoop(int stage, long posMs, long aMs, long bMs) {
        return stage == STAGE_ACTIVE && isValidRange(aMs, bMs) && posMs >= bMs;
    }

    public static String stageLabel(int stage) {
        if (stage == STAGE_A_SET) return "A-B·已设A";
        if (stage == STAGE_ACTIVE) return "A-B循环中";
        return "A-B";
    }
}
