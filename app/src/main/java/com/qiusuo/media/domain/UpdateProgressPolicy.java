package com.qiusuo.media.domain;

import java.util.Locale;

/** 进度展示规范（纯 Java）：粗条+大%+大小+速度+阶段；≤150ms 刷新；完成停留 ≥800ms。 */
public final class UpdateProgressPolicy {
    private UpdateProgressPolicy() { }

    public static final int MAX = 1000;
    public static final long MIN_COMPLETION_HOLD_MS = 800L;
    public static final long UI_INTERVAL_MS = 150L;

    public static int permille(long got, long total) {
        if (total <= 0 || got <= 0) return 0;
        long v = got * MAX / total;
        if (v < 0) return 0;
        return (int) Math.min(MAX, v);
    }

    public static String percent(int permille) {
        int p = Math.max(0, Math.min(MAX, permille));
        if (p >= MAX) return "100%";
        return (p / 10) + "." + (p % 10) + "%";
    }

    public static String speed(long movedBytes, long elapsedMs) {
        if (movedBytes <= 0 || elapsedMs <= 0) return "";
        double sec = elapsedMs / 1000.0;
        double mbps = movedBytes / 1048576.0 / Math.max(0.1, sec);
        return String.format(Locale.US, "%.1f", mbps) + " MB/s";
    }

    public static boolean shouldEmit(long lastMs, long nowMs, long got, long total) {
        if (lastMs <= 0) return true;
        if (total > 0 && got >= total) return true;
        return nowMs - lastMs >= UI_INTERVAL_MS;
    }

    public static String stageLine(String stage, long got, long total, String speedText) {
        String s = stage == null ? "" : stage;
        if (total > 0) {
            s += "  " + percent(permille(got, total))
                    + "（" + humanSize(got) + " / " + humanSize(total) + "）";
        } else if (got > 0) {
            s += "  " + humanSize(got);
        }
        if (speedText != null && speedText.length() > 0) s += "  " + speedText;
        return s;
    }

    public static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / 1048576.0);
    }
}
