package com.qiusuo.media.domain;

/**
 * 视频画面比例（纯 Java，可单测）：对标 VLC / MX Player 的适应 / 铺满 / 裁剪三档。
 *
 * 两套语义并存，别混：
 * - 自动档（manual = MANUAL_NONE）：进播放页时按「方向 + 视频真实画幅」现算一次，见 {@link #defaultMode}；
 * - 固定档（manual = 0/1/2）：用户在播放页点过「比例·…」或在设置里选过，就一律用这一档，
 *   换片、转屏、重启都照旧——这是 1.9.3 修的坑：以前只记在内存里，每次进播放页都被自动档覆盖回去。
 */
public final class AspectRatioPolicy {
    private AspectRatioPolicy() { }

    public static final int FIT = 0;
    public static final int FILL = 1;
    public static final int ZOOM = 2;
    public static final int COUNT = 3;

    /** 「没手动设过」，走自动判断。存进 Prefs 时也是这个值。 */
    public static final int MANUAL_NONE = -1;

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

    /** 是不是用户固定过的档位（0/1/2 才算，-1 和越界值都不算）。 */
    public static boolean isManual(int manual) {
        return manual >= 0 && manual < COUNT;
    }

    /** 把 Prefs 里读出来的值收进合法范围，坏值一律当「没设过」。 */
    public static int clampManual(int manual) {
        return isManual(manual) ? manual : MANUAL_NONE;
    }

    /** 播放页实际该用哪一档：固定过就用固定的，没固定才现算自动档。 */
    public static int resolve(int manual, boolean landscape, float videoAspect) {
        return isManual(manual) ? manual : defaultMode(landscape, videoAspect);
    }

    /** 设置页里循环切换：自动 → 适应 → 铺满 → 裁剪 → 自动。 */
    public static int nextManual(int manual) {
        int m = clampManual(manual);
        if (m == MANUAL_NONE) return FIT;
        if (m == ZOOM) return MANUAL_NONE;
        return m + 1;
    }

    /** 设置页里的一行说明（说人话，不用「档位」「模式」这类行话）。 */
    public static String manualLabel(int manual) {
        int m = clampManual(manual);
        if (m == MANUAL_NONE) return "自动（按屏幕方向和片源画幅来）";
        if (m == FILL) return "固定铺满（填满屏幕，黑边最少）";
        if (m == ZOOM) return "固定裁剪（放大裁边，不留黑边但会切掉边角）";
        return "固定适应（完整显示，不裁不拉伸）";
    }

    /** 点一下「比例·…」后的 toast：必须让用户知道这档已经被记住了。 */
    public static String cycleToast(int idx, boolean vlcEngine) {
        String tail = vlcEngine ? "（VLC 引擎按原比例显示，切 ExoPlayer 才看得到效果）" : "";
        return "画面比例：" + label(idx) + " · 已记住，下次启动还是这个" + tail;
    }

    public static String label(int idx) {
        if (idx == FILL) return "铺满";
        if (idx == ZOOM) return "裁剪";
        return "适应";
    }
}
