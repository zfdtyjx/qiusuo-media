package com.qiusuo.media.domain;

/**
 * 媒体删除规则（纯 Java，可单测）：决定用哪种方式删、哪些条目能从 App 里删、缓存文件是否安全可删。
 */
public final class MediaDeletePolicy {
    private MediaDeletePolicy() { }

    /** 本地媒体库 content:// 条目 → 走系统删除确认（MediaStore.createDeleteRequest）。 */
    public static final int MODE_SYSTEM_REQUEST = 1;
    /** 磁盘文件（离线缓存，或绝对路径/ file:// 的本地文件）。 */
    public static final int MODE_FILE = 2;
    /** 仅在线记录（http/https），没有本地文件，只删数据库记录。 */
    public static final int MODE_RECORD_ONLY = 3;

    public static int modeOf(int sourceType, String path) {
        String p = path == null ? "" : path.trim();
        if (p.startsWith("content://")) return MODE_SYSTEM_REQUEST;
        if (p.startsWith("/") || p.startsWith("file://")) return MODE_FILE;
        return MODE_RECORD_ONLY;
    }

    /**
     * App 内允许删除的条目：音乐（本地/缓存/在线记录都行）、离线缓存条目，以及在线播放记录（音乐/视频都算）；
     * 只有手机本地的视频文件（sourceType=1）不让从 App 里删，请走系统相册/文件管理。
     */
    public static boolean canDelete(int kind, int sourceType) {
        return kind == 1 || sourceType == 2 || sourceType == 3;
    }

    /**
     * 缓存文件只能删缓存目录里、且是目录下一层的普通文件：
     * 防路径穿越（..）、防误删别的目录、防把缓存目录本身当文件删。
     */
    public static boolean isSafeCacheFile(String cacheDirAbs, String filePath) {
        if (cacheDirAbs == null || filePath == null) return false;
        String dir = cacheDirAbs.trim();
        while (dir.length() > 1 && dir.endsWith("/")) dir = dir.substring(0, dir.length() - 1);
        if (dir.isEmpty()) return false;
        String file = filePath.trim();
        if (!file.startsWith(dir + "/")) return false;
        if (file.contains("..")) return false;
        String tail = file.substring(dir.length() + 1);
        return !tail.isEmpty() && !tail.contains("/");
    }

    /** 删除确认弹窗里的后果提示。 */
    public static String confirmHint(int sourceType) {
        if (sourceType == 1) return "会从手机存储中删除该音乐文件并在媒体库移除，不可恢复";
        if (sourceType == 2) return "会删除已下载到本地的缓存文件并在媒体库移除，不可恢复";
        return "只会移除这条在线播放记录，不会删除任何文件";
    }
}