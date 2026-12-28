package com.qiusuo.media.domain;

/**
 * 解码路由策略（纯 Java，无 Android 依赖）。
 * EXO = Media3 ExoPlayer（默认，硬解优先、可走 MediaSession 后台播放）；
 * VLC = VideoLAN libVLC 3.6.5 开源兜底引擎（LGPL-2.1+，随 APK 打包，见 playback/VlcEngine.kt）。
 * 依据 Media3 官方“支持的格式”文档：原生容器含 MP4/M4A/FMP4、WebM、Matroska、MP3、Ogg、WAV、MPEG-TS、
 * MPEG-PS、FLV、ADTS、FLAC、AMR；AVI、ASF/WMV/WMA、RealMedia、APE 不在列表内 → 直接路由 VLC。
 * ExoPlayer 运行时解码失败也会由 MediaDecodePolicy.fallback("EXO") 自动切到 VLC。
 */
public final class MediaDecodePolicy {
    private MediaDecodePolicy() { }

    public static final String ENGINE_EXO = "EXO";
    public static final String ENGINE_VLC = "VLC";
    /** 1.0.0 存进数据库的旧标记，读出来统一折算为 VLC。 */
    public static final String LEGACY_MPV = "MPV";

    public enum Container {
        MP4, MKV, WEBM, MPEG_TS, FLV, MPEG_PS, OGG, MP3, FLAC, WAV, AAC_ADTS, AMR,
        AVI, ASF, REAL_MEDIA, APE, UNKNOWN
    }

    public static Container containerOf(String fileName) {
        String ext = extOf(fileName);
        if (ext.length() == 0) return Container.UNKNOWN;
        switch (ext) {
            case "mp4": case "m4v": case "m4a": case "f4v": case "3gp": case "3g2": case "mov":
                return Container.MP4;
            case "mkv": case "mka":
                return Container.MKV;
            case "webm":
                return Container.WEBM;
            case "ts": case "m2ts": case "mts": case "tp":
                return Container.MPEG_TS;
            case "flv":
                return Container.FLV;
            case "mpg": case "mpeg": case "vob": case "dat":
                return Container.MPEG_PS;
            case "ogg": case "ogv": case "oga": case "opus":
                return Container.OGG;
            case "mp3":
                return Container.MP3;
            case "flac":
                return Container.FLAC;
            case "wav":
                return Container.WAV;
            case "aac":
                return Container.AAC_ADTS;
            case "amr":
                return Container.AMR;
            case "avi": case "divx": case "xvid":
                return Container.AVI;
            case "wmv": case "wma": case "asf":
                return Container.ASF;
            case "rm": case "rmvb":
                return Container.REAL_MEDIA;
            case "ape":
                return Container.APE;
            default:
                return Container.UNKNOWN;
        }
    }

    public static boolean exoContainerSupported(Container c) {
        if (c == null) return false;
        switch (c) {
            case MP4: case MKV: case WEBM: case MPEG_TS: case FLV: case MPEG_PS:
            case OGG: case MP3: case FLAC: case WAV: case AAC_ADTS: case AMR:
                return true;
            default:
                return false;
        }
    }

    public static String normalizeVideoCodec(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.length() == 0) return "";
        if (s.startsWith("v_")) s = s.substring(2);
        if (s.startsWith("avc") || s.startsWith("h264") || s.startsWith("h.264") || s.startsWith("x264") || s.startsWith("mpeg4/iso/avc")) return "H264";
        if (s.startsWith("hevc") || s.startsWith("h265") || s.startsWith("h.265") || s.startsWith("hvc1") || s.startsWith("hev1") || s.startsWith("x265") || s.startsWith("mpegh/iso/hevc")) return "HEVC";
        if (s.startsWith("vp8") || s.startsWith("vp08")) return "VP8";
        if (s.startsWith("vp9") || s.startsWith("vp09")) return "VP9";
        if (s.startsWith("av1") || s.startsWith("av01")) return "AV1";
        if (s.startsWith("mp4v") || s.startsWith("mpeg4") || s.startsWith("mpeg-4") || s.startsWith("xvid") || s.startsWith("divx") || s.startsWith("dx50") || s.startsWith("mpeg4/asp")) return "MPEG4";
        if (s.startsWith("mpeg2") || s.startsWith("mpeg-2") || s.startsWith("mpg2") || s.startsWith("mp2v")) return "MPEG2";
        if (s.startsWith("h263") || s.startsWith("s263")) return "H263";
        if (s.startsWith("wmv") || s.startsWith("vc1") || s.startsWith("vc-1") || s.startsWith("wvc1")) return "WMV";
        if (s.startsWith("rv30") || s.startsWith("rv40") || s.startsWith("realvideo")) return "REAL_VIDEO";
        if (s.startsWith("msmpeg4")) return "MSMPEG4";
        if (s.startsWith("mjpeg") || s.startsWith("m-jpeg")) return "MJPEG";
        return s.toUpperCase(java.util.Locale.ROOT);
    }

    public static boolean exoVideoCodecSupported(String normalized) {
        if (normalized == null) return false;
        switch (normalized) {
            case "H264": case "HEVC": case "VP8": case "VP9": case "AV1":
            case "MPEG4": case "MPEG2": case "H263":
                return true;
            default:
                return false;
        }
    }

    public static String normalizeAudioCodec(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.length() == 0) return "";
        if (s.startsWith("a_")) s = s.substring(2);
        if (s.startsWith("aac") || s.startsWith("mp4a") || s.startsWith("aac_latm")) return "AAC";
        if (s.startsWith("mp3") || s.startsWith("mpga") || s.startsWith("mp2") || s.startsWith("mp1")) return "MP3";
        if (s.startsWith("opus")) return "OPUS";
        if (s.startsWith("vorbis")) return "VORBIS";
        if (s.startsWith("flac")) return "FLAC";
        if (s.startsWith("alac")) return "ALAC";
        if (s.startsWith("ac-3") || s.startsWith("ac3") || s.startsWith("ac3")) return "AC3";
        if (s.startsWith("eac3") || s.startsWith("ec-3") || s.startsWith("e-ac-3")) return "EAC3";
        if (s.startsWith("dts") || s.startsWith("dca")) return "DTS";
        if (s.startsWith("pcm") || s.startsWith("lpcm") || s.startsWith("sowt") || s.startsWith("twos")) return "PCM";
        if (s.startsWith("amr")) return "AMR";
        if (s.startsWith("wma") || s.startsWith("wmav")) return "WMA";
        if (s.startsWith("ape") || s.startsWith("monkey")) return "APE";
        if (s.startsWith("dsd") || s.startsWith("dsf")) return "DSD";
        return s.toUpperCase(java.util.Locale.ROOT);
    }

    public static boolean exoAudioCodecSupported(String normalized) {
        if (normalized == null) return false;
        switch (normalized) {
            case "AAC": case "MP3": case "OPUS": case "VORBIS": case "FLAC": case "ALAC":
            case "AC3": case "EAC3": case "DTS": case "PCM": case "AMR":
                return true;
            default:
                return false;
        }
    }

    public static String normalizeSubtitle(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.length() == 0) return "";
        if (s.contains("pgs")) return "PGS";
        if (s.contains("vobsub") || s.contains("dvd_subtitle")) return "VOBSUB";
        if (s.contains("dvb")) return "DVB";
        if (s.contains("ass") || s.contains("ssa")) return "ASS";
        if (s.contains("vtt") || s.contains("webvtt")) return "VTT";
        if (s.contains("ttml")) return "TTML";
        if (s.contains("srt") || s.contains("subrip")) return "SRT";
        if (s.contains("mov_text") || s.contains("tx3g")) return "MOV_TEXT";
        return s.toUpperCase(java.util.Locale.ROOT);
    }

    public static boolean isImageSubtitle(String format) {
        return "PGS".equals(format) || "VOBSUB".equals(format) || "DVB".equals(format);
    }

    public static String route(Container container, String rawVideoCodec, String rawAudioCodec, boolean hasImageSubtitle) {
        if (container == null || container == Container.UNKNOWN) return ENGINE_EXO;
        if (!exoContainerSupported(container)) return ENGINE_VLC;
        String v = normalizeVideoCodec(rawVideoCodec);
        if (v.length() > 0 && !exoVideoCodecSupported(v)) return ENGINE_VLC;
        String a = normalizeAudioCodec(rawAudioCodec);
        if (a.length() > 0 && !exoAudioCodecSupported(a)) return ENGINE_VLC;
        if (hasImageSubtitle) return ENGINE_VLC;
        return ENGINE_EXO;
    }

    public static String fallback(String failedEngine) {
        if (ENGINE_EXO.equals(failedEngine)) return ENGINE_VLC;
        return null;
    }

    /** 把数据库里的引擎标记归一化：只认 EXO，其余（VLC / 1.0.0 的旧 MPV 标记）都按 VLC 处理。 */
    public static String engineOf(String raw) {
        if (raw == null) return ENGINE_EXO;
        String e = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (e.length() == 0) return ENGINE_EXO;
        if (ENGINE_VLC.equals(e) || LEGACY_MPV.equals(e)) return ENGINE_VLC;
        if (ENGINE_EXO.equals(e)) return ENGINE_EXO;
        return ENGINE_EXO;
    }

    /** 给界面显示用的引擎名。 */
    public static String engineLabel(String raw) {
        return ENGINE_VLC.equals(engineOf(raw)) ? "VLC 开源引擎" : "ExoPlayer";
    }

    /** 文件头魔数识别，防“改后缀”误判；无法判断返回 UNKNOWN。 */
    public static Container sniffContainer(byte[] head) {
        if (head == null || head.length < 4) return Container.UNKNOWN;
        int b0 = head[0] & 0xFF, b1 = head[1] & 0xFF, b2 = head[2] & 0xFF, b3 = head[3] & 0xFF;
        if (b0 == 'R' && b1 == 'I' && b2 == 'F' && b3 == 'F' && head.length >= 12) {
            int c0 = head[8] & 0xFF, c1 = head[9] & 0xFF, c2 = head[10] & 0xFF, c3 = head[11] & 0xFF;
            if (c0 == 'W' && c1 == 'A' && c2 == 'V' && c3 == 'E') return Container.WAV;
            if (c0 == 'A' && c1 == 'V' && c2 == 'I' && c3 == ' ') return Container.AVI;
            if (c0 == 'A' && c1 == 'C' && c2 == 'O' && c3 == 'N') return Container.AVI;
        }
        if (head.length >= 8 && b4(head, 4) == 'f' && b4(head, 5) == 't' && b4(head, 6) == 'y' && b4(head, 7) == 'p') return Container.MP4;
        if (b0 == 0x1A && b1 == 0x45 && b2 == 0xDF && b3 == 0xA3) return Container.MKV;
        if (b0 == 'F' && b1 == 'L' && b2 == 'V') return Container.FLV;
        if (b0 == 'O' && b1 == 'g' && b2 == 'g' && b3 == 'S') return Container.OGG;
        if (b0 == 'f' && b1 == 'L' && b2 == 'a' && b3 == 'C') return Container.FLAC;
        if (b0 == 0x47) return Container.MPEG_TS;
        if (b0 == 'I' && b1 == 'D' && b2 == '3') return Container.MP3;
        if (b0 == 0x30 && b1 == 0x26 && b2 == 0xB2 && b3 == 0x75) return Container.ASF;
        if (b0 == '.' && b1 == 'R' && b2 == 'M' && b3 == 'F') return Container.REAL_MEDIA;
        if (b0 == 'M' && b1 == 'A' && b2 == 'C' && b3 == ' ') return Container.APE;
        if (b0 == 0xFF && (b1 & 0xF0) == 0xF0) return Container.AAC_ADTS;
        if (b0 == '#' && b1 == '!' && b2 == 'A' && b3 == 'M') return Container.AMR;
        return Container.UNKNOWN;
    }

    private static char b4(byte[] a, int i) { return (char) (a[i] & 0xFF); }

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
