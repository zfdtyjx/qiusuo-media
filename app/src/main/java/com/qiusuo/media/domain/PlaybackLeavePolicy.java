package com.qiusuo.media.domain;

/**
 * 离开播放界面时的处理规则（纯策略，无 Android 依赖，可单测）。
 *
 * 规则来源：用户要求「不管什么情况，只要切换了界面就暂停播放视频，而不是换到别的界面了视频还在播放」。
 * 边界：音乐/音频不在此列——音乐就是要能退到后台继续听，否则和用户日常用法冲突。
 */
public final class PlaybackLeavePolicy {

    /** 媒体种类：与库里的 MediaItem.kind 一致，1=音乐 2=视频。 */
    public static final int KIND_AUDIO = 1;
    public static final int KIND_VIDEO = 2;

    private PlaybackLeavePolicy() {
    }

    /**
     * 退出播放页（返回键、左上角关闭、切底部页签）时是否要暂停。
     * 只有视频要暂停；音乐、音频继续后台播放。
     */
    public static boolean pauseOnLeave(int kind) {
        return kind == KIND_VIDEO;
    }

    /**
     * 从小窗/迷你播放条点回播放页时，是否要把离开时暂停的视频自动续播。
     * 视频续播（用户点小窗的意图就是接着看）；音乐本来就没停，不需要额外动作。
     */
    public static boolean resumeOnReopen(int kind) {
        return kind == KIND_VIDEO;
    }

    /** 离开时的提示语，空串表示不提示。 */
    public static String leaveHint(int kind) {
        return kind == KIND_VIDEO ? "视频已暂停，点底部小窗继续播放" : "";
    }

    /** 底部页签切换时是否要暂停当前播放：规则同离开播放页。 */
    public static boolean pauseOnTabSwitch(int kind) {
        return kind == KIND_VIDEO;
    }
}
