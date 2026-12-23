# 1.8.5 (versionCode 15) — 2026-12-23

## 更新的两处硬故障
1. **点「下载并安装」毫无反应**：`UpdateDialog` 的确认按钮先 `clearNewVersion()` 再 `downloadUpdate()`，
   而 `downloadUpdate()` 从 `newVersion` 取版本信息，此时已是 null，直接 return。
   结果既不弹进度也不发请求。改为 `downloadUpdate(info)` 显式传参，先下载再关弹窗。
2. **点「检查更新」毫无反应**：
   - jsDelivr 镜像用了 `@main` 路径，命中分支级长缓存，实测返回 1.1.0 / 1.6.0 旧清单，
     手机上 raw 不通时就被旧清单判成「已是最新」。
   - 四源是 for 循环串行，每源 4s 连接 + 6s 读取，最坏 40 秒才有结果，而提示只有 2.6 秒 toast。
   改为六源并行（raw + jsDelivr 三节点 + gh-proxy + ghproxy.net，jsDelivr 全部不带 @main），
   最坏约 6 秒；检查状态常驻显示（设置页 / 我的页），查完自动弹六源明细（成败、版本、耗时、错误）；
   失败给「浏览器打开」跳发布页。

## 其他
- 完整包下载改为多源换源重试（raw → gh-proxy → ghproxy.net），断点续传保留。
- 安装包残留：每次启动清空 `cacheDir/update`，下载新版前也清别版残留。
- `web.json` / `web.json.sha256` 镜像地址去掉 `@main`。
- 单测 222 项全过，签名同前。
