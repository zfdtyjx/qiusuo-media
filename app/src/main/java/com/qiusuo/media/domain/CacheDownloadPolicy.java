package com.qiusuo.media.domain;

/**
 * 在线内容下载（离线缓存）规则（纯 Java，可单测）：
 * 只有开源音乐（音频）允许下载/缓存到本地；在线视频一律只在线播放，不提供下载。
 */
public final class CacheDownloadPolicy {
    private CacheDownloadPolicy() { }

    /** 离线缓存子目录名（在应用私有 filesDir 下）。 */
    public static final String CACHE_DIR_NAME = "cache_media";

    /** 是否允许下载：视频＝不允许，音乐＝允许。 */
    public static boolean canDownload(boolean isVideo) {
        return !isVideo;
    }

    /** 是否允许下载并给出可流播地址：音乐 + 非空地址。 */
    public static boolean canDownload(String streamUrl, boolean isVideo) {
        return !isVideo && streamUrl != null && !streamUrl.trim().isEmpty();
    }

    /** 不允许下载时给用户看的原因；允许时返回空串。 */
    public static String denyReason(boolean isVideo) {
        return isVideo ? "在线视频只支持在线播放，不提供下载/缓存" : "";
    }

    /** 离线缓存目录绝对路径：filesDir/cache_media（自动处理末尾斜杠，空入参回退裸目录名）。 */
    public static String cacheDir(String filesDirAbsolute) {
        if (filesDirAbsolute == null || filesDirAbsolute.trim().isEmpty()) return CACHE_DIR_NAME;
        String base = filesDirAbsolute.trim();
        while (base.length() > 1 && base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/" + CACHE_DIR_NAME;
    }
}