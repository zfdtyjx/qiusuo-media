package com.qiusuo.media.domain;

/**
 * 播放页时钟：把当前时间格式化成 HH:mm，并算出下一次刷新要等多久。
 *
 * 为什么要有这个类：视频全屏播放时状态栏和导航栏是隐藏的（见 ScreenOrientationPolicy 的沉浸式处理），
 * 用户想看一眼现在几点必须退出播放，体验很别扭。现在点一下画面唤出控制层，顶栏右侧直接显示当前时间。
 *
 * 刷新策略：不留固定 1 秒轮询（白耗电），而是对齐到「下一个整分钟」再刷一次，
 * 这样分钟一跳，屏幕上的时间最多滞后 refreshDelayMs 那么久，且分钟边界不会出现「停在 14:07 却已经 14:08」。
 */
public final class ClockFormatPolicy {

    private ClockFormatPolicy() {
    }

    /** 24 小时制 HH:mm，个位数补零（0 点 5 分 → "00:05"）。越界值按 24 小时 / 60 分取模，负数也能出合法值。 */
    public static String format(int hourOfDay, int minute) {
        int h = hourOfDay % 24;
        if (h < 0) h += 24;
        int m = minute % 60;
        if (m < 0) m += 60;
        return pad2(h) + ":" + pad2(m);
    }

    /**
     * 距离下一分钟还有多少毫秒，给界面里的 delay 用。
     * 结果下限 200ms：正好卡在 :00.000 时不至于算成 0 毫秒空转。
     */
    public static long refreshDelayMs(int second, int millisecond) {
        int s = Math.max(0, Math.min(59, second));
        int ms = Math.max(0, Math.min(999, millisecond));
        long left = (60L - s) * 1000L - ms;
        return Math.max(200L, left);
    }

    /** 顶栏上的文案，前缀「现在」是为了跟播放进度、倒计时区分开，避免误读成剩余时间。 */
    public static String label(int hourOfDay, int minute) {
        return "现在 " + format(hourOfDay, minute);
    }

    private static String pad2(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }
}
