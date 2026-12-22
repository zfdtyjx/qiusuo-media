package com.qiusuo.media.domain;

/** 覆盖层启动就绪与 10 秒超时回滚（纯 Java，可单测）。 */
public final class OverlayReadyPolicy {
    private OverlayReadyPolicy() { }

    public static final long READY_TIMEOUT_MS = 10000L;

    public static boolean shouldRollback(boolean overlayPending, boolean appReady, long elapsedMs) {
        return overlayPending && !appReady && elapsedMs >= READY_TIMEOUT_MS;
    }

    public static boolean shouldMarkReady(boolean overlayPending, boolean appReady) {
        return overlayPending && appReady;
    }

    public static long remainingMs(long elapsedMs) {
        if (elapsedMs < 0) return READY_TIMEOUT_MS;
        return Math.max(0L, READY_TIMEOUT_MS - elapsedMs);
    }
}
