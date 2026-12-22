package com.qiusuo.media.domain;

/**
 * 资源热更新（web.json 覆盖层）准入策略（纯 Java，无 Android 依赖）。
 * 对应软件开发框架第 11 条：热更新只允许解释型资源，必须 HTTPS，校验大小，禁止路径穿越，键名走白名单。
 */
public final class WebOverlayPolicy {
    private WebOverlayPolicy() { }

    /** 覆盖层 JSON 最大字节数，超过直接拒收。 */
    public static final int MAX_BYTES = 64 * 1024;

    /** 允许出现的顶层键（白名单）：只放参数、源列表、分类预设，不放任何可执行/原生内容。 */
    private static final String[] ALLOWED_KEYS = {
            "version", "updatedAt", "playDefaults", "categorySortPreset", "mediaSources", "notes", "minClient"
    };

    public static boolean isHttps(String url) {
        if (url == null) return false;
        String u = url.trim().toLowerCase();
        return u.startsWith("https://") && u.length() > "https://".length();
    }

    public static boolean isAllowedKey(String key) {
        if (key == null) return false;
        for (String k : ALLOWED_KEYS) {
            if (k.equals(key)) return true;
        }
        return false;
    }

    /** 禁止路径穿越、本地文件协议、脚本协议。 */
    public static boolean hasForbiddenContent(String text) {
        if (text == null) return false;
        if (text.contains("..")) return true;
        String t = text.toLowerCase();
        return t.contains("file://") || t.contains("javascript:") || t.contains("content://");
    }

    public static int byteLength(String text) {
        return text == null ? 0 : text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    public static boolean isAcceptable(String url, String text) {
        if (!isHttps(url)) return false;
        if (text == null || text.trim().length() == 0) return false;
        if (byteLength(text) > MAX_BYTES) return false;
        if (hasForbiddenContent(text)) return false;
        return true;
    }
}