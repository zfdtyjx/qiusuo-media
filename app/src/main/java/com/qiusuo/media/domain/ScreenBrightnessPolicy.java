package com.qiusuo.media.domain;

/**
 * 播放页亮度记忆（纯 Java，可单测）。
 *
 * 解决的实际问题：亮度以前只写在当前窗口属性上，窗口一换、播放页一进出就回到系统默认，
 * 用户把亮度拉到最大，下一集又变回六十多。
 *
 * 口径：
 * - 存的是「用户自己滑到的亮度」，范围 0.01~1；-1 表示跟随系统（从没滑过，或用户主动交回系统）；
 * - 进播放页、切下一集时把存的这一档重新套到窗口上；
 * - 退出播放页把窗口交回系统（不改存的值），下次进来还是用户那一档。
 */
public final class ScreenBrightnessPolicy {

    private ScreenBrightnessPolicy() {
    }

    /** 跟随系统。 */
    public static final float FOLLOW_SYSTEM = -1f;
    /** 窗口允许的最小亮度，0 会让屏幕全黑、拉不回来。 */
    public static final float MIN = 0.01f;
    public static final float MAX = 1f;

    /** 收口成合法值：负数一律当「跟随系统」，其余夹到 0.01~1。 */
    public static float clamp(float v) {
        if (Float.isNaN(v) || v < 0f) return FOLLOW_SYSTEM;
        if (v < MIN) return MIN;
        if (v > MAX) return MAX;
        return v;
    }

    /** 是不是用户自己设过（设过才需要在切集/重进时重新套上）。 */
    public static boolean isUserSet(float stored) {
        return stored >= MIN;
    }

    /** 要写到窗口上的值：用户设过用用户的，没设过交回系统。 */
    public static float resolveForWindow(float stored) {
        return isUserSet(stored) ? clamp(stored) : FOLLOW_SYSTEM;
    }

    /** 手势滑动的结果写成偏好值（0 以下夹到 0.01，避免黑屏拉不回来）。 */
    public static float fromGesture(float v) {
        return clamp(v) == FOLLOW_SYSTEM ? MIN : clamp(v);
    }

    /** 给提示文字用的百分比，如 0.8 → "80%"。 */
    public static int percent(float v) {
        float c = clamp(v);
        if (c == FOLLOW_SYSTEM) return -1;
        return Math.round(c * 100f);
    }
}
