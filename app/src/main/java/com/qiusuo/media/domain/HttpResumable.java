package com.qiusuo.media.domain;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 通用断点续传下载（纯 Java，无 Android 依赖）。
 * .part 文件多少字节就带 Range: bytes=N- 续传；302 跳转每次重带 Range；206 追加、200 覆盖、416 直接返回。
 */
public class HttpResumable {

    public interface Cb {
        boolean cancelled();
        void progress(long got, long total, long resumedFrom);
    }

    public static void fetch(String srcUrl, File part, long expectTotal, String userAgent, Cb cb) throws Exception {
        long existing = part.exists() ? part.length() : 0;
        if (expectTotal > 0 && existing > expectTotal) { part.delete(); existing = 0; }
        if (expectTotal > 0 && existing == expectTotal) return;
        long resumedFrom = existing;
        HttpURLConnection c = null;
        FileOutputStream fos = null;
        try {
            String u = srcUrl;
            int hop = 0;
            long totalFromRange = -1;
            boolean append = false;
            while (true) {
                URL url = new URL(u);
                c = (HttpURLConnection) url.openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", userAgent == null ? "QiusuoMedia" : userAgent);
                if (existing > 0) c.setRequestProperty("Range", "bytes=" + existing + "-");
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect(); c = null;
                    if (loc == null || ++hop > 6) throw new Exception("跳转失败 HTTP " + code);
                    u = loc.startsWith("http") ? loc : new URL(url, loc).toString();
                    continue;
                }
                if (code == 206) {
                    append = existing > 0;
                    String cr = c.getHeaderField("Content-Range");
                    if (cr != null && cr.indexOf('/') > 0) {
                        try { totalFromRange = Long.parseLong(cr.substring(cr.indexOf('/') + 1).trim()); } catch (Exception ignore) { }
                    }
                    break;
                }
                if (code == 200) {
                    append = false; existing = 0; resumedFrom = 0;
                    break;
                }
                if (code == 416 && existing > 0) {
                    c.disconnect(); c = null;
                    return;
                }
                throw new Exception("HTTP " + code);
            }
            long total = totalFromRange > 0 ? totalFromRange
                    : (existing > 0 ? existing + Math.max(0, c.getContentLength()) : c.getContentLength());
            InputStream in = c.getInputStream();
            fos = new FileOutputStream(part, append);
            byte[] buf = new byte[64 * 1024];
            long got = existing;
            cb.progress(got, total, resumedFrom);
            int n;
            while ((n = in.read(buf)) > 0) {
                if (cb.cancelled()) throw new Exception("已取消");
                fos.write(buf, 0, n);
                got += n;
                cb.progress(got, total, resumedFrom);
            }
            in.close();
            fos.flush(); fos.close(); fos = null;
        } finally {
            try { if (fos != null) fos.close(); } catch (Exception ignore) { }
            if (c != null) c.disconnect();
        }
    }
}
