<p align="center">
  <a href="https://github.com/coldreset/footprint-tour/releases/latest">
    <img src="docs/assets/banner.png" width="100%" alt="足迹巡游 Footprint Tour：把世界，排成一段可以走的路线。">
  </a>
</p>

<p align="center">
  <a href="https://github.com/coldreset/footprint-tour/releases/download/v2.2.5/FootprintTour-v2.2.5.apk">
    <img src="docs/assets/button-download.png" height="50" alt="下载 Android 版">
  </a>
  &nbsp;&nbsp;
  <a href="https://github.com/coldreset/footprint-tour/tree/main/src">
    <img src="docs/assets/button-source.png" height="50" alt="浏览项目源码">
  </a>
</p>

<p align="center">
  <sub>Android 8.0+ &nbsp;·&nbsp; 纯 Java 实现，无第三方 Android 运行库 &nbsp;·&nbsp; MIT 开源</sub>
</p>

<p align="center">
  <a href="#亮点"><b>功能亮点</b></a> &nbsp;·&nbsp;
  <a href="#下载安装"><b>下载安装</b></a> &nbsp;·&nbsp;
  <a href="#快速上手"><b>快速上手</b></a> &nbsp;·&nbsp;
  <a href="#应用内更新"><b>应用内更新</b></a> &nbsp;·&nbsp;
  <a href="#隐私权限与安全"><b>隐私与权限</b></a> &nbsp;·&nbsp;
  <a href="#从源码构建"><b>从源码构建</b></a>
</p>

Footprint Tour（足迹巡游）是一款面向 Android 的本地模拟定位工具。它把世界城市库、搜索筛选、路线编排和停留计时放进同一块屏幕：选好地点，设好每站停留多久，点一下就能让手机的系统测试定位按顺序走完这条路线。

它适合开发调试、位置功能演示、路线类应用测试，也适合在自己的设备上把多个地点排成一次模拟巡游。

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/icon-atlas.png" width="64" alt="地球与定位点图标"><br>
      <b>离线世界城市库</b><br>
      <sub>172,619 个地点<br>无需联网即可搜索</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/icon-route.png" width="64" alt="金色点状路线图标"><br>
      <b>多站巡游</b><br>
      <sub>默认顺路优先<br>也可按勾选顺序出发</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/icon-timer.png" width="64" alt="秒表图标"><br>
      <b>停留自由调</b><br>
      <sub>3–3600 秒<br>输入、步进、快捷档</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/icon-update.png" width="64" alt="循环箭头更新图标"><br>
      <b>应用内更新</b><br>
      <sub>断点续传 · 自动重试<br>校验后交给系统安装</sub>
    </td>
  </tr>
</table>

## 定位范围

> **它写入的是测试定位，不是账号数据。**
>
> 本工具修改的是这台手机向应用提供的系统测试定位，不会修改任何地图或导航服务的账号、云端足迹、导航记录、订单或年度报告。

- 不同地图和导航 App 对模拟定位的采用、刷新、统计与识别策略各不相同，而且可能变化。实时位置发生变化是系统测试定位写入生效的直接表现；**本工具不保证第三方 App 一定记录或采用这些位置**。
- 请遵守所在地法律和适用服务条款，仅用于你有权操作和测试的设备与场景。

## 亮点

- **离线世界城市库** — 内置 172,619 个城市、县镇与聚居点，覆盖 252 个国家和地区。数据来自 GeoNames；它是聚居点目录，不等同于各国官方行政区划全量名录。
- **中英文界面** — 跟随系统语言自动切换。中文界面列出有中文译名或别名的地点；英文及其它语言界面使用完整英文/拉丁目录。
- **搜索与分层筛选** — 支持中文、英文、别名、大小写与重音归一，例如 `巴黎`、`Paris`、`São Paulo`、`newyork`。可按大洲、国家/地区逐层浏览，每页 8 条，支持跨页保留勾选、全选本范围、取消本范围与清空。
- **顺路串联与勾选顺序两种走法** — 默认从最近的真实定位出发，每次前往剩余地点中最近的一站（最多 256 站，更多时保持勾选顺序）。可在停留卡片取消「顺路优先」，改回先选先去。底部实时显示已选数量、实际出发顺序与预计总时长；开始后锁定配置，避免误触。
- **延续早期落点习惯** — 最早版本精选的 64 个中国城市中心点在载入时还原为该版本的坐标（例如北京 `39.9042, 116.4074`、上海 `31.2304, 121.4737`、海口 `20.0440, 110.1999`），其中「西双版纳」沿用景洪坝子的旧中心点并保留新旧名称搜索；其余世界地点使用 GeoNames 坐标。可在行程预览里核对首站。
- **先设时长，再选地点** — 停留时间控件放在地点列表之前，直接输入 3–3600 秒，或点 − / + 每次调 10 秒；另有 9 个快捷档：10 秒、20 秒、30 秒、1 分钟、2 分钟、5 分钟、10 分钟、30 分钟、1 小时。默认 20 秒。勾选全部或某个大洲后，不必翻越长名单去找秒数设置；可暂停、继续、提前结束。
- **两种写入模式** — 普通模式使用 Android 开发者选项中的虚拟定位应用授权；已 Root 且 ROM 支持的设备可选择系统级写入（通过 `su` 调用系统测试定位命令）。
- **干净、可审计** — 纯 Android Framework，无第三方 Android 运行库。除应用更新外不联网，无账号、无统计、无广告 SDK。

## 下载安装

| 文件 | 说明 |
| --- | --- |
| [FootprintTour-v2.2.5.apk](dist/FootprintTour-v2.2.5.apk) | 安装包，Android 8.0+（API 26），targetSdk 34，v2 + v3 签名 |
| [FootprintTour-v2.2.5-source.zip](dist/FootprintTour-v2.2.5-source.zip) | 对应源码、资源、测试、构建脚本、品牌素材与离线城市数据 |
| [SHA256SUMS.txt](dist/SHA256SUMS.txt) | APK 与源码包的 SHA-256 校验值 |
| [update.json](update.json) | 应用内更新清单（与 `v2.2.5` Release 中的同名附件一致） |

也可从 [GitHub Releases](https://github.com/coldreset/footprint-tour/releases/latest) 下载附件。把 APK 传到手机后点击安装，按系统提示允许该来源安装应用即可。下载后可在对应 Release 的 `SHA256SUMS.txt` 附件中核对校验值，或使用 Android SDK 的 `apksigner` 检查安装包签名：

```powershell
apksigner verify --print-certs FootprintTour-v2.2.5.apk
```

请只安装来自本项目 Release 的安装包。

> 从 v2.2.3 及更早版本升级：请先手动下载并安装一次 v2.2.5（与旧版使用同一把发布签名证书，可直接覆盖）。v2.2.3 及更早版本的安装提交存在 `Files still open` 错误，无法完成应用内安装；v2.2.4 已修正为先关闭读写流、再提交安装，v2.2.5 继承该修复。v2.2.4 可直接在应用内检查并更新。

## 快速上手

1. **打开应用** — 允许「精确位置」和通知权限。通知用于前台巡游服务并显示进度。
2. **选择写入模式** — 在停留时间卡片里保留默认的普通模式；了解 Root 风险且设备适合时，才勾选「系统级写入（Root，可选）」。
3. **普通模式授权** — 打开一次应用后，进入系统设置 → 关于手机，连续点击版本号开启开发者选项；在「开发者选项 → 选择模拟位置信息应用」中选择 **足迹巡游**。不同厂商的名称可能是「选择虚拟定位应用」或「允许模拟位置」。应用状态卡的「虚拟定位应用」应显示已开启。
4. **先设停留时间和路线方式** — 在状态卡下方的「01 停留时间」里输入秒数、用 − / + 微调或点快捷档。它位于地点名单之前，即使展开全部地区的地点选项，也不会被挤到长列表底部。下方「顺路优先」默认开启，可在选城前关闭。
5. **圈定范围** — 按大洲、国家/地区筛选，或直接搜索城市名，勾选想加入路线的地方。列表每页最多 8 条，短小紧凑；第一次建议只选 2～3 个城市试跑。
6. **确认并开始** — 在「03 行程预览」核对已选数量、出发顺序和预计总时长，再点底部「开始巡游」。然后切到需要读取位置的地图或导航 App，保持它在**前台**并授予精确位置权限，等待重新定位。
7. **随时掌控** — 到时间自动切下一站；可暂停、继续或停止并还原。正常完成、手动停止、发生错误或服务销毁时会清理本应用创建的测试定位提供者。

巡游期间请保留通知栏中的「足迹巡游」通知，并在系统电池管理中允许本应用后台运行。切到其它 App 时，巡游服务会继续在后台计时。

## 两种写入模式

### 普通模式（默认，无需 Root）

通过 Android 官方 `LocationManager` 测试提供者写入位置，应用必须被选为系统认可的模拟定位应用。选好城市开始巡游后，再打开目标 App 并保持前台。

- 不同 ROM 可能需要重新进入开发者选项页面，或重启一次后列表才刷新。
- 如果目标 App 不跟随移动：先确认本应用状态卡已切站并倒计时，再确认目标 App 有精确位置权限、放在前台并触发重新定位；检查系统是否限制本应用后台运行。
- 部分 App 会识别或忽略模拟位置，停留时间过短也可能来不及刷新。第一次使用建议每站至少停留 30～60 秒并只选少量地点观察。

### 系统级写入（Root，可选）

适配已通过 Magisk、KernelSU 等方式 Root，且系统支持 `cmd location providers` 的设备。启动巡游时应用会请求 `su`，使用系统测试定位提供者；授权失败或 ROM 不支持时会报错并自动清理。取消勾选即可回到普通模式。此模式需要自行备份真实定位配置，首次使用请先了解自己设备的恢复方式。

> 若定位出现异常：先停止巡游，再重新开关一次系统定位。系统级写入会修改系统测试提供者设置；普通模式只管理自己创建的测试提供者。

## 应用内更新

v2.2.0 起，应用启动时会自动检查更新，也可在「软件更新」卡片点「检查更新」。v2.2.2 起，安装包下载支持断点续传、自动重试与备用 HTTPS 线路。v2.2.3 改进更新卡片的状态显示与超时恢复。v2.2.4 修复 `PackageInstaller` 提交时输入输出流尚未关闭导致的 `Files still open` 错误：先完成写入、同步并关闭两个流，再提交安装会话；任何写入或提交失败都会放弃会话并显示可手动下载的提示。v2.2.5 恢复最近邻顺路规划（默认开启，可关闭），并按早期精选城市中心点还原 64 个中国城市的坐标；同时保留界面简化、双语与断点续传更新器。

1. **读取清单** — 通过 HTTPS 请求 GitHub Releases 的 `latest/download/update.json`，读取版本号、主下载地址、可选的备用线路、大小、SHA-256 与更新说明。
2. **由你确认** — 只有 `versionCode` 大于已安装版本且设备系统满足要求时才提示；不会后台自动下载。点「下载并安装」后，若系统尚未允许本应用安装未知应用，会先打开授权页面，授权返回后继续。
3. **下载并校验** — 只接受 HTTPS；显示进度。连接中断或临时服务错误时，更新器会在当前已下载的位置通过 `Range` 请求续传，不会清空临时文件重下；最多尝试 12 次，退避间隔从 1 秒逐次增加并封顶 8 秒，依次轮换 GitHub Release、GitHub 源站与 jsDelivr CDN 的安装包地址。遇到返回完整内容而不支持续传的线路，会安全地从头下载；遇到 404/403 等永久性错误则切换其它线路。完成后校验总大小和整包的 SHA-256；并确认 APK 的包名、版本号、版本名与签名证书集合都和当前安装包一致。任何校验失败都会丢弃文件并提示。
4. **交给系统安装** — 通过 `PackageInstaller` 会话提交，提交前确保 APK 输入流和会话输出流都已关闭，最终必须在系统安装界面由用户确认。本应用不进行静默安装，也不申请 Root 来安装更新。若系统仍拒绝安装，界面会保留原始错误信息，并提示从发布页手动下载。

更新器不携带任何登录凭据，不上传设备信息、位置或使用记录。检查更新失败不影响离线选城与巡游。

> **参与开发或发布新版本？** 版本号规则、清单字段与 Release 步骤见 [维护者指南](docs/RELEASING.md)。普通用户无需进行任何维护操作。

## 隐私、权限与安全

| 权限 | 用途 |
| --- | --- |
| `ACCESS_FINE_LOCATION`、`ACCESS_COARSE_LOCATION` | 读取当前定位状态并配合系统测试定位 |
| `ACCESS_MOCK_LOCATION` | 开发者选项筛选模拟定位应用所需的清单标记；第三方应用无法通过运行时授权获得此签名权限 |
| `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS` | 保持巡游前台服务并显示进度通知 |
| `INTERNET` | 仅用于检查更新及下载经用户确认的更新 |
| `REQUEST_INSTALL_PACKAGES` | 仅用于把校验通过的更新 APK 交给系统安装界面 |

- 城市库、搜索、选城和巡游完全在本机离线处理。
- 不读取、不写入任何地图或导航账号，不上传位置、路线或使用记录；无崩溃统计、无广告、无第三方 SDK。
- 联网仅用于更新：检查清单访问 GitHub Releases；下载安装包按线路访问 GitHub Releases、GitHub 源站（`raw.githubusercontent.com`）或 jsDelivr CDN（`cdn.jsdelivr.net`）。全部使用 HTTPS 和系统 TLS 校验，只发送普通 HTTP 请求头（含续传所需的字节位置），不上传账号、设备标识或本地数据。
- 本应用不附带任何签名私钥、令牌或真实账号密码。发布签名私钥由维护者在本机单独保管，不在仓库和源码包中；请自行做好备份，密钥丢失后将无法向已安装正式版的用户推送可直接覆盖的更新。

## 界面里有什么

| 区域 | 功能 |
| --- | --- |
| 状态卡 | 当前城市、站数、倒计时、总进度、暂停/继续、停止还原、权限检查、开发者选项入口 |
| 01 停留时间 | 位于地点列表之前：数字输入框、− / + 10 秒步进、三行九个快捷时长、系统级写入开关 |
| 02 选择巡游地点 | 搜索框、区域筛选、国家/地区下拉、结果分页（每页最多 8 条）、逐项勾选、全选本范围、取消本范围、清空已选 |
| 03 行程预览 | 已选数量、出发顺序预览、预计总时长；随勾选与停留时间实时更新 |
| 软件更新 | 当前版本、检查状态、检查更新按钮、新版本说明与确认下载 |
| 底部操作栏 | 「开始巡游 · N 个地点」，巡游中锁定配置避免误触 |
| 通知栏 | 常驻进度通知、当前城市与倒计时、「停止并还原」动作 |

## 项目结构

```text
footprint-tour/
├─ AndroidManifest.xml              权限、前台服务与入口声明
├─ update.json                      当前正式版的应用内更新清单
├─ src/com/footprinttour/app/
│  ├─ MainActivity.java             选城、路线编排、停留设置、双语文案与巡游/更新控制
│  ├─ TourService.java              前台巡游服务：普通模式写入、Root 模式、计时与自动清理
│  ├─ CityCatalog.java              离线 TSV 载入、本地化目录与搜索
│  ├─ TourMath.java                 搜索、时长与数字格式化
│  ├─ AppLocale.java                跟随系统语言的界面与区域名称
│  ├─ City.java                     城市记录模型
│  ├─ UpdateManager.java            HTTPS 清单与限时检查、下载、哈希、签名校验与系统安装会话
│  ├─ ResumableDownload.java        纯 JVM 的断点续传、退避重试与多线路下载
│  ├─ UpdateLogic.java              纯 JVM 的 HTTPS/哈希校验
│  ├─ UpdateHttpException.java      带 HTTP 状态码的可重试性判断
│  ├─ UpdateInfo.java               更新清单数据模型
│  └─ ...                           R.java 在构建时生成
├─ assets/
│  ├─ countries.tsv                 252 个国家/地区与所属大洲
│  └─ cities.tsv                    172,619 个地点：名称、英文名、别名、国家、坐标、人口
├─ docs/
│  ├─ assets/                       品牌横幅、应用图标、下载/源码按钮与四枚功能图标
│  └─ RELEASING.md                  维护者发版、更新清单与 Release 附件说明
├─ res/                             图标、颜色与字符串资源
├─ tests/
│  ├─ TourCoreTest.java             纯 JVM 核心逻辑与更新校验测试（97 项断言）
│  ├─ ResumableDownloadTest.java    真实本地 HTTP 断流、续传、换源测试（64 项断言）
│  └─ CatalogAssetTest.java         读取真实 TSV 的城市库回归测试（1,591,655 项断言）
├─ tools/
│  ├─ build.ps1                     命令行构建：aapt2 → javac → d8 → zipalign → apksigner
│  ├─ build_assets.py               GeoNames 离线数据生成脚本
│  └─ render_brand_assets.py        生成 docs/assets 下的品牌素材（构建时可选）
├─ dist/                            本版安装包、源码快照与 SHA256SUMS
├─ LICENSE                          MIT 许可证
└─ README.md
```

## 从源码构建

需要 **JDK 17** 和 **Android SDK 34** 构建组件：`platforms/android-34/android.jar` 与 `build-tools/34.0.0/`。项目不依赖 Gradle。

```powershell
# 仅在当前终端设置；不要把真实口令写进脚本或提交到仓库。
$env:FT_KEYSTORE_PASS = '<your-keystore-password>'
$env:JAVA_HOME = 'C:\path\to\jdk-17'
$env:ANDROID_HOME = 'C:\path\to\android-sdk'

powershell.exe -NoProfile -ExecutionPolicy Bypass -File footprint-tour\tools\build.ps1 `
  -AndroidSdk $env:ANDROID_HOME -Jdk $env:JAVA_HOME `
  -VersionName 2.2.5 -VersionCode 11
```

- 脚本默认版本为 `2.2.5 (11)`，依次编译资源、链接清单、编译 Java 8 字节码、转为 DEX、对齐、签名并运行 `apksigner verify`，输出 `dist/FootprintTour-v<版本>.apk` 与 SHA-256。
- `FT_KEYSTORE_PASS` 必填；签名工具通过 `env:` 语法直接读取环境变量。只有私钥口令与密钥库口令不同才需设置 `FT_KEY_PASS`；可用 `FT_KEY_ALIAS` 覆盖别名（默认 `footprinttour`）。
- `build/footprint-tour.jks` 是本地生成或持有的签名密钥库，**不会进入 Git 仓库或源码包**。首次构建且文件不存在时，脚本会生成一把新的本地开发证书。贡献者自签的 APK 与正式版签名证书不同，不能作为正式版的覆盖更新安装。
- `tools/build_assets.py` 用于从 GeoNames 原始数据重建城市库，需要额外的数据源与依赖；只改界面或逻辑时直接使用仓库内已有 TSV 即可。
- `docs/assets/` 的品牌图由 `tools/render_brand_assets.py` 生成，仅用于项目主页与发行说明，不进入 APK。脚本需要 Pillow、NumPy 与 Windows 字体；仓库已包含成品素材，日常构建不必运行。
- `tests/` 的测试不依赖 JUnit。先完成一次构建，再在桌面 JVM 上编译运行：

  ```powershell
  $env:JAVA_HOME = 'C:\path\to\jdk-17'
  $env:ANDROID_HOME = 'C:\path\to\android-sdk'
  $tests = Join-Path $env:TEMP 'footprint-tour-tests'
  & "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -Xlint:-options `
    -cp "$env:ANDROID_HOME\platforms\android-34\android.jar;footprint-tour\build\classes" `
    -d $tests footprint-tour\tests\TourCoreTest.java footprint-tour\tests\CatalogAssetTest.java footprint-tour\tests\ResumableDownloadTest.java footprint-tour\tests\PackageInstallFlowTest.java
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes;footprint-tour\assets" com.footprinttour.app.TourCoreTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes;footprint-tour\assets" com.footprinttour.app.CatalogAssetTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes" com.footprinttour.app.ResumableDownloadTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes" com.footprinttour.app.PackageInstallFlowTest
  ```

## 技术规格

| 项目 | 值 |
| --- | --- |
| 平台 | Android 8.0+（API 26），targetSdk 34 |
| 语言 | Java 8 字节码，纯 Android Framework |
| 包名 / 版本 | `com.footprinttour.app` / `2.2.5 (11)` |
| 安装包签名 | APK Signature Scheme v2 + v3，RSA 2048 |
| 网络 | 仅更新清单与安装包下载：GitHub Releases、GitHub 源站、jsDelivr CDN，全部 HTTPS |
| 停留范围 | 3–3600 秒，默认 20 秒 |
| 普通模式 | 每约 0.8 秒写入一次，在目标坐标周围小范围绕行 |
| 城市数据 | GeoNames，172,619 个地点，252 个国家/地区 |

## 数据与致谢

城市与国家和地区数据来自 [GeoNames](https://www.geonames.org/)，遵循 [Creative Commons Attribution 4.0](https://creativecommons.org/licenses/by/4.0/) 许可。中文显示名、别名与区域分组由项目离线整理；GeoNames 收录的是城市、县镇与聚居点，不等同于各国官方行政区划全量名录。

本项目是独立的本地工具，与任何地图、导航或出行服务商没有关联、合作或背书关系。

## License

程序源码采用 [MIT License](LICENSE)。内置 GeoNames 数据遵循 CC BY 4.0，其版权归 GeoNames 及各数据贡献者所有。

---

<p align="center">
  <img src="docs/assets/logo.png" width="88" alt="足迹巡游应用图标">
</p>

<p align="center"><b>选几座城，设定停留，点一下出发。</b></p>

<p align="center"><sub>如果这个项目对你有帮助，欢迎 Star、提 Issue 或提交 Pull Request。</sub></p>

<p align="center"><sub>MIT License &nbsp;·&nbsp; 城市数据由 GeoNames 提供（CC BY 4.0）</sub></p>
