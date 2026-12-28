<p align="center">
  <a href="https://github.com/coldreset/footprint-tour/releases/latest">
    <img src="docs/assets/banner.png" width="100%" alt="足迹巡游 Footprint Tour：把世界，排成一段可以走的路线。">
  </a>
</p>

<p align="center">
<a href="https://github.com/coldreset/footprint-tour/releases/download/v2.3.2/FootprintTour-v2.3.2.apk">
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
- **拼音、首字母、别名搜索** — 支持中文、英文、别名、大小写与重音归一；新增全拼与声母首字母，例如 `beijing` / `bj`、`shanghai` / `sh`，并补充部分城市常见旧称。可按大洲、国家/地区逐层浏览，每页 8 条，支持跨页保留勾选、全选本范围、取消本范围与清空。中文界面展示有中文译名的 33,697 条，切换英文等语言可使用完整的 172,619 条拉丁目录。
- **顺路串联与勾选顺序两种走法** — 默认从最近的真实定位出发，每次前往剩余地点中最近的一站（最多 256 站，更多时保持勾选顺序）。可在停留卡片取消「顺路优先」，改回先选先去。底部实时显示已选数量、实际出发顺序与预计总时长；开始后锁定配置，避免误触。
- **延续早期落点习惯** — 最早版本精选的 64 个中国城市中心点在载入时还原为该版本的坐标（例如北京 `39.9042, 116.4074`、上海 `31.2304, 121.4737`、海口 `20.0440, 110.1999`），其中「西双版纳」沿用景洪坝子的旧中心点并保留新旧名称搜索；其余世界地点使用 GeoNames 坐标。可在行程预览里核对首站。
- **先设时长，再选地点** — 停留时间控件放在地点列表之前，直接输入 3–3600 秒，或点 − / + 每次调 10 秒；另有 9 个快捷档：10 秒、20 秒、30 秒、1 分钟、2 分钟、5 分钟、10 分钟、30 分钟、1 小时。默认 20 秒。勾选全部或某个大洲后，不必翻越长名单去找秒数设置；可暂停、继续、提前结束。
- **更细的巡游控制** — 可选 0 / 3 / 5 / 10 / 30 秒出发缓冲，倒计时结束前不写模拟位置；只有一个地点时持续驻留该点；多站可任选还原真实定位、在末站保持到手动停止，或循环巡游。运行中可跳到下一站或重播当前站，暂停会冻结剩余停留/途中倒计时。
- **路线工作台** — 可将选中的地点、顺序和每站停留保存为最多 30 个本地方案；单方案保存上限 500 站，可载入、删除、倒序、前后移动或移除站点，也可给单站设置 3–3600 秒的独立停留。草稿不保存时不会偷偷变成一个已命名方案。
- **匀速途中动画（可选）** — 默认仍是到达每站后在附近小范围绕行；另可开启按相邻站点大圆距离与接近现实的参考速度（步行 5、骑行 20、驾车 100、客机 900 km/h）计算的途中移动。跨城或跨国可能耗时数小时；耗时只是直线距离估算，不含起降、候车、道路绕行、堵车与停留，也不代表能按这个时间实际抵达。它只是让手机看到连续的模拟位置变化，不是道路路径，也不是真实导航。到站后照常驻留，循环时也适用于最后一站到首站的途中；想快速切换城市，请保持默认绕行并使用短停留。
- **通知快捷动作与恢复提示** — 前台通知提供暂停/继续、下一站、重播当前站和停止还原；站点显示当前与下一站。需要时可勾选保存未完成路线，进程中断后重新打开应用，会提示从上次记录的站点继续；从该站重新计时，并非途中无损断点。
- **按需运行诊断与外观** — 主页不再常驻诊断文字；只有在需要排查时，才点击底部的「运行诊断」按钮打开报告，按需复制或分享（版本、权限、当前配置、已选路线摘要、服务阶段、写入成功/失败计数，以及本应用注入后 Android 定位框架回读的位置和模拟标记）。回读只能说明本应用写入的系统测试位置是否在框架中生效，不能证明第三方 App 已采用或接受该位置。外观支持跟随系统、浅色、深色，切换时保留未保存的勾选草稿。
- **两种写入模式** — 普通模式使用 Android 开发者选项中的虚拟定位应用授权；已 Root 且 ROM 支持的设备可选择系统级写入（通过 `su` 调用系统测试定位命令）。
- **干净、可审计** — 纯 Android Framework，无第三方 Android 运行库。除应用更新外不联网，无账号、无统计、无广告 SDK。

## 下载安装

| 文件 | 说明 |
| --- | --- |
| [FootprintTour-v2.3.2.apk](dist/FootprintTour-v2.3.2.apk) | 安装包，Android 8.0+（API 26），targetSdk 34，v2 + v3 签名 |
| [FootprintTour-v2.3.2-source.zip](dist/FootprintTour-v2.3.2-source.zip) | 对应源码、资源、测试、构建脚本、品牌素材与离线城市数据 |
| [SHA256SUMS.txt](dist/SHA256SUMS.txt) | APK 与源码包的 SHA-256 校验值 |
| [update.json](update.json) | 应用内更新清单（与 `v2.3.2` Release 中的同名附件一致） |

也可从 [GitHub Releases](https://github.com/coldreset/footprint-tour/releases/latest) 下载附件。把 APK 传到手机后点击安装，按系统提示允许该来源安装应用即可。下载后可在对应 Release 的 `SHA256SUMS.txt` 附件中核对校验值，或使用 Android SDK 的 `apksigner` 检查安装包签名：

```powershell
apksigner verify --print-certs FootprintTour-v2.3.2.apk
```

请只安装来自本项目 Release 的安装包。

> 从 v2.2.3 及更早版本升级：请先手动下载并安装一次 v2.3.2（仍使用同一把发布签名证书，可直接覆盖）。v2.2.3 及更早版本的安装提交存在 `Files still open` 错误，无法完成应用内安装；该修复自 v2.2.4 起保留。v2.2.4、v2.2.5、v2.3.0 和 v2.3.1 可直接在应用内检查并更新到 v2.3.2。

## 快速上手

1. **打开应用** — 允许「精确位置」和通知权限。通知用于前台巡游服务并显示进度。
2. **选择写入模式** — 在停留时间卡片里保留默认的普通模式；了解 Root 风险且设备适合时，才勾选「系统级写入（Root，可选）」。
3. **普通模式授权** — 打开一次应用后，进入系统设置 → 关于手机，连续点击版本号开启开发者选项；在「开发者选项 → 选择模拟位置信息应用」中选择 **足迹巡游**。不同厂商的名称可能是「选择虚拟定位应用」或「允许模拟位置」。应用状态卡的「虚拟定位应用」应显示已开启。
4. **先设停留时间和路线方式** — 在状态卡下方的「01 停留时间」里输入秒数、用 − / + 微调或点快捷档。它位于地点名单之前，即使展开全部地区的地点选项，也不会被挤到长列表底部。下方「顺路优先」默认开启，可在选城前关闭。
5. **圈定范围** — 按大洲、国家/地区筛选，或直接搜索城市名，勾选想加入路线的地方。列表每页最多 8 条，短小紧凑；第一次建议只选 2～3 个城市试跑。
6. **确认并开始** — 在「03 行程预览」核对已选数量、出发顺序和预计总时长，再点底部「开始巡游」。然后切到需要读取位置的地图或导航 App，保持它在**前台**并授予精确位置权限，等待重新定位。
7. **按需调整高级选项** — 在「巡游行为」中设置出发缓冲、结束方式和是否匀速途中；需要长期路线时保存方案或为单站设停留。只想快速试跑时保持默认即可。
8. **随时掌控** — 到时间自动切下一站；可从页面或通知暂停、继续、下一站、重播或停止还原。正常完成、手动停止或发生错误时会清理本应用创建的测试定位提供者并核对移除结果；需要排查时再生成诊断报告查看详情。系统级写入的设备请按上文检查真实定位是否恢复。

巡游期间请保留通知栏中的「足迹巡游」通知，并在系统电池管理中允许本应用后台运行。按 Home 或切到其它 App 时，巡游服务会继续在后台计时。在最近任务中划掉本应用时，Android 会直接停止前台服务并调用退出清理钩子；点巡游的停止按钮也会立即清理测试定位提供者。清理时会先关闭再移除每个已登记的提供者，并回读定位框架确认是否仍有模拟位置；完成或停止状态只有在没有异常时才显示「已释放」。若状态提示仍有残留或无法核验，请点「运行诊断」复制清理与生命周期详情，也可按诊断提示使用系统胶囊的「关闭模拟定位」或重启手机。不同厂商 ROM 对最近任务退出和定位状态通知的刷新方式可能不同，本项目无法仅凭桌面测试保证每台手机的系统提示立即消失。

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

v2.3.0 新增的是巡游控制与路线规划能力，更新清单、续传、校验和安装流程沿用 v2.2.5。应用内安装仍需系统确认；本版本未改变签名证书，但不能代替真实设备上的升级验收。

v2.3.1 增加了退出清理与 Android 定位框架回读，但用户实测在最近任务中划掉应用后，系统仍可能显示模拟定位胶囊。v2.3.2 针对这个问题补强：服务声明 `stopWithTask="true"`，让系统在划掉任务时直接停止服务，并保留退出清理钩子；逐个移除已登记的测试定位提供者，记录移除异常、回读仍可见的模拟位置或无法核验的项数。完成或停止时不再无条件声称已恢复真实定位；若清理有异常，状态卡会明确提示，新的诊断报告会记录清理时间、各项计数、错误摘要以及任务移除与销毁时间。实时定位由导航软件跟随移动，不等于它已接受模拟定位用于打卡或足迹；若目标软件提示定位异常，本应用无法保证入账。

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
- 本应用不附带任何签名私钥、令牌或真实账号密码。发布签名私钥由维护者在本机保管，并已制作单独的离线加密备份；私钥和备份口令都不在仓库、源码包或 Release 附件中。密钥丢失后将无法向已安装正式版的用户推送可直接覆盖的更新。
- 命名方案、每站停留、行为设置保存在本机应用私有空间；诊断报告默认不显示，仅在您主动点「运行诊断」时生成，也只有您点复制或分享时才会导出，含当前路线前几站名称、状态、版本，以及本应用模拟坐标和 Android 框架回读的位置与模拟标记，应用不会自动上传。

## 界面里有什么

| 区域 | 功能 |
| --- | --- |
| 状态卡 | 当前/下一站、站数、准备倒计时、驻留/保持末站/匀速途中、总进度、暂停/继续、下一站、重播、停止还原、恢复提示、权限检查、开发者选项入口 |
| 01 停留时间 | 位于地点列表之前：数字输入框、− / + 10 秒步进、三行九个快捷时长、系统级写入开关 |
| 巡游行为 | 出发缓冲、结束方式（还原/保持末站/循环）、默认绕行或匀速途中、步行/骑行/驾车/客机参考速度、保存未完成路线开关 |
| 02 选择巡游地点 | 搜索框、区域筛选、国家/地区下拉、结果分页（每页最多 8 条）、逐项勾选、全选本范围、取消本范围、清空已选 |
| 03 行程预览 | 已选数量、出发顺序、预计停留总时长；命名方案保存/载入/删除、倒序、手动调序、每站独立停留 |
| 运行诊断 | 主页只保留一个按需按钮；点击后才打开本应用当前状态、写入计数、Android 定位框架回读与模拟标记，可复制或通过系统分享发送纯文本；不读取第三方 App 日志；框架回读不证明第三方已采用或接受位置 |
| 软件更新 | 当前版本、检查状态、检查更新按钮、新版本说明与确认下载 |
| 外观 | 跟随系统、浅色、深色；修改后保留尚未保存的选城草稿 |
| 底部操作栏 | 「开始巡游 · N 个地点」，巡游中锁定配置避免误触 |
| 通知栏 | 常驻进度通知、当前与下一站、倒计时或途中状态、暂停/继续、下一站、重播、停止还原；单点驻留及末站保持有单独说明 |

## 项目结构

```text
footprint-tour/
├─ AndroidManifest.xml              权限、前台服务与入口声明
├─ update.json                      当前正式版的应用内更新清单
├─ src/com/footprinttour/app/
│  ├─ MainActivity.java             选城、路线编排、停留设置、双语文案与巡游/更新控制
│  ├─ TourService.java              前台巡游服务：普通/Root 写入、倒计时、匀速途中、循环/保持、通知与恢复
│  ├─ TravelPath.java               纯 JVM：大圆距离/插值、方位角与匀速行程时长
│  ├─ TourPlanCodec.java            纯 JVM：带版本的本地方案编码、边界校验与逐条容错
│  ├─ RouteOptimizer.java           顺路最近邻排序（最多 256 站）
│  ├─ LegacyCities.java             早期 64 个中国精选地点坐标与名称兼容表
│  ├─ CityCatalog.java              离线 TSV 载入、本地化目录与搜索
│  ├─ TourMath.java                 搜索、时长与数字格式化
│  ├─ AppLocale.java                跟随系统语言的界面与区域名称
│  ├─ LocationEcho.java             纯 JVM：比较注入坐标、回读坐标与时间戳，判断框架是否回显本次定位
│  ├─ MockProviderCleanup.java      纯 JVM：逐项移除测试定位提供者并归类异常、可见残留或无法核验
│  ├─ City.java                     城市记录模型
│  ├─ UpdateManager.java            HTTPS 清单与限时检查、下载、哈希、签名校验与系统安装会话
│  ├─ ResumableDownload.java        纯 JVM 的断点续传、退避重试与多线路下载
│  ├─ UpdateLogic.java              纯 JVM 的 HTTPS/哈希校验
│  ├─ UpdateHttpException.java      带 HTTP 状态码的可重试性判断
│  ├─ UpdateInfo.java               更新清单数据模型
│  ├─ PackageInstallFlow.java       先写完并关闭流，再提交安装会话
│  └─ ...                           R.java 在构建时生成
├─ assets/
│  ├─ countries.tsv                 252 个国家/地区与所属大洲
│  └─ cities.tsv                    172,619 个地点：名称、英文名、别名、国家、坐标、人口、拼音全拼/首字母
├─ docs/
│  ├─ assets/                       品牌横幅、应用图标、下载/源码按钮与四枚功能图标
│  └─ RELEASING.md                  维护者发版、更新清单与 Release 附件说明
├─ res/                             图标、颜色与字符串资源
├─ tests/
│  ├─ TourCoreTest.java             纯 JVM 核心逻辑与更新校验测试（97 项断言）
│  ├─ ResumableDownloadTest.java    真实本地 HTTP 断流、续传、换源测试（64 项断言）
│  ├─ PackageInstallFlowTest.java   安装流先关闭后提交、失败清理测试（29 项断言）
│  ├─ LegacyCompatibilityTest.java  旧 64 坐标、搜索、顺路排序回归（148 项断言）
│  ├─ TravelPathTest.java           路径、插值、时长边界测试（79 项断言）
│  ├─ TourPlanCodecTest.java        方案编解码、损坏容错与边界测试（37 项断言）
│  ├─ SearchCompatibilityTest.java  全拼、首字母与旧称搜索回归（13 项断言）
│  ├─ LocationEchoTest.java         框架回读坐标、时间和模拟标记判定（10 项断言）
│  ├─ MockProviderCleanupTest.java   移除或禁用失败、回读仍见模拟位置、探针异常等清理回归（18 项断言）
│  ├─ CatalogAssetTest.java         读取真实 TSV 的城市库回归测试（1,591,655 项断言）
│  └─ （以上均可在桌面 JVM 运行；未替代 Android 真机测试）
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
-VersionName 2.3.2 -VersionCode 16
```

- 脚本默认版本为 `2.3.2 (16)`，依次编译资源、链接清单、编译 Java 8 字节码、转为 DEX、对齐、签名并运行 `apksigner verify`，输出 `dist/FootprintTour-v<版本>.apk` 与 SHA-256。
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
    -d $tests footprint-tour\tests\TourCoreTest.java footprint-tour\tests\CatalogAssetTest.java `
    footprint-tour\tests\ResumableDownloadTest.java footprint-tour\tests\PackageInstallFlowTest.java `
    footprint-tour\tests\LegacyCompatibilityTest.java footprint-tour\tests\TravelPathTest.java `
    footprint-tour\tests\TourPlanCodecTest.java footprint-tour\tests\SearchCompatibilityTest.java `
    footprint-tour\tests\LocationEchoTest.java footprint-tour\tests\MockProviderCleanupTest.java
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes;footprint-tour\assets" com.footprinttour.app.TourCoreTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes;footprint-tour\assets" com.footprinttour.app.CatalogAssetTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes" com.footprinttour.app.ResumableDownloadTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes" com.footprinttour.app.PackageInstallFlowTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes;footprint-tour\assets" com.footprinttour.app.LegacyCompatibilityTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes" com.footprinttour.app.TravelPathTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes" com.footprinttour.app.TourPlanCodecTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes" com.footprinttour.app.SearchCompatibilityTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes" com.footprinttour.app.LocationEchoTest
  & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' `
    -cp "$tests;footprint-tour\build\classes" com.footprinttour.app.MockProviderCleanupTest
  ```

## 技术规格

| 项目 | 值 |
| --- | --- |
| 平台 | Android 8.0+（API 26），targetSdk 34 |
| 语言 | Java 8 字节码，纯 Android Framework |
| 包名 / 版本 | `com.footprinttour.app` / `2.3.2 (16)` |
| 安装包签名 | APK Signature Scheme v2 + v3，RSA 2048 |
| 网络 | 仅更新清单与安装包下载：GitHub Releases、GitHub 源站、jsDelivr CDN，全部 HTTPS |
| 停留范围 | 3–3600 秒，默认 20 秒 |
| 出发缓冲 / 结束方式 | 0/3/5/10/30 秒；还原、保持末站或循环；单站持续驻留至手动停止 |
| 匀速模拟 | 步行 5 / 骑行 20 / 驾车 100 / 客机 900 km/h，按站点间大圆距离估算行程；非真实出行时间或道路导航 |
| 本地路线方案 | 最多 30 个；单方案最多 500 站；可设置每站独立停留并调整顺序 |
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
