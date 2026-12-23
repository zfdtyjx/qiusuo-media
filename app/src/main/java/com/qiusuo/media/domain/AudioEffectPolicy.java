package com.qiusuo.media.domain;

/**
 * 音效预设规则（纯 Java，不依赖 Android，可电脑端单测）。
 *
 * 5 个预设：标准（原声）/ 人声增强 / 臻享 / 动感低音 / 全景环绕。
 * 三段增益单位 millibel（100 = 1dB）：低音 ≤250Hz、中频 250~2500Hz、高音 >2500Hz；
 * bassBoost / virtualizerStrength 是 Android 系统音效 API 的 0..1000 强度。
 * UI 层（AudioEffects.kt / VlcEngine）只负责把这里的数值喂给 Equalizer / BassBoost / Virtualizer / libVLC 均衡器。
 */
public final class AudioEffectPolicy {
    private AudioEffectPolicy() { }

    public static final String PRESET_STANDARD = "standard";
    public static final String PRESET_VOCAL = "vocal";
    public static final String PRESET_ZUNXIANG = "zunxiang";
    public static final String PRESET_BASS = "bass";
    public static final String PRESET_IMMERSIVE = "immersive";

    /** 音效页展示顺序。 */
    public static final String[] PRESET_IDS = {
            PRESET_STANDARD, PRESET_VOCAL, PRESET_ZUNXIANG, PRESET_BASS, PRESET_IMMERSIVE
    };

    public static final int LOW_MAX_HZ = 250;
    public static final int HIGH_MIN_HZ = 2500;
    public static final int MAX_STRENGTH = 1000;

    public static boolean isKnown(String id) {
        if (id == null) return false;
        for (String p : PRESET_IDS) {
            if (p.equals(id)) return true;
        }
        return false;
    }

    /** 未知/空 id 一律回退「标准」，避免脏配置导致没声音。 */
    public static String normalizeId(String id) {
        return isKnown(id) ? id : PRESET_STANDARD;
    }

    public static String label(String id) {
        switch (normalizeId(id)) {
            case PRESET_VOCAL: return "人声增强";
            case PRESET_ZUNXIANG: return "臻享";
            case PRESET_BASS: return "动感低音";
            case PRESET_IMMERSIVE: return "全景环绕";
            default: return "标准";
        }
    }

    public static String summary(String id) {
        switch (normalizeId(id)) {
            case PRESET_VOCAL: return "人声靠前、高频提亮，听歌听播客更清楚";
            case PRESET_ZUNXIANG: return "暖声宽场：低频更足、高频更透，声场更开阔";
            case PRESET_BASS: return "动感低音：鼓点和贝斯更有劲";
            case PRESET_IMMERSIVE: return "全景环绕：虚拟立体声场，包围感更强（需手机支持虚拟环绕）";
            default: return "原汁原味，不做音染";
        }
    }

    /** 音效按钮点一下切到下一个预设（循环）。 */
    public static String next(String id) {
        String cur = normalizeId(id);
        for (int i = 0; i < PRESET_IDS.length; i++) {
            if (PRESET_IDS[i].equals(cur)) return PRESET_IDS[(i + 1) % PRESET_IDS.length];
        }
        return PRESET_STANDARD;
    }

    /** 标准＝不开任何系统音效。 */
    public static boolean isEnabled(String id) {
        return !PRESET_STANDARD.equals(normalizeId(id));
    }

    /** 三段均衡增益：[低音, 中频, 高音]，单位 millibel。 */
    public static int[] bandGainsMb(String id) {
        switch (normalizeId(id)) {
            case PRESET_VOCAL: return new int[]{150, 400, 150};
            case PRESET_ZUNXIANG: return new int[]{350, 300, 350};
            case PRESET_BASS: return new int[]{650, 0, 100};
            case PRESET_IMMERSIVE: return new int[]{250, 100, 450};
            default: return new int[]{0, 0, 0};
        }
    }

    /** 低音增强强度 0..1000（0 = 不开）。 */
    public static int bassBoostStrength(String id) {
        switch (normalizeId(id)) {
            case PRESET_ZUNXIANG: return 450;
            case PRESET_BASS: return 700;
            case PRESET_IMMERSIVE: return 350;
            default: return 0;
        }
    }

    /** 虚拟环绕（全景）强度 0..1000（0 = 不开）。 */
    public static int virtualizerStrength(String id) {
        switch (normalizeId(id)) {
            case PRESET_ZUNXIANG: return 350;
            case PRESET_IMMERSIVE: return 850;
            default: return 0;
        }
    }

    /** 按频段取增益：≤250Hz 用低音，<2500Hz 用中频，其余用高音。 */
    public static int gainMbForFrequencyHz(int lowMb, int midMb, int highMb, int freqHz) {
        if (freqHz <= LOW_MAX_HZ) return lowMb;
        if (freqHz < HIGH_MIN_HZ) return midMb;
        return highMb;
    }

    /** 按频段取增益（预设版）。 */
    public static int gainMbForFrequencyHz(String id, int freqHz) {
        int[] g = bandGainsMb(id);
        return gainMbForFrequencyHz(g[0], g[1], g[2], freqHz);
    }
}