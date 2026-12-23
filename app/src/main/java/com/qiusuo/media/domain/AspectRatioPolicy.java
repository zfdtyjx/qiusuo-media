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

    public static String label(int idx) {
        if (idx == FILL) return "铺满";
        if (idx == ZOOM) return "裁剪";
        return "适应";
    }
}
