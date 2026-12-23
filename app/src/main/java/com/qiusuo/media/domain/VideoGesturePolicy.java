package com.qiusuo.media.domain;

/** 视频手势规则（纯 Java，可单测）：对标 VLC for Android / MX Player 的手势操作。 */
public final class VideoGesturePolicy {
    private VideoGesturePolicy() { }

    public static final int NONE = 0;
    public static final int BRIGHTNESS = 1;
    public static final int VOLUME = 2;
    public static final int SEEK = 3;

    /** 横向滑动判快进快退；纵向滑动按落点在左/右 35% 区域判亮度/音量。 */
    public static int decide(float totalDx, float totalDy, float downX, float width) {
        float ax = Math.abs(totalDx);
        float ay = Math.abs(totalDy);
        if (ax < 1f && ay < 1f) return NONE;
        if (ax >= ay) return SEEK;
        if (width <= 0f) return NONE;
        float ratio = downX / width;
        if (ratio < 0.35f) return BRIGHTNESS;
        if (ratio > 0.65f) return VOLUME;
        return NONE;
    }

    /** 整屏宽度横滑 ≈ ±120 秒，限幅 ±300 秒；返回带符号毫秒（正=快进，负=快退）。 */
    public static long seekDeltaMs(float totalDx, float width) {
        if (width <= 0f) return 0L;
        double ms = (totalDx / (double) width) * 120000.0;
        long r = Math.round(ms);
        if (r > 300000L) r = 300000L;
        if (r < -300000L) r = -300000L;
        return r;
    }

    /** 快进快退后的目标位置（钳在 0..duration）。 */
    public static long seekTarget(long startMs, float totalDx, float width, long durationMs) {
        long t = startMs + seekDeltaMs(totalDx, width);
        if (t < 0L) t = 0L;
        if (durationMs > 0L && t > durationMs) t = durationMs;
        return t;
    }

    /** 纵向滑动的亮度/音量：整屏高度约调满量程，向上滑增大（dy 为负）；返回 0..1。 */
    public static float adjustLevel(float startLevel, float totalDy, float height) {
        if (height <= 0f) return clamp(startLevel);
        float v = startLevel - (totalDy / height);
        return clamp(v);
    }

    public static float clamp(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }

    public static String levelPercent(float level) {
        return Math.round(clamp(level) * 100f) + "%";
    }
}
