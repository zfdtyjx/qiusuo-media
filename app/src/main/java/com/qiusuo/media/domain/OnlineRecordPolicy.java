package com.qiusuo.media.domain;

import java.util.Locale;

/**
 * 在线播放记录规则（纯 Java，可单测）：
 * - 在线条目（sourceType=3）只保存一条“播放记录”，不占本地库列表，不参与本地库统计/最近续播；
 * - 记录里的 path 就是当时解析出的直链，要在界面上显示出来，且允许左滑/点按钮删掉；
 * - 画质/直链可能过期，重新播放前先按 archive.org 直链里的 identifier 重新解析，解析失败给出明确原因。
 */
public final class OnlineRecordPolicy {
    private OnlineRecordPolicy() { }

    /** 是否 http/https 在线地址。 */
    public static boolean isOnlinePath(String path) {
        if (path == null) return false;
        String p = path.trim().toLowerCase(Locale.ROOT);
        return p.startsWith("http://") || p.startsWith("https://");
    }

    /**
     * 从 Internet Archive 直链 https://archive.org/download/&lt;identifier&gt;/&lt;file&gt; 里取 identifier；
     * 不是这种结构、没有文件名、或含 .. 的一律返回 null。
     */
    public static String archiveIdentifier(String path) {
        if (path == null) return null;
        String p = path.trim();
        String key = "/download/";
        int i = p.toLowerCase(Locale.ROOT).indexOf(key);
        if (i < 0) return null;
        String rest = p.substring(i + key.length());
        int slash = rest.indexOf('/');
        if (slash < 0) return null;
        String id = rest.substring(0, slash).trim();
        if (id.isEmpty() || id.contains("..")) return null;
        return id;
    }

    /** 本地库（本地库列表、分类、统计、最近播放）只放本地文件与离线缓存；在线记录不混进来。 */
    public static boolean belongsToLocalLibrary(int sourceType) {
        return sourceType != 3;
    }

    /** 离线缓存（2）和在线记录（3）要在列表里把存放地址/链接显示出来，方便核对和删除。 */
    public static boolean showStoredLink(int sourceType) {
        return sourceType == 2 || sourceType == 3;
    }

    /** 列表第二行链接前缀文案。 */
    public static String linkLabel(int sourceType) {
        return sourceType == 2 ? "存放地址：" : "链接：";
    }
}