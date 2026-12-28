# 维护者指南

本页面向需要继续开发或发布新版本的维护者。安装、升级和使用应用请阅读 [项目主页](../README.md)。

## 发布后续版本

1. 增加 `AndroidManifest.xml` 或构建参数中的 `versionCode` / `versionName`，并保持正式版签名密钥不变。每次发布都必须使用比历史正式版更大的 `versionCode`。
2. 本地构建 `FootprintTour-v<版本>.apk`，记录精确字节数与 SHA-256。正式版必须使用与 v2.3.2 相同的发布证书签名，不能换成贡献者临时生成的证书。签名私钥切勿提交到仓库或公开 Release；私钥应加密离线备份并与口令分开保管，不要把真实口令写进命令历史、脚本、文档或 Release。
3. 更新仓库根目录的 `update.json`：
   - `versionCode`：新的整数版本号；
   - `versionName`：与 APK 一致；
   - `apkUrl`：指向该 tag 下 APK 的 HTTPS 地址；
   - `apkMirrors`（强烈建议）：最多 4 个 HTTPS 备用地址。`v2.2.2` 起更新器在单线路失败时轮换主地址与备用地址并续传。本项目同时使用 GitHub tag 原始文件与 jsDelivr 的该 tag 地址；创建 tag 后才可访问，需逐条验证；
   - `sha256`：64 位小写十六进制校验值；
   - `size`：APK 的精确字节数；
   - `minSdk`：最低 API 级别；
   - `notes`：显示在更新对话框里的简短说明。

   下面是格式示例；示例中的版本号和校验值不是实际发布值：

   ```json
   {
      "versionCode": 17,
      "versionName": "2.3.3",
      "apkUrl": "https://github.com/coldreset/footprint-tour/releases/download/v2.3.3/FootprintTour-v2.3.3.apk",
      "apkMirrors": [
        "https://raw.githubusercontent.com/coldreset/footprint-tour/v2.3.3/dist/FootprintTour-v2.3.3.apk",
        "https://cdn.jsdelivr.net/gh/coldreset/footprint-tour@v2.3.3/dist/FootprintTour-v2.3.3.apk"
     ],
     "sha256": "<64-char lowercase sha256>",
     "size": 0,
     "minSdk": 26,
     "notes": "更新说明"
   }
   ```

4. 提交并推送源码、创建与版本同名的 tag，再创建正式 Release（不要设为 prerelease 或 draft），同时上传 APK、源码包、`SHA256SUMS.txt` 和 `update.json`。确认 Release 的 `browser_download_url` 与清单的 `apkUrl` 完全一致；备用线路指向的 tag 文件和 Release 附件必须是同一字节内容。
5. 确认 `update.json` 的版本号高于所有已发布正式版，并确认 `latest/download/update.json` 返回的是新清单。`latest` 地址只指向 GitHub 判定的最新正式 Release；否则应用只会显示「已是最新版本」。
6. 在 Android 真机上走一遍：检查更新 → 用户确认 → 下载与校验 → 系统安装界面 → 覆盖升级后数据仍保留。发布前同时从公开地址下载 APK 和 `SHA256SUMS.txt`，复核大小、哈希、签名证书与版本号。
7. `v2.2.1` 及更早版本不支持续传与 `apkMirrors`；`v2.2.3` 及更早版本在提交系统安装时仍持有输出流，会报 `Files still open`。这些旧版都需要手动覆盖安装一次新正式版；`v2.2.4` 起修复了提交顺序，可直接应用内更新。`PackageInstallFlowTest` 约束先关闭输入、输出流再提交的顺序；下载与安装仍须按第 6 步在真机验证。

检查更新使用独立的短超时：自动检查 10 秒、手动检查 20 秒，超时后恢复按钮并提示，迟到的网络回调不得再修改界面。下载经用户确认后可以使用较长的传输等待与重试；发版后不要仅凭编译通过就声称真机更新流程验证完成，仍应按第 6 步实际测试。

源码归档与校验值应在提交和 tag 定稿后生成，确保源码包、仓库和 Release 附件一致。品牌图由 `tools/render_brand_assets.py` 生成；它只影响项目文档，不是应用更新的一部分。

## 巡游逻辑回归

发布前在桌面 JVM 运行 `tests/` 的全部测试并另外在 Android 真机/模拟器验证计时线程、通知动作、定位清理与配置切换：纯 JVM 测试可证明路径计算、方案编码、倒计时余量的数据约束、回读判定、逐项清理结果归类与下载/安装流顺序，但不能代替 Android 主线程、`Handler`、系统安装界面或厂商 ROM 的实测。定位发布验收还应检查：开始巡游后 Android 框架回读是否命中本次注入并带模拟标记；按 Home/切换应用时巡游保持；划掉最近任务后服务因 `stopWithTask` 被系统直接停止且测试定位提供者消失、系统定位胶囊释放。若系统仍占用定位或移除抛异常，完成/停止状态不得谎报清理成功，诊断应保留清理回读与生命周期时间。框架回读不等于第三方 App 已采用或允许其用于打卡，目标应用的提示与业务记录需单独核对。`tools/build_assets.py` 会重建含拼音全拼与首字母的第十列，重建后须保留 `LegacyCities` 的旧坐标兼容并重跑城市库测试。
