# 求索影音 QiusuoMedia

音视频一体的安卓播放器：本地视频 + 本地音乐 + 开源在线（Internet Archive 的 CC/公共领域）+ 离线缓存。
UI 参照华为/荣耀音乐的「白底 + 红色主色 + 分组卡片 + 底部常驻播放栏」。

- 包名：`com.qiusuo.media`
- 技术栈：Kotlin · Jetpack Compose Material3 · AndroidX Media3（ExoPlayer + MediaSessionService）· VideoLAN libVLC 3.6.5（开源兜底引擎）· OkHttp · Coil
- 版本：1.8.1（versionCode 11）
- minSdk 24 / targetSdk 35 / compileSdk 35

## 功能

| 模块 | 能力 |
| --- | --- |
| 本地扫描 | MediaStore 双路扫描（视频/音频），文件名+容器+时长+分辨率打标，同目录同名外挂字幕自动匹配（.srt/.ass/.vtt） |
| 双引擎万能解码 | ExoPlayer 主引擎（硬解优先、后台播放）；VLC 开源兜底引擎（AVI / WMV / ASF / RM / RMVB / APE / 图形字幕），ExoPlayer 运行时解码失败自动切 VLC 续播，队列/播放模式/倍速/片头片尾跳过两个引擎一致 |
| 分类 | 维度：文件夹 / 时长段 / 清晰度 / 格式 / 来源（本地文件 / 离线缓存 / 在线开源）；维度内可按名称、时长、大小、添加时间、最近播放排序 |
| 连播 | 队列锁定「点播时的分类排序」，播放模式：顺序 / 列表循环 / 单曲循环 / 随机，列表循环＝一直播下去 |
| 播放记录与续播 | 自动记录播放次数、最近播放、播放进度（每 3 秒记一次＋暂停/退出时记）；首页「继续播放」带进度条；本地/缓存条目点播自动从上次位置续播（不足 15 秒或离结尾不足 10 秒从头，在线流不续播）。规则类 `ResumePolicy` |
| 视频跳片头片尾 | 可配置秒数（默认片头 15s、片尾 10s），仅视频、仅播放中生效，片尾触发直接跳下一条 |
| 横屏播放 | 视频页顶栏「横屏/竖屏」按钮：锁传感器横屏（正/反横屏随重力切换）或锁竖屏；横屏时隐藏状态栏/导航栏沉浸式全屏、控制栏收紧少挡画面；退出播放页恢复跟随系统（规则类 `domain/ScreenOrientationPolicy.java`） |
| 音乐播放 | 点底部迷你播放条进入全屏音乐播放页：上一首/播放暂停/下一首/进度拖动；播放模式四种一键切（顺序播放 / 列表循环 / 单曲循环 / 随机播放）；音效五档（标准 / 人声增强 / 臻享 / 动感低音 / 全景环绕），ExoPlayer 走系统 Equalizer+BassBoost+Virtualizer，VLC 引擎走 libVLC 自带均衡器，规则类 `domain/AudioEffectPolicy.java` |
| 在线开源 | Internet Archive advancedsearch + metadata；只保留 licenseurl 含 creativecommons / publicdomain 的条目 |
| 缓存 | HttpResumable 断点续传 → 大小校验 → 落 `filesDir/cache_media` → 入库为「离线缓存」，断网可检索播放 |
| 下载与删除 | 在线视频只支持在线播放、不提供下载；只有开源音乐可下载到本地（「只在 Wi-Fi 下缓存」开关生效；超出缓存上限按最久未用自动清理旧缓存）；「离线缓存管理」页显示缓存目录与每条完整存放地址（可长按复制），可逐条删除文件；本地库音乐行尾有删除按钮（系统确认后删文件并移出媒体库），正在播的条目被删会自动停播。规则类 `CacheDownloadPolicy` / `MediaDeletePolicy` |
| 更新 | GitHub 双仓：源码仓 `qiusuo-media` + 发布仓 `qiusuo-media-releases`；version.json 多源取最高版（raw + jsDelivr）；完整包断点续传 + 大小/SHA-256 校验 + 进度面板；启动自查 + 每 6 小时定时自查，全部走 `UpdateGuard` 互斥 |
| 界面修复 | 1.6.1 修复「设置」覆盖层少了不透明底色导致盖在「我的」页上画面文字重叠的问题（`SettingsScreen` 补 `.background(background)`） |
| 检查更新 | 1.6.1 版本清单四源（raw + jsDelivr 主/备用节点），小文本请求 4 秒连接/6 秒读超时快速失败；点「检查更新」立即提示「正在检查更新…」，四源全失败时明确告知原因 |
| 在线记录治理 | 1.7.0 本地库只显示本地文件与离线缓存，在线播放记录（sourceType=3）不再混进本地库/最近播放/统计；可删条目（音乐/离线缓存/在线记录，含在线视频）支持**左滑删除**+行尾垃圾桶，确认弹窗与列表行内都显示存放地址/链接；点播在线记录先按 archive.org 重新解析最新直链，解析失败明确提示原因并可删除；单测 196 → 202 项全过 |
| 成熟播放器对标 | 1.8.0 对标 VLC for Android / MX Player / One Player / 椒盐音乐补齐：视频手势（左竖滑亮度/右竖滑音量/横滑快进快退松手才跳/双击暂停）、控制层播放中 3.5 秒自动隐藏点画面唤出、画面比例三档（适应/铺满/裁剪）、**智能跳过片头片尾**（按本片标记→同文件夹剧集共用标记，播放页「设片头/设片尾/清标记」，没设过不瞎跳，`SkipMarkPolicy` 纯规则）、小窗点击恢复视频（已播完重播）、A-B 复读（音乐/视频通用）、睡眠定时（15/30/45/60/90 分倒计时 + 播完当前首再停）、音乐倍速 0.5x~2x；去掉每次启动自动全量扫描（仅首次自动扫，之后手动），扫描提示不盖视频；单测 215 → 221 |
| 轻量更新（web.json 资源覆盖层） | 侧车 `web.json.sha256`（sha256+size）逐文件校验 → 白名单键/64KB/禁 `..` → `UpdatePolicy.canUseWebUpdate` 三条件（清单版本≥最新安装包、基线=当前内容版本、满足 minAppVersion）→ 覆盖前备份上一版（只留一版）→ 写 `.pending` 重校验后落盘；UI `appReady()` 握手成功才生效并把 playDefaults（片头片尾/默认播放模式/默认倍速）、categorySortPreset（分类维度顺序）、mediaSources（在线源地址，仅 https 的 archive.org 域）真正应用；10 秒未握手回滚到上一版备份；APK 升级后旧覆盖层自动作废（绑定安装包版本） |

## 目录

```
app/src/main/java/com/qiusuo/media/
  domain/      纯 Java 规则类（零 Android 依赖，可电脑端单测；MediaDecodePolicy 负责 EXO/VLC 路由与回退，ScreenOrientationPolicy 负责横屏规则，AudioEffectPolicy 负责音效预设，CacheDownloadPolicy 负责在线下载限制，MediaDeletePolicy 负责删除方式判定，ResumePolicy 负责续播规则）
  data/        Model / MediaDb(SQLiteOpenHelper) / Scanner
  online/      ArchiveOrg 开源源解析
  playback/    PlaybackService（MediaSessionService + ExoPlayer）/ VlcEngine（libVLC 兜底引擎）/ AudioEffects（系统音效）
  update/      Updater（多源取最高版本、断点续传、SHA256）
  ui/          Compose 全部界面
```

## 开源组件（全部来自公开仓库 / Maven Central）

| 组件 | 来源 | 许可证 |
| --- | --- | --- |
| AndroidX Media3（ExoPlayer / MediaSession） | https://github.com/androidx/media | Apache-2.0 |
| VideoLAN libVLC（`org.videolan.android:libvlc-all:3.6.5`） | https://github.com/videolan/vlc-android | LGPL-2.1+ |
| OkHttp | https://github.com/square/okhttp | Apache-2.0 |
| Coil | https://github.com/coil-kt/coil | Apache-2.0 |
| Kotlin / Compose / Coroutines | https://github.com/JetBrains/kotlin | Apache-2.0 |

引擎分工：ExoPlayer 在 `PlaybackService`（MediaSessionService）里跑完整后台播放链路；VLC 在 `playback/VlcEngine.kt` 里做进程内兜底，只对 ExoPlayer 吃不下的条目或解码失败时启用。

## 构建

需要 JDK 17 + Android SDK（platform 35 / build-tools 35.0.0），路径用环境变量给，不写死在 `gradle.properties` 里：

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
gradle -p . :app:assembleRelease
```

- `gradle.properties` 按 4GB 内存的云主机调的（`-Xmx1792m`、不开并行）；本机内存大可自行调回 `-Xmx3584m`、`org.gradle.parallel=true`。
- 只打 `arm64-v8a`：libvlc 每个 ABI 的 so 约 38~43MB，双 ABI 的 APK 约 103MB，超过 GitHub 单文件 100MB 上限；1.1.0 起 APK 只支持 64 位手机（约 65MB）。确有 32 位老机需求时，在 `app/build.gradle.kts` 的 `abiFilters` 加回 `armeabi-v7a`，并改用 GitHub Release 附件分发 APK。
- `libvlc-all:3.6.5` 传递依赖老版 fragment，会触发 lint 致命错误 `InvalidFragmentVersionForActivityResult`，已显式加 `androidx.fragment:fragment-ktx:1.8.5` 覆盖。
- 签名：`keystore.properties`（不入库）+ `qiusuo-release.jks`（不入库）。

## 测试

```bash
javac -encoding UTF-8 -d out/domain app/src/main/java/com/qiusuo/media/domain/{UpdateGuard,UpdatePolicy,UpdateProgressPolicy,OverlayReadyPolicy,MediaDecodePolicy,CacheBudgetPolicy,MediaClassifyPolicy,WebOverlayPolicy,ScreenOrientationPolicy,AudioEffectPolicy,CacheDownloadPolicy,MediaDeletePolicy,ResumePolicy}.java
javac -encoding UTF-8 -cp out/domain -d out/domain tests/MediaDomainPolicyTest.java
java -cp out/domain com.qiusuo.media.domain.MediaDomainPolicyTest
```

当前 196 项全过（输出见 `tests/test-output.txt`）。

## 发版

1. 改 `app/build.gradle.kts` 的 versionCode/versionName；
2. 构建 → 校验 APK（大小 + SHA256）；
3. 推源码到 `qiusuo-media`，推 APK 与 version.json 到 `qiusuo-media-releases`；
4. `curl` 验证 raw 清单与 APK 均 200、大小与 SHA256 一致后，才对外给链接。

## 边界

- 不做盗版曲库分发，在线源只收 CC/公共领域；
- 缓存仅个人离线，不提供导出、分享、二次分发；
- 无广告、无内购、无账号体系。
