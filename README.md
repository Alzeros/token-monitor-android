# Token Monitor Android

[Token Monitor](https://github.com/Javis603/token-monitor) 自建 Hub 的第三方（非官方）Android 用量看板与桌面小组件应用（Android 8.0+ / API 26+），用于在手机上随时查看多设备 AI 编码工具的 Token 消耗、估算费用、账号额度与历史趋势。

> 本项目为独立维护的第三方 Android 客户端，非上游官方出品；桌面端与 Hub 服务端相关问题请前往 [Javis603/token-monitor](https://github.com/Javis603/token-monitor) 反馈。

## 功能特性

### 五页用量看板

底部导航支持在设置中按需开关（**总览**固定保留），全页面支持下拉刷新及顶部一键切换精确 / 简写数字格式：

- **总览**：支持 5 档统计周期切换（今日 / 近 7 天 / 近 30 天 / 本月 / 累计），展示总量与 Token 构成条（输入 / 输出 / 缓存读 / 缓存写及缓存命中率）、估算费用、跨周期快览、近 7 天迷你走势、52 周横向可滑活动热力图（点选查看单日详情）、主力工具与主力模型分布，以及账号额度预警。
- **排行**：支持 **按工具 / 按模型 / 按厂商** 三维度查看与多周期切换，支持按用量或费用排序，内置 99 个官方矢量品牌图标；合并后的模型行可展开查看原始来源及构成明细。
- **设备**：展示各设备的系统图标（Windows / macOS / Linux）、上报状态徽章（在线 / 上报延迟 / 已离线）、占比与周期统计；Hub 提供 `/api/devices` 时支持下钻查看单设备视角与 Token 构成。
- **额度**：按剩余紧迫度自动置顶有效额度账号，展示品牌图标、套餐标签、三段语义彩色进度条与重置倒计时；未配置或暂不可用的账号收纳到底部折叠抽屉。
- **趋势**：支持多周期与 Token / 费用切换、柱状图 / 折线图切换、区间均值参考线与点击/拖动高亮，以及每日明细手风琴展开（前 3 主力模型 + 其余汇总）。

### 桌面小组件

基于 Jetpack Glance 实现，支持独立于 App 的主题配色、实底 / 半透明卡片背景以及单行组件边距对齐（适配 ColorOS 等桌面布局）：

- **Token 用量**（默认 `2×1`，支持 `1×1`、`1×2`、`2×1`、`2×2`、`4×1`、`4×2`、`4×3+` 自适应布局）：可自定义 1~3 个显示区间（含滚动 7 天 / 30 天），内置一键刷新按钮，点击主体直达 App 总览页。
- **账号额度**（默认 `4×2`，支持 `4×1`、`4×2`、`4×3+` 自适应布局）：自动置顶最紧迫的额度窗口，展示品牌徽章、三色进度条与紧凑重置倒计时，点击主体直达 App 额度页。
- **后台同步**：任一小组件留在桌面期间，WorkManager 在联网条件下每 30 分钟后台同步一次；两款小组件全部移出桌面后自动停止定期任务。网络失败时保留最近一次缓存并显示提示。

### 主题与个性化

- **8 套外观主题**：5 套浅色主题（玉石森绿、瑞士极简、暖陶纸韵、玫瑰雾粉、海盐晴空）与 3 套深色主题（深空石墨、极光紫夜、黑金曜石），App 与小组件可分别选用。
- **页面与周期定制**：自定义统一启用的统计周期、底部导航显示项及趋势图样式。
- **多币种显示**：支持 USD / CNY 切换，自动拉取实时汇率（24 小时缓存）并支持手动指定汇率。

### 模型归类、路由映射与价格补算

以下规则均仅作用于本地展示与汇总层，不修改 Hub 原始缓存，关闭后即时还原：

- **模型别名与厂商**：内置 5 项可独立开关的自动规范化规则（去供应商前缀、去日期后缀、去变体标签、统一大小写与分隔符、折叠不透明 ID），同时支持自定义合并组与手动指定模型所属厂商。
- **路由模型映射**：针对 Qoder 等上报内部路由代号的工具，按每日用量发生日期回溯映射当时指向的实际模型；默认订阅 [Alzeros/qoder-model-map](https://github.com/Alzeros/qoder-model-map)（支持自定义 JSON 地址与 jsDelivr 镜像兜底，离线回退至内置快照），并支持严格模式（超出 `verifiedThrough` 标为「待确认」）与过期核对提醒。
- **模型价格补算**：保留 Hub 已有费用，对未计价或部分未计价的记录同步 [models.dev](https://models.dev/api.json) 价格表（搭配内置离线快照与自定义模型单价）按官方单价兜底估算（有四项拆分按精确构成计算，仅总 Token 时按输入单价估算），在界面以 `~` 标注并计入总费用。

## 快速开始

### 1. 下载安装

前往 [GitHub Releases](https://github.com/Alzeros/token-monitor-android/releases) 下载最新版本的 `token-monitor-android-*.apk` 并安装（支持 Android 8.0 及以上，各版本均附带 `SHA256SUMS.txt` 校验文件），或参考下方「本地构建」自行编译。

### 2. 准备 Token Monitor Hub

本应用通过 HTTP API 从你自建的 Token Monitor Hub 读取数据。请先参考上游文档完成 Hub 部署与桌面端同步配置：

- [Token Monitor Hub 部署文档](https://github.com/Javis603/token-monitor/blob/main/worker/README.zh-CN.md)
- [Token Monitor API 说明](https://github.com/Javis603/token-monitor/blob/main/docs/API.md)

### 3. 配置连接

1. 打开 **Token Monitor**，进入 **配置 Hub 连接**（或右上角 **设置 → Hub 连接与密钥**）。
2. 填写 **Hub 地址**（例如 `https://your-hub.example.com` 或局域网 `http://192.168.1.2:8787`，自动清理末尾斜杠及误粘贴的 `/api/stats` 等后缀；使用明文 `http://` 时会提示安全风险）与桌面端一致的 **Hub 密钥**。
3. 点击 **保存并连接** 完成首次同步。

> **安全说明**：Hub 密钥使用 Android Keystore（AES-GCM）加密后仅保存在本机，且应用声明了 `allowBackup="false"`，不会随系统云备份导出。

### 4. 添加桌面小组件

进入 **设置 → 桌面小组件**，配置独立主题、卡片背景与展示区间后点击对应按钮固定到桌面，或长按手机桌面空白处在 **Token Monitor** 分组中手动添加。

## 接口与外部数据源

### Hub 接口

所有 Hub 请求均携带 `Authorization: Bearer <Hub 密钥>`：

| 接口 | 用途 |
| --- | --- |
| `GET /api/stats` | 各周期汇总（`today` / `month` / `allTime`）、工具与模型明细、设备列表、账号额度 |
| `GET /api/history` | 按天历史用量与费用明细，用于趋势图、活动热力图、近 7 天 / 30 天滚动汇总及小组件滚动区间 |
| `GET /api/devices` | 可选接口，用于设备页的单设备历史与明细下钻 |

### 可选公开数据源

| 功能 | 数据源 | 说明 |
| --- | --- | --- |
| CNY 汇率 | `open.er-api.com` / `api.frankfurter.app` | 24 小时本地缓存，可手动填写汇率覆盖 |
| 路由模型映射 | [Alzeros/qoder-model-map](https://github.com/Alzeros/qoder-model-map)（含 jsDelivr 镜像兜底） | 可自定义订阅地址或关闭，离线使用内置快照 |
| 模型价格补算 | `models.dev/api.json` | 24 小时本地缓存，可关闭或手动覆盖单价，离线使用内置快照 |

## 本地构建

### 环境要求

- JDK 17 或 21
- Android SDK Platform 36.1 与 Build Tools 36.1.0（配置 `ANDROID_HOME` 或使用 Android Studio 打开）

### 构建与测试

Windows（PowerShell）：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

macOS / Linux：

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

构建完成后，调试包位于 `app/build/outputs/apk/debug/app-debug.apk`，可安装在 Android 8.0（API 26）及以上设备。

发布构建可通过环境变量或 Gradle 属性传入 `APP_VERSION_NAME`（及可选 `APP_VERSION_CODE`）与 `RELEASE_STORE_FILE`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD` 执行 `:app:assembleRelease`，或直接推送 `v*.*.*` tag 由 GitHub Actions 自动签名发布。

### 技术栈

- **语言与构建**：Kotlin 2.2.21 · AGP 8.13.2 · Gradle 8.13 · JVM 17
- **界面与组件**：Android Views（主看板）· Jetpack Glance 1.1.1（桌面小组件）· WorkManager 2.10.1（后台同步）
- **SDK 目标**：`minSdk 26` · `compileSdk 36.1` · `targetSdk 36`

## 开源协议与致谢

- 本项目采用 [MIT License](LICENSE) 开源。
- 品牌矢量图标与厂商/模型展示规则衍生自上游 MIT 协议项目 [Javis603/token-monitor](https://github.com/Javis603/token-monitor)，完整声明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
