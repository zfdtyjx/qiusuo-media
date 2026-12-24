package com.qiusuo.media.domain;

/**
 * 播放列表（队列）编辑规则：纯 Java、无 Android 依赖，可直接单测。
 *
 * <p>队列和播放引擎的列表必须一一对应，所以每次编辑都要先算清楚三件事：
 * 改动本身是否合法、改动后当前播放曲目的新位置、以及改动后是否应当停止播放。
 * 这三件事全是索引算术，放在这里算，UI 和 ViewModel 只照着执行。
 */
public final class QueueEditPolicy {

    /** 非法索引或"当前项已不存在"的统一返回值。 */
    public static final int NONE = -1;

    private QueueEditPolicy() {
    }

    /** 队列里第 index 项是否可编辑：非空、索引在范围内。 */
    public static boolean canEdit(int size, int index) {
        return size > 0 && index >= 0 && index < size;
    }

    /**
     * 上移/下移一格的目标位置。
     *
     * @param delta -1 上移、+1 下移
     * @return 目标索引；越界、原地不动、索引非法时返回 {@link #NONE}
     */
    public static int moveTarget(int size, int index, int delta) {
        if (!canEdit(size, index)) return NONE;
        int target = index + delta;
        if (target < 0 || target >= size) return NONE;
        if (target == index) return NONE;
        return target;
    }

    /**
     * 移除某一项之后，当前播放曲目在新队列里的位置。
     *
     * @param currentIndex 移除前当前播放曲目的位置，{@link #NONE} 表示当前没有在播
     * @param removeIndex  要移除的位置
     * @param size         移除前的队列长度
     * @return 新位置；返回 {@link #NONE} 表示"被移除的正是当前播放项"，调用方应停止播放
     */
    public static int currentAfterRemove(int currentIndex, int removeIndex, int size) {
        if (!canEdit(size, removeIndex)) return currentIndex;
        if (currentIndex < 0) return NONE;
        if (currentIndex == removeIndex) return NONE;
        if (currentIndex < removeIndex) return currentIndex;
        return currentIndex - 1;
    }

    /**
     * 移除后是否还剩着东西可播（决定是"停下"还是"接着播下一首"）。
     */
    public static boolean hasNextAfterRemove(int size) {
        return size - 1 > 0;
    }

    /**
     * 清空是否允许：空队列不必清。
     */
    public static boolean canClear(int size) {
        return size > 0;
    }

    /** 列表头部的概览文案（"共 833 条 · 总时长 42 小时 10 分"）。 */
    public static String summary(int size, long totalMs) {
        if (size <= 0) return "列表是空的";
        return "共 " + size + " 条 · 总时长 " + humanDuration(totalMs);
    }

    /** 长时长说人话：不足 1 分钟按秒，不足 1 小时按分钟，再往上按小时分钟。 */
    public static String humanDuration(long ms) {
        if (ms <= 0) return "未知";
        long sec = ms / 1000L;
        if (sec < 60) return sec + " 秒";
        long min = sec / 60L;
        if (min < 60) return min + " 分钟";
        long hour = min / 60L;
        long rest = min % 60L;
        if (rest == 0) return hour + " 小时";
        return hour + " 小时 " + rest + " 分";
    }
}
