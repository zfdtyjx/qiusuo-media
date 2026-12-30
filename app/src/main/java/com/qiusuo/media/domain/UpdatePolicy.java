package com.qiusuo.media.domain;

/**
 * 更新策略（纯 Java，不依赖 Android，方便在电脑上做单元测试）。
 *
 * 目标：手机端无论落后多少个版本，都只走“直接到最新版本”这一条路：
 *  - 轻量内容清单必须就是当前最新版本（不能落后于最新安装包，否则会先把用户带到旧版本）；
 *  - 清单的基线版本必须和手机当前内容版本一致；清单显式声明的
 *    compatibleBaselines（累计差异基线）也视为匹配，用于跳过中间版本一步到最新；
 *  - 壳版本必须满足 minAppVersion。
 */
public final class UpdatePolicy {
    private UpdatePolicy() { }

    /** 差分包至少要比完整包省 1MB 才值得走差分。 */
    public static final long DEFAULT_MIN_DELTA_SAVING_BYTES = 1024L * 1024L;
    /** 差分包最多占完整包 85%，省不到 15% 就直接下完整包。 */
    public static final double DEFAULT_MAX_DELTA_RATIO = 0.85d;

    /**
     * 计算一次更新真正要下载的字节数：单包全量 bundle 存在时以压缩包大小为准，
     * 否则按清单逐文件合计。静默更新流量阈值和弹窗里的“需下载 xx MB”都必须用这个值，
     * 不能用逻辑文件总大小（比如 24MB 的 data.js + 图片打成 5MB 合并包，实际只下 5MB）。
     */
    public static long actualTransferBytes(long manifestTotalBytes, long bundleBytes, boolean bundleAll) {
        if (bundleAll && bundleBytes > 0) return bundleBytes;
        if (manifestTotalBytes > 0) return manifestTotalBytes;
        return bundleBytes > 0 ? bundleBytes : 0;
    }

    /**
     * 内容轻量清单是否只有一个 all=true 合并包。上传端只传它、手机端只下它；
     * 多个碎片包或没有全量包都不符合内容更新规范。
     */
    public static boolean hasSingleAllBundle(int bundleCount, boolean firstAll, long bundleBytes) {
        return bundleCount == 1 && firstAll && bundleBytes > 0;
    }

    /** 差分补丁是否值得用：必须比完整包小，且省够字节数与比例。 */
    public static boolean shouldUseDelta(long deltaBytes, long fullBytes) {
        return shouldUseDelta(deltaBytes, fullBytes,
                DEFAULT_MIN_DELTA_SAVING_BYTES, DEFAULT_MAX_DELTA_RATIO);
    }

    public static boolean shouldUseDelta(long deltaBytes, long fullBytes,
                                         long minSavingBytes, double maxDeltaRatio) {
        if (deltaBytes <= 0 || fullBytes <= 0) return false;
        if (deltaBytes >= fullBytes) return false;
        if (fullBytes - deltaBytes < Math.max(0L, minSavingBytes)) return false;
        double ratio = maxDeltaRatio <= 0 ? DEFAULT_MAX_DELTA_RATIO : maxDeltaRatio;
        return deltaBytes <= fullBytes * ratio;
    }

    /**
     * 差量补丁的旧基线是否匹配本机安装包：版本号一致且旧包真实 SHA-256 一致。
     * 只比版本号不够，换签名/改包后同版本号的旧包不能拿来合成。
     */
    public static boolean matchesDeltaBase(String fromVersion, String fromSha256,
                                           String installedVersion, String installedApkSha256) {
        if (fromVersion == null || installedVersion == null) return false;
        if (fromSha256 == null || installedApkSha256 == null) return false;
        if (fromSha256.length() != 64 || installedApkSha256.length() != 64) return false;
        return cmpVersion(fromVersion, installedVersion) == 0
                && fromSha256.equalsIgnoreCase(installedApkSha256);
    }

    public static int cmpVersion(String a, String b) {
        String[] x = (a == null ? "0" : a).split("[.\\-]");
        String[] y = (b == null ? "0" : b).split("[.\\-]");
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int xi = 0, yi = 0;
            try { xi = i < x.length ? Integer.parseInt(x[i].replaceAll("[^0-9]", "")) : 0; } catch (Exception ignore) { }
            try { yi = i < y.length ? Integer.parseInt(y[i].replaceAll("[^0-9]", "")) : 0; } catch (Exception ignore) { }
            if (xi != yi) return xi > yi ? 1 : -1;
        }
        return 0;
    }

    /**
     * 能否用轻量内容更新一步跳到最新（只认单一基线）。
     */
    public static boolean canUseWebUpdate(String webVersion, String baselineVersion, String minAppVersion,
                                          String currentWebVersion, String installedVersion,
                                          String latestApkVersion, int fileCount) {
        return canUseWebUpdate(webVersion, baselineVersion, minAppVersion, currentWebVersion,
                installedVersion, latestApkVersion, fileCount, null);
    }

    /**
     * 能否用轻量内容更新一步跳到最新，额外允许清单声明的累计兼容基线。
     *
     * @param compatibleBaselines 清单从最老基线到最新版本累计生成的差异文件所覆盖的版本列表；
     *                            必须由发布脚本按真实文件对比生成，不能手工乱填。
     */
    public static boolean canUseWebUpdate(String webVersion, String baselineVersion, String minAppVersion,
                                          String currentWebVersion, String installedVersion,
                                          String latestApkVersion, int fileCount,
                                          String[] compatibleBaselines) {
        if (fileCount <= 0) return false;
        if (webVersion == null || webVersion.length() == 0) return false;
        if (baselineVersion == null || baselineVersion.length() == 0) return false;
        // 清单版本落后于最新安装包：这是旧版增量，不能拿来更新，直接走最新完整包
        if (latestApkVersion != null && latestApkVersion.length() > 0
                && cmpVersion(webVersion, latestApkVersion) < 0) return false;
        // 当前安装包不满足最低要求：不能走轻量更新
        if (minAppVersion != null && minAppVersion.length() > 0
                && cmpVersion(minAppVersion, installedVersion) > 0) return false;
        // 已经是最新内容，不重复更新
        if (cmpVersion(webVersion, currentWebVersion) <= 0) return false;
        // 精确基线匹配
        if (cmpVersion(baselineVersion, currentWebVersion) == 0) return true;
        // 累计差异基线匹配（发布脚本保证 files 是从最老基线到最新的完整差异集）
        if (compatibleBaselines != null) {
            for (String b : compatibleBaselines) {
                if (b != null && b.length() > 0 && cmpVersion(b, currentWebVersion) == 0) return true;
            }
        }
        return false;
    }
}