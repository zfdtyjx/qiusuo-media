package com.qiusuo.media.domain;

import java.util.ArrayList;
import java.util.List;

/** 媒体归类、画质标签与检索归一化（纯 Java，无 Android 依赖）。 */
public final class MediaClassifyPolicy {
    private MediaClassifyPolicy() { }

    public static final int KIND_UNKNOWN = 0;
    public static final int KIND_AUDIO = 1;
    public static final int KIND_VIDEO = 2;

    public static final long VIDEO_SHORT_MS = 5L * 60 * 1000;
    public static final long VIDEO_CLIP_MS = 30L * 60 * 1000;
    public static final long VIDEO_LONG_MS = 90L * 60 * 1000;

    public static final long AUDIO_SHORT_MS = 30L * 1000;
    public static final long AUDIO_SONG_MS = 4L * 60 * 1000;
    public static final long AUDIO_LONG_MS = 8L * 60 * 1000;

    public static int kindOf(boolean hasVideoTrack, boolean hasAudioTrack) {
        if (hasVideoTrack) return KIND_VIDEO;
        if (hasAudioTrack) return KIND_AUDIO;
        return KIND_UNKNOWN;
    }

    public static String durationBucket(long durationMs, int kind) {
        if (durationMs <= 0) return "时长未知";
        if (kind == KIND_VIDEO) {
            if (durationMs < VIDEO_SHORT_MS) return "短视频(<5分钟)";
            if (durationMs < VIDEO_CLIP_MS) return "短片(5-30分钟)";
            if (durationMs <= VIDEO_LONG_MS) return "中长片(30-90分钟)";
            return "长片(>90分钟)";
        }
        if (kind == KIND_AUDIO) {
            if (durationMs < AUDIO_SHORT_MS) return "短音效(<30秒)";
            if (durationMs < AUDIO_SONG_MS) return "短曲(30秒-4分钟)";
            if (durationMs <= AUDIO_LONG_MS) return "常规歌曲(4-8分钟)";
            return "长曲(>8分钟)";
        }
        return "时长未知";
    }

    public static String qualityTag(int width, int height) {
        int shortSide = Math.min(Math.max(width, 0), Math.max(height, 0));
        if (shortSide <= 0) return "";
        if (shortSide >= 4320) return "8K";
        if (shortSide >= 2160) return "4K";
        if (shortSide >= 1440) return "2K";
        if (shortSide >= 1080) return "1080P";
        if (shortSide >= 720) return "720P";
        if (shortSide >= 480) return "480P";
        if (shortSide >= 360) return "360P";
        return "低清";
    }

    public static boolean isLossless(String name) {
        if (name == null) return false;
        String s = name.trim().toLowerCase(java.util.Locale.ROOT);
        switch (s) {
            case "flac": case "wav": case "wave": case "ape": case "alac":
            case "aiff": case "aif": case "dsf": case "dff": case "dsd":
            case "tta": case "tak": case "wv": case "wavpack":
                return true;
            default:
                return false;
        }
    }

    public static boolean isLossy(String name) {
        if (name == null) return false;
        String s = name.trim().toLowerCase(java.util.Locale.ROOT);
        switch (s) {
            case "mp3": case "aac": case "m4a": case "ogg": case "opus": case "vorbis":
            case "wma": case "ac3": case "amr": case "mp2":
                return true;
            default:
                return false;
        }
    }

    public static boolean isSubtitleFile(String fileName) {
        String ext = extOf(fileName);
        switch (ext) {
            case "srt": case "ass": case "ssa": case "vtt": case "lrc": case "smi": case "sub": case "sup":
                return true;
            default:
                return false;
        }
    }

    public static String subtitleLang(String fileName) {
        if (fileName == null) return "";
        String name = baseNameOf(fileName);
        int dot = name.lastIndexOf('.');
        if (dot < 0) return "";
        String tag = name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
        switch (tag) {
            case "zh": case "chi": case "zho": case "chs": case "gb": case "cn": case "sc": case "zh-cn": case "zh-hans":
                return "zh";
            case "cht": case "tc": case "big5": case "zh-tw": case "zh-hant":
                return "zh-Hant";
            case "en": case "eng": case "english":
                return "en";
            case "ja": case "jp": case "jpn":
                return "ja";
            case "ko": case "kor":
                return "ko";
            case "fr": case "fre": case "fra":
                return "fr";
            case "es": case "spa":
                return "es";
            case "pt": case "por":
                return "pt";
            case "ru": case "rus":
                return "ru";
            case "ar": case "ara":
                return "ar";
            default:
                return "";
        }
    }

    public static String normalize(String text) {
        if (text == null) return "";
        String s = text.trim().toLowerCase(java.util.Locale.ROOT);
        StringBuilder sb = new StringBuilder(s.length() * 2);
        boolean lastSpace = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean cjk = c >= 0x4E00 && c <= 0x9FFF;
            boolean sep = c == ' ' || c == '\t' || c == '\n' || c == '.' || c == '_' || c == '-' || c == '[' || c == ']'
                    || c == '(' || c == ')' || c == '【' || c == '】' || c == '（' || c == '）' || c == '《' || c == '》' || c == ',';
            if (cjk) {
                if (!lastSpace) { sb.append(' '); }
                sb.append(c).append(' ');
                lastSpace = true;
            } else if (sep) {
                if (!lastSpace) { sb.append(' '); lastSpace = true; }
            } else {
                sb.append(c);
                lastSpace = false;
            }
        }
        return sb.toString().trim();
    }

    public static String searchBlob(String... fields) {
        StringBuilder sb = new StringBuilder();
        if (fields != null) {
            for (String f : fields) {
                if (f == null || f.length() == 0) continue;
                String n = normalize(f);
                if (n.length() == 0) continue;
                if (sb.length() > 0) sb.append(' ');
                sb.append(n);
            }
        }
        return sb.toString();
    }

    public static boolean matchesAll(String searchBlob, String query) {
        if (query == null) return false;
        String q = normalize(query);
        if (q.length() == 0) return false;
        if (searchBlob == null) return false;
        String[] words = q.split(" ");
        List<String> list = new ArrayList<String>();
        for (String w : words) {
            if (w != null && w.length() > 0) list.add(w);
        }
        if (list.isEmpty()) return false;
        for (String w : list) {
            if (searchBlob.indexOf(w) < 0) return false;
        }
        return true;
    }

    public static String baseNameOf(String fileName) {
        if (fileName == null) return "";
        String name = fileName;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        return name;
    }

    public static String guessTitle(String fileName) {
        String s = baseNameOf(fileName);
        if (s.length() == 0) return "";
        s = s.replaceAll("^\\s*\\d{1,3}\\s*[\\.\\-_、\\s]\\s*", "");
        s = s.replaceAll("(?i)[\\(\\[【（]\\s*(4k|8k|2k|1080p|720p|hevc|h\\.?265|h\\.?264|hdr10\\+?|hdr|dolby ?vision|dv|bluray|web-?dl|hdtv|remux|flac|320k|无损)\\s*[\\)\\]】）]", "");
        s = s.replaceAll("\\s{2,}", " ").trim();
        return s.length() == 0 ? baseNameOf(fileName) : s;
    }

    static String extOf(String fileName) {
        if (fileName == null) return "";
        String name = fileName;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
    }
}
