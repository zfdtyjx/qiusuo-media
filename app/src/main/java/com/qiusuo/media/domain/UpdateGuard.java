package com.qiusuo.media.domain;

import java.util.HashSet;

/**
 * 异步操作全局互斥守卫（纯 Java，无 Android 依赖，可电脑端单测）。
 * 同一时间只允许一个检查更新/下载/更新/弹窗；连点只放行第一个；必须 try/finally 释放。
 */
public final class UpdateGuard {

    public static final String CHECKING = "checking";
    public static final String DOWNLOADING = "downloading";
    public static final String UPDATING = "updating";
    public static final String PROMPT_SHOWING = "promptShowing";

    private final HashSet<String> busy = new HashSet<String>();

    public synchronized boolean tryEnter(String op) {
        if (op == null || op.length() == 0) return false;
        if (!busy.isEmpty()) return false;
        busy.add(op);
        return true;
    }

    public synchronized void exit(String op) {
        busy.remove(op);
    }

    public synchronized boolean isBusy(String op) {
        return busy.contains(op);
    }

    public synchronized boolean isAnyBusy() {
        return !busy.isEmpty();
    }

    public synchronized String busyOp() {
        return busy.isEmpty() ? null : busy.iterator().next();
    }

    public synchronized void reset() {
        busy.clear();
    }

    public synchronized String busyLabel() {
        String op = busyOp();
        if (op == null) return "";
        if (CHECKING.equals(op)) return "正在检查更新";
        if (DOWNLOADING.equals(op)) return "正在下载安装包";
        if (UPDATING.equals(op)) return "正在轻量更新";
        if (PROMPT_SHOWING.equals(op)) return "更新提示正在显示";
        return "正在处理中";
    }
}
