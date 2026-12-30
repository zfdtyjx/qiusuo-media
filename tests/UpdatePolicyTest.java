package com.qiusuo.media.domain;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

/** 更新策略 + 互斥守卫 + 省流量差分更新 的电脑端单元测试（不依赖 Android / JUnit）。 */
public class UpdatePolicyTest {

    static int passed = 0, failed = 0;

    static void check(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    public static void main(String[] args) {
        System.out.println("== UpdatePolicy ==");
        check("版本比较 1.0.0 < 1.0.1", UpdatePolicy.cmpVersion("1.0.0", "1.0.1") < 0);
        check("版本比较 1.10.0 > 1.9.9", UpdatePolicy.cmpVersion("1.10.0", "1.9.9") > 0);
        check("版本比较 2.0 = 2.0.0", UpdatePolicy.cmpVersion("2.0", "2.0.0") == 0);

        String ins = "1.0.0";
        // 正常可用：清单 1.0.1 >= 最新包 1.0.0，基线=当前 1.0.0，minApp 1.0.0 <= 1.0.0
        check("正常轻量更新放行", UpdatePolicy.canUseWebUpdate("1.0.1", "1.0.0", "1.0.0", "1.0.0", ins, "1.0.0", 3));
        // 清单版本落后于最新安装包 -> 直接走完整包
        check("清单落后于最新包拒绝", !UpdatePolicy.canUseWebUpdate("1.0.1", "1.0.0", "1.0.0", "1.0.0", ins, "1.1.0", 3));
        // 基线不等于当前内容版本 -> 拒绝（避免中间版本叠加出错）
        check("基线不匹配拒绝", !UpdatePolicy.canUseWebUpdate("1.2.0", "1.0.1", "1.0.0", "1.0.0", ins, "1.2.0", 3));
        // 当前壳版本低于 minAppVersion -> 拒绝
        check("壳版本低于最低要求拒绝", !UpdatePolicy.canUseWebUpdate("1.0.1", "1.0.0", "1.1.0", "1.0.0", ins, "1.0.0", 3));
        // 已是最新 -> 拒绝
        check("已是最新不重复更新", !UpdatePolicy.canUseWebUpdate("1.0.0", "1.0.0", "1.0.0", "1.0.0", ins, "1.0.0", 3));
        // 空文件清单 -> 拒绝
        check("空清单拒绝", !UpdatePolicy.canUseWebUpdate("1.0.1", "1.0.0", "1.0.0", "1.0.0", ins, "1.0.0", 0));
        // 跨多版本：手机 1.0.0，最新包 2.0.0，清单 2.0.0 基线 1.0.0 且 minApp 1.0.0 -> 允许直达
        check("跨多版本直达最新", UpdatePolicy.canUseWebUpdate("2.0.0", "1.0.0", "1.0.0", "1.0.0", "1.0.0", "2.0.0", 5));
        String[] compat = new String[]{"1.7.30", "1.7.31", "1.7.32"};
        check("累计兼容基线 1.7.31 可一步到 1.7.33",
                UpdatePolicy.canUseWebUpdate("1.7.33", "1.7.32", "1.7.30", "1.7.31", "1.7.31", "1.7.33", 2, compat));
        check("累计兼容基线 1.7.30 可一步到 1.7.33",
                UpdatePolicy.canUseWebUpdate("1.7.33", "1.7.32", "1.7.30", "1.7.30", "1.7.30", "1.7.33", 2, compat));
        check("不在兼容列表的 1.7.29 拒绝增量",
                !UpdatePolicy.canUseWebUpdate("1.7.33", "1.7.32", "1.7.30", "1.7.29", "1.7.29", "1.7.33", 2, compat));
        check("旧缓存清单 1.7.29 不触发更新",
                !UpdatePolicy.canUseWebUpdate("1.7.29", "1.7.28", "1.7.28", "1.7.31", "1.7.31", "1.7.33", 2, compat));
        check("兼容基线下已是最新不重复更新",
                !UpdatePolicy.canUseWebUpdate("1.7.33", "1.7.32", "1.7.30", "1.7.33", "1.7.32", "1.7.33", 2, compat));

        System.out.println("== UpdatePolicy 实际下载量 / 差分判定 ==");
        check("合并包 5.11MB 时按合并包大小算流量",
                UpdatePolicy.actualTransferBytes(24128460L, 5356518L, true) == 5356518L);
        check("没有合并包时按清单文件合计",
                UpdatePolicy.actualTransferBytes(24128460L, 0L, false) == 24128460L);
        check("合并包 all=false 不按包体算",
                UpdatePolicy.actualTransferBytes(24128460L, 5356518L, false) == 24128460L);
        check("移动数据 10MB 阈值：实际 5.11MB 放行",
                UpdatePolicy.actualTransferBytes(24128460L, 5356518L, true) <= 10L * 1024L * 1024L);
        check("内容清单只有一个 all=true 合并包才合规",
                UpdatePolicy.hasSingleAllBundle(1, true, 5356518L));
        check("没有合并包不合规", !UpdatePolicy.hasSingleAllBundle(0, false, 0L));
        check("多个合并包不合规", !UpdatePolicy.hasSingleAllBundle(2, true, 5356518L));
        check("all=false 不合规", !UpdatePolicy.hasSingleAllBundle(1, false, 5356518L));
        check("合并包大小 0 不合规", !UpdatePolicy.hasSingleAllBundle(1, true, 0L));
        check("差分省 80% 且超过 1MB 可用",
                UpdatePolicy.shouldUseDelta(20L * 1024 * 1024, 100L * 1024 * 1024));
        check("差分省不到 1MB 不用",
                !UpdatePolicy.shouldUseDelta(50L * 1024 * 1024 - 1024 * 1024 + 1, 50L * 1024 * 1024));
        check("差分占比超过 85% 不用",
                !UpdatePolicy.shouldUseDelta(90L * 1024 * 1024, 100L * 1024 * 1024));
        check("差分比完整包还大不用",
                !UpdatePolicy.shouldUseDelta(101L * 1024 * 1024, 100L * 1024 * 1024));
        check("完整包为 0 不用差分",
                !UpdatePolicy.shouldUseDelta(1L, 0L));
        String shaA = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        String shaB = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
        check("差量旧基线：版本与 SHA-256 都匹配才可用",
                UpdatePolicy.matchesDeltaBase("1.7.47", shaA, "1.7.47", shaA));
        check("差量旧基线：版本相同但旧包 SHA 不同拒绝",
                !UpdatePolicy.matchesDeltaBase("1.7.47", shaA, "1.7.47", shaB));
        check("差量旧基线：版本不同拒绝",
                !UpdatePolicy.matchesDeltaBase("1.7.46", shaA, "1.7.47", shaA));
        check("差量旧基线：SHA 长度不对拒绝",
                !UpdatePolicy.matchesDeltaBase("1.7.47", "abc", "1.7.47", "abc"));

        System.out.println("== DeltaPatch 省流量差分补丁 ==");
        testDeltaPatch();

        System.out.println("== UpdateGuard ==");
        UpdateGuard g = new UpdateGuard();
        check("首次检查放行", g.tryEnter(UpdateGuard.CHECKING));
        check("连点检查被拒", !g.tryEnter(UpdateGuard.CHECKING));
        check("检查中下载被拒", !g.tryEnter(UpdateGuard.DOWNLOADING));
        check("busy 状态正确", g.isAnyBusy() && g.isBusy(UpdateGuard.CHECKING));
        g.exit(UpdateGuard.CHECKING);
        check("释放后恢复可用", !g.isAnyBusy() && g.tryEnter(UpdateGuard.UPDATING));

        // 异常路径：用 try/finally 保证释放
        UpdateGuard g2 = new UpdateGuard();
        boolean entered = g2.tryEnter(UpdateGuard.UPDATING);
        try {
            throw new RuntimeException("模拟下载异常");
        } catch (RuntimeException e) {
            // 捕获后 finally 释放
        } finally {
            g2.exit(UpdateGuard.UPDATING);
        }
        check("异常后 finally 释放", entered && !g2.isAnyBusy());
        check("异常释放后可再次进入", g2.tryEnter(UpdateGuard.UPDATING));
        g2.exit(UpdateGuard.UPDATING);

        // 取消路径
        UpdateGuard g3 = new UpdateGuard();
        g3.tryEnter(UpdateGuard.DOWNLOADING);
        check("下载中 busyLabel 正确", "正在下载安装包".equals(g3.busyLabel()));
        g3.exit(UpdateGuard.DOWNLOADING);
        check("取消释放后恢复", !g3.isAnyBusy() && g3.tryEnter(UpdateGuard.PROMPT_SHOWING));
        check("弹窗占用时检查被拒", !g3.tryEnter(UpdateGuard.CHECKING));
        g3.exit(UpdateGuard.PROMPT_SHOWING);

        // 并发：20 个线程同时抢，只允许 1 个成功
        final UpdateGuard g4 = new UpdateGuard();
        final int[] ok = {0};
        Thread[] ts = new Thread[20];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(new Runnable() {
                @Override public void run() { if (g4.tryEnter(UpdateGuard.CHECKING)) ok[0]++; }
            });
        }
        for (Thread t : ts) t.start();
        for (Thread t : ts) { try { t.join(); } catch (InterruptedException ignore) { } }
        check("20 线程并发只放行 1 个", ok[0] == 1);
        g4.exit(UpdateGuard.CHECKING);
        check("并发释放后恢复", g4.tryEnter(UpdateGuard.CHECKING));

        System.out.println("== UpdateProgressPolicy（进度必须看得见） ==");
        check("0 字节进度为 0", UpdateProgressPolicy.permille(0, 100) == 0);
        check("一半进度为 500", UpdateProgressPolicy.permille(50, 100) == 500);
        check("超出总量封顶 1000", UpdateProgressPolicy.permille(120, 100) == 1000);
        check("总量未知返回 0", UpdateProgressPolicy.permille(50, 0) == 0);
        check("千分比转百分比 12.5%", "12.5%".equals(UpdateProgressPolicy.percent(125)));
        check("千分比转百分比 100%", "100%".equals(UpdateProgressPolicy.percent(1000)));
        check("速度文本格式", UpdateProgressPolicy.speed(1048576L, 1000L).startsWith("1.0 MB/s"));
        check("首次进度必刷新", UpdateProgressPolicy.shouldEmit(0, 1000, 10, 100));
        check("150ms 内节流", !UpdateProgressPolicy.shouldEmit(1000, 1100, 10, 100));
        check("超过间隔刷新", UpdateProgressPolicy.shouldEmit(1000, 1200, 10, 100));
        check("下载完成当次必刷新", UpdateProgressPolicy.shouldEmit(1000, 1010, 100, 100));
        check("完成后 100% 至少停留 600ms", UpdateProgressPolicy.MIN_COMPLETION_HOLD_MS >= 600);
        check("阶段文案含百分比与速度", UpdateProgressPolicy.stageLine("正在下载", 50, 100, "1.0 MB/s").contains("50.0%")
                && UpdateProgressPolicy.stageLine("正在下载", 50, 100, "1.0 MB/s").contains("1.0 MB/s"));

        System.out.println("== OverlayReadyPolicy（覆盖层启动就绪/自动回滚） ==");
        check("待确认且未就绪且超时 10s 才回滚", OverlayReadyPolicy.shouldRollback(true, false, 10000L));
        check("未到 10s 不回滚", !OverlayReadyPolicy.shouldRollback(true, false, 9999L));
        check("已就绪不回滚", !OverlayReadyPolicy.shouldRollback(true, true, 20000L));
        check("没有待确认覆盖层不回滚", !OverlayReadyPolicy.shouldRollback(false, false, 20000L));
        check("appReady 后清除 pending", OverlayReadyPolicy.shouldMarkReady(true, true));
        check("无 pending 不重复标记", !OverlayReadyPolicy.shouldMarkReady(false, true));
        check("剩余等待时间正确", OverlayReadyPolicy.remainingMs(3000L) == 7000L);

        System.out.println("== MediaAssetPolicy（图片/视频素材采集准入） ==");
        check("svg 识别为图片", MediaAssetPolicy.KIND_IMAGE.equals(MediaAssetPolicy.kindOf("media/img/a.svg")));
        check("mp4 识别为视频", MediaAssetPolicy.KIND_VIDEO.equals(MediaAssetPolicy.kindOf("media/video/b.mp4")));
        check("js 识别为文本", MediaAssetPolicy.KIND_TEXT.equals(MediaAssetPolicy.kindOf("app.js")));
        check("exe 扩展名不在白名单", !MediaAssetPolicy.isAllowedExtension("app.exe"));
        check("相对路径安全", MediaAssetPolicy.safeRelativePath("media/img/a.png"));
        check(".. 穿越拒绝", !MediaAssetPolicy.safeRelativePath("media/../secret.png"));
        check("绝对路径拒绝", !MediaAssetPolicy.safeRelativePath("/etc/passwd"));
        check("图片 1MB 在限内", MediaAssetPolicy.withinSizeLimit(MediaAssetPolicy.KIND_IMAGE, 1048576L, MediaAssetPolicy.DEFAULT_IMAGE_MAX_BYTES, MediaAssetPolicy.DEFAULT_VIDEO_MAX_BYTES));
        check("图片 3MB 超限", !MediaAssetPolicy.withinSizeLimit(MediaAssetPolicy.KIND_IMAGE, 3L * 1024 * 1024, MediaAssetPolicy.DEFAULT_IMAGE_MAX_BYTES, MediaAssetPolicy.DEFAULT_VIDEO_MAX_BYTES));
        check("视频 4MB 在限内", MediaAssetPolicy.withinSizeLimit(MediaAssetPolicy.KIND_VIDEO, 4L * 1024 * 1024, MediaAssetPolicy.DEFAULT_IMAGE_MAX_BYTES, MediaAssetPolicy.DEFAULT_VIDEO_MAX_BYTES));
        check("视频 6MB 超限", !MediaAssetPolicy.withinSizeLimit(MediaAssetPolicy.KIND_VIDEO, 6L * 1024 * 1024, MediaAssetPolicy.DEFAULT_IMAGE_MAX_BYTES, MediaAssetPolicy.DEFAULT_VIDEO_MAX_BYTES));
        check("增量包 31MB 超阈值", MediaAssetPolicy.overPatchThreshold(31L * 1024 * 1024, MediaAssetPolicy.DEFAULT_PATCH_MAX_BYTES));
        check("视频非 Wi-Fi 需受限", MediaAssetPolicy.requiresWifiOnly(MediaAssetPolicy.KIND_VIDEO, true, false));
        check("图片非 Wi-Fi 不受限", !MediaAssetPolicy.requiresWifiOnly(MediaAssetPolicy.KIND_IMAGE, true, false));
        check("Wi-Fi 下视频不受限", !MediaAssetPolicy.requiresWifiOnly(MediaAssetPolicy.KIND_VIDEO, true, true));
        check("图片缺署名拒绝入库", !MediaAssetPolicy.hasProvenance(MediaAssetPolicy.KIND_IMAGE, "https://x", "CC0", ""));
        check("文本素材不强制来源", MediaAssetPolicy.hasProvenance(MediaAssetPolicy.KIND_TEXT, "", "", ""));
        check("合规素材预检通过", MediaAssetPolicy.validateAsset("media/img/a.svg", 1024L, "https://x", "公有领域", "FM 21-76", true, true) == null);
        check("缺授权素材预检报错", MediaAssetPolicy.validateAsset("media/video/b.mp4", 1024L, "", "", "", true, true) != null);
        check("超限素材预检报错", MediaAssetPolicy.validateAsset("media/video/b.mp4", 6L * 1024 * 1024, "https://x", "CC0", "署名", true, true) != null);

        System.out.println("== 结果：通过 " + passed + "，失败 " + failed + " ==");
        if (failed > 0) System.exit(1);
    }

    static void testDeltaPatch() {
        File dir = new File(System.getProperty("java.io.tmpdir"), "openstove-delta-test-" + System.nanoTime());
        dir.mkdirs();
        try {
            byte[] oldData = new byte[1536 * 1024];
            new Random(20261230L).nextBytes(oldData);
            // 新包：在 400KB 处插入 70KB，再改掉末尾 8KB，模拟“大部分没变、局部改动”。
            byte[] insert = new byte[70 * 1024];
            new Random(7L).nextBytes(insert);
            byte[] newData = new byte[oldData.length + insert.length];
            System.arraycopy(oldData, 0, newData, 0, 400 * 1024);
            System.arraycopy(insert, 0, newData, 400 * 1024, insert.length);
            System.arraycopy(oldData, 400 * 1024, newData, 400 * 1024 + insert.length,
                    oldData.length - 400 * 1024);
            for (int i = 0; i < 8 * 1024; i++) {
                newData[newData.length - 1 - i] ^= 0x5a;
            }
            File oldFile = new File(dir, "old.bin");
            File newFile = new File(dir, "new.bin");
            File deltaFile = new File(dir, "old-to-new.osdelta");
            File outFile = new File(dir, "out.bin");
            write(oldFile, oldData);
            write(newFile, newData);

            DeltaPatch.Result r = DeltaPatch.create(oldFile, newFile, deltaFile);
            check("差分补丁明显小于新包（< 60%）", deltaFile.length() < newData.length * 0.60);
            check("新包大部分块复用旧包", r.reusedChunks > 10);
            check("差分补丁头 chunk 数有效", r.chunkCount > 10);

            DeltaPatch.apply(oldFile, deltaFile, outFile);
            check("回放后大小一致", outFile.length() == newData.length);
            check("回放后 SHA-256 一致",
                    DeltaPatch.hex(DeltaPatch.sha256(outFile)).equals(DeltaPatch.hex(DeltaPatch.sha256(newFile))));
            check("回放后字节级一致", Arrays.equals(read(outFile), newData));

            // 旧包被换掉：必须拒绝，不能产出错误的新包。
            File wrongOld = new File(dir, "wrong-old.bin");
            byte[] wrong = oldData.clone();
            wrong[12345] ^= 0x01;
            write(wrongOld, wrong);
            File badOut = new File(dir, "bad-out.bin");
            boolean rejected = false;
            try { DeltaPatch.apply(wrongOld, deltaFile, badOut); } catch (IOException e) { rejected = true; }
            check("旧包哈希不符时拒绝应用", rejected && !badOut.exists());

            // 补丁尾部被篡改：必须拒绝，并清掉半成品输出。
            File badDelta = new File(dir, "bad.osdelta");
            byte[] deltaBytes = read(deltaFile);
            deltaBytes[deltaBytes.length - 1] ^= 0x01;
            write(badDelta, deltaBytes);
            boolean corruptedRejected = false;
            try { DeltaPatch.apply(oldFile, badDelta, badOut); } catch (IOException e) { corruptedRejected = true; }
            check("补丁被篡改时拒绝应用", corruptedRejected && !badOut.exists());

            // 新旧完全一样：补丁应只剩清单开销，回放仍一致。
            File sameDelta = new File(dir, "same.osdelta");
            File sameOut = new File(dir, "same-out.bin");
            DeltaPatch.Result same = DeltaPatch.create(oldFile, oldFile, sameDelta);
            check("相同文件补丁只含清单开销", same.patchDataSize == 0 && sameDelta.length() < 64 * 1024);
            DeltaPatch.apply(oldFile, sameDelta, sameOut);
            check("相同文件回放一致", Arrays.equals(read(sameOut), oldData));
        } catch (Exception e) {
            failed++;
            System.out.println("  FAIL  DeltaPatch 测试异常：" + e);
        } finally {
            deleteTree(dir);
        }
    }

    static void write(File f, byte[] data) throws IOException {
        FileOutputStream out = new FileOutputStream(f);
        try { out.write(data); } finally { out.close(); }
    }

    static byte[] read(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[(int) f.length()];
            int off = 0, n;
            while (off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0) off += n;
            return buf;
        } finally { in.close(); }
    }

    static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

}
