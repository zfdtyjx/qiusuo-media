package com.qiusuo.media.domain;

import java.util.Locale;

/**
 * “自己贴地址就能播”的规则（纯 Java、无 Android 依赖，可直接单测）。
 *
 * <p>定位：软件不负责猜源站结构，用户给什么地址就播什么；播放统一交给 VLC 兼容引擎，
 * 因为 HLS(m3u8)、RTSP、RTMP、局域网 HTTP 这些没人保证 ExoPlayer 都能吃。
 * 这里只做四件纯计算的事：地址合不合法、标题从最后一段路径取、按扩展名判音视频、取容器名。
 */
public final class UrlSourcePolicy {

    /** 允许的协议，别的（file://、javascript:、content:// 之类）一律拒，避免误把本地路径当在线地址。 */
    private static final String[] SCHEMES = {"https://", "http://", "rtsp://", "rtmp://", "rtmps://", "udp://"};

    private static final String[] VIDEO_EXT = {
            "mp4", "m4v", "mkv", "webm", "avi", "mov", "flv", "ts", "m2ts", "mpg", "mpeg",
            "wmv", "asf", "rm", "rmvb", "3gp", "m3u8", "mpd", "ogv"
    };

    private static final String[] AUDIO_EXT = {
            "mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "ape", "wma", "m3u"
    };

    private UrlSourcePolicy() {
    }

    /** 地址是否可用：协议在白名单、有主机名、不含空格与中文括号之类明显手误。 */
    public static boolean isValid(String url) {
        if (url == null) return false;
        String u = url.trim();
        if (u.isEmpty() || u.length() < 10) return false;
        if (u.contains(" ")) return false;
        String lower = u.toLowerCase(Locale.ROOT);
        boolean schemeOk = false;
        for (String s : SCHEMES) {
            if (lower.startsWith(s)) { schemeOk = true; break; }
        }
        if (!schemeOk) return false;
        return !hostOf(u).isEmpty();
    }

    /** 主机名（含端口）：https://a.b:8080/x.mp4 → a.b:8080；非法返回空串。 */
    public static String hostOf(String url) {
        if (url == null) return "";
        String u = url.trim();
        int i = u.indexOf("://");
        if (i < 0) return "";
        String rest = u.substring(i + 3);
        int end = rest.length();
        for (int k = 0; k < rest.length(); k++) {
            char c = rest.charAt(k);
            if (c == '/' || c == '?' || c == '#') { end = k; break; }
        }
        return end > 0 ? rest.substring(0, end) : "";
    }

    /** 去掉查询串与锚点后的路径段。 */
    private static String pathOnly(String url) {
        String u = url.trim();
        int cut = u.length();
        int q = u.indexOf('?');
        if (q >= 0) cut = q;
        int h = u.indexOf('#');
        if (h >= 0 && h < cut) cut = h;
        return u.substring(0, cut);
    }

    /** 容器名：取路径最后一段的扩展名，小写；没有扩展名返回空串。 */
    public static String containerOf(String url) {
        if (url == null || url.trim().isEmpty()) return "";
        String p = pathOnly(url);
        int slash = p.lastIndexOf('/');
        String last = slash >= 0 ? p.substring(slash + 1) : p;
        int dot = last.lastIndexOf('.');
        if (dot < 0 || dot == last.length() - 1) return "";
        String ext = last.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ext.length() > 5 ? "" : ext;
    }

    /** 标题：路径最后一段、去扩展名、下划线/加号当空格，太长就截断；取不到就用主机名。 */
    public static String titleOf(String url) {
        if (url == null) return "未命名地址";
        String p = pathOnly(url.trim());
        int slash = p.lastIndexOf('/');
        String last = slash >= 0 ? p.substring(slash + 1) : p;
        try {
            last = java.net.URLDecoder.decode(last, "UTF-8");
        } catch (Exception ignored) {
        }
        int dot = last.lastIndexOf('.');
        if (dot > 0) last = last.substring(0, dot);
        last = last.replace('_', ' ').replace('+', ' ').trim();
        if (last.isEmpty()) {
            String host = hostOf(url);
            return host.isEmpty() ? "未命名地址" : host;
        }
        return last.length() > 80 ? last.substring(0, 80) : last;
    }

    /** 按扩展名判类型：明确音频的算音乐，其余（含 m3u8/mpd 这类流）按视频处理。 */
    public static boolean looksVideo(String url) {
        String ext = containerOf(url);
        if (ext.isEmpty()) return true;
        for (String a : AUDIO_EXT) {
            if (a.equals(ext)) return false;
        }
        for (String v : VIDEO_EXT) {
            if (v.equals(ext)) return true;
        }
        return true;
    }

    /**
     * 这条地址是否必须在播放前重新解析上游直链。
     * 只有 Internet Archive 的 /download/ 直链会过期，需要按 identifier 重新解析；别的地址原样播。
     */
    public static boolean needsRehydrate(String url) {
        return OnlineRecordPolicy.archiveIdentifier(url) != null;
    }
}
