package com.qiusuo.media.domain;

/**
 * 视频横屏播放的屏幕方向规则（纯 Java，不依赖 Android，可电脑端单测）。
 * 只判断“当前该请求哪个方向 / 是否沉浸式 / 控制栏是否紧凑”，真正调用 Activity.requestedOrientation 的在 UI 层。
 */
public final class ScreenOrientationPolicy {
    private ScreenOrientationPolicy() { }

    /** 跟随系统（退出播放页后的默认状态）。 */
    public static final int MODE_FOLLOW_SYSTEM = 0;
    /** 锁定横屏（传感器自动选正/反横屏，手机倒过来也能看）。 */
    public static final int MODE_LANDSCAPE = 1;
    /** 锁定竖屏。 */
    public static final int MODE_PORTRAIT = 2;

    /**
     * 对应 Android ActivityInfo.SCREEN_ORIENTATION_* 的数值（故意写成纯数字，单测不引 Android 包）：
     * -1 = SCREEN_ORIENTATION_UNSPECIFIED
     *  6 = SCREEN_ORIENTATION_SENSOR_LANDSCAPE
     *  7 = SCREEN_ORIENTATION_SENSOR_PORTRAIT
     */
    public static final int ANDROID_UNSPECIFIED = -1;
    public static final int ANDROID_SENSOR_LANDSCAPE = 6;
    public static final int ANDROID_SENSOR_PORTRAIT = 7;

    /** 点一下“横屏/竖屏”按钮后切到哪个模式：当前不是横屏 → 锁横屏；当前是横屏 → 锁竖屏。 */
    public static int toggle(boolean currentlyLandscape) {
        return currentlyLandscape ? MODE_PORTRAIT : MODE_LANDSCAPE;
    }

    /** 退出播放页时统一恢复跟随系统，不把播放页的横屏锁定带到音乐页。 */
    public static int onExit() {
        return MODE_FOLLOW_SYSTEM;
    }

    /** 横屏播放时隐藏状态栏、导航栏（沉浸式全屏）；竖屏和跟随系统不隐藏。 */
    public static boolean shouldUseImmersive(int mode) {
        return mode == MODE_LANDSCAPE;
    }

    /** 按钮文案：没横屏时提示“横屏”，已经横屏时提示“竖屏”。 */
    public static String buttonLabel(boolean currentlyLandscape) {
        return currentlyLandscape ? "竖屏" : "横屏";
    }

    /** 横屏时上下控制栏用紧凑间距，少挡画面。 */
    public static boolean compactControls(boolean currentlyLandscape) {
        return currentlyLandscape;
    }

    /** 模式 → Android requestedOrientation 数值；未知模式一律回退 UNSPECIFIED（-1）。 */
    public static int toAndroidRequestedOrientation(int mode) {
        if (mode == MODE_LANDSCAPE) return ANDROID_SENSOR_LANDSCAPE;
        if (mode == MODE_PORTRAIT) return ANDROID_SENSOR_PORTRAIT;
        return ANDROID_UNSPECIFIED;
    }
}