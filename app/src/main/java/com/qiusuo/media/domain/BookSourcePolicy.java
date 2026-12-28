package com.qiusuo.media.domain;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;

/**
 * 开源网络书库的规则（纯 Java、无 Android 依赖，可直接单测）。
 *
 * <p>只收「公有领域 / CC 授权 / 站方明确允许再分发」的书库，不做任何盗版书源：
 * <ul>
 *   <li>Project Gutenberg：公有领域，站点允许个人自由下载（Gutendex 是社区给它的公开 JSON 接口）</li>
 *   <li>Internet Archive 的 texts 集合：条目自带许可证字段，只收 public domain / CC</li>
 *   <li>中文维基文库：公有领域原文 + CC BY-SA，可自由复制</li>
 *   <li>Standard Ebooks：公有领域，排版精校，提供 OPDS 目录</li>
 * </ul>
 * 这里不联网，只负责拼地址、认格式、洗 HTML、起文件名，真正的请求在 data/OnlineBooks.kt。
 */
public final class BookSourcePolicy {

    public static final int SRC_GUTENBERG = 1;
    public static final int SRC_ARCHIVE_TEXTS = 2;
    public static final int SRC_WIKISOURCE_ZH = 3;
    public static final int SRC_STANDARD_EBOOKS = 4;

    /** 单本书上限：80MB。超过的不下载（PDF 图册能到几百 MB，手机存不下也没必要）。 */
    public static final long MAX_BOOK_BYTES = 80L * 1024 * 1024;

    private BookSourcePolicy() {
    }

    public static String label(int src) {
        switch (src) {
            case SRC_GUTENBERG: return "Project Gutenberg";
            case SRC_ARCHIVE_TEXTS: return "Internet Archive 图书";
            case SRC_WIKISOURCE_ZH: return "中文维基文库";
            case SRC_STANDARD_EBOOKS: return "Standard Ebooks";
            default: return "书库";
        }
    }

    /** 界面上必须把许可摆出来，用户一眼知道这本书为什么能下。 */
    public static String license(int src) {
        switch (src) {
            case SRC_GUTENBERG: return "公有领域（Gutenberg 许可）";
            case SRC_ARCHIVE_TEXTS: return "条目自带许可：公有领域 / CC";
            case SRC_WIKISOURCE_ZH: return "公有领域原文 / CC BY-SA";
            case SRC_STANDARD_EBOOKS: return "公有领域（CC0 排版）";
            default: return "许可见原站";
        }
    }

    /** 中文书库优先排在前面：用户是中文用户，英文书库当补充。 */
    public static int[] defaultSources() {
        return new int[]{SRC_WIKISOURCE_ZH, SRC_GUTENBERG, SRC_ARCHIVE_TEXTS};
    }

    public static String encode(String raw) {
        if (raw == null) return "";
        try {
            return URLEncoder.encode(raw.trim(), "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return raw.trim();
        }
    }

    /**
     * 搜索地址。query 空串表示「随便给我一批」（各库的首页/热门），不是错误。
     * page 从 1 开始，越界按 1 处理。
     */
    public static String searchUrl(int src, String query) {
        return searchUrl(src, query, 1);
    }

    public static String searchUrl(int src, String query, int page) {
        String q = query == null ? "" : query.trim();
        int p = page < 1 ? 1 : page;
        switch (src) {
            case SRC_GUTENBERG: {
                if (q.isEmpty()) return "https://gutendex.com/books?page=" + p;
                return "https://gutendex.com/books?search=" + encode(q) + "&page=" + p;
            }
            case SRC_ARCHIVE_TEXTS: {
                // 只查 texts；许可证字段必须是公有领域或 CC，宁可少收也不混进受版权保护的扫描本
                String core = q.isEmpty()
                        ? "mediatype:texts"
                        : "mediatype:texts AND (title:(" + q + ") OR creator:(" + q + ") OR description:(" + q + "))";
                String fq = core + " AND (licenseurl:*publicdomain* OR licenseurl:*creativecommons*"
                        + " OR collection:(gutenberg) OR collection:(opensource))";
                return "https://archive.org/advancedsearch.php?q=" + encode(fq)
                        + "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator"
                        + "&fl%5B%5D=language&fl%5B%5D=licenseurl&fl%5B%5D=year"
                        + "&rows=20&page=" + p + "&output=json";
            }
            case SRC_WIKISOURCE_ZH: {
                if (q.isEmpty()) {
                    // 空查询按「随机条目」取，省得像报错
                    return "https://zh.wikisource.org/w/api.php?action=query&list=random&rnnamespace=0&rnlimit=20&format=json&formatversion=2";
                }
                return "https://zh.wikisource.org/w/api.php?action=query&list=search&srsearch=" + encode(q)
                        + "&srlimit=20&srnamespace=0&format=json&formatversion=2";
            }
            case SRC_STANDARD_EBOOKS: {
                if (q.isEmpty()) return "https://standardebooks.org/ebooks";
                return "https://standardebooks.org/ebooks?query=" + encode(q);
            }
            default:
                return "";
        }
    }

    /** 维基文库正文（action=parse 的 HTML），用书名/条目名取。 */
    public static String wikisourceParseUrl(String page) {
        return "https://zh.wikisource.org/w/api.php?action=parse&page=" + encode(page)
                + "&prop=text&disableeditsection=1&format=json&formatversion=2";
    }

    /** Internet Archive 条目元数据：下载前用它找真实文件名（archive 的文件名不等于条目名）。 */
    public static String archiveMetaUrl(String identifier) {
        return "https://archive.org/metadata/" + encode(identifier);
    }

    public static String archiveDownloadUrl(String identifier, String fileName) {
        return "https://archive.org/download/" + encode(identifier) + "/" + encode(fileName);
    }

    /** Gutenberg 官方直链兜底：Gutendex 没给 formats 时按编号猜（官方长期支持这个写法）。 */
    public static String gutenbergEpubUrl(int id) {
        return "https://www.gutenberg.org/ebooks/" + id + ".epub.noimages";
    }

    /** 格式判定：mime → 扩展名。认不出来返回空串（界面上标「未知格式」，不硬下）。 */
    public static String extOfMime(String mime) {
        if (mime == null) return "";
        String m = mime.toLowerCase(Locale.ROOT);
        if (m.contains("epub")) return "epub";
        if (m.contains("pdf")) return "pdf";
        if (m.contains("text/plain")) return "txt";
        if (m.contains("x-mobipocket")) return "mobi";
        if (m.contains("html")) return "html";
        return "";
    }

    public static String extOfUrl(String url) {
        if (url == null) return "";
        String u = url.trim();
        int cut = u.length();
        int q = u.indexOf('?');
        if (q >= 0) cut = q;
        String p = u.substring(0, cut);
        int slash = p.lastIndexOf('/');
        String last = slash >= 0 ? p.substring(slash + 1) : p;
        int dot = last.lastIndexOf('.');
        if (dot < 0 || dot == last.length() - 1) return "";
        String ext = last.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ext.length() > 5 ? "" : ext;
    }

    /** 阅读器能吃：epub / txt / md / pdf；html 会被洗成 txt 再进阅读器。 */
    public static boolean isReadable(String ext) {
        if (ext == null) return false;
        String e = ext.toLowerCase(Locale.ROOT);
        return e.equals("epub") || e.equals("txt") || e.equals("md") || e.equals("pdf") || e.equals("html");
    }

    /** 界面上的格式标签：认不出来的格式要明确说打不开，别让用户白下。 */
    public static String formatLabel(String ext) {
        if (ext == null || ext.isEmpty()) return "未知格式";
        String e = ext.toLowerCase(Locale.ROOT);
        switch (e) {
            case "epub": return "EPUB";
            case "txt": return "TXT";
            case "md": return "Markdown";
            case "pdf": return "PDF";
            case "html": return "HTML（转文本读）";
            case "mobi": return "MOBI（本机打不开）";
            case "azw3": return "AZW3（本机打不开）";
            case "djvu": return "DjVu（本机打不开）";
            case "cbz": return "CBZ（本机打不开）";
            default: return e.toUpperCase(Locale.ROOT);
        }
    }

    public static String langLabel(String code) {
        if (code == null) return "";
        String c = code.trim().toLowerCase(Locale.ROOT);
        if (c.isEmpty()) return "";
        if (c.startsWith("zh")) return "中文";
        if (c.startsWith("en")) return "英语";
        if (c.startsWith("fr")) return "法语";
        if (c.startsWith("de")) return "德语";
        if (c.startsWith("ru")) return "俄语";
        if (c.startsWith("ja")) return "日语";
        if (c.startsWith("es")) return "西班牙语";
        if (c.equals("mul") || c.equals("und")) return "多语/未标";
        return c.length() > 3 ? c.substring(0, 3) : c;
    }

    /**
     * 洗 HTML 成纯文本：去脚本样式注释、把块级标签换行、解码实体、压空行。
     * 维基文库的正文是 HTML，洗完按「第X章 / 卷X」还能继续切章，所以不额外写转换器。
     */
    public static String stripHtml(String html) {
        if (html == null || html.isEmpty()) return "";
        String s = html;
        s = s.replaceAll("(?is)<script.*?</script>", " ");
        s = s.replaceAll("(?is)<style.*?</style>", " ");
        s = s.replaceAll("(?is)<!--.*?-->", " ");
        s = s.replaceAll("(?i)<br\\s*/?>", "\n");
        s = s.replaceAll("(?i)</(p|div|h[1-6]|li|tr|td|section|article|blockquote|table|ul|ol)>", "\n");
        s = s.replaceAll("(?s)<[^>]+>", "");
        s = decodeEntities(s);
        s = s.replace('\u00a0', ' ')
             .replace("\r\n", "\n").replace('\r', '\n');
        s = s.replaceAll("[\\t\\f]+", " ");
        // 维基的「[编辑]」小链去掉，留着读起来像毛刺
        s = s.replace("[编辑]", "");
        s = s.replaceAll("(?m)^[ \\u3000]+", "");
        s = s.replaceAll("(?m)[ \\u3000]+$", "");
        s = s.replaceAll("\\n{3,}", "\n\n");
        return s.trim();
    }

    /** 实体解码：常见命名实体 + 十进制/十六进制数字实体。 */
    public static String decodeEntities(String s) {
        if (s == null || s.indexOf('&') < 0) return s == null ? "" : s;
        String r = s.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .replace("&mdash;", "—")
                .replace("&ndash;", "–")
                .replace("&hellip;", "…")
                .replace("&ldquo;", "“")
                .replace("&rdquo;", "”")
                .replace("&lsquo;", "‘")
                .replace("&rsquo;", "’")
                .replace("&middot;", "·")
                .replace("&times;", "×");
        StringBuilder out = new StringBuilder(r.length());
        int i = 0;
        while (i < r.length()) {
            char c = r.charAt(i);
            if (c == '&') {
                int semi = r.indexOf(';', i + 1);
                if (semi > i + 1 && semi - i <= 9) {
                    String body = r.substring(i + 1, semi);
                    Integer cp = null;
                    try {
                        if (body.startsWith("#x") || body.startsWith("#X")) {
                            cp = Integer.parseInt(body.substring(2), 16);
                        } else if (body.startsWith("#")) {
                            cp = Integer.parseInt(body.substring(1));
                        }
                    } catch (NumberFormatException ignore) {
                        cp = null;
                    }
                    if (cp != null && cp > 0 && cp <= 0x10FFFF) {
                        out.appendCodePoint(cp);
                        i = semi + 1;
                        continue;
                    }
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** 文件名：去掉路径非法字符与控制符，限长，空标题给个兜底名字。 */
    public static String safeName(String raw) {
        if (raw == null) return "book";
        String s = raw.trim();
        if (s.isEmpty()) return "book";
        s = s.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", " ");
        s = s.replaceAll("\\s+", " ").trim();
        s = s.replaceAll("^[. ]+", "");
        if (s.isEmpty()) s = "book";
        if (s.length() > 60) s = s.substring(0, 60).trim();
        return s;
    }

    /** 下载前的体积闸：不知道大小返回 true（让下载自己去判），已知超限返回 false。 */
    public static boolean withinLimit(long bytes) {
        return bytes <= 0 || bytes <= MAX_BOOK_BYTES;
    }

    public static String tooLargeReason(long bytes) {
        if (bytes <= 0) return "";
        return "这本 " + (bytes / (1024 * 1024)) + "MB，超过手机端上限 " + (MAX_BOOK_BYTES / (1024 * 1024))
                + "MB（图册/巨型 PDF 不下），换个 EPUB 版本或去网页看";
    }
}
