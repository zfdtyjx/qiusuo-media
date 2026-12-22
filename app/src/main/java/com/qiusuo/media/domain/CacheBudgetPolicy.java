package com.qiusuo.media.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 缓存预算与淘汰策略（纯 Java，无 Android 依赖）。
 * 额度 = min(配置上限, 磁盘剩余 + 已用 - 保留)；只淘汰非固定非播放中的最久未用条目；
 * 完成校验必须大小 + SHA-256 一致（未提供哈希的条目走 size_only 降级，不许冒充已校验）。
 */
public final class CacheBudgetPolicy {
    private CacheBudgetPolicy() { }

    public static final long DEFAULT_MAX_BYTES = 8L * 1024 * 1024 * 1024;
    public static final long DEFAULT_RESERVE_BYTES = 1024L * 1024 * 1024;
    public static final long MIN_VALID_BYTES = 64L * 1024;

    public static final class Entry {
        public final String id;
        public final long sizeBytes;
        public final long lastAccessMs;
        public final boolean pinned;
        public final boolean playing;

        public Entry(String id, long sizeBytes, long lastAccessMs, boolean pinned, boolean playing) {
            this.id = id;
            this.sizeBytes = sizeBytes;
            this.lastAccessMs = lastAccessMs;
            this.pinned = pinned;
            this.playing = playing;
        }
    }

    public static long effectiveMax(long configuredMax, long diskFreeBytes, long cacheUsedBytes, long reserveBytes) {
        if (configuredMax <= 0) return 0;
        long diskRoom = diskFreeBytes + Math.max(0, cacheUsedBytes) - Math.max(0, reserveBytes);
        if (diskRoom <= 0) return 0;
        return Math.min(configuredMax, diskRoom);
    }

    public static boolean canAdmit(long fileSize, long configuredMax, long diskFreeBytes, long cacheUsedBytes, long reserveBytes) {
        if (fileSize < MIN_VALID_BYTES) return false;
        long used = Math.max(0, cacheUsedBytes);
        long max = effectiveMax(configuredMax, diskFreeBytes, used, reserveBytes);
        if (used + fileSize > max) return false;
        return diskFreeBytes - Math.max(0, reserveBytes) >= fileSize;
    }

    public static List<String> planEviction(List<Entry> entries, long needBytes, long configuredMax, long cacheUsedBytes) {
        if (needBytes <= 0 || configuredMax <= 0) return null;
        long used = Math.max(0, cacheUsedBytes);
        long mustFree = Math.max(0, used + needBytes - configuredMax);
        List<Entry> candidates = new ArrayList<Entry>();
        if (entries != null) {
            for (Entry e : entries) {
                if (e == null || e.sizeBytes <= 0) continue;
                if (e.pinned || e.playing) continue;
                candidates.add(e);
            }
        }
        Collections.sort(candidates, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                return Long.compare(a.lastAccessMs, b.lastAccessMs);
            }
        });
        List<String> out = new ArrayList<String>();
        long freed = 0;
        for (Entry e : candidates) {
            if (freed >= mustFree) break;
            out.add(e.id);
            freed += e.sizeBytes;
        }
        if (freed < mustFree) return null;
        return out;
    }

    public static boolean verifyCompleted(long expectSize, String expectSha256, long actualSize, String actualSha256) {
        if (expectSize <= 0 || actualSize != expectSize) return false;
        if (expectSha256 == null || actualSha256 == null) return false;
        String want = expectSha256.trim();
        String got = actualSha256.trim();
        if (want.length() != 64 || got.length() != 64) return false;
        return want.equalsIgnoreCase(got);
    }

    public static boolean isValidSha256(String hex) {
        if (hex == null) return false;
        String s = hex.trim();
        if (s.length() != 64) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!ok) return false;
        }
        return true;
    }
}
