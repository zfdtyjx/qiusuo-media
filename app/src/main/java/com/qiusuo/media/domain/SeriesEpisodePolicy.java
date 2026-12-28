package com.qiusuo.media.domain;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 剧集识别与连播顺序（纯 Java，可单测）。
 *
 * 解决的实际问题：点开《尚公主》第 1 集，播完不该跟着「添加时间」跳到别的片子，
 * 而应该按 第1集 → 第2集 → 第3集 走下去。以前连播只认「列表里下一条」，
 * 列表是按添加时间排的，所以同一部剧的下一集根本不在下一位，用户看到的就是「不会自动播下一集」。
 *
 * 判定口径（说人话）：
 * - 同一部剧 = 「剧名」相同，剧名从标题里把集号挖掉得到；标题挖不出剧名（比如整条就叫 "01"）时退回用所在文件夹名；
 * - 集号认这些写法：S01E02 / 第3集 / 第三集 / EP12 / E12 / 结尾的裸数字（如 "尚公主 12"、"尚公主_012"）；
 * - 排序按 季 → 集，集的数字按数值比（第2集在前、第10集在后），不按字符串比。
 */
public final class SeriesEpisodePolicy {

    private SeriesEpisodePolicy() {
    }

    /** S01E02 / s1e2 */
    // 注意用 (?<![A-Za-z0-9]) 而不是 \b：下划线算 \w，没边界的 "第04集_S01E03" 里 \bS 匹配不到，
    // 实测 "尚公主_S01E03.mp4" 旧的 \b 写法解析成 0 集，同剧集全被拆散，连播就断在这里。
    private static final Pattern P_SXXEYY = Pattern.compile("(?i)(?<![A-Za-z0-9])S(\\d{1,2})\\s*[-_.]?\\s*E(\\d{1,4})(?![A-Za-z0-9])");
    /** 第3集 / 第03話 / 第2期 / 第5回 */
    private static final Pattern P_ZH_NUM = Pattern.compile("第\\s*(\\d{1,4})\\s*[集话話期回]");
    /** 第三集 / 第十二回 */
    private static final Pattern P_ZH_CN = Pattern.compile("第\\s*([零〇一二三四五六七八九十百千两]{1,6})\\s*[集话話期回]");
    /** EP12 / ep.12 / E12 */
    // 同上：书名号/下划线包着时 \b 不成立，"尚公主_EP12.mkv" 实测解析成 0 集
    private static final Pattern P_EP = Pattern.compile("(?i)(?<![A-Za-z0-9])E[Pp]?\\.?\\s*(\\d{1,4})(?![A-Za-z0-9])");
    /** 结尾或分隔符包着的裸数字："尚公主 12"、"剧名_012"、"[03]" */
    private static final Pattern P_BARE = Pattern.compile("(?:^|[\\s_\\-.\\[\\]()（）【】])(\\d{1,4})(?=[\\s_\\-.\\[\\]()（）【】]|$)");
    /** 标题里常见的清晰度/来源尾巴，拼剧名时先切掉，避免 "剧名 1080p" 跟 "剧名" 被当成两部剧 */
    private static final Pattern P_NOISE = Pattern.compile(
            "(?i)(?<![A-Za-z0-9])(1080p|720p|2160p|4k|8k|hdtv|web-?dl|webrip|bluray|bdrip|x264|x265|h264|h265|hevc|aac|dts|国语|粤语|中字|双语|高清|超清|蓝光|完整版|未删减)(?![A-Za-z0-9])");
    private static final Pattern P_VIDEO_EXT = Pattern.compile("(?i)\\.(mp4|mkv|avi|mov|wmv|flv|ts|m2ts|rmvb|rm|webm|mpg|mpeg|m4v|3gp|ogv)$");

    /** 一条片子解析出来的剧集信息。 */
    public static final class Ep {
        public final String seriesKey;   // 归一化剧名，空串表示认不出是哪部剧
        public final int season;         // 季，认不出就当 1
        public final int episode;        // 集号，0 表示标题里没有集号
        public final boolean hasEpisode;

        Ep(String seriesKey, int season, int episode, boolean hasEpisode) {
            this.seriesKey = seriesKey;
            this.season = season;
            this.episode = episode;
            this.hasEpisode = hasEpisode;
        }

        @Override
        public String toString() {
            return "Ep{key=" + seriesKey + ", s=" + season + ", e=" + episode + ", has=" + hasEpisode + "}";
        }
    }

    /**
     * 解析一条片子。
     *
     * @param title  条目标题（可能带扩展名、可能只有集号）
     * @param folder 所在文件夹名，标题认不出剧名时用它兜底
     */
    public static Ep parse(String title, String folder) {
        String raw = title == null ? "" : title.trim();
        raw = P_VIDEO_EXT.matcher(raw).replaceAll("");
        String work = P_NOISE.matcher(raw).replaceAll(" ").trim();
        if (work.isEmpty()) work = raw;

        int season = 1;
        int episode = 0;
        boolean has = false;
        String stripped = work;

        Matcher m = P_SXXEYY.matcher(work);
        if (m.find()) {
            season = parseIntSafe(m.group(1), 1);
            episode = parseIntSafe(m.group(2), 0);
            has = episode > 0;
            stripped = work.substring(0, m.start()) + " " + work.substring(m.end());
        }
        if (!has) {
            m = P_ZH_NUM.matcher(work);
            if (m.find()) {
                episode = parseIntSafe(m.group(1), 0);
                has = episode > 0;
                stripped = work.substring(0, m.start()) + " " + work.substring(m.end());
            }
        }
        if (!has) {
            m = P_ZH_CN.matcher(work);
            if (m.find()) {
                episode = chineseToInt(m.group(1));
                has = episode > 0;
                stripped = work.substring(0, m.start()) + " " + work.substring(m.end());
            }
        }
        if (!has) {
            m = P_EP.matcher(work);
            if (m.find()) {
                episode = parseIntSafe(m.group(1), 0);
                has = episode > 0;
                stripped = work.substring(0, m.start()) + " " + work.substring(m.end());
            }
        }
        if (!has) {
            // 裸数字：取最后一个（"尚公主 2024 12" 里 12 才是集号，2024 更像是年份）
            Matcher b = P_BARE.matcher(work);
            int last = -1;
            int lastStart = -1;
            int lastEnd = -1;
            while (b.find()) {
                int v = parseIntSafe(b.group(1), -1);
                if (v >= 0 && v <= 3999 && !looksLikeYear(v)) {
                    last = v;
                    lastStart = b.start(1);
                    lastEnd = b.end(1);
                }
            }
            if (last >= 0) {
                episode = last;
                has = episode > 0;
                stripped = work.substring(0, lastStart) + " " + work.substring(lastEnd);
            }
        }

        String key = normalizeKey(stripped);
        if (key.isEmpty()) key = normalizeKey(folder);
        return new Ep(key, season, episode, has);
    }

    /** 两条是不是同一部剧：都认得出剧名且归一化后相同。认不出就一律不算同一部（宁可不连播，也不要把别的片子塞进来）。 */
    public static boolean sameSeries(Ep a, Ep b) {
        return a != null && b != null && !a.seriesKey.isEmpty() && a.seriesKey.equals(b.seriesKey);
    }

    /** 同一部剧内部的先后：季 → 集 → 没集号的排后面。返回负数表示 a 先播。 */
    public static int compare(Ep a, Ep b) {
        if (a.season != b.season) return a.season < b.season ? -1 : 1;
        if (a.hasEpisode != b.hasEpisode) return a.hasEpisode ? -1 : 1;
        if (a.hasEpisode && a.episode != b.episode) return a.episode < b.episode ? -1 : 1;
        return 0;
    }

    /**
     * 剧名归一化：去扩展名残留、去标点空格、全角转半角、转小写。
     * 这样「尚公主」「尚公主 」「尚 公主」「尚公主（2024）」都能落到同一个 key 上。
     */
    public static String normalizeKey(String s) {
        if (s == null) return "";
        String t = P_VIDEO_EXT.matcher(s).replaceAll("");
        t = t.replace('（', '(').replace('）', ')').replace('　', ' ');
        // 去掉年份括号：(2024) / [2023]
        t = t.replaceAll("[\\[(]\\s*(19|20)\\d{2}\\s*[\\])]", " ");
        // 去掉被分隔符包着的裸年份：「尚公主 2024」和「尚公主」算同一部（但「第2001集」这种不动）
        t = t.replaceAll("(?:^|[\\s_\\-.])((?:19|20)\\d{2})(?=[\\s_\\-.]|$)", " ");
        // 去掉被分隔符包着的时间戳型数字串：「尚公主_第19集_155530」剥掉集号后还剩 155530，
        // 每集的时间戳都不一样，不剥掉就会把同一部剧算成 18 部，连播永远排不出来。
        // 4 位以上才动，避免误伤「庆余年2」「长安12时辰」这种名字里带短数字的。
        t = t.replaceAll("(?:^|[\\s_\\-.])(\\d{4,})(?=[\\s_\\-.]|$)", " ");
        t = t.replaceAll("[\\s_\\-.·、,，。:：;；!！?？\"'“”‘’《》<>\\[\\]()【】]+", "");
        return t.toLowerCase(java.util.Locale.ROOT);
    }

    /** 中文数字（十二 / 二十一 / 一百零三）转 int，认不出返回 0。 */
    public static int chineseToInt(String cn) {
        if (cn == null || cn.isEmpty()) return 0;
        String s = cn.replace("两", "二").replace("〇", "零");
        int total = 0;
        int section = 0;
        int number = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int d = digitOf(c);
            if (d >= 0) {
                number = d;
            } else if (c == '十') {
                section += (number == 0 ? 1 : number) * 10;
                number = 0;
            } else if (c == '百') {
                section += (number == 0 ? 1 : number) * 100;
                number = 0;
            } else if (c == '千') {
                section += (number == 0 ? 1 : number) * 1000;
                number = 0;
            } else {
                return 0;
            }
        }
        total += section + number;
        return total;
    }

    private static int digitOf(char c) {
        switch (c) {
            case '零': return 0;
            case '一': return 1;
            case '二': return 2;
            case '三': return 3;
            case '四': return 4;
            case '五': return 5;
            case '六': return 6;
            case '七': return 7;
            case '八': return 8;
            case '九': return 9;
            default: return -1;
        }
    }

    /** 1900~2099 之间的裸数字更可能是年份，不当集号（"尚公主 2024" 不该被当成第 2024 集）。 */
    private static boolean looksLikeYear(int v) {
        return v >= 1900 && v <= 2099;
    }

    /** 集号显示成"第12集"，给提示语用。 */
    public static String episodeLabel(Ep ep) {
        if (ep == null || !ep.hasEpisode) return "";
        return "第" + ep.episode + "集";
    }

    private static int parseIntSafe(String s, int fallback) {
        if (s == null || s.isEmpty()) return fallback;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
