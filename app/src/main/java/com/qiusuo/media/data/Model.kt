package com.qiusuo.media.data

/** 统一媒体条目：本地音乐 / 本地视频 / 离线缓存 / 在线开源，共用一张表。 */
data class MediaItem(
    val id: Long = 0,
    val kind: Int,                          // 1 音乐 2 视频（MediaClassifyPolicy）
    val sourceType: Int = 1,                // 1 本地文件 2 离线缓存 3 在线
    val title: String,
    val artist: String = "",
    val album: String = "",
    val path: String,                       // 可播放 URI：content:// 或 file:// 或 https://
    val folder: String = "",
    val size: Long = 0,
    val durationMs: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val container: String = "",
    val qualityTag: String = "",
    val durationBucket: String = "",
    val lossless: Boolean = false,
    val engine: String = "EXO",             // 解析路由结果：EXO / VLC（见 MediaDecodePolicy）
    val coverPath: String = "",
    val subtitlePath: String = "",
    val favorite: Boolean = false,
    val lastPlayed: Long = 0,
    val playCount: Int = 0,
    val lastPositionMs: Long = 0,
    val parseStatus: String = "OK",
    val searchBlob: String = ""
) {
    val isVideo: Boolean get() = kind == 2
}

/** 在线开源条目（Internet Archive 等）。 */
data class OnlineTrack(
    val identifier: String,
    val title: String,
    val creator: String = "",
    val license: String = "",
    val video: Boolean = true,
    val downloads: Long = 0,
    val streamUrl: String = "",
    val ext: String = "mp4",
    val durationMs: Long = 0
)

enum class PlayMode(val label: String) {
    ORDER("顺序播放"),
    LOOP_ALL("列表循环"),
    LOOP_ONE("单曲循环"),
    SHUFFLE("随机播放");

    companion object {
        fun of(name: String?): PlayMode = values().firstOrNull { it.name == name } ?: LOOP_ALL
    }
}

/** 分类维度：全部 + 各维度值（文件夹/时长段/清晰度/格式/来源）。 */
data class Category(val dim: String, val value: String) {
    val label: String
        get() = when (dim) {
            "all" -> "全部"
            "folder" -> value
            "duration" -> value
            "quality" -> value
            "format" -> value
            "source" -> value
            else -> value
        }
}

enum class SortBy(val label: String) {
    NAME("名称"),
    DURATION("时长"),
    SIZE("大小"),
    ADDED("添加时间"),
    PLAYED("最近播放");

    companion object {
        fun of(name: String?): SortBy = values().firstOrNull { it.name == name } ?: ADDED
    }
}
