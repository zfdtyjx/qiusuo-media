package com.qiusuo.media.domain;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 电子书：认类型、猜编码、切章节、生成建议检索词、算阅读进度。
 * 纯 Java，不依赖 Android，全部逻辑可单测（tests/BookPolicyTest.java）。
 */
public final class BookPolicy {
    private BookPolicy() { }

    public static final int KIND_BOOK = 3;

    /** 能在 App 里直接打开的类型。 */
    public static final String TYPE_PDF = "PDF";
    public static final String TYPE_EPUB = "EPUB";
    public static final String TYPE_TXT = "TXT";
    public static final String TYPE_HTML = "HTML";
    /** 只列出、暂不能打开的类型（没有内置解析器，如实标出来，不假装能读）。 */
    public static final String TYPE_UNSUPPORTED = "其它";

    private static final Set<String> BOOK_EXT = new LinkedHashSet<>(List.of(
        "epub", "pdf", "txt", "md", "markdown", "html", "htm", "xhtml",
        "mobi", "azw", "azw3", "cbz", "cbr", "djvu", "chm", "rtf", "doc", "docx", "odt", "fb2", "fbz"
    ));

    private static final Set<String> OPENABLE_EXT = new LinkedHashSet<>(List.of(
        "epub", "pdf", "txt", "md", "markdown", "html", "htm", "xhtml"
    ));

    /** 单本上限：超过就别往内存里整本读，直接跳过并提示。 */
    public static final long MAX_OPEN_BYTES = 120L * 1024 * 1024;
    /** 纯文本超过这个大小只读前 8MB（再大手机扛不住）。 */
    public static final long MAX_TEXT_BYTES = 8L * 1024 * 1024;

    public static String extOf(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static boolean isBook(String name) {
        return BOOK_EXT.contains(extOf(name));
    }

    public static boolean canOpen(String name) {
        return OPENABLE_EXT.contains(extOf(name));
    }

    /** 显示用的类型标签：PDF / EPUB / TXT / HTML / 其它。 */
    public static String typeLabel(String name) {
        String e = extOf(name);
        if ("pdf".equals(e)) return TYPE_PDF;
        if ("epub".equals(e)) return TYPE_EPUB;
        if ("txt".equals(e)) return TYPE_TXT;
        if ("md".equals(e) || "markdown".equals(e)) return "TXT";
        if ("html".equals(e) || "htm".equals(e) || "xhtml".equals(e)) return TYPE_HTML;
        return TYPE_UNSUPPORTED;
    }

    /** 标题：去掉扩展名，下划线换空格，压缩连续空白。 */
    public static String titleOf(String fileName) {
        if (fileName == null || fileName.isEmpty()) return "未命名";
        String n = fileName;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = n.replace('_', ' ').replace('\u3000', ' ').trim().replaceAll("\\s{2,}", " ");
        return n.isEmpty() ? "未命名" : n;
    }

    // ---------- 编码 ----------

    /** 按 BOM 与前 64KB 的 UTF-8 合法性猜编码；猜不出当 GB18030（中文老书最常见）。 */
    public static String guessCharset(byte[] head) {
        if (head == null || head.length == 0) return "UTF-8";
        if (head.length >= 3 && (head[0] & 0xFF) == 0xEF && (head[1] & 0xFF) == 0xBB && (head[2] & 0xFF) == 0xBF) {
            return "UTF-8";
        }
        if (head.length >= 2 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xFE) return "UTF-16LE";
        if (head.length >= 2 && (head[0] & 0xFF) == 0xFE && (head[1] & 0xFF) == 0xFF) return "UTF-16BE";
        int zero = 0;
        for (int i = 0; i < head.length; i++) if (head[i] == 0) zero++;
        if (zero > head.length / 4) return "UTF-16LE";
        return validUtf8(head) ? "UTF-8" : "GB18030";
    }

    /** 严格校验 UTF-8 序列，用来分辨「UTF-8 中文」和「GBK 中文」。 */
    public static boolean validUtf8(byte[] b) {
        int i = 0;
        while (i < b.length) {
            int c = b[i] & 0xFF;
            if (c < 0x80) { i++; continue; }
            int need;
            if ((c & 0xE0) == 0xC0) need = 1;
            else if ((c & 0xF0) == 0xE0) need = 2;
            else if ((c & 0xF8) == 0xF0) need = 3;
            else return false;
            if (i + need >= b.length) return true; // 结尾截断不算错
            for (int k = 1; k <= need; k++) {
                if ((b[i + k] & 0xC0) != 0x80) return false;
            }
            i += need + 1;
        }
        return true;
    }

    /** 编码是否被当前运行环境认识（防止 GB18030 在个别机器上抛异常）。 */
    public static boolean charsetAvailable(String name) {
        try {
            return Charset.isSupported(name);
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- 章节 ----------

    private static final Pattern CHAPTER = Pattern.compile(
        "^\\s*(?:第\\s*[0-9０-９一二三四五六七八九十百千零〇两]{1,6}\\s*[章节節回卷篇部集])\\s*([^\\n]{0,40})$"
    );
    private static final Pattern CHAPTER_EN = Pattern.compile(
        "^\\s*(?:Chapter|CHAPTER|Part|PART)\\s+[0-9IVXLCivxlc]{1,6}\\b\\s*([^\\n]{0,40})$"
    );
    private static final Pattern SPECIAL = Pattern.compile(
        "^\\s*(序言?|前言|引言|楔子|后记|後記|尾声|尾聲|结语|結語|附录[0-9一二三四五六七八九十A-Za-z]{0,3}|目\\s*录|簡介|简介|导读)\\s*$"
    );

    /** 一行是否像章节标题（短、没有句号、不是正文长句）。 */
    public static boolean isChapterLine(String line) {
        if (line == null) return false;
        String t = line.trim();
        if (t.isEmpty() || t.length() > 40) return false;
        if (t.endsWith("。") || t.endsWith(".") && t.length() > 24) return false;
        if (t.contains("。") && t.length() > 20) return false;
        return CHAPTER.matcher(t).matches() || CHAPTER_EN.matcher(t).matches() || SPECIAL.matcher(t).matches();
    }

    /** 章节标题归一化：去掉首尾空白、合并内部空白，用作目录与建议检索词。 */
    public static String normalizeHeading(String line) {
        if (line == null) return "";
        String t = line.trim().replace('\u3000', ' ').replaceAll("\\s{2,}", " ");
        return t.length() > 60 ? t.substring(0, 60) : t;
    }

    /**
     * 把一段纯文本切成章节。返回 [标题, 起始偏移] 的列表，第一项固定是「开头」（偏移 0）。
     * 一行都没有识别出来也返回「开头」一项，保证目录不是空白。
     */
    public static List<String[]> splitChapters(String text) {
        List<String[]> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            out.add(new String[] {"开头", "0"});
            return out;
        }
        out.add(new String[] {"开头", "0"});
        int pos = 0;
        while (pos < text.length()) {
            int nl = text.indexOf('\n', pos);
            int end = nl < 0 ? text.length() : nl;
            String line = text.substring(pos, end);
            if (isChapterLine(line)) {
                String h = normalizeHeading(line);
                if (!h.isEmpty() && !"开头".equals(h)) out.add(new String[] {h, String.valueOf(pos)});
            }
            if (nl < 0) break;
            pos = nl + 1;
        }
        return out;
    }

    // ---------- 建议检索词 ----------

    private static final Set<String> STOP = new LinkedHashSet<>(List.of(
        "的", "了", "和", "与", "是", "在", "有", "我", "你", "他", "她", "它", "这", "那", "不", "也", "就", "都", "而",
        "the", "and", "for", "with", "that", "this", "from", "you", "are", "was", "were", "his", "her", "not", "but"
    ));

    /**
     * 生成「建议检索词」：章节标题（去掉“第X章”前缀）优先，其次正文高频中文词/英文词。
     * 最多 12 个，长度 2~12 字，去重，保持出现顺序。
     */
    public static List<String> suggestKeys(String bookTitle, List<String[]> chapters, String sampleText) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        if (bookTitle != null) {
            String t = bookTitle.trim();
            if (t.length() >= 2 && t.length() <= 12) keys.add(t);
        }
        if (chapters != null) {
            for (String[] c : chapters) {
                String h = c[0];
                if (h == null) continue;
                String stripped = h.replaceAll("^第\\s*[0-9０-９一二三四五六七八九十百千零〇两]{1,6}\\s*[章节節回卷篇部集]\\s*", "")
                                  .replaceAll("^(Chapter|CHAPTER|Part|PART)\\s+[0-9IVXLCivxlc]{1,6}\\s*", "")
                                  .trim();
                String k = firstClause(stripped);
                if (k.length() >= 2 && k.length() <= 12) keys.add(k);
                if (keys.size() >= 12) break;
            }
        }
        if (keys.size() < 12 && sampleText != null && !sampleText.isEmpty()) {
            for (Map.Entry<String, Integer> e : freqWords(sampleText).entrySet()) {
                if (keys.size() >= 12) break;
                String w = e.getKey();
                if (w.length() >= 2 && w.length() <= 12) keys.add(w);
            }
        }
        return new ArrayList<>(keys);
    }

    /** 取第一个分句（按空格、逗号、顿号、破折号切开），过长的标题只留前半句好点。 */
    public static String firstClause(String s) {
        if (s == null) return "";
        String t = s.trim();
        for (String sep : new String[] {" ", "，", ",", "、", "：", ":", "—", "-", "（", "("}) {
            int i = t.indexOf(sep);
            if (i > 0) t = t.substring(0, i).trim();
        }
        return t.length() > 12 ? t.substring(0, 12) : t;
    }

    /** 粗粒度词频：中文按 2 字切、英文按单词，过滤停用词；返回前 30 个。 */
    public static Map<String, Integer> freqWords(String text) {
        Map<String, Integer> freq = new LinkedHashMap<>();
        if (text == null) return freq;
        String sample = text.length() > 20000 ? text.substring(0, 20000) : text;
        Matcher en = Pattern.compile("[A-Za-z]{3,}").matcher(sample);
        while (en.find()) {
            String w = en.group().toLowerCase(Locale.ROOT);
            if (STOP.contains(w)) continue;
            freq.merge(w, 1, Integer::sum);
        }
        Matcher zh = Pattern.compile("[\\u4e00-\\u9fa5]{2,4}").matcher(sample);
        while (zh.find()) {
            String w = zh.group();
            if (w.length() == 4) w = w.substring(0, 2);
            if (STOP.contains(w)) continue;
            freq.merge(w, 1, Integer::sum);
        }
        List<Map.Entry<String, Integer>> list = new ArrayList<>(freq.entrySet());
        list.sort((a, b) -> b.getValue() - a.getValue());
        LinkedHashMap<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < list.size() && i < 30; i++) out.put(list.get(i).getKey(), list.get(i).getValue());
        return out;
    }

    // ---------- 进度 ----------

    /** 阅读进度百分比：按字符偏移算（TXT/EPUB），PDF 传 页号/总页。 */
    public static int percent(long position, long total) {
        if (total <= 0) return 0;
        if (position <= 0) return 0;
        if (position >= total) return 100;
        return (int) Math.min(100, Math.max(1, position * 100 / total));
    }

    /** EPUB 章节进度落在第几章（0 起），超界夹住。 */
    public static int chapterIndex(int spineIndex, int spineCount) {
        if (spineCount <= 0) return 0;
        if (spineIndex < 0) return 0;
        return Math.min(spineIndex, spineCount - 1);
    }

    /** 搜索结果里高亮片段：命中词前后各留 window 字，压掉换行。 */
    public static String snippet(String text, int index, int window) {
        if (text == null || index < 0 || index >= text.length()) return "";
        int from = Math.max(0, index - window);
        int to = Math.min(text.length(), index + window);
        String s = text.substring(from, to).replace('\n', ' ').replace('\r', ' ');
        return (from > 0 ? "…" : "") + s + (to < text.length() ? "…" : "");
    }

    /** 文本按固定字数分块时的总块数（阅读器按块懒加载，避免一次塞 8MB 进 UI）。 */
    public static int chunkCount(int textLength, int chunkSize) {
        if (textLength <= 0 || chunkSize <= 0) return 0;
        return (textLength + chunkSize - 1) / chunkSize;
    }

    // ---------- 自动归类（按名称，不靠人工选文件夹） ----------

    /** 卷/册/部/集后缀，用来把同一本书的不同卷归到一组。 */
    private static final Pattern VOL_TAIL = Pattern.compile(
        "[\\s_\\-—·]*(第?[0-9一二三四五六七八九十百]+[卷册部集篇辑]|卷[0-9一二三四五六七八九十]+|[上中下][册卷部篇]|vol\\.?\\s*[0-9ivx]+|part\\s*[0-9ivx]+)\\s*$",
        Pattern.CASE_INSENSITIVE);

    /** 尾部纯序号：(1) （2） [3] - 4 _5 */
    private static final Pattern ORD_TAIL = Pattern.compile(
        "[\\s_\\-—·]*[\\(（\\[【]?[0-9]{1,3}[\\)）\\]】]?\\s*$");

    /** 书名里的版本/日期尾巴：v1.2、2020、2024版、修订版、第2版。 */
    private static final Pattern VER_TAIL = Pattern.compile(
        "[\\s_\\-—·]*(v?[0-9]+(\\.[0-9]+)+|(19|20)[0-9]{2}\\s*年?(版)?|第?[0-9一二三四五六七八九十]+版|修订版|增补版|新版|珍藏版|插图版)\\s*$",
        Pattern.CASE_INSENSITIVE);

    /**
     * 同一本书的归类键：去掉扩展名、卷册号、尾部序号、版本年份之后的书名。
     * 例：「起重机械电气维修 上册.pdf」「起重机械电气维修(2).pdf」都归到「起重机械电气维修」。
     */
    public static String seriesKey(String fileName) {
        String n = titleOf(fileName);
        if (n.isEmpty()) return "未分类";
        // 反复剥尾巴（顺序可能混着来：上册(2)、第2版 2020）
        for (int i = 0; i < 4; i++) {
            String before = n;
            n = n.replaceAll("\\([0-9]{1,3}\\)$", "").replaceAll("（[0-9一二三四五六七八九十]{1,3}）$", "").trim();
            n = VOL_TAIL.matcher(n).replaceAll("").trim();
            n = ORD_TAIL.matcher(n).replaceAll("").trim();
            n = VER_TAIL.matcher(n).replaceAll("").trim();
            if (n.equals(before)) break;
        }
        n = n.replaceAll("[\\s_\\-—·]+$", "").trim();
        return n.isEmpty() ? titleOf(fileName) : n;
    }

    /** 主题标签（按书名关键词猜）：一本讲起重电气的书自动挂到「起重机械·电气」这组。 */
    public static String topicTag(String name) {
        String s = (name == null ? "" : name).toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return "";
        // 标准/规范先判：一堆 GB、规程集中成一组最好找，比按“起重”分散更实用
        if (containsAny(s, "标准", "规范", "规程", "gb", "gb/t", "验收", "技术条件", "code")) return "标准规范";
        if (containsAny(s, "起重", "吊装", "门机", "塔机", "塔吊", "桥机", "起重机", "crane", "hoist")) return "起重机械";
        if (containsAny(s, "电气", "电工", "配电", "变频", "plc", "自动化", "控制柜", "接线", "电机", "electric")) return "电气自动化";
        if (containsAny(s, "手册", "指南", "教程", "入门", "实战", "大全", "百科", "速查", "handbook", "guide")) return "手册指南";
        if (containsAny(s, "小说", "文学", "故事", "散文", "诗集", "游记", "novel")) return "小说文学";
        if (containsAny(s, "英语", "english", "词汇", "单词", "语法", "词典", "字典", "汉英", "英汉", "dictionary")) return "外语工具";
        if (containsAny(s, "童话", "绘本", "儿童", "小学", "初中", "高中", "教材", "课本", "试卷", "习题")) return "教材教辅";
        if (containsAny(s, "中医", "养生", "健康", "医学", "药", "急救", "健身", "运动")) return "健康医学";
        if (containsAny(s, "编程", "代码", "算法", "python", "java", "kotlin", "c++", "数据库", "linux", "计算机", "it")) return "计算机";
        if (containsAny(s, "历史", "哲学", "经济", "管理", "法律", "心理", "社会")) return "人文社科";
        if (containsAny(s, "水电站", "水电", "施工", "工程", "机电", "安装", "检修", "维护", "安全")) return "工程施工";
        return "";
    }

    private static boolean containsAny(String s, String... keys) {
        for (String k : keys) if (s.contains(k)) return true;
        return false;
    }

    /**
     * 书架上的归组名：先看主题标签，认不出来就看真实目录名，再不行按文件类型兜。
     * 全部自动判断，用户不用选文件夹也不用手动分类。
     */
    public static String groupOf(String fileName, String folder) {
        String tag = topicTag(titleOf(fileName) + " " + (folder == null ? "" : folder));
        if (!tag.isEmpty()) return tag;
        if (folder != null && !folder.trim().isEmpty() && !"0".equals(folder.trim())) return folder.trim();
        String t = typeLabel(fileName);
        return t.isEmpty() ? "未分类" : t + " 文档";
    }
}
