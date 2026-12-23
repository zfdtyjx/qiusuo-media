package com.qiusuo.media.domain;

/** 视频画面比例（纯 Java，可单测）：对标 VLC / MX Player 的适应 / 铺满 / 裁剪三档。 */
public final class AspectRatioPolicy {
    private AspectRatioPolicy() { }

    public static final int FIT = 0;
    public static final int FILL = 1;
    public static final int ZOOM = 2;
    public static final int COUNT = 3;

    public static int next(int idx) {
        int n = idx + 1;
        if (n < 0 || n >= COUNT) n = 0;
        return n;
    }

    /**
     * 进入某个方向时的默认档位（真机反馈修正）：
     * - 竖屏：一律“适应”，完整显示整个画面，不裁局部；
     * - 横屏 + 横向画幅视频（宽高比≥1.25，如 16:9/4:3）：默认“铺满”（铺满屏幕不留大黑边，但不裁切，底部烧录字幕不会被切掉；代价是轻微横向拉伸）；
     * - 横屏 + 竖屏/方形视频（9:16 短视频等）：默认“适应”，避免把竖视频放大裁得只剩一张脸；
     * - videoAspect<=0 尺寸未知时按“适应”保守处理；
     * “裁剪”（保持比例放大裁边）仍保留为手动可选档位。
     */
    public static int defaultMode(boolean landscape, float videoAspect) {
        if (!landscape) return FIT;
        if (videoAspect >= 1.25f) return FILL;
        return FIT;
    }

    public static String label(int idx) {
        if (idx == FILL) return "铺满";
        if (idx == ZOOM) return "裁剪";
        return "适应";
    }
}
