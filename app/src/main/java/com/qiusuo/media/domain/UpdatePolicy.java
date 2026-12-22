package com.qiusuo.media.domain;

/**
 * 更新策略（纯 Java，无 Android 依赖）。手机端无论落后多少版本，只走“直达线上最新版本”。
 */
public final class UpdatePolicy {
    private UpdatePolicy() { }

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

    public static boolean canUseWebUpdate(String webVersion, String baselineVersion, String minAppVersion,
                                          String currentWebVersion, String installedVersion,
                                          String latestApkVersion, int fileCount) {
        if (fileCount <= 0) return false;
        if (webVersion == null || webVersion.length() == 0) return false;
        if (baselineVersion == null || baselineVersion.length() == 0) return false;
        if (latestApkVersion != null && latestApkVersion.length() > 0
                && cmpVersion(webVersion, latestApkVersion) < 0) return false;
        if (minAppVersion != null && minAppVersion.length() > 0
                && cmpVersion(minAppVersion, installedVersion) > 0) return false;
        if (cmpVersion(webVersion, currentWebVersion) <= 0) return false;
        return cmpVersion(baselineVersion, currentWebVersion) == 0;
    }
}
