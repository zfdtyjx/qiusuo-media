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
     * App 内允许删除的条目：音乐和视频都算，不分来源——
     * 本地文件（content:// / 绝对路径）、离线缓存、在线记录都能在这里删。
     *
     * 本地视频以前被挡在外面（只提示去系统相册删），用起来就是「音乐有垃圾桶、视频没有」，
     * 用户只能自己翻文件管理器。现在放开：动手前一律先弹确认框，
     * 本地媒体库条目走系统自带删除确认（MediaStore.createDeleteRequest），
     * 真正删除由系统执行并要用户点同意，App 不会静默删文件。
     */
    public static boolean canDelete(int kind, int sourceType) {
        return true;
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

    /** 删除确认弹窗里的后果提示（老签名，按音乐措辞）。 */
    public static String confirmHint(int sourceType) {
        return confirmHint(sourceType, 1);
    }

    /** 删除确认弹窗里的后果提示：按来源说清后果，本地条目写明是视频还是音乐。 */
    public static String confirmHint(int sourceType, int kind) {
        // 电子书是「打开文件夹」授权来的文档，书架删除只移除记录，不碰手机里的文件
        if (kind == 3) return "只会从书架移除这条记录，手机里的书文件不会删除";
        String what = kind == 2 ? "该视频文件" : "该音乐文件";
        if (sourceType == 1) return "会从手机存储中删除" + what + "并在媒体库移除，不可恢复";
        if (sourceType == 2) return "会删除已下载到本地的缓存文件并在媒体库移除，不可恢复";
        return "只会移除这条在线播放记录，不会删除任何文件";
    }
}
