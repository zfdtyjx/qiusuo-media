package com.qiusuo.media.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 在线开源条目的「看得懂」策略（纯 Java，无 Android 依赖，可电脑端单测）。
 *
 * 问题：Internet Archive 这类源给的标题、主题、简介全是英文，用户看到一串英文标题
 * 根本不知道是什么东西。这里把常见的英文主题/类型词翻成中文，并把「年份 · 类型 · 时长 · 作者」
 * 拼成一行小字，让条目在没有封面的情况下也能判断大概是什么。
 *
 * 只做词表映射，不做网络翻译：外部免费翻译接口实测会 429 / 503（MyMemory 当日额度用尽、
 * Google gtx 连不通），挂上去就会变成"点了没反应"，所以这里一律离线处理，查不到就返回空。
 */
public final class MediaTagPolicy {

    /** 英文主题词 → 中文标签。键统一小写，匹配时按包含关系找最长命中。 */
    private static final Map<String, String> TAGS = new LinkedHashMap<>();

    static {
        // 类型
        TAGS.put("horror", "恐怖");
        TAGS.put("comedy", "喜剧");
        TAGS.put("drama", "剧情");
        TAGS.put("western", "西部");
        TAGS.put("science fiction", "科幻");
        TAGS.put("sci-fi", "科幻");
        TAGS.put("fantasy", "奇幻");
        TAGS.put("animation", "动画");
        TAGS.put("cartoon", "动画");
        TAGS.put("anime", "动画");
        TAGS.put("documentary", "纪录");
        TAGS.put("newsreel", "新闻纪录片");
        TAGS.put("news", "新闻");
        TAGS.put("silent film", "默片");
        TAGS.put("silent", "默片");
        TAGS.put("film noir", "黑色电影");
        TAGS.put("noir", "黑色电影");
        TAGS.put("thriller", "惊悚");
        TAGS.put("mystery", "悬疑");
        TAGS.put("detective", "侦探");
        TAGS.put("adventure", "冒险");
        TAGS.put("action", "动作");
        TAGS.put("romance", "爱情");
        TAGS.put("musical", "歌舞");
        TAGS.put("music", "音乐");
        TAGS.put("war", "战争");
        TAGS.put("crime", "犯罪");
        TAGS.put("gangster", "黑帮");
        TAGS.put("family", "家庭");
        TAGS.put("children", "儿童");
        TAGS.put("kids", "儿童");
        TAGS.put("short film", "短片");
        TAGS.put("short", "短片");
        TAGS.put("feature", "长片");
        TAGS.put("serial", "系列剧");
        TAGS.put("classic", "经典");
        TAGS.put("vintage", "老片");
        TAGS.put("experimental", "实验片");
        TAGS.put("educational", "教育片");
        TAGS.put("instructional", "教学片");
        TAGS.put("industrial", "工业资料");
        TAGS.put("advertising", "广告片");
        TAGS.put("commercial", "广告片");
        TAGS.put("propaganda", "宣传片");
        TAGS.put("religious", "宗教");
        TAGS.put("sports", "体育");
        TAGS.put("travel", "旅行");
        TAGS.put("nature", "自然");
        TAGS.put("science", "科普");
        TAGS.put("history", "历史");
        TAGS.put("biography", "传记");
        TAGS.put("poetry", "诗歌");
        TAGS.put("lecture", "讲座");
        TAGS.put("interview", "访谈");
        TAGS.put("concert", "音乐会");
        // 音乐细分
        TAGS.put("jazz", "爵士");
        TAGS.put("blues", "布鲁斯");
        TAGS.put("rock", "摇滚");
        TAGS.put("classical", "古典");
        TAGS.put("folk", "民谣");
        TAGS.put("country", "乡村");
        TAGS.put("hip hop", "嘻哈");
        TAGS.put("electronic", "电子");
        TAGS.put("orchestra", "管弦乐");
        TAGS.put("piano", "钢琴");
        TAGS.put("guitar", "吉他");
        TAGS.put("organ", "管风琴");
        TAGS.put("opera", "歌剧");
        TAGS.put("choir", "合唱");
        TAGS.put("radio", "广播");
        TAGS.put("audiobook", "有声书");
        TAGS.put("spoken word", "朗读");
        TAGS.put("soundtrack", "原声");
        TAGS.put("78rpm", "78 转唱片");
        TAGS.put("lp", "黑胶");
    }

    private MediaTagPolicy() {
    }

    /** 单个主题词翻中文；未知返回空串（不硬凑，避免瞎标）。 */
    public static String labelOf(String subject) {
        if (subject == null) return "";
        String s = subject.toLowerCase(Locale.US).trim();
        if (s.isEmpty()) return "";
        String best = "";
        int bestLen = 0;
        for (Map.Entry<String, String> e : TAGS.entrySet()) {
            String k = e.getKey();
            if (s.equals(k)) return e.getValue();
            if (s.contains(k) && k.length() > bestLen) {
                best = e.getValue();
                bestLen = k.length();
            }
        }
        return best;
    }

    /** 一批主题词 → 中文标签，去重、丢弃未识别，最多 max 个。 */
    public static List<String> labels(List<String> subjects, int max) {
        List<String> out = new ArrayList<>();
        if (subjects == null || max <= 0) return out;
        for (String s : subjects) {
            String l = labelOf(s);
            if (l.isEmpty() || out.contains(l)) continue;
            out.add(l);
            if (out.size() >= max) break;
        }
        return out;
    }

    /** 时长：不显示 0，超过 1 小时按「1 小时 36 分」，否则「36 分钟」。 */
    public static String durationText(long ms) {
        if (ms <= 0) return "";
        long totalMin = Math.round(ms / 60000.0);
        if (totalMin <= 0) return "不到 1 分钟";
        if (totalMin < 60) return totalMin + " 分钟";
        long h = totalMin / 60;
        long m = totalMin % 60;
        return m == 0 ? (h + " 小时") : (h + " 小时 " + m + " 分");
    }

    /**
     * 卡片第二行：年份 · 类型标签 · 时长 · 作者。
     * 没有的段直接跳过；全空返回空串（界面只显示许可信息）。
     */
    public static String metaLine(String year, List<String> subjects, long durationMs, String creator) {
        StringBuilder sb = new StringBuilder();
        if (year != null && !year.trim().isEmpty()) sb.append(year.trim());
        List<String> ls = labels(subjects, 2);
        for (String l : ls) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(l);
        }
        String d = durationText(durationMs);
        if (!d.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(d);
        }
        if (creator != null && !creator.trim().isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(creator.trim());
        }
        return sb.toString();
    }

    /** 简介压成一行预览：去标签、折叠空白、截断到 max 字并补省略号。 */
    public static String preview(String desc, int max) {
        if (desc == null) return "";
        String s = desc.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        if (s.isEmpty() || max <= 0) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max) + "…";
    }
}
