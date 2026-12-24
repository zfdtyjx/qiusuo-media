# 1.8.6 (versionCode 16) — 2026-12-24

## 在线源"看不出是什么"的修正
- `OnlineTrack` 增加 `desc / year / subjects / thumbUrl`；`ArchiveOrg.search` 的 fl 增加
  `description / year / subject / runtime`，并解析 runtime（`1:36:00`、`96:00`、`96 min` 三种写法）。
- 封面用 Internet Archive 官方缩略图服务 `https://archive.org/services/img/{identifier}`，不需要 key。
- 新增纯 Java 策略类 `MediaTagPolicy`（domain）：约 80 个英文主题词 → 中文标签（含包含匹配取最长，
  `Film Noir` 不会命中 `silent`），外加 `durationText` / `metaLine` / `preview`。
- 在线列表改成带封面卡片：左封面（失败退回类型图标）+ 标题 + 「年份 · 中文类型 · 时长 · 作者」+ 两行简介。
- 不做联网翻译：实测 MyMemory 当日 429、Google gtx 接口连不通，硬挂会重演"点了没反应"。
- 在线页标签改为「老电影·纪录片」「老唱片·广播」，并注明这是公有领域老片库、不是当下新剧。

## 校验
- 单测 228 项全过（新增 6 项 MediaTagPolicy）。
- APK 68055001 字节，sha256 `913878ee…d393`，线上 raw 下载复算一致。
