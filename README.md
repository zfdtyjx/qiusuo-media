# 求索影音 QiusuoMedia

音视频一体的安卓播放器：本地视频 + 本地音乐 + 开源在线（Internet Archive 的 CC/公共领域）+ 离线缓存。
UI 参照华为/荣耀音乐的「白底 + 红色主色 + 分组卡片 + 底部常驻播放栏」。

- 包名：`com.qiusuo.media`
- 技术栈：Kotlin · Jetpack Compose Material3 · AndroidX Media3（ExoPlayer + MediaSessionService）· OkHttp · Coil
- 版本：1.0.0（versionCode 1）
- minSdk 24 / targetSdk 35 / compileSdk 35

## 功能

| 模块 | 能力 |
| --- | --- |
| 本地扫描 | MediaStore 双路扫描（视频/音频），文件名+容器+时长+分辨率打标，同目录同名外挂字幕自动匹配（.srt/.ass/.vtt） |
| 分类 | 维度：文件夹 / 时长段 / 清晰度 / 格式 / 来源；维度内可按名称、时长、大小、添加时间、最近播放排序 |
| 连播 | 队列锁定「点播时的分类排序」，播放模式：顺序 / 列表循环 / 单曲循环 / 随机，列表循环＝一直播下去 |
| 视频跳片头片尾 | 可配置秒数（默认片头 15s、片尾 10s），仅视频、仅播放中生效，片尾触发直接跳下一条 |
| 在线开源 | Internet Archive advancedsearch + metadata；只保留 licenseurl 含 creativecommons / publicdomain 的条目 |
| 缓存 | HttpResumable 断点续传 → 大小校验 → 落 `filesDir/cache_media` → 入库为「离线缓存」，断网可检索播放 |
| 更新 | GitHub 双仓：源码仓 `qiusuo-media` + 发布仓 `qiusuo-media-releases`；version.json 版本清单、web.json 资源热更新 |

## 目录

```
app/src/main/java/com/qiusuo/media/
  domain/      纯 Java 规则类（零 Android 依赖，可电脑端单测）
  data/        Model / MediaDb(SQLiteOpenHelper) / Scanner
  online/      ArchiveOrg 开源源解析
  playback/    PlaybackService（MediaSessionService + ExoPlayer）
  update/      Updater（多源取最高版本、断点续传、SHA256）
  ui/          Compose 全部界面
```

## 构建

```powershell
$env:ANDROID_HOME="D:\Android"
& D:\gradle\gradle-8.13\bin\gradle.bat -p "G:\求索影音" :app:assembleRelease
```

签名：`keystore.properties`（不入库）+ `qiusuo-release.jks`（不入库）。

## 发版

1. 改 `app/build.gradle.kts` 的 versionCode/versionName；
2. 构建 → 校验 APK（大小 + SHA256）；
3. 推源码到 `qiusuo-media`，推 APK 与 version.json 到 `qiusuo-media-releases`；
4. `curl` 验证 raw 清单与 APK 均 200、大小与 SHA256 一致后，才对外给链接。

## 边界

- 不做盗版曲库分发，在线源只收 CC/公共领域；
- 缓存仅个人离线，不提供导出、分享、二次分发；
- 无广告、无内购、无账号体系。
