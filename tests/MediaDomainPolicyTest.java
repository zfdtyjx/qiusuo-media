package com.qiusuo.media.domain;

import java.util.Arrays;
import java.util.List;

/** 影音播放器领域规则（解码路由 / 缓存预算 / 归类检索）电脑端单测，不依赖 Android / JUnit。 */
public class MediaDomainPolicyTest {

    static int passed = 0, failed = 0;

    static void check(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    public static void main(String[] args) {
        System.out.println("== MediaDecodePolicy: 容器识别 ==");
        check("mp4 → MP4", MediaDecodePolicy.containerOf("a/b/Movie.MP4") == MediaDecodePolicy.Container.MP4);
        check("m4a → MP4", MediaDecodePolicy.containerOf("song.m4a") == MediaDecodePolicy.Container.MP4);
        check("mkv → MKV", MediaDecodePolicy.containerOf("x.mkv") == MediaDecodePolicy.Container.MKV);
        check("m2ts → MPEG_TS", MediaDecodePolicy.containerOf("x.m2ts") == MediaDecodePolicy.Container.MPEG_TS);
        check("rmvb → REAL_MEDIA", MediaDecodePolicy.containerOf("old.rmvb") == MediaDecodePolicy.Container.REAL_MEDIA);
        check("wmv → ASF", MediaDecodePolicy.containerOf("old.wmv") == MediaDecodePolicy.Container.ASF);
        check("ape → APE", MediaDecodePolicy.containerOf("x.ape") == MediaDecodePolicy.Container.APE);
        check("无扩展名 → UNKNOWN", MediaDecodePolicy.containerOf("README") == MediaDecodePolicy.Container.UNKNOWN);
        check("空名 → UNKNOWN", MediaDecodePolicy.containerOf(null) == MediaDecodePolicy.Container.UNKNOWN);

        System.out.println("== MediaDecodePolicy: 文件头魔数 ==");
        check("ftyp → MP4", MediaDecodePolicy.sniffContainer(new byte[]{0, 0, 0, 0x20, 'f', 't', 'y', 'p'}) == MediaDecodePolicy.Container.MP4);
        check("EBML → MKV", MediaDecodePolicy.sniffContainer(new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0, 0}) == MediaDecodePolicy.Container.MKV);
        check("FLV → FLV", MediaDecodePolicy.sniffContainer(new byte[]{'F', 'L', 'V', 1}) == MediaDecodePolicy.Container.FLV);
        check("RIFF/WAVE → WAV", MediaDecodePolicy.sniffContainer(new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'A', 'V', 'E'}) == MediaDecodePolicy.Container.WAV);
        check("RIFF/AVI → AVI", MediaDecodePolicy.sniffContainer(new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'A', 'V', 'I', ' '}) == MediaDecodePolicy.Container.AVI);
        check("ASF → ASF", MediaDecodePolicy.sniffContainer(new byte[]{0x30, 0x26, (byte) 0xB2, 0x75}) == MediaDecodePolicy.Container.ASF);
        check(".RMF → REAL_MEDIA", MediaDecodePolicy.sniffContainer(new byte[]{'.', 'R', 'M', 'F'}) == MediaDecodePolicy.Container.REAL_MEDIA);
        check("fLaC → FLAC", MediaDecodePolicy.sniffContainer(new byte[]{'f', 'L', 'a', 'C'}) == MediaDecodePolicy.Container.FLAC);
        check("OggS → OGG", MediaDecodePolicy.sniffContainer(new byte[]{'O', 'g', 'g', 'S'}) == MediaDecodePolicy.Container.OGG);
        check("ID3 → MP3", MediaDecodePolicy.sniffContainer(new byte[]{'I', 'D', '3', 3}) == MediaDecodePolicy.Container.MP3);
        check("PNG → UNKNOWN", MediaDecodePolicy.sniffContainer(new byte[]{(byte) 0x89, 'P', 'N', 'G'}) == MediaDecodePolicy.Container.UNKNOWN);
        check("字节不足 → UNKNOWN", MediaDecodePolicy.sniffContainer(new byte[]{1, 2}) == MediaDecodePolicy.Container.UNKNOWN);

        System.out.println("== MediaDecodePolicy: 编码归一 ==");
        check("avc1.64001f → H264", "H264".equals(MediaDecodePolicy.normalizeVideoCodec("avc1.64001f")));
        check("V_MPEG4/ISO/AVC → H264", "H264".equals(MediaDecodePolicy.normalizeVideoCodec("V_MPEG4/ISO/AVC")));
        check("hev1.1.6 → HEVC", "HEVC".equals(MediaDecodePolicy.normalizeVideoCodec("hev1.1.6")));
        check("V_MPEGH/ISO/HEVC → HEVC", "HEVC".equals(MediaDecodePolicy.normalizeVideoCodec("V_MPEGH/ISO/HEVC")));
        check("vp09 → VP9", "VP9".equals(MediaDecodePolicy.normalizeVideoCodec("vp09.00.40.08")));
        check("av01 → AV1", "AV1".equals(MediaDecodePolicy.normalizeVideoCodec("av01.0.08M")));
        check("mp4v → MPEG4", "MPEG4".equals(MediaDecodePolicy.normalizeVideoCodec("mp4v.20.9")));
        check("WMV3 → WMV", "WMV".equals(MediaDecodePolicy.normalizeVideoCodec("WMV3")));
        check("RV40 → REAL_VIDEO", "REAL_VIDEO".equals(MediaDecodePolicy.normalizeVideoCodec("RV40")));
        check("mp4a.40.2 → AAC", "AAC".equals(MediaDecodePolicy.normalizeAudioCodec("mp4a.40.2")));
        check("ac-3 → AC3", "AC3".equals(MediaDecodePolicy.normalizeAudioCodec("ac-3")));
        check("ec-3 → EAC3", "EAC3".equals(MediaDecodePolicy.normalizeAudioCodec("ec-3")));
        check("dca → DTS", "DTS".equals(MediaDecodePolicy.normalizeAudioCodec("dca")));
        check("A_OPUS → OPUS", "OPUS".equals(MediaDecodePolicy.normalizeAudioCodec("A_OPUS")));
        check("A_VORBIS → VORBIS", "VORBIS".equals(MediaDecodePolicy.normalizeAudioCodec("A_VORBIS")));
        check("wmapro → WMA", "WMA".equals(MediaDecodePolicy.normalizeAudioCodec("wmapro")));
        check("subrip → SRT", "SRT".equals(MediaDecodePolicy.normalizeSubtitle("subrip")));
        check("hdmv_pgs_subtitle → PGS 且是图形字幕", "PGS".equals(MediaDecodePolicy.normalizeSubtitle("hdmv_pgs_subtitle")) && MediaDecodePolicy.isImageSubtitle("PGS"));
        check("ass 不是图形字幕", !MediaDecodePolicy.isImageSubtitle(MediaDecodePolicy.normalizeSubtitle("ssa")));

        System.out.println("== MediaDecodePolicy: 双引擎路由 ==");
        check("MP4 + H264 + AAC → EXO", "EXO".equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.MP4, "avc1", "mp4a", false)));
        check("MKV + HEVC + DTS → EXO", "EXO".equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.MKV, "hev1", "dca", false)));
        check("TS + H264 + AC3 → EXO", "EXO".equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.MPEG_TS, "h264", "ac-3", false)));
        check("FLV + H264 + AAC → EXO", "EXO".equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.FLV, "h264", "aac", false)));
        check("AVI → VLC（容器不在 ExoPlayer 列表）", MediaDecodePolicy.ENGINE_VLC.equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.AVI, "mpeg4", "mp3", false)));
        check("WMV/ASF → VLC", MediaDecodePolicy.ENGINE_VLC.equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.ASF, "wmv3", "wma", false)));
        check("RMVB → VLC", MediaDecodePolicy.ENGINE_VLC.equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.REAL_MEDIA, "rv40", "aac", false)));
        check("APE → VLC", MediaDecodePolicy.ENGINE_VLC.equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.APE, "", "ape", false)));
        check("MP4 内 WMV 视频轨 → VLC", MediaDecodePolicy.ENGINE_VLC.equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.MP4, "wmv3", "aac", false)));
        check("MKV 内 RV40 → VLC", MediaDecodePolicy.ENGINE_VLC.equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.MKV, "RV40", "aac", false)));
        check("MP4 内 WMA 音轨 → VLC", MediaDecodePolicy.ENGINE_VLC.equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.MP4, "h264", "wma", false)));
        check("只有 PGS 图形字幕 → VLC", MediaDecodePolicy.ENGINE_VLC.equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.MKV, "hevc", "aac", true)));
        check("未知容器先试 EXO", "EXO".equals(MediaDecodePolicy.route(MediaDecodePolicy.Container.UNKNOWN, "", "", false)));
        check("EXO 失败回退 VLC", MediaDecodePolicy.ENGINE_VLC.equals(MediaDecodePolicy.fallback("EXO")));
        check("VLC 失败无更多引擎", MediaDecodePolicy.fallback(MediaDecodePolicy.ENGINE_VLC) == null);

        System.out.println("== MediaDecodePolicy: 引擎标记归一化（兼容 1.0.0 旧数据） ==");
        check("EXO → EXO", "EXO".equals(MediaDecodePolicy.engineOf("EXO")));
        check("VLC → VLC", "VLC".equals(MediaDecodePolicy.engineOf("VLC")));
        check("旧 MPV 标记 → VLC", "VLC".equals(MediaDecodePolicy.engineOf("MPV")));
        check("小写 vlc → VLC", "VLC".equals(MediaDecodePolicy.engineOf("vlc")));
        check("空 → EXO", "EXO".equals(MediaDecodePolicy.engineOf(null)) && "EXO".equals(MediaDecodePolicy.engineOf("")));
        check("未知标记 → EXO", "EXO".equals(MediaDecodePolicy.engineOf("FOO")));
        check("engineLabel: VLC", "VLC 开源引擎".equals(MediaDecodePolicy.engineLabel("MPV")));
        check("engineLabel: EXO", "ExoPlayer".equals(MediaDecodePolicy.engineLabel("EXO")));

        System.out.println("== WebOverlayPolicy: 热更新准入（框架第 11 条） ==");
        String okUrl = "https://raw.githubusercontent.com/zfdtyjx/qiusuo-media-releases/main/web.json";
        String okJson = "{\"version\":2,\"playDefaults\":{\"introSkipSeconds\":15}}";
        check("https 放行", WebOverlayPolicy.isHttps(okUrl));
        check("http 拒收", !WebOverlayPolicy.isHttps("http://raw.githubusercontent.com/x/web.json"));
        check("file:// 拒收", !WebOverlayPolicy.isHttps("file:///data/web.json"));
        check("空地址拒收", !WebOverlayPolicy.isHttps(null));
        check("正常 JSON 通过", WebOverlayPolicy.isAcceptable(okUrl, okJson));
        check("含 .. 路径穿越拒收", !WebOverlayPolicy.isAcceptable(okUrl, "{\"version\":2,\"notes\":\"../../etc\"}"));
        check("含 file:// 拒收", !WebOverlayPolicy.isAcceptable(okUrl, "{\"version\":2,\"src\":\"file:///x\"}"));
        check("含 javascript: 拒收", !WebOverlayPolicy.isAcceptable(okUrl, "{\"version\":2,\"x\":\"javascript:alert(1)\"}"));
        check("空内容拒收", !WebOverlayPolicy.isAcceptable(okUrl, "   "));
        StringBuilder big = new StringBuilder();
        while (big.length() <= WebOverlayPolicy.MAX_BYTES) big.append('a');
        check("超过 64KB 拒收", !WebOverlayPolicy.isAcceptable(okUrl, big.toString()));
        check("白名单键 version 允许", WebOverlayPolicy.isAllowedKey("version"));
        check("白名单键 mediaSources 允许", WebOverlayPolicy.isAllowedKey("mediaSources"));
        check("白名单键 playDefaults 允许", WebOverlayPolicy.isAllowedKey("playDefaults"));
        check("未知键 nativeLib 拒收", !WebOverlayPolicy.isAllowedKey("nativeLib"));
        check("未知键 dex 拒收", !WebOverlayPolicy.isAllowedKey("dex"));

        System.out.println("== CacheBudgetPolicy: 额度与收纳 ==");
        long GB = 1024L * 1024 * 1024;
        check("额度取配置上限 8GB", CacheBudgetPolicy.effectiveMax(8 * GB, 100 * GB, 1 * GB, 1 * GB) == 8 * GB);
        check("磁盘紧张时额度被压缩为 1GB", CacheBudgetPolicy.effectiveMax(8 * GB, 2 * GB, 0, 1 * GB) == 1 * GB);
        check("磁盘无空间时额度为 0", CacheBudgetPolicy.effectiveMax(8 * GB, GB / 2, GB / 2, GB) == 0);
        check("配置为 0 时额度为 0", CacheBudgetPolicy.effectiveMax(0, 100 * GB, 0, GB) == 0);
        check("正常收纳放行", CacheBudgetPolicy.canAdmit(500L * 1024 * 1024, 8 * GB, 50 * GB, 1 * GB, GB));
        check("0 字节拒绝", !CacheBudgetPolicy.canAdmit(0, 8 * GB, 50 * GB, 1 * GB, GB));
        check("小于 64KB 拒绝", !CacheBudgetPolicy.canAdmit(1024, 8 * GB, 50 * GB, 1 * GB, GB));
        check("超出总额度拒绝", !CacheBudgetPolicy.canAdmit(8 * GB, 8 * GB, 50 * GB, 1 * GB, GB));
        check("磁盘剩余扣除保留后不够拒绝", !CacheBudgetPolicy.canAdmit(2 * GB, 8 * GB, 2 * GB + GB / 2, 0, GB));
        check("恰好等于额度可收纳", CacheBudgetPolicy.canAdmit(7 * GB, 8 * GB, 50 * GB, 1 * GB, GB));

        System.out.println("== CacheBudgetPolicy: 淘汰计划 ==");
        List<CacheBudgetPolicy.Entry> entries = Arrays.asList(
                new CacheBudgetPolicy.Entry("a", 10, 1, false, false),
                new CacheBudgetPolicy.Entry("b", 20, 2, true, false),
                new CacheBudgetPolicy.Entry("c", 30, 3, false, true),
                new CacheBudgetPolicy.Entry("d", 40, 4, false, false));
        List<String> plan = CacheBudgetPolicy.planEviction(entries, 35, 100, 100);
        check("按最久未用先淘汰且跳过固定/播放中", plan != null && plan.size() == 2 && "a".equals(plan.get(0)) && "d".equals(plan.get(1)));
        check("额度够时不需要淘汰（空清单）", CacheBudgetPolicy.planEviction(entries, 20, 100, 10) != null && CacheBudgetPolicy.planEviction(entries, 20, 100, 10).isEmpty());
        check("只剩固定和播放中时腾不出返回 null", CacheBudgetPolicy.planEviction(Arrays.asList(
                new CacheBudgetPolicy.Entry("b", 20, 2, true, false),
                new CacheBudgetPolicy.Entry("c", 30, 3, false, true)), 10, 100, 100) == null);
        check("需腾空间超过全部可淘汰时返回 null", CacheBudgetPolicy.planEviction(entries, 80, 100, 100) == null);
        check("非法大小返回 null", CacheBudgetPolicy.planEviction(entries, 0, 100, 100) == null);

        System.out.println("== CacheBudgetPolicy: 完成校验 ==");
        String sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        check("大小与 SHA-256 一致通过", CacheBudgetPolicy.verifyCompleted(1000, sha, 1000, sha));
        check("SHA-256 大写也通过", CacheBudgetPolicy.verifyCompleted(1000, sha, 1000, sha.toUpperCase()));
        check("大小不一致拒绝", !CacheBudgetPolicy.verifyCompleted(1000, sha, 999, sha));
        check("SHA-256 不一致拒绝", !CacheBudgetPolicy.verifyCompleted(1000, sha, 1000, sha.replace('0', '1')));
        check("缺预期 SHA-256 拒绝", !CacheBudgetPolicy.verifyCompleted(1000, null, 1000, sha));
        check("缺实际 SHA-256 拒绝", !CacheBudgetPolicy.verifyCompleted(1000, sha, 1000, ""));
        check("非 64 位哈希拒绝", !CacheBudgetPolicy.verifyCompleted(1000, "abc", 1000, "abc"));
        check("合法 SHA-256 判定", CacheBudgetPolicy.isValidSha256(sha) && !CacheBudgetPolicy.isValidSha256("xyz"));

        System.out.println("== MediaClassifyPolicy: 归类 ==");
        check("有视频轨 → 视频", MediaClassifyPolicy.kindOf(true, true) == MediaClassifyPolicy.KIND_VIDEO);
        check("仅音频轨 → 音乐", MediaClassifyPolicy.kindOf(false, true) == MediaClassifyPolicy.KIND_AUDIO);
        check("无轨道 → 未知", MediaClassifyPolicy.kindOf(false, false) == MediaClassifyPolicy.KIND_UNKNOWN);
        long MIN = 60L * 1000;
        check("视频 4 分钟 → 短视频", "短视频(<5分钟)".equals(MediaClassifyPolicy.durationBucket(4 * MIN, MediaClassifyPolicy.KIND_VIDEO)));
        check("视频 10 分钟 → 短片", "短片(5-30分钟)".equals(MediaClassifyPolicy.durationBucket(10 * MIN, MediaClassifyPolicy.KIND_VIDEO)));
        check("视频 60 分钟 → 中长片", "中长片(30-90分钟)".equals(MediaClassifyPolicy.durationBucket(60 * MIN, MediaClassifyPolicy.KIND_VIDEO)));
        check("视频 90 分钟整 → 中长片", "中长片(30-90分钟)".equals(MediaClassifyPolicy.durationBucket(90 * MIN, MediaClassifyPolicy.KIND_VIDEO)));
        check("视频 120 分钟 → 长片", "长片(>90分钟)".equals(MediaClassifyPolicy.durationBucket(120 * MIN, MediaClassifyPolicy.KIND_VIDEO)));
        check("时长 0 → 时长未知", "时长未知".equals(MediaClassifyPolicy.durationBucket(0, MediaClassifyPolicy.KIND_VIDEO)));
        check("音频 20 秒 → 短音效", "短音效(<30秒)".equals(MediaClassifyPolicy.durationBucket(20 * 1000, MediaClassifyPolicy.KIND_AUDIO)));
        check("音频 3 分钟 → 短曲", "短曲(30秒-4分钟)".equals(MediaClassifyPolicy.durationBucket(3 * MIN, MediaClassifyPolicy.KIND_AUDIO)));
        check("音频 6 分钟 → 常规歌曲", "常规歌曲(4-8分钟)".equals(MediaClassifyPolicy.durationBucket(6 * MIN, MediaClassifyPolicy.KIND_AUDIO)));
        check("音频 10 分钟 → 长曲", "长曲(>8分钟)".equals(MediaClassifyPolicy.durationBucket(10 * MIN, MediaClassifyPolicy.KIND_AUDIO)));

        System.out.println("== MediaClassifyPolicy: 画质/格式/字幕 ==");
        check("3840x2160 → 4K", "4K".equals(MediaClassifyPolicy.qualityTag(3840, 2160)));
        check("1920x1080 → 1080P", "1080P".equals(MediaClassifyPolicy.qualityTag(1920, 1080)));
        check("竖屏 1080x1920 → 1080P", "1080P".equals(MediaClassifyPolicy.qualityTag(1080, 1920)));
        check("1280x720 → 720P", "720P".equals(MediaClassifyPolicy.qualityTag(1280, 720)));
        check("7680x4320 → 8K", "8K".equals(MediaClassifyPolicy.qualityTag(7680, 4320)));
        check("640x480 → 480P", "480P".equals(MediaClassifyPolicy.qualityTag(640, 480)));
        check("320x240 → 低清", "低清".equals(MediaClassifyPolicy.qualityTag(320, 240)));
        check("宽高 0 → 空标签", "".equals(MediaClassifyPolicy.qualityTag(0, 0)));
        check("FLAC 无损", MediaClassifyPolicy.isLossless("FLAC") && !MediaClassifyPolicy.isLossy("flac"));
        check("MP3 有损", MediaClassifyPolicy.isLossy("mp3") && !MediaClassifyPolicy.isLossless("mp3"));
        check("APE 无损", MediaClassifyPolicy.isLossless("ape"));
        check("字幕扩展名判定", MediaClassifyPolicy.isSubtitleFile("a.zh.srt") && MediaClassifyPolicy.isSubtitleFile("a.ass") && !MediaClassifyPolicy.isSubtitleFile("a.mp4"));
        check("lang: xxx.zh.srt → zh", "zh".equals(MediaClassifyPolicy.subtitleLang("movie.zh.srt")));
        check("lang: xxx.chs.ass → zh", "zh".equals(MediaClassifyPolicy.subtitleLang("movie.chs.ass")));
        check("lang: xxx.cht.srt → zh-Hant", "zh-Hant".equals(MediaClassifyPolicy.subtitleLang("movie.cht.srt")));
        check("lang: xxx.en.vtt → en", "en".equals(MediaClassifyPolicy.subtitleLang("movie.en.vtt")));
        check("lang: 无语言后缀 → 空", "".equals(MediaClassifyPolicy.subtitleLang("movie.srt")));

        System.out.println("== MediaClassifyPolicy: 检索归一化 ==");
        String n1 = MediaClassifyPolicy.normalize("Big_Buck-Bunny[1080P].mp4");
        check("英文/符号归一含词元", n1.contains("big buck bunny") && n1.contains("1080p"));
        check("中文逐字切分", "周 杰 伦 晴 天".equals(MediaClassifyPolicy.normalize("周杰伦-晴天")));
        String blobMusic = MediaClassifyPolicy.searchBlob("周杰伦", "晴天", "Jay", "01.晴天.flac");
        check("搜 周杰伦 晴天 命中", MediaClassifyPolicy.matchesAll(blobMusic, "周杰伦 晴天"));
        check("搜 晴天 单词命中", MediaClassifyPolicy.matchesAll(blobMusic, "晴天"));
        check("搜 杰伦 部分命中", MediaClassifyPolicy.matchesAll(blobMusic, "杰伦"));
        check("搜 林俊杰 不命中", !MediaClassifyPolicy.matchesAll(blobMusic, "林俊杰"));
        check("英文大小写无关", MediaClassifyPolicy.matchesAll(blobMusic, "JAY"));
        check("空查询不命中", !MediaClassifyPolicy.matchesAll(blobMusic, "  "));
        String blobVideo = MediaClassifyPolicy.searchBlob("Big Buck Bunny (2008) 1080p", "Blender Foundation", "动画 短片");
        check("视频多词检索命中", MediaClassifyPolicy.matchesAll(blobVideo, "bunny 1080"));
        check("视频中文标签命中", MediaClassifyPolicy.matchesAll(blobVideo, "动画"));
        check("命中标题自动猜测：01. 晴天 [FLAC].flac", "晴天".equals(MediaClassifyPolicy.guessTitle("01. 晴天 [FLAC].flac")));
        check("标题猜测去 (HDR)：Big Buck Bunny (HDR).mp4", "Big Buck Bunny".equals(MediaClassifyPolicy.guessTitle("[1080P] Big Buck Bunny (HDR).mp4")));
        check("标题猜测保留年份：2008 Big Buck Bunny.mp4", "2008 Big Buck Bunny".equals(MediaClassifyPolicy.guessTitle("2008 Big Buck Bunny.mp4")));
        check("basename 去目录与扩展名", "晴天".equals(MediaClassifyPolicy.baseNameOf("/storage/music/晴天.mp3")));

        System.out.println("== ScreenOrientationPolicy: 视频横屏播放 ==");
        check("竖屏时点按钮 → 锁横屏", ScreenOrientationPolicy.toggle(false) == ScreenOrientationPolicy.MODE_LANDSCAPE);
        check("横屏时点按钮 → 锁竖屏", ScreenOrientationPolicy.toggle(true) == ScreenOrientationPolicy.MODE_PORTRAIT);
        check("退出播放页 → 恢复跟随系统", ScreenOrientationPolicy.onExit() == ScreenOrientationPolicy.MODE_FOLLOW_SYSTEM);
        check("只有横屏模式用沉浸式全屏", ScreenOrientationPolicy.shouldUseImmersive(ScreenOrientationPolicy.MODE_LANDSCAPE)
                && !ScreenOrientationPolicy.shouldUseImmersive(ScreenOrientationPolicy.MODE_PORTRAIT)
                && !ScreenOrientationPolicy.shouldUseImmersive(ScreenOrientationPolicy.MODE_FOLLOW_SYSTEM));
        check("非横屏时按钮文案=横屏", "横屏".equals(ScreenOrientationPolicy.buttonLabel(false)));
        check("横屏时按钮文案=竖屏", "竖屏".equals(ScreenOrientationPolicy.buttonLabel(true)));
        check("横屏控制栏紧凑、竖屏不紧凑", ScreenOrientationPolicy.compactControls(true) && !ScreenOrientationPolicy.compactControls(false));
        check("锁横屏 → SENSOR_LANDSCAPE(6)", ScreenOrientationPolicy.toAndroidRequestedOrientation(ScreenOrientationPolicy.MODE_LANDSCAPE) == 6);
        check("锁竖屏 → SENSOR_PORTRAIT(7)", ScreenOrientationPolicy.toAndroidRequestedOrientation(ScreenOrientationPolicy.MODE_PORTRAIT) == 7);
        check("跟随系统/未知模式 → UNSPECIFIED(-1)", ScreenOrientationPolicy.toAndroidRequestedOrientation(ScreenOrientationPolicy.MODE_FOLLOW_SYSTEM) == -1
                && ScreenOrientationPolicy.toAndroidRequestedOrientation(99) == -1);

        System.out.println("== AudioEffectPolicy: 音效预设 ==");
        check("5 个预设，第一个是标准", AudioEffectPolicy.PRESET_IDS.length == 5 && "standard".equals(AudioEffectPolicy.PRESET_IDS[0]));
        check("空/未知 id 归一化为标准", "standard".equals(AudioEffectPolicy.normalizeId(null)) && "standard".equals(AudioEffectPolicy.normalizeId("xxx")) && "zunxiang".equals(AudioEffectPolicy.normalizeId("zunxiang")));
        check("isKnown 判定", AudioEffectPolicy.isKnown("immersive") && !AudioEffectPolicy.isKnown("surround") && !AudioEffectPolicy.isKnown(null));
        check("中文名：臻享 / 全景环绕 / 标准", "臻享".equals(AudioEffectPolicy.label("zunxiang")) && "全景环绕".equals(AudioEffectPolicy.label("immersive")) && "标准".equals(AudioEffectPolicy.label("abc")));
        check("next 循环切换：标准→人声→…→全景→标准", "vocal".equals(AudioEffectPolicy.next("standard")) && "zunxiang".equals(AudioEffectPolicy.next("vocal")) && "standard".equals(AudioEffectPolicy.next("immersive")));
        check("标准不启用音效，其余启用", !AudioEffectPolicy.isEnabled("standard") && !AudioEffectPolicy.isEnabled(null) && AudioEffectPolicy.isEnabled("zunxiang"));
        check("标准三段增益全 0", Arrays.equals(new int[]{0, 0, 0}, AudioEffectPolicy.bandGainsMb("standard")) && Arrays.equals(new int[]{0, 0, 0}, AudioEffectPolicy.bandGainsMb("unknown")));
        check("臻享：低中高都提，中频比低音弱", Arrays.equals(new int[]{350, 300, 350}, AudioEffectPolicy.bandGainsMb("zunxiang")));
        check("全景：高频 450、低频 250、中频 100", Arrays.equals(new int[]{250, 100, 450}, AudioEffectPolicy.bandGainsMb("immersive")));
        check("动感低音：低频 650 最高", AudioEffectPolicy.bandGainsMb("bass")[0] == 650 && AudioEffectPolicy.bandGainsMb("bass")[1] == 0);
        check("低频增强强度：动感低音 700 > 臻享 450 > 全景 350 > 人声 0", AudioEffectPolicy.bassBoostStrength("bass") == 700 && AudioEffectPolicy.bassBoostStrength("zunxiang") == 450 && AudioEffectPolicy.bassBoostStrength("immersive") == 350 && AudioEffectPolicy.bassBoostStrength("vocal") == 0);
        check("虚拟环绕强度：全景 850 最高，动感低音/标准为 0", AudioEffectPolicy.virtualizerStrength("immersive") == 850 && AudioEffectPolicy.virtualizerStrength("zunxiang") == 350 && AudioEffectPolicy.virtualizerStrength("bass") == 0 && AudioEffectPolicy.virtualizerStrength("standard") == 0);
        check("频段映射：≤250 低音、250~2500 中频、≥2500 高音", AudioEffectPolicy.gainMbForFrequencyHz(1, 2, 3, 60) == 1 && AudioEffectPolicy.gainMbForFrequencyHz(1, 2, 3, 250) == 1 && AudioEffectPolicy.gainMbForFrequencyHz(1, 2, 3, 1000) == 2 && AudioEffectPolicy.gainMbForFrequencyHz(1, 2, 3, 2500) == 3 && AudioEffectPolicy.gainMbForFrequencyHz("immersive", 8000) == 450);
        check("每个预设都有说明文案且互不相同", AudioEffectPolicy.summary("standard").length() > 0 && !AudioEffectPolicy.summary("zunxiang").equals(AudioEffectPolicy.summary("immersive")) && !AudioEffectPolicy.summary("vocal").equals(AudioEffectPolicy.summary("bass")));

        System.out.println("== WebOverlayPolicy: 轻量更新逐文件校验与版本判定 ==");
        String body = "{\"version\":3,\"versionName\":\"1.6.1\",\"size\":1}";
        String bodySha = WebOverlayPolicy.sha256Hex(body);
        String sidecarOk = "{\"sha256\":\"" + bodySha + "\",\"size\":" + WebOverlayPolicy.byteLength(body) + "}";
        check("sha256Hex 为 64 位小写 hex", WebOverlayPolicy.isValidSha256Hex(bodySha));
        check("侧车大小与 SHA-256 都匹配才通过", WebOverlayPolicy.verifySidecar(body, sidecarOk));
        check("正文被篡改 1 字节 → 校验失败", !WebOverlayPolicy.verifySidecar(body + " ", sidecarOk));
        check("侧车大小不对 → 校验失败", !WebOverlayPolicy.verifySidecar(body, sidecarOk.replace("\"size\":" + WebOverlayPolicy.byteLength(body), "\"size\":1")));
        check("侧车缺失/大写 hex/非 64 位 → 校验失败", !WebOverlayPolicy.verifySidecar(body, null) && !WebOverlayPolicy.verifySidecar(body, "{\"sha256\":\"" + bodySha.toUpperCase() + "\",\"size\":" + WebOverlayPolicy.byteLength(body) + "}") && !WebOverlayPolicy.verifySidecar(body, "{\"sha256\":\"abc\",\"size\":1}"));
        check("资源 API 只允许 https 的 archive.org 域", WebOverlayPolicy.isAllowedArchiveUrl("https://archive.org/metadata/") && WebOverlayPolicy.isAllowedArchiveUrl("https://ia800.archive.org/x") && !WebOverlayPolicy.isAllowedArchiveUrl("http://archive.org/x") && !WebOverlayPolicy.isAllowedArchiveUrl("https://evil-archive.org/x") && !WebOverlayPolicy.isAllowedArchiveUrl("https://archive.org.evil.com/x"));
        check("canUseWebUpdate：基线一致+版本够+minApp 满足 才放行轻量", UpdatePolicy.canUseWebUpdate("1.6.1", "1.6.0", "1.6.0", "1.6.0", "1.6.0", "1.6.0", 3));
        check("canUseWebUpdate：基线不一致（APK 升级后旧覆盖层作废）→ 拒", !UpdatePolicy.canUseWebUpdate("1.6.1", "1.6.0", "1.6.0", "1.7.0", "1.7.0", "1.7.0", 3));
        check("canUseWebUpdate：清单版本低于最新包 / minApp 高于本机 / 已是最新 / 无文件 都拒", !UpdatePolicy.canUseWebUpdate("1.5.9", "1.6.0", "1.6.0", "1.6.0", "1.6.0", "1.6.0", 3) && !UpdatePolicy.canUseWebUpdate("1.6.1", "1.6.0", "1.7.0", "1.6.0", "1.6.0", "1.6.0", 3) && !UpdatePolicy.canUseWebUpdate("1.6.1", "1.6.0", "1.6.0", "1.6.1", "1.6.0", "1.6.0", 3) && !UpdatePolicy.canUseWebUpdate("1.6.1", "1.6.0", "1.6.0", "1.6.0", "1.6.0", "1.6.0", 0));

        System.out.println("== CacheDownloadPolicy: 在线下载规则 ==");
        check("音乐允许下载、视频禁止下载", CacheDownloadPolicy.canDownload(false) && !CacheDownloadPolicy.canDownload(true));
        check("视频拒绝原因含“不提供下载”，音乐为空", CacheDownloadPolicy.denyReason(true).contains("不提供下载") && CacheDownloadPolicy.denyReason(false).isEmpty());
        check("音乐+非空地址才可下载；视频给了地址也不行", CacheDownloadPolicy.canDownload("https://archive.org/download/x/a.mp3", false) && !CacheDownloadPolicy.canDownload("", false) && !CacheDownloadPolicy.canDownload("https://archive.org/download/x/a.mp4", true));
        check("缓存目录拼接 filesDir/cache_media", "/data/user/0/com.qiusuo.media/files/cache_media".equals(CacheDownloadPolicy.cacheDir("/data/user/0/com.qiusuo.media/files")));
        check("缓存目录去尾斜杠、空入参回退目录名", "/x/cache_media".equals(CacheDownloadPolicy.cacheDir("/x/")) && "cache_media".equals(CacheDownloadPolicy.cacheDir("")));

        System.out.println("== MediaDeletePolicy: 删除规则 ==");
        String cdir = CacheDownloadPolicy.cacheDir("/data/user/0/com.qiusuo.media/files");
        check("content:// → 系统确认删除", MediaDeletePolicy.modeOf(1, "content://media/external/audio/media/1") == MediaDeletePolicy.MODE_SYSTEM_REQUEST);
        check("缓存/绝对路径 → 文件删除", MediaDeletePolicy.modeOf(2, cdir + "/a.mp3") == MediaDeletePolicy.MODE_FILE && MediaDeletePolicy.modeOf(1, "/storage/emulated/0/Music/a.mp3") == MediaDeletePolicy.MODE_FILE);
        check("在线地址/空路径 → 只删记录", MediaDeletePolicy.modeOf(3, "https://archive.org/download/x/a.mp3") == MediaDeletePolicy.MODE_RECORD_ONLY && MediaDeletePolicy.modeOf(3, null) == MediaDeletePolicy.MODE_RECORD_ONLY);
        check("音乐（本地/缓存/在线）都可删", MediaDeletePolicy.canDelete(1, 1) && MediaDeletePolicy.canDelete(1, 2) && MediaDeletePolicy.canDelete(1, 3));
        check("视频也照样能删：本地视频、离线缓存、在线记录都有删除入口", MediaDeletePolicy.canDelete(2, 2) && MediaDeletePolicy.canDelete(2, 3) && MediaDeletePolicy.canDelete(2, 1));
        check("缓存目录下一层文件允许删", MediaDeletePolicy.isSafeCacheFile(cdir, cdir + "/晴天.mp3"));
        check("目录外/带../子目录/目录本身/空 都拒绝", !MediaDeletePolicy.isSafeCacheFile(cdir, "/sdcard/晴天.mp3") && !MediaDeletePolicy.isSafeCacheFile(cdir, cdir + "/../x.mp3") && !MediaDeletePolicy.isSafeCacheFile(cdir, cdir + "/sub/a.mp3") && !MediaDeletePolicy.isSafeCacheFile(cdir, cdir) && !MediaDeletePolicy.isSafeCacheFile(cdir, ""));
        check("确认提示：本地/缓存/在线分别说明后果", MediaDeletePolicy.confirmHint(1).contains("手机存储") && MediaDeletePolicy.confirmHint(2).contains("缓存文件") && MediaDeletePolicy.confirmHint(3).contains("不会删除任何文件"));
        check("删视频的确认提示写「视频文件」，不串成音乐",
                MediaDeletePolicy.confirmHint(1, 2).contains("视频文件")
                        && !MediaDeletePolicy.confirmHint(1, 2).contains("音乐")
                        && MediaDeletePolicy.confirmHint(1, 1).contains("音乐文件"));
        check("不分种类都能删（音乐/视频、本地/缓存/在线全放开）",
                MediaDeletePolicy.canDelete(1, 1) && MediaDeletePolicy.canDelete(1, 2) && MediaDeletePolicy.canDelete(1, 3)
                        && MediaDeletePolicy.canDelete(2, 1) && MediaDeletePolicy.canDelete(2, 2) && MediaDeletePolicy.canDelete(2, 3));

        System.out.println("== OnlineRecordPolicy: 在线记录规则 ==");
        check("http/https 才算在线路径，本地路径/空不算", OnlineRecordPolicy.isOnlinePath("https://archive.org/download/x/a.mp4") && OnlineRecordPolicy.isOnlinePath("http://e.com/a.mp3") && !OnlineRecordPolicy.isOnlinePath("/storage/emulated/0/a.mp4") && !OnlineRecordPolicy.isOnlinePath("content://media/external/video/1") && !OnlineRecordPolicy.isOnlinePath(null));
        check("从 archive.org 直链取 identifier（含 URL 编码文件名也行）", "abc_123".equals(OnlineRecordPolicy.archiveIdentifier("https://archive.org/download/abc_123/%E5%86%85%E9%99%A2%20a.mp4")));
        check("取不到 identifier：无文件名/非 download 结构/含../空 都返回 null", OnlineRecordPolicy.archiveIdentifier("https://archive.org/download/abc_123") == null && OnlineRecordPolicy.archiveIdentifier("https://archive.org/details/abc_123") == null && OnlineRecordPolicy.archiveIdentifier("https://archive.org/download/../etc/passwd") == null && OnlineRecordPolicy.archiveIdentifier(null) == null);
        check("本地库只放本地文件(1)与离线缓存(2)，在线记录(3)不混进本地库", OnlineRecordPolicy.belongsToLocalLibrary(1) && OnlineRecordPolicy.belongsToLocalLibrary(2) && !OnlineRecordPolicy.belongsToLocalLibrary(3));
        check("缓存/在线记录显示存放地址/链接，本地文件不显示；文案区分", OnlineRecordPolicy.showStoredLink(2) && OnlineRecordPolicy.showStoredLink(3) && !OnlineRecordPolicy.showStoredLink(1) && "存放地址：".equals(OnlineRecordPolicy.linkLabel(2)) && "链接：".equals(OnlineRecordPolicy.linkLabel(3)));

        System.out.println("== ResumePolicy: 续播规则 ==");
        check("在线流不续播", ResumePolicy.resumePosition(3, 60_000L, 300_000L) == 0L);
        check("不足 15 秒不续播", ResumePolicy.resumePosition(1, 14_999L, 300_000L) == 0L);
        check("本地/缓存 15 秒以上从上次位置续播", ResumePolicy.resumePosition(1, 60_000L, 300_000L) == 60_000L && ResumePolicy.resumePosition(2, 60_000L, 0L) == 60_000L);
        check("离结尾不足 10 秒从头播", ResumePolicy.resumePosition(1, 295_000L, 300_000L) == 0L && ResumePolicy.resumePosition(1, 290_000L, 300_000L) == 290_000L);
        check("进度保存：结尾 500ms 内归 0，负数归 0，中间原样", ResumePolicy.positionToSave(299_600L, 300_000L) == 0L && ResumePolicy.positionToSave(-5L, 300_000L) == 0L && ResumePolicy.positionToSave(120_000L, 300_000L) == 120_000L);
        check("进度千分比：60s/300s=200，不足 15s 或未知时长返回 -1", ResumePolicy.progressPermille(60_000L, 300_000L) == 200 && ResumePolicy.progressPermille(5_000L, 300_000L) == -1 && ResumePolicy.progressPermille(60_000L, 0L) == -1);

        System.out.println("== SleepTimerPolicy: 睡眠定时 ==");
        check("剩余秒向上取整；未设置/已到点返回 0", SleepTimerPolicy.remainSec(10_500L, 9_000L) == 2 && SleepTimerPolicy.remainSec(0L, 100L) == 0 && SleepTimerPolicy.remainSec(100L, 100L) == 0);
        check("到点判定：只有设置了且 now>=end 才触发", SleepTimerPolicy.shouldFire(100L, 100L) && !SleepTimerPolicy.shouldFire(100L, 99L) && !SleepTimerPolicy.shouldFire(0L, 9_999L));
        check("剩余时间格式：65 秒=01:05，3661 秒=1:01:01，0=00:00", "01:05".equals(SleepTimerPolicy.formatRemain(65)) && "1:01:01".equals(SleepTimerPolicy.formatRemain(3661)) && "00:00".equals(SleepTimerPolicy.formatRemain(0)));
        check("定时标签：关闭/倒计时/播完当前首", "关".equals(SleepTimerPolicy.label(0L, 100L, false)) && "00:10".equals(SleepTimerPolicy.label(10_000L, 0L, false)) && "播完当前首".equals(SleepTimerPolicy.label(10_000L, 0L, true)));

        System.out.println("== ABRepeatPolicy: A-B 复读 ==");
        check("阶段循环：关→设A→生效→关", ABRepeatPolicy.nextStage(ABRepeatPolicy.STAGE_OFF) == ABRepeatPolicy.STAGE_A_SET && ABRepeatPolicy.nextStage(ABRepeatPolicy.STAGE_A_SET) == ABRepeatPolicy.STAGE_ACTIVE && ABRepeatPolicy.nextStage(ABRepeatPolicy.STAGE_ACTIVE) == ABRepeatPolicy.STAGE_OFF);
        check("合法区间：B 晚于 A 至少 1 秒", ABRepeatPolicy.isValidRange(1000L, 2000L) && !ABRepeatPolicy.isValidRange(1000L, 1900L) && !ABRepeatPolicy.isValidRange(2000L, 2000L) && !ABRepeatPolicy.isValidRange(2000L, 1000L));
        check("只在生效阶段且播到 B 点才跳回 A", ABRepeatPolicy.shouldLoop(2, 2000L, 1000L, 2000L) && !ABRepeatPolicy.shouldLoop(2, 1999L, 1000L, 2000L) && !ABRepeatPolicy.shouldLoop(1, 3000L, 1000L, 2000L));
        check("阶段文案", "A-B".equals(ABRepeatPolicy.stageLabel(0)) && "A-B·已设A".equals(ABRepeatPolicy.stageLabel(1)) && "A-B循环中".equals(ABRepeatPolicy.stageLabel(2)));

        System.out.println("== VideoGesturePolicy: 视频手势 ==");
        check("横滑为主→快进快退；竖滑落左 35%→亮度、右 35%→音量、中间不响应", VideoGesturePolicy.decide(80f, 10f, 200f, 1000f) == VideoGesturePolicy.SEEK && VideoGesturePolicy.decide(5f, -60f, 100f, 1000f) == VideoGesturePolicy.BRIGHTNESS && VideoGesturePolicy.decide(5f, -60f, 900f, 1000f) == VideoGesturePolicy.VOLUME && VideoGesturePolicy.decide(5f, -60f, 500f, 1000f) == VideoGesturePolicy.NONE);
        check("整屏宽度横滑=120 秒，限幅 ±300 秒", VideoGesturePolicy.seekDeltaMs(1000f, 1000f) == 120000L && VideoGesturePolicy.seekDeltaMs(-1000f, 1000f) == -120000L && VideoGesturePolicy.seekDeltaMs(99999f, 1000f) == 300000L && VideoGesturePolicy.seekDeltaMs(-99999f, 1000f) == -300000L);
        check("快进快退目标钳在 0..时长", VideoGesturePolicy.seekTarget(10_000L, -500f, 1000f, 300_000L) == 0L && VideoGesturePolicy.seekTarget(290_000L, 500f, 1000f, 300_000L) == 300_000L && VideoGesturePolicy.seekTarget(100_000L, 250f, 1000f, 300_000L) == 130_000L);
        check("纵向调节：上滑增大、下滑减小、钳在 0..1；百分比文案", Math.abs(VideoGesturePolicy.adjustLevel(0.5f, -250f, 1000f) - 0.75f) < 1e-4f && Math.abs(VideoGesturePolicy.adjustLevel(0.5f, 250f, 1000f) - 0.25f) < 1e-4f && VideoGesturePolicy.adjustLevel(0.9f, -9999f, 1000f) == 1f && VideoGesturePolicy.adjustLevel(0.1f, 9999f, 1000f) == 0f && "75%".equals(VideoGesturePolicy.levelPercent(0.75f)));

        System.out.println("== AspectRatioPolicy: 画面比例 ==");
        check("默认比例：竖屏一律适应；横屏 16:9/4:3 铺满不裁字幕；横屏竖视频(9:16)/方形/未知尺寸保持适应",
                AspectRatioPolicy.defaultMode(false, 1.78f) == AspectRatioPolicy.FIT
                        && AspectRatioPolicy.defaultMode(false, 0.5625f) == AspectRatioPolicy.FIT
                        && AspectRatioPolicy.defaultMode(true, 1.78f) == AspectRatioPolicy.FILL
                        && AspectRatioPolicy.defaultMode(true, 1.333f) == AspectRatioPolicy.FILL
                        && AspectRatioPolicy.defaultMode(true, 0.5625f) == AspectRatioPolicy.FIT
                        && AspectRatioPolicy.defaultMode(true, 1.0f) == AspectRatioPolicy.FIT
                        && AspectRatioPolicy.defaultMode(true, 0f) == AspectRatioPolicy.FIT);
        check("比例循环：适应→铺满→裁剪→适应，文案对应", AspectRatioPolicy.next(0) == 1 && AspectRatioPolicy.next(1) == 2 && AspectRatioPolicy.next(2) == 0 && "适应".equals(AspectRatioPolicy.label(0)) && "铺满".equals(AspectRatioPolicy.label(1)) && "裁剪".equals(AspectRatioPolicy.label(2)));

        System.out.println("== SkipMarkPolicy: 智能跳过片头片尾 ==");
        check("生效标记：本片优先，其次同文件夹剧集共用，都没有=0 不跳", SkipMarkPolicy.effectiveIntro(15000L, 20000L) == 15000L && SkipMarkPolicy.effectiveIntro(0L, 20000L) == 20000L && SkipMarkPolicy.effectiveIntro(0L, 0L) == 0L && SkipMarkPolicy.effectiveOutro(1200000L, 1250000L) == 1200000L && SkipMarkPolicy.effectiveOutro(0L, 0L) == 0L);
        check("片头标记合法：>0 且小于时长-5秒；没设/离谱时长不合法", SkipMarkPolicy.validIntro(15000L, 600000L) && !SkipMarkPolicy.validIntro(0L, 600000L) && !SkipMarkPolicy.validIntro(598000L, 600000L) && !SkipMarkPolicy.validIntro(15000L, 0L));
        check("片尾标记合法：在片头后至少10秒且离结尾至少5秒", SkipMarkPolicy.validOutro(540000L, 15000L, 600000L) && !SkipMarkPolicy.validOutro(20000L, 15000L, 600000L) && !SkipMarkPolicy.validOutro(597000L, 15000L, 600000L) && !SkipMarkPolicy.validOutro(0L, 15000L, 600000L));
        check("片头只跳一次：进度在片头区间且未跳过才跳，已跳过/没标记/已过点都不跳", SkipMarkPolicy.shouldSkipIntro(3000L, 15000L, 600000L, false) && !SkipMarkPolicy.shouldSkipIntro(3000L, 15000L, 600000L, true) && !SkipMarkPolicy.shouldSkipIntro(3000L, 0L, 600000L, false) && !SkipMarkPolicy.shouldSkipIntro(16000L, 15000L, 600000L, false));
        check("片尾：播到标记点及以后才跳，没标记不跳", SkipMarkPolicy.shouldSkipOutro(540000L, 540000L, 15000L, 600000L) && SkipMarkPolicy.shouldSkipOutro(560000L, 540000L, 15000L, 600000L) && !SkipMarkPolicy.shouldSkipOutro(539000L, 540000L, 15000L, 600000L) && !SkipMarkPolicy.shouldSkipOutro(560000L, 0L, 0L, 600000L));
        check("手动设点合法性：片头≥1秒且离结尾>5秒；片尾须在片头后≥10秒且离结尾>5秒", SkipMarkPolicy.canMarkIntro(1000L, 600000L) && !SkipMarkPolicy.canMarkIntro(500L, 600000L) && !SkipMarkPolicy.canMarkIntro(598000L, 600000L) && SkipMarkPolicy.canMarkOutro(25000L, 15000L, 600000L) && !SkipMarkPolicy.canMarkOutro(20000L, 15000L, 600000L) && !SkipMarkPolicy.canMarkOutro(597000L, 15000L, 600000L));

        System.out.println("== MediaTagPolicy: 在线条目看得懂 ==");
        check("主题词翻中文：类型/音乐/未知不硬凑", "恐怖".equals(MediaTagPolicy.labelOf("Horror"))
                && "默片".equals(MediaTagPolicy.labelOf("silent film"))
                && "新闻纪录片".equals(MediaTagPolicy.labelOf("Newsreel"))
                && "爵士".equals(MediaTagPolicy.labelOf("Jazz"))
                && "".equals(MediaTagPolicy.labelOf("zzz-unknown-tag"))
                && "".equals(MediaTagPolicy.labelOf("")));
        check("包含匹配取最长：film noir 命中黑色电影而不是默片", "黑色电影".equals(MediaTagPolicy.labelOf("Film Noir"))
                && "科幻".equals(MediaTagPolicy.labelOf("Science Fiction films")));
        check("标签去重且限量", MediaTagPolicy.labels(java.util.Arrays.asList("Horror", "horror films", "Comedy", "Drama"), 2).size() == 2
                && MediaTagPolicy.labels(java.util.Arrays.asList("unknown"), 3).isEmpty());
        check("时长文案：0 不显示，分钟/小时分档", "".equals(MediaTagPolicy.durationText(0))
                && "36 分钟".equals(MediaTagPolicy.durationText(36 * 60000L))
                && "1 小时 36 分".equals(MediaTagPolicy.durationText(96 * 60000L))
                && "2 小时".equals(MediaTagPolicy.durationText(120 * 60000L)));
        check("卡片小字：年份·类型·时长·作者，缺项跳过", "1958 · 恐怖 · 1 小时 36 分 · George A. Romero"
                .equals(MediaTagPolicy.metaLine("1958", java.util.Arrays.asList("Horror"), 96 * 60000L, "George A. Romero"))
                && "恐怖".equals(MediaTagPolicy.metaLine("", java.util.Arrays.asList("Horror"), 0, ""))
                && "".equals(MediaTagPolicy.metaLine("", java.util.Collections.emptyList(), 0, "")));
        check("简介预览：去标签折叠空白并截断", "abcdefghij…".equals(MediaTagPolicy.preview("<p>abcdefghij</p>klmnop", 10))
                && "".equals(MediaTagPolicy.preview("   ", 10)));

        System.out.println("== QueueEditPolicy: 播放列表可编辑 ==");
        check("上移下移边界：首条不能上移、末条不能下移，越界索引不合法",
                QueueEditPolicy.moveTarget(5, 0, -1) == QueueEditPolicy.NONE
                        && QueueEditPolicy.moveTarget(5, 4, 1) == QueueEditPolicy.NONE
                        && QueueEditPolicy.moveTarget(5, 2, -1) == 1
                        && QueueEditPolicy.moveTarget(5, 2, 1) == 3
                        && QueueEditPolicy.moveTarget(0, 0, 1) == QueueEditPolicy.NONE
                        && QueueEditPolicy.moveTarget(5, 9, 1) == QueueEditPolicy.NONE);
        check("移除判断：空队列/负索引/越界都不能动", !QueueEditPolicy.canEdit(0, 0)
                && !QueueEditPolicy.canEdit(3, -1) && !QueueEditPolicy.canEdit(3, 3)
                && QueueEditPolicy.canEdit(3, 2));
        check("移除后当前项位置：移除前面的往前挪一位，移除后面的不动",
                QueueEditPolicy.currentAfterRemove(5, 2, 8) == 4
                        && QueueEditPolicy.currentAfterRemove(5, 7, 8) == 5
                        && QueueEditPolicy.currentAfterRemove(0, 4, 8) == 0);
        check("移除的正是正在播的那首 → 返回 NONE，调用方必须停播",
                QueueEditPolicy.currentAfterRemove(3, 3, 8) == QueueEditPolicy.NONE
                        && QueueEditPolicy.currentAfterRemove(2, 2, 3) == QueueEditPolicy.NONE);
        check("没在播时移除任一条不产生当前项", QueueEditPolicy.currentAfterRemove(QueueEditPolicy.NONE, 0, 5) == QueueEditPolicy.NONE);
        check("只剩一条时移除后队列空，没有下一首可接",
                !QueueEditPolicy.hasNextAfterRemove(1) && QueueEditPolicy.hasNextAfterRemove(2));
        check("清空：空列表不必清", !QueueEditPolicy.canClear(0) && QueueEditPolicy.canClear(1));
        check("概览文案说人话：空列表/秒/分钟/小时",
                "列表是空的".equals(QueueEditPolicy.summary(0, 0))
                        && "共 833 条 · 总时长 30 秒".equals(QueueEditPolicy.summary(833, 30000L))
                        && "共 3 条 · 总时长 45 分钟".equals(QueueEditPolicy.summary(3, 45 * 60000L))
                        && "共 2 条 · 总时长 2 小时".equals(QueueEditPolicy.summary(2, 120 * 60000L))
                        && "共 2 条 · 总时长 3 小时 5 分".equals(QueueEditPolicy.summary(2, 185 * 60000L))
                        && "未知".equals(QueueEditPolicy.humanDuration(0)));

        System.out.println("== UrlSourcePolicy: 自己贴地址就能播 ==");
        check("协议白名单：http/https/rtsp/rtmp 收，ftp/file/裸路径不收",
                UrlSourcePolicy.isValid("https://a.b/x.mp4")
                        && UrlSourcePolicy.isValid("http://192.168.1.10:8096/v.mp4")
                        && UrlSourcePolicy.isValid("rtsp://cam.local:554/stream")
                        && UrlSourcePolicy.isValid("rtmp://live.example/app/key")
                        && !UrlSourcePolicy.isValid("ftp://a.b/x.mp4")
                        && !UrlSourcePolicy.isValid("file:///sdcard/x.mp4")
                        && !UrlSourcePolicy.isValid("D:/movie/x.mp4")
                        && !UrlSourcePolicy.isValid("https://")
                        && !UrlSourcePolicy.isValid(""));
        check("带空格/中文括号的手误地址直接拒", !UrlSourcePolicy.isValid("https://a.b/my movie.mp4")
                && !UrlSourcePolicy.isValid("https://a.b/x .mp4"));
        check("主机名含端口", "192.168.1.10:8096".equals(UrlSourcePolicy.hostOf("http://192.168.1.10:8096/v.mp4?x=1"))
                && "a.b".equals(UrlSourcePolicy.hostOf("https://a.b")));
        check("容器名忽略查询串与锚点", "mp4".equals(UrlSourcePolicy.containerOf("https://a.b/v.mp4?token=abc"))
                && "m3u8".equals(UrlSourcePolicy.containerOf("https://a.b/live/index.m3u8#t=10"))
                && "".equals(UrlSourcePolicy.containerOf("https://a.b/live/")));
        check("标题取最后一段并去扩展名、下划线变空格",
                "My Movie".equals(UrlSourcePolicy.titleOf("https://a.b/dir/My_Movie.mp4?t=1"))
                        && "第01集".equals(UrlSourcePolicy.titleOf("https://a.b/%E7%AC%AC01%E9%9B%86.mkv"))
                        && "a.b".equals(UrlSourcePolicy.titleOf("https://a.b/")));
        check("类型判定：音频扩展名算音乐，其余含流都按视频",
                !UrlSourcePolicy.looksVideo("https://a.b/song.mp3")
                        && !UrlSourcePolicy.looksVideo("https://a.b/song.flac")
                        && UrlSourcePolicy.looksVideo("https://a.b/live/index.m3u8")
                        && UrlSourcePolicy.looksVideo("https://a.b/v.mp4")
                        && UrlSourcePolicy.looksVideo("https://a.b/noext"));
        check("只有 archive 的 /download/ 直链需要在播放前重解析，别家地址原样播",
                UrlSourcePolicy.needsRehydrate("https://archive.org/download/abc123/film.mp4")
                        && !UrlSourcePolicy.needsRehydrate("https://cdn.example.com/v.mp4")
                        && !UrlSourcePolicy.needsRehydrate("http://192.168.1.10:8096/v.mp4"));

        System.out.println("== SeriesEpisodePolicy: 同剧按集连播 ==");
        SeriesEpisodePolicy.Ep e1 = SeriesEpisodePolicy.parse("尚公主 第01集", "电视剧");
        SeriesEpisodePolicy.Ep e2 = SeriesEpisodePolicy.parse("尚公主 第2集", "电视剧");
        SeriesEpisodePolicy.Ep e10 = SeriesEpisodePolicy.parse("尚公主 第10集", "电视剧");
        check("汉字「第N集」认得出剧名和集号",
                "尚公主".equals(e1.seriesKey) && e1.hasEpisode && e1.episode == 1
                        && e2.episode == 2 && e10.episode == 10);
        check("第2集排在第10集前面（按数值不按字符串）",
                SeriesEpisodePolicy.compare(e2, e10) < 0 && SeriesEpisodePolicy.compare(e10, e2) > 0);
        check("中文数字集号：第十二集 → 12",
                SeriesEpisodePolicy.parse("长津湖 第十二集", "x").episode == 12
                        && SeriesEpisodePolicy.parse("长津湖 第三回", "x").episode == 3);
        check("S01E02 / EP12 / E12 三种写法都认",
                SeriesEpisodePolicy.parse("Drama.S01E02.mkv", "x").episode == 2
                        && SeriesEpisodePolicy.parse("Drama.S01E02.mkv", "x").season == 1
                        && SeriesEpisodePolicy.parse("尚公主 EP12", "x").episode == 12
                        && SeriesEpisodePolicy.parse("尚公主 E07", "x").episode == 7);
        check("结尾裸数字也算集号：尚公主 12 / 尚公主_012",
                SeriesEpisodePolicy.parse("尚公主 12", "x").episode == 12
                        && SeriesEpisodePolicy.parse("尚公主_012", "x").episode == 12);
        check("年份不当集号：尚公主 2024 不算第 2024 集，且跟「尚公主」算同一部",
                !SeriesEpisodePolicy.parse("尚公主 2024", "x").hasEpisode
                        && SeriesEpisodePolicy.sameSeries(SeriesEpisodePolicy.parse("尚公主 2024", "x"),
                        SeriesEpisodePolicy.parse("尚公主 第1集", "x")));
        check("剧名归一化：空格/全角括号/年份/扩展名都不影响判定",
                SeriesEpisodePolicy.sameSeries(SeriesEpisodePolicy.parse("尚公主 第1集", "x"),
                        SeriesEpisodePolicy.parse("尚 公主（2024）.第2集", "x"))
                        && SeriesEpisodePolicy.sameSeries(SeriesEpisodePolicy.parse("尚公主 第1集", "x"),
                        SeriesEpisodePolicy.parse("尚公主 1080p 第3集", "x")));
        check("不同剧不能混在一起连播",
                !SeriesEpisodePolicy.sameSeries(SeriesEpisodePolicy.parse("尚公主 第1集", "x"),
                        SeriesEpisodePolicy.parse("长风渡 第1集", "x")));
        SeriesEpisodePolicy.Ep only = SeriesEpisodePolicy.parse("01", "尚公主");
        check("标题只有集号时退回用文件夹当剧名",
                "尚公主".equals(only.seriesKey) && only.episode == 1);
        check("认不出剧名时不算同一部，宁可不连播也不乱塞",
                !SeriesEpisodePolicy.sameSeries(SeriesEpisodePolicy.parse("第1集", ""),
                        SeriesEpisodePolicy.parse("第2集", "")));
        check("集号提示文案", "第10集".equals(SeriesEpisodePolicy.episodeLabel(e10))
                && "".equals(SeriesEpisodePolicy.episodeLabel(SeriesEpisodePolicy.parse("尚公主 2024", "x"))));

        // 2026-12-28 真跑用户文件名补出来的漏洞：正则里用 \b 判边界，而下划线算 \w，没有边界，
        // 于是「第04集_S01E03」这种最常见的下载器命名解析成 0 集，同一部剧被拆成一条一条，连播全断。
        check("下划线包着的 S01E03 也认（旧写法 \\bS 在这里匹配不到）",
                SeriesEpisodePolicy.parse("尚公主_S01E03.mp4", "x").episode == 3
                        && SeriesEpisodePolicy.parse("尚公主_S01E03.mp4", "x").season == 1);
        check("下划线包着的 EP12 也认",
                SeriesEpisodePolicy.parse("尚公主_EP12.mkv", "x").episode == 12
                        && SeriesEpisodePolicy.parse("尚公主_ep.07.txt", "x").episode == 7);
        check("方括号/书名号包着的 E05 也认",
                SeriesEpisodePolicy.parse("【尚公主】E05.mp4", "x").episode == 5
                        && SeriesEpisodePolicy.parse("《尚公主》E06.mp4", "x").episode == 6);
        check("1080p 尾巴在下划线后也要剥掉（否则同剧被算成两部）",
                SeriesEpisodePolicy.sameSeries(SeriesEpisodePolicy.parse("庆余年2_第03集_1080p", "x"),
                        SeriesEpisodePolicy.parse("庆余年2_第04集_720p", "x"))
                        && "庆余年2".equals(SeriesEpisodePolicy.parse("庆余年2_第03集_1080p", "x").seriesKey));
        check("用户实际那部剧 12 集能按 1..12 排好（带每集不同的时间戳尾巴）",
                seriesSortedAs("走马上任", new int[]{4, 12, 1, 10, 5, 2, 3, 6, 7, 8, 9, 11}));
        check("剧名相同但文件在不同文件夹也算同一部（Download 与 Movies 都要连播）",
                SeriesEpisodePolicy.sameSeries(
                        SeriesEpisodePolicy.parse("走马上任_第05集_155877", "Download"),
                        SeriesEpisodePolicy.parse("走马上任_第06集_155878", "Movies")));

        // 真机报的样例：文件名是「尚公主_第19集_155530」，尾巴那串时间是录制时间戳，每集都不一样。
        // 以前这串数字被并进剧名，同一部剧每集算出不同 key，连播序列永远凑不出 2 条。
        SeriesEpisodePolicy.Ep ts18 = SeriesEpisodePolicy.parse("尚公主_第18集_155530", "Movies");
        SeriesEpisodePolicy.Ep ts19 = SeriesEpisodePolicy.parse("尚公主_第19集_155530", "Movies");
        SeriesEpisodePolicy.Ep ts20 = SeriesEpisodePolicy.parse("尚公主_第20集_161230", "Movies");
        check("标题尾部带录制时间戳也认得出是同一部剧",
                ts19.episode == 19 && ts20.episode == 20
                        && SeriesEpisodePolicy.sameSeries(ts18, ts19)
                        && SeriesEpisodePolicy.sameSeries(ts19, ts20));
        check("带时间戳的集按集号排，不是按文件名截串排",
                SeriesEpisodePolicy.compare(ts18, ts19) < 0
                        && SeriesEpisodePolicy.compare(ts19, ts20) < 0
                        && SeriesEpisodePolicy.compare(ts20, ts18) > 0);

        System.out.println("== AspectRatioPolicy: 手动设过的比例要固定住 ==");
        check("固定档优先：手动设了铺满，横屏窄片、竖屏、尺寸未知都用铺满",
                AspectRatioPolicy.resolve(AspectRatioPolicy.FILL, true, 0.56f) == AspectRatioPolicy.FILL
                        && AspectRatioPolicy.resolve(AspectRatioPolicy.FILL, false, 1.78f) == AspectRatioPolicy.FILL
                        && AspectRatioPolicy.resolve(AspectRatioPolicy.FILL, true, 0f) == AspectRatioPolicy.FILL);
        check("没手动设过才走自动：竖屏适应、横屏宽片铺满、横屏窄片适应",
                AspectRatioPolicy.resolve(AspectRatioPolicy.MANUAL_NONE, false, 1.78f) == AspectRatioPolicy.FIT
                        && AspectRatioPolicy.resolve(AspectRatioPolicy.MANUAL_NONE, true, 1.78f) == AspectRatioPolicy.FILL
                        && AspectRatioPolicy.resolve(AspectRatioPolicy.MANUAL_NONE, true, 0.56f) == AspectRatioPolicy.FIT);
        check("坏值当没设过：-5 / 99 / -1 都回自动",
                AspectRatioPolicy.clampManual(-5) == AspectRatioPolicy.MANUAL_NONE
                        && AspectRatioPolicy.clampManual(99) == AspectRatioPolicy.MANUAL_NONE
                        && AspectRatioPolicy.clampManual(-1) == AspectRatioPolicy.MANUAL_NONE
                        && AspectRatioPolicy.clampManual(2) == AspectRatioPolicy.ZOOM);
        check("设置页循环：自动 → 适应 → 铺满 → 裁剪 → 自动",
                AspectRatioPolicy.nextManual(AspectRatioPolicy.MANUAL_NONE) == AspectRatioPolicy.FIT
                        && AspectRatioPolicy.nextManual(AspectRatioPolicy.FIT) == AspectRatioPolicy.FILL
                        && AspectRatioPolicy.nextManual(AspectRatioPolicy.FILL) == AspectRatioPolicy.ZOOM
                        && AspectRatioPolicy.nextManual(AspectRatioPolicy.ZOOM) == AspectRatioPolicy.MANUAL_NONE);
        check("设置页文案说人话：认得出「自动」和「固定」",
                AspectRatioPolicy.manualLabel(AspectRatioPolicy.MANUAL_NONE).startsWith("自动")
                        && AspectRatioPolicy.manualLabel(AspectRatioPolicy.FILL).startsWith("固定铺满")
                        && AspectRatioPolicy.manualLabel(AspectRatioPolicy.ZOOM).startsWith("固定裁剪")
                        && AspectRatioPolicy.manualLabel(AspectRatioPolicy.FIT).startsWith("固定适应"));
        check("切换提示必须写明已记住",
                AspectRatioPolicy.cycleToast(AspectRatioPolicy.FILL, false).contains("铺满")
                        && AspectRatioPolicy.cycleToast(AspectRatioPolicy.FILL, false).contains("已记住")
                        && !AspectRatioPolicy.cycleToast(AspectRatioPolicy.FILL, false).contains("VLC")
                        && AspectRatioPolicy.cycleToast(AspectRatioPolicy.FILL, true).contains("VLC"));

        System.out.println("== ClockFormatPolicy: 播放页时钟 ==");
        check("24 小时制补零：0 点 5 分 / 23 点 59 分",
                "00:05".equals(ClockFormatPolicy.format(0, 5))
                        && "23:59".equals(ClockFormatPolicy.format(23, 59))
                        && "09:07".equals(ClockFormatPolicy.format(9, 7))
                        && "12:00".equals(ClockFormatPolicy.format(12, 0)));
        check("越界值取模成合法时间：24 点 60 分 → 00:00，负数不会出 -1",
                "00:00".equals(ClockFormatPolicy.format(24, 60))
                        && "23:59".equals(ClockFormatPolicy.format(-1, -1)));
        check("刷新间隔对齐整分钟：刚过整分等 60 秒，30 分 30.5 秒等 29.5 秒",
                ClockFormatPolicy.refreshDelayMs(0, 0) == 60000L
                        && ClockFormatPolicy.refreshDelayMs(30, 500) == 29500L
                        && ClockFormatPolicy.refreshDelayMs(45, 0) == 15000L);
        check("卡在 59 秒 999 毫秒也不空转，下限 200ms",
                ClockFormatPolicy.refreshDelayMs(59, 999) == 200L
                        && ClockFormatPolicy.refreshDelayMs(99, 5000) == 200L);
        check("顶栏文案带「现在」前缀，跟播放进度、倒计时区分开",
                "现在 14:07".equals(ClockFormatPolicy.label(14, 7))
                        && "现在 00:00".equals(ClockFormatPolicy.label(0, 0)));

        System.out.println("== PlaybackLeavePolicy: 离开播放界面就暂停视频 ==");
        check("视频离开播放页要暂停，音乐退到后台照放",
                PlaybackLeavePolicy.pauseOnLeave(2) && !PlaybackLeavePolicy.pauseOnLeave(1));
        check("切底部页签同规矩：视频停，音乐不停",
                PlaybackLeavePolicy.pauseOnTabSwitch(2) && !PlaybackLeavePolicy.pauseOnTabSwitch(1));
        check("点小窗回播放页，视频续播、音乐无需额外动作",
                PlaybackLeavePolicy.resumeOnReopen(2) && !PlaybackLeavePolicy.resumeOnReopen(1));
        check("离开提示只给视频，音乐留空不弹",
                PlaybackLeavePolicy.leaveHint(2).contains("暂停")
                        && PlaybackLeavePolicy.leaveHint(2).contains("小窗")
                        && PlaybackLeavePolicy.leaveHint(1).isEmpty());
        check("未知种类一律不当视频处理，避免误停",
                !PlaybackLeavePolicy.pauseOnLeave(0) && !PlaybackLeavePolicy.pauseOnLeave(9)
                        && !PlaybackLeavePolicy.resumeOnReopen(9));

        System.out.println("== ScreenBrightnessPolicy: 亮度记忆 ==");
        check("没设过是跟随系统", ScreenBrightnessPolicy.clamp(-1f) == ScreenBrightnessPolicy.FOLLOW_SYSTEM
                && !ScreenBrightnessPolicy.isUserSet(-1f));
        check("滑到 0 夹到 0.01，不能黑屏拉不回来",
                ScreenBrightnessPolicy.clamp(0f) == 0.01f && ScreenBrightnessPolicy.fromGesture(-0.3f) == 0.01f);
        check("超过 1 收到 1", ScreenBrightnessPolicy.clamp(1.6f) == 1f);
        check("设过的值要重新套到窗口", ScreenBrightnessPolicy.resolveForWindow(0.8f) == 0.8f);
        check("没设过就交回系统", ScreenBrightnessPolicy.resolveForWindow(-1f) == ScreenBrightnessPolicy.FOLLOW_SYSTEM);
        check("百分比文案", ScreenBrightnessPolicy.percent(0.8f) == 80
                && ScreenBrightnessPolicy.percent(-1f) == -1);


        System.out.println("== BookPolicy: 电子书类型 ==");
        check("pdf/epub/txt 都算书", BookPolicy.isBook("手册.pdf") && BookPolicy.isBook("小说.EPUB") && BookPolicy.isBook("笔记.txt"));
        check("mobi/azw3/cbz/djvu/chm 也认得出（只是打不开）",
                BookPolicy.isBook("a.mobi") && BookPolicy.isBook("b.azw3") && BookPolicy.isBook("c.cbz")
                        && BookPolicy.isBook("d.djvu") && BookPolicy.isBook("e.chm"));
        check("mp4/mp3 不能当书", !BookPolicy.isBook("movie.mp4") && !BookPolicy.isBook("song.mp3"));
        check("能打开的类型只有 pdf/epub/txt/md/html",
                BookPolicy.canOpen("a.pdf") && BookPolicy.canOpen("a.epub") && BookPolicy.canOpen("a.txt")
                        && BookPolicy.canOpen("a.md") && BookPolicy.canOpen("a.html")
                        && !BookPolicy.canOpen("a.mobi") && !BookPolicy.canOpen("a.azw3"));
        check("类型标签", "PDF".equals(BookPolicy.typeLabel("x.pdf")) && "EPUB".equals(BookPolicy.typeLabel("x.epub"))
                && "TXT".equals(BookPolicy.typeLabel("x.md")) && "其它".equals(BookPolicy.typeLabel("x.mobi")));
        check("书名去掉扩展名、下划线转空格", "起重机械 检修手册".equals(BookPolicy.titleOf("起重机械_检修手册.pdf")));
        check("没有扩展名也给出名字", "README".equals(BookPolicy.titleOf("README")));

        System.out.println("== BookPolicy: 编码判断 ==");
        check("UTF-8 BOM", "UTF-8".equals(BookPolicy.guessCharset(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'a'})));
        check("UTF-16LE BOM", "UTF-16LE".equals(BookPolicy.guessCharset(new byte[]{(byte) 0xFF, (byte) 0xFE, 'a', 0})));
        check("纯 ASCII 当 UTF-8", "UTF-8".equals(BookPolicy.guessCharset("hello world".getBytes())));
        check("合法 UTF-8 中文", "UTF-8".equals(BookPolicy.guessCharset("第一章 总则".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        check("GBK 中文判成 GB18030", "GB18030".equals(BookPolicy.guessCharset(new byte[]{(byte) 0xB5, (byte) 0xDA, (byte) 0xD2, (byte) 0xBB, (byte) 0xD5, (byte) 0xC2})));
        check("有效 UTF-8 校验", BookPolicy.validUtf8("中文".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                && !BookPolicy.validUtf8(new byte[]{(byte) 0xB5, (byte) 0xDA}));

        System.out.println("== BookPolicy: 章节切分 ==");
        check("第X章 认得出", BookPolicy.isChapterLine("第一章 总则"));
        check("第 12 节 认得出", BookPolicy.isChapterLine("  第12节 安全检查  "));
        check("Chapter 3 认得出", BookPolicy.isChapterLine("Chapter 3 The Rigging"));
        check("序言/前言/附录 认得出", BookPolicy.isChapterLine("序言") && BookPolicy.isChapterLine("附录A"));
        check("正文长句不是章节", !BookPolicy.isChapterLine("这是一段很长的正文内容，讲了起重机的操作规程和注意事项，不能当成章节标题。"));
        check("超过 40 字不算章节", !BookPolicy.isChapterLine("第一章 " + "很长很长".repeat(12)));

        List<String[]> chs = BookPolicy.splitChapters("第一章 总则\n正文第一段\n第二章 检修\n正文第二段\n");
        check("切出开头 + 2 章 = 3 项", chs.size() == 3);
        check("第一项是开头", "开头".equals(chs.get(0)[0]));
        check("章名正确", "第二章 检修".equals(chs.get(2)[0]));
        check("起始偏移能定位", Integer.parseInt(chs.get(2)[1]) > 0);
        check("空文本也给一项目录", BookPolicy.splitChapters("").size() == 1);

        System.out.println("== BookPolicy: 建议检索词 ==");
        List<String> keys = BookPolicy.suggestKeys("起重机检修手册", chs, "起重机 检修 钢丝绳 制动器 起重机 检修");
        check("书名进建议词", keys.contains("起重机检修手册"));
        check("章节名去掉了“第X章”前缀", keys.contains("总则") && keys.contains("检修"));
        check("最多 12 个", keys.size() <= 12);
        check("没有重复词", keys.size() == new java.util.LinkedHashSet<>(keys).size());
        check("取第一分句", "安全检查".equals(BookPolicy.firstClause("安全检查 与 维护")));

        System.out.println("== BookPolicy: 进度与片段 ==");
        check("进度百分比", BookPolicy.percent(50, 200) == 25 && BookPolicy.percent(0, 100) == 0 && BookPolicy.percent(100, 100) == 100);
        check("总数 0 时不除零", BookPolicy.percent(5, 0) == 0);
        check("章节索引夹住越界", BookPolicy.chapterIndex(9, 3) == 2 && BookPolicy.chapterIndex(-1, 3) == 0);
        String snip = BookPolicy.snippet("前面一段话 命中关键词 后面一段话", 7, 6);
        check("片段带省略号且压掉换行", snip.startsWith("…") || snip.endsWith("…"));
        check("分块数向上取整", BookPolicy.chunkCount(10000, 3000) == 4 && BookPolicy.chunkCount(0, 3000) == 0);


        System.out.println("== BookSourcePolicy: 书库地址 ==");
        check("Gutenberg 搜索地址带转义", BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_GUTENBERG, "红楼梦 上").startsWith("https://gutendex.com/books?search=")
                && BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_GUTENBERG, "红楼梦 上").contains("%20"));
        check("Gutenberg 空查询给首页", "https://gutendex.com/books?page=1".equals(BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_GUTENBERG, "")));
        check("Gutenberg 第 2 页", BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_GUTENBERG, "dickens", 2).endsWith("&page=2"));
        String ar = BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_ARCHIVE_TEXTS, "论语");
        check("Archive 只收促进带许可的书", ar.contains("mediatype%3Atexts") && ar.contains("publicdomain") && ar.contains("creativecommons"));
        check("Archive 要 JSON 输出", ar.contains("output=json"));
        String ws = BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_WIKISOURCE_ZH, "红楼梦");
        check("维基文库走 api.php", ws.startsWith("https://zh.wikisource.org/w/api.php") && ws.contains("list=search"));
        check("维基文库空查询走随机条目", ws.isEmpty() == false
                && BookSourcePolicy.searchUrl(BookSourcePolicy.SRC_WIKISOURCE_ZH, "").contains("list=random"));
        check("维基文库取正文地址", BookSourcePolicy.wikisourceParseUrl("红楼梦").contains("action=parse"));
        check("Archive 元数据地址", BookSourcePolicy.archiveMetaUrl("abc123").endsWith("/metadata/abc123"));
        check("Archive 下载地址拼文件名", BookSourcePolicy.archiveDownloadUrl("abc123", "a b.epub").endsWith("/abc123/a%20b.epub"));
        check("Gutenberg 直链兜底", "https://www.gutenberg.org/ebooks/123.epub.noimages".equals(BookSourcePolicy.gutenbergEpubUrl(123)));

        System.out.println("== BookSourcePolicy: 格式判定 ==");
        check("epub mime", "epub".equals(BookSourcePolicy.extOfMime("application/epub+zip")));
        check("纯文本 mime 带 charset", "txt".equals(BookSourcePolicy.extOfMime("text/plain; charset=utf-8")));
        check("不认识的是空", "".equals(BookSourcePolicy.extOfMime("audio/mpeg")));
        check("扩展名从地址取", "txt".equals(BookSourcePolicy.extOfUrl("https://a/b/c.txt?x=1")));
        check("没扩展名返回空", "".equals(BookSourcePolicy.extOfUrl("https://a/b/c")));
        check("epub/txt/pdf/md/html 能读", BookSourcePolicy.isReadable("epub") && BookSourcePolicy.isReadable("txt")
                && BookSourcePolicy.isReadable("pdf") && BookSourcePolicy.isReadable("md") && BookSourcePolicy.isReadable("html"));
        check("mobi/azw3 明确不能读", !BookSourcePolicy.isReadable("mobi") && !BookSourcePolicy.isReadable("azw3"));
        check("mobi 标签写清楚打不开", BookSourcePolicy.formatLabel("mobi").contains("打不开"));
        check("未知格式标签", "未知格式".equals(BookSourcePolicy.formatLabel("")));
        check("语言翻中文", "中文".equals(BookSourcePolicy.langLabel("zh")) && "英语".equals(BookSourcePolicy.langLabel("en-GB")));
        check("体积闸", BookSourcePolicy.withinLimit(0) && BookSourcePolicy.withinLimit(100*1024*1024 == 0 ? 0 : BookSourcePolicy.MAX_BOOK_BYTES)
                && !BookSourcePolicy.withinLimit(BookSourcePolicy.MAX_BOOK_BYTES + 1));

        System.out.println("== BookSourcePolicy: HTML 洗文本 ==");
        String html = "<html><head><style>p{color:red}</style><script>var a=1;</script></head><body>"
                + "<h1>第一卷</h1><p>第一段&amp;接着</p><p>第二段&nbsp;带空格</p><!-- 注释 --><br/>第三行</body></html>";
        String txt = BookSourcePolicy.stripHtml(html);
        check("脚本样式注释都去掉", !txt.contains("var a=1") && !txt.contains("color:red") && !txt.contains("注释"));
        check("块级标签变换行", txt.contains("第一卷") && txt.contains("第一段&接着"));
        check("实体解码", txt.contains("&") && !txt.contains("&amp;") && !txt.contains("&nbsp;"));
        check("标签全清掉", !txt.contains("<") && !txt.contains(">"));
        check("空输入不炸", "".equals(BookSourcePolicy.stripHtml(null)) && "".equals(BookSourcePolicy.stripHtml("")));
        check("编辑链接去掉", !BookSourcePolicy.stripHtml("正文<a>[编辑]</a>").contains("编辑"));
        check("数字实体", "中".equals(BookSourcePolicy.decodeEntities("&#20013;")) && "A".equals(BookSourcePolicy.decodeEntities("&#x41;")));
        check("坏实体原样留", "&bad".equals(BookSourcePolicy.decodeEntities("&bad")));

        System.out.println("== BookSourcePolicy: 文件名 ==");
        check("路径非法字符被换掉", !BookSourcePolicy.safeName("a/b:c*d?e").contains("/") && !BookSourcePolicy.safeName("a/b:c*d?e").contains(":"));
        check("空标题有兜底", "book".equals(BookSourcePolicy.safeName("   ")) && "book".equals(BookSourcePolicy.safeName(null)));
        check("超长截断", BookSourcePolicy.safeName("书".repeat(200)).length() <= 60);
        check("超限提示带原因", BookSourcePolicy.tooLargeReason(BookSourcePolicy.MAX_BOOK_BYTES + 1).contains("超过"));

        System.out.println("== BookPolicy: 按名称自动归类 ==");
        check("卷册尾巴剥掉", "起重机械电气维修".equals(BookPolicy.seriesKey("起重机械电气维修 上册.pdf")));
        check("尾部序号剥掉", "起重机械电气维修".equals(BookPolicy.seriesKey("起重机械电气维修(2).pdf")));
        check("中文括号序号剥掉", "PLC 编程入门".equals(BookPolicy.seriesKey("PLC 编程入门（三）.epub")));
        check("版本年份剥掉", "变频器调试".equals(BookPolicy.seriesKey("变频器调试 第2版 2020.pdf")));
        check("无尾巴原样", "红楼梦".equals(BookPolicy.seriesKey("红楼梦.txt")));
        check("空名不炸", "未命名".equals(BookPolicy.seriesKey("")));
        check("主题：起重", "起重机械".equals(BookPolicy.topicTag("门式起重机检修手册")));
        check("主题：电气", "电气自动化".equals(BookPolicy.topicTag("变频器与PLC应用")));
        check("主题：标准", "标准规范".equals(BookPolicy.topicTag("GB/T 3811 起重机设计规范")));
        check("主题：外语", "外语工具".equals(BookPolicy.topicTag("英汉机电词典")));
        check("主题：认不出返回空", "".equals(BookPolicy.topicTag("随手记的东西")));
        check("规程归标准组", "标准规范".equals(BookPolicy.groupOf("塔式起重机安全规程.pdf", "Download")));
        check("手册归起重组", "起重机械".equals(BookPolicy.groupOf("门式起重机检修手册.pdf", "Download")));
        check("分组退回目录名", "Download".equals(BookPolicy.groupOf("随手记.pdf", "Download")));
        check("分组再退类型", "PDF 文档".equals(BookPolicy.groupOf("随手记.pdf", "")));
        check("系列键用于同书归组", BookPolicy.seriesKey("水电施工手册 第一册.pdf").equals(BookPolicy.seriesKey("水电施工手册 第二册.pdf")));

        System.out.println("== 结果：通过 " + passed + "，失败 " + failed + " ==");
        if (failed > 0) System.exit(1);
    }

    /** 造一批「剧名_第NN集_时间戳」的真实文件名，按 compare 排完看集号是不是 1..12。 */
    private static boolean seriesSortedAs(String drama, int[] rawOrder) {
        java.util.List<SeriesEpisodePolicy.Ep> eps = new java.util.ArrayList<>();
        for (int i = 0; i < rawOrder.length; i++) {
            int ep = rawOrder[i];
            String title = drama + "_第" + (ep < 10 ? "0" + ep : String.valueOf(ep)) + "集_" + (155870 + ep * 7);
            eps.add(SeriesEpisodePolicy.parse(title, "Download"));
        }
        eps.sort(SeriesEpisodePolicy::compare);
        for (int i = 0; i < eps.size(); i++) {
            if (eps.get(i).episode != i + 1) return false;
            if (!drama.equals(eps.get(i).seriesKey)) return false;
        }
        return true;
    }
}