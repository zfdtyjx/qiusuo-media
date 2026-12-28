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
            "version", "versionName", "baselineVersion", "minAppVersion",
            "updatedAt", "playDefaults", "categorySortPreset", "mediaSources", "notes", "minClient"
    };

    public static boolean isHttps(String url) {
        if (url == null) return false;
        String u = url.trim().toLowerCase(java.util.Locale.ROOT);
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
        String t = text.toLowerCase(java.util.Locale.ROOT);
        return t.contains("file://") || t.contains("javascript:") || t.contains("content://");
    }

    public static int byteLength(String text) {
        return text == null ? 0 : text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    /** 轻量清单正文 SHA-256（UTF-8，64 位小写十六进制）。 */
    public static String sha256Hex(String text) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((text == null ? "" : text).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static boolean isValidSha256Hex(String hex) {
        if (hex == null || hex.length() != 64) return false;
        for (int i = 0; i < hex.length(); i++) {
            char c = hex.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!ok) return false;
        }
        return true;
    }

    /** 从扁平 JSON 文本里取某个字符串值（不引第三方库，侧车/清单字段够用）。 */
    public static String extractJsonString(String json, String key) {
        if (json == null || key == null) return null;
        String pat = "\"" + key + "\"";
        int i = json.indexOf(pat);
        if (i < 0) return null;
        int c = json.indexOf(':', i + pat.length());
        if (c < 0) return null;
        int q1 = json.indexOf('"', c + 1);
        if (q1 < 0) return null;
        int q2 = json.indexOf('"', q1 + 1);
        if (q2 < 0) return null;
        return json.substring(q1 + 1, q2);
    }

    /** 从扁平 JSON 文本里取某个整数值，没有返回 defVal。 */
    public static long extractJsonLong(String json, String key, long defVal) {
        if (json == null || key == null) return defVal;
        String pat = "\"" + key + "\"";
        int i = json.indexOf(pat);
        if (i < 0) return defVal;
        int c = json.indexOf(':', i + pat.length());
        if (c < 0) return defVal;
        int j = c + 1;
        while (j < json.length() && (json.charAt(j) == ' ' || json.charAt(j) == '\n' || json.charAt(j) == '\t')) j++;
        int k = j;
        if (k < json.length() && (json.charAt(k) == '-' || json.charAt(k) == '+')) k++;
        int start = k;
        while (k < json.length() && json.charAt(k) >= '0' && json.charAt(k) <= '9') k++;
        if (k == start) return defVal;
        try { return Long.parseLong(json.substring(j, k)); } catch (Exception e) { return defVal; }
    }

    /**
     * 逐文件校验（框架第 11 条）：侧车文件 web.json.sha256 形如 {"sha256":"<64位hex>","size":<字节数>}，
     * 正文的字节数与 SHA-256 必须同时对上才算通过。
     */
    public static boolean verifySidecar(String json, String sidecar) {
        if (json == null || sidecar == null || sidecar.trim().length() == 0) return false;
        String want = extractJsonString(sidecar, "sha256");
        long size = extractJsonLong(sidecar, "size", -1L);
        if (!isValidSha256Hex(want)) return false;
        if (size < 0 || size != byteLength(json)) return false;
        return sha256Hex(json).equalsIgnoreCase(want);
    }

    /** 资源源 API 地址只允许 https 且必须是 archive.org 或其子域（防清单被改成任意站点）。 */
    public static boolean isAllowedArchiveUrl(String url) {
        if (!isHttps(url)) return false;
        String u = url.trim().toLowerCase(java.util.Locale.ROOT);
        String rest = u.substring("https://".length());
        int slash = rest.indexOf('/');
        String host = slash < 0 ? rest : rest.substring(0, slash);
        return host.equals("archive.org") || host.endsWith(".archive.org");
    }

    public static boolean isAcceptable(String url, String text) {
        if (!isHttps(url)) return false;
        if (text == null || text.trim().length() == 0) return false;
        if (byteLength(text) > MAX_BYTES) return false;
        if (hasForbiddenContent(text)) return false;
        return true;
    }
}