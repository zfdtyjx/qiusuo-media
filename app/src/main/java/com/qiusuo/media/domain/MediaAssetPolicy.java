package com.qiusuo.media.domain;

import java.util.Locale;

/**
 * 图片 / 视频 / 音频素材的采集准入、分类、体积与网络策略（纯 Java，可单测）。
 *
 * 规则口径（与框架文档 docs/04-图片视频素材采集与增量规范.md 一致）：
 *  - 网络采集的图片/视频可以补充进 App，但必须带来源 URL、授权类型、署名；
 *  - 无来源、无授权、版权不清的素材一律不得入库；
 *  - 素材按扩展名分类，体积超限拒绝；增量包超过阈值降级完整包；
 *  - 视频默认仅 Wi-Fi 下载，文字/小图不受此限。
 */
public final class MediaAssetPolicy {
    private MediaAssetPolicy() { }

    public static final String KIND_IMAGE = "image";
    public static final String KIND_VIDEO = "video";
    public static final String KIND_AUDIO = "audio";
    public static final String KIND_TEXT = "text";
    public static final String KIND_ASSET = "asset";

    /** 单张图片默认上限 2 MB；单条视频默认上限 5 MB；单个增量包默认上限 30 MB。 */
    public static final long DEFAULT_IMAGE_MAX_BYTES = 2L * 1024 * 1024;
    public static final long DEFAULT_VIDEO_MAX_BYTES = 5L * 1024 * 1024;
    public static final long DEFAULT_PATCH_MAX_BYTES = 30L * 1024 * 1024;

    /**
     * 按路径扩展名判断素材类型。
     * 无法识别时归入 asset；扩展名非法（不在白名单）时返回 null。
     */
    public static String kindOf(String path) {
        String ext = extension(path);
        if (ext == null) return KIND_ASSET;
        switch (ext) {
            case "svg": case "png": case "jpg": case "jpeg": case "webp": case "gif": case "avif":
                return KIND_IMAGE;
            case "mp4": case "webm": case "mkv": case "mov":
                return KIND_VIDEO;
            case "mp3": case "m4a": case "wav": case "ogg":
                return KIND_AUDIO;
            case "html": case "htm": case "css": case "js": case "json": case "md": case "txt":
                return KIND_TEXT;
            default:
                return null; // 不在白名单
        }
    }

    /** 扩展名是否在允许入库的白名单内。 */
    public static boolean isAllowedExtension(String path) {
        return kindOf(path) != null;
    }

    /** 路径是否为安全相对路径：禁止绝对路径、禁止 .. 穿越、禁止反斜杠盘符。 */
    public static boolean safeRelativePath(String path) {
        if (path == null || path.length() == 0) return false;
        String p = path.replace('\\', '/');
        if (p.startsWith("/") || p.startsWith("file:") || p.startsWith("http:") || p.startsWith("https:")) return false;
        String[] parts = p.split("/");
        for (String part : parts) {
            if (part.equals("..") || part.length() == 0) return false;
        }
        return true;
    }

    /** 素材体积是否在对应类型上限内。 */
    public static boolean withinSizeLimit(String kind, long bytes, long imageMaxBytes, long videoMaxBytes) {
        if (bytes < 0) return false;
        if (KIND_IMAGE.equals(kind)) return bytes <= imageMaxBytes;
        if (KIND_VIDEO.equals(kind) || KIND_AUDIO.equals(kind)) return bytes <= videoMaxBytes;
        return true; // 文本/资源不设硬性上限，由增量包阈值控制
    }

    /** 增量包总大小是否超过阈值（超过应降级完整包）。 */
    public static boolean overPatchThreshold(long patchBytes, long thresholdBytes) {
        if (thresholdBytes <= 0) return false;
        return patchBytes > thresholdBytes;
    }

    /** 该素材在当前网络下是否需要仅 Wi-Fi 下载：仅视频在“Wi-Fi 仅媒体”开关打开且当前非 Wi-Fi 时受限。 */
    public static boolean requiresWifiOnly(String kind, boolean wifiOnlyMedia, boolean onWifi) {
        if (!wifiOnlyMedia || onWifi) return false;
        return KIND_VIDEO.equals(kind) || KIND_AUDIO.equals(kind);
    }

    /**
     * 素材是否具备可追溯来源与授权。
     * image / video / audio 必须有来源 URL、授权类型、署名；文本与普通资源不强制。
     */
    public static boolean hasProvenance(String kind, String sourceUrl, String license, String attribution) {
        boolean media = KIND_IMAGE.equals(kind) || KIND_VIDEO.equals(kind) || KIND_AUDIO.equals(kind);
        if (!media) return true;
        return notBlank(sourceUrl) && notBlank(license) && notBlank(attribution);
    }

    /**
     * 综合校验一个素材条目。返回 null 表示通过；返回字符串为失败原因（便于清单预检直接报错）。
     *
     * @param path          相对路径
     * @param bytes         文件字节数
     * @param sourceUrl     采集来源 URL
     * @param license       授权类型（公有领域/CC0/CC-BY/自有拍摄/书面授权等）
     * @param attribution   署名文字（CC-BY 等署名要求必填）
     * @param wifiOnlyMedia 是否开启“仅 Wi-Fi 下载媒体”
     * @param onWifi        当前是否 Wi-Fi
     */
    public static String validateAsset(String path, long bytes, String sourceUrl, String license,
                                       String attribution, boolean wifiOnlyMedia, boolean onWifi) {
        if (!safeRelativePath(path)) return "路径不安全（禁止绝对路径/.. 穿越）：" + path;
        String kind = kindOf(path);
        if (kind == null) return "扩展名不在白名单：" + path;
        if (!withinSizeLimit(kind, bytes, DEFAULT_IMAGE_MAX_BYTES, DEFAULT_VIDEO_MAX_BYTES)) {
            return "体积超限（" + kind + "）：" + path;
        }
        if (!hasProvenance(kind, sourceUrl, license, attribution)) {
            return "缺少来源/授权/署名（" + kind + "）：" + path;
        }
        if (requiresWifiOnly(kind, wifiOnlyMedia, onWifi)) {
            return "非 Wi-Fi 环境跳过媒体下载：" + path;
        }
        return null;
    }

    private static String extension(String path) {
        if (path == null) return null;
        int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return null;
        return name.substring(dot + 1).toLowerCase(Locale.US);
    }

    private static boolean notBlank(String s) {
        return s != null && s.trim().length() > 0;
    }
}