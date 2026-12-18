# QuietPlayer（静听）项目规范

## 项目定位
原生极简 Android 本地有声书与长音频播放器（Kotlin + Jetpack Compose + Material 3 + AndroidX Media3 ExoPlayer），支持手机竖屏单栏与平板横屏（`>= 720.dp`）双栏一屏紧凑自适应布局：
- **Wi-Fi 无线传书**：内置本地 HTTP 服务端（`ServerSocket`），同局域网浏览器可新建目录、批量/整文件夹流式上传，支持路径穿越校验与传输日志。
- **本机导入、持久存储与一键定位**：支持多文件与 `SAF` 整文件夹树导入、新建目录、重命名、批量拖动多选删除与自然数字排序；音频持久保存在应用内部存储 `files/library`（非缓存目录）；资料库与播放队列支持一键定位当前播放（含跨目录跳转高亮）。
- **文件夹内多属性排序**：按名称、修改时间、文件大小、音频时长支持正序/倒序，按目录独立持久化并同步作用于播放队列顺序。
- **播放核心与续播**：单集进度/目录最近集/全局续播持久化、切集保留倍速（`0.5x`~`3.0x`）、快退 15 秒 / 快进 30 秒、圆点进度条拖动、通知栏与锁屏 `MediaSession` 播控联动。
- **睡眠定时与人脸/系统解锁防误触**：主推“播完 N 集自动停止并定位到下一集”，辅以“按分钟倒计时 2 秒淡出停止”；定时触发后支持两阶段生物识别解锁（优先 `BIOMETRIC_WEAK` 免二次确认兼容平板人脸解锁，自动回退系统锁屏密码 / API 29 兜底），解锁弹窗中提示具体锁定原因。
- **清爽收听日志与多维筛选**：默认 **`最近`**（最新 10 条）+ 底部 **`查看更多`** 直达日期筛选，支持 `今天` / 年月日 / 目录 / 关键词搜索多维筛选与单条/批量清理；界面仅展示本机存在音频的记录（本地存储与云端同步完整保留多设备数据）。
- **GitHub 多设备无感同步**：通过 GitHub Contents REST API 按月分片（`quietplayer-sync-YYYY-MM.json`）+ v2 紧凑数组序列化同步日志与进度，日常仅同步当月最新分片，跨月或首次升级自动冷启动衔接历史分片/旧版单文件，支持 Git Blobs >1MB 兜底、路径优先 + 本机唯一文件名兜底匹配、配置码导入导出、后台单线程异步落盘（本地日志上限 3000 条）与首页「同步并退出」。

## 工程与构建约定
- **纯系统/AndroidX 核心依赖**：仅使用 Android SDK、`androidx.*`（Compose BOM `2024.11.00`、Media3 `1.5.0`、Biometric `1.1.0`、DocumentFile `1.0.1`、Fragment-ktx `1.8.5`）与 `kotlinx-coroutines`，不引入第三方网络框架或业务 SDK（GitHub API 与 Wi-Fi 传书分别使用 `HttpURLConnection` 与 `ServerSocket`）。
- **兼容性基线**：
  - `applicationId = "com.quietplayer.android"`
  - `minSdk = 26`、`compileSdk = 35`、`targetSdk = 35`、`jvmTarget = "17"`
  - 兼顾 HarmonyOS 3.0.0.165（API 29）、vivo Pad 与 Android 16 手机（系统解锁兼容 `BiometricPrompt` 与 API 29 `createConfirmDeviceCredentialIntent` 兜底）。
- **暖纸书卷极简风 Design Tokens**：定义于 `android/app/src/main/res/values/colors.xml` 与 `Theme.kt`：
  - 主背景 `#F7F3EB`（`BgParchment`）、象牙白表面 `#FFFDF9`（`SurfaceIvory`）、次级底色 `#EFE9DC`（`ContainerLinen`）、描边 `#E5DDD0`（`DividerStroke`）、进度底轨 `#DFD6C7`（`ProgressTrack`）
  - 主文字 `#1E2430`（`TextPrimary`）、次文字 `#687082`（`TextSecondary`）
  - 深墨蓝 `#26467A`（`AccentInkBlue`）、琥珀暖金 `#C68B3C`（`AccentAmberGold`）、青苔绿 `#3E8E6E`（`StatusMossGreen`）、警示红 `#C24D4D`（`StatusCancelRed`）
- **云端编译与固定自签名**：
  - 通过 `.github/workflows/build-android-apk.yml` 在 `ubuntu-latest`（JDK 17 + Gradle `8.11.1`）执行 `gradle assembleRelease --no-daemon`。
  - Release 签名由 GitHub Repository Secrets（`ANDROID_KEYSTORE_BASE64` 等）注入（本地备份于 `build/keystore/quietplayer-release.jks`，严禁提交到 Git），保证跨版本可直接覆盖安装。
- **编码与安全红线**：
  - **Kotlin 2.0 兼容性**：禁止在 inline lambda 内使用 `continue` / `break`（如 `.ifEmpty { continue }`），请用显式 `if (...) continue`。
  - **密钥安全**：严禁在源码、示例或提交记录中写入真实 GitHub Token 或 Keystore 密码。
  - **`docs/` 与 `build/` 不入 Git**：本地文档与安装包产物统一保留在 `.gitignore` 规则外，不得提交进版本库。

## 目录结构
- `AGENTS.md` / `CLAUDE.md`：项目规范唯一真相源（`CLAUDE.md` 单行引用 `@AGENTS.md`）
- `README.md`：GitHub 仓库主页说明
- `.github/workflows/build-android-apk.yml`：Android Release APK 自动构建流水线
- `android/app/build.gradle.kts`：应用依赖与版本号配置
- `android/app/src/main/AndroidManifest.xml`：权限声明、`MainActivity` 与 `PlaybackService` 注册
- `android/app/src/main/java/com/quietplayer/android/`：
  - `QuietPlayerApplication.kt`：应用入口与全局依赖图（Store / Repository / PlaybackEngine / WiFiTransferServer / GitHubSyncManager）
  - `MainActivity.kt`：响应式根布局（手机单栏 / 平板一屏双栏）、人脸优先两阶段解锁鉴权、缓存 `trackExistsChecker` 与「同步并退出」调度
  - `model/AudioModels.kt`：音频、进度、排序、睡眠定时、收听日志与 GitHub 同步数据模型及格式化工具
  - `data/ProgressStore.kt`：播放进度、倍速、默认定时集数、睡眠锁定、目录排序、单线程后台异步写盘（`ioExecutor`）与跨设备秒级进度合并
  - `data/ListeningLogStore.kt`：按时间倒序的 v2 紧凑收听日志后台异步持久化（上限 3000 条、10 分钟同曲合并、12 位短 ID 与按月导出/合并）
  - `data/LibraryRepository.kt`：`files/library` 持久化曲库管理、SAF/多文件导入、时长异步提取、自然与多属性排序、路径+唯一文件名索引
  - `player/PlaybackEngine.kt` & `PlaybackService.kt`：ExoPlayer 封装、进度保存、睡眠定时（按集/按分钟）、节点自动同步与后台媒体服务
  - `sync/GitHubSyncManager.kt`：按月分片（`quietplayer-sync-YYYY-MM.json`）v2 紧凑双向同步引擎、跨月/旧版冷启动衔接、Git Blobs >1MB 兜底、无感后台超时隔离、并发冲突重试与配置码导入导出
  - `wifi/WiFiTransferServer.kt` & `WebUploadPage.kt`：局域网 HTTP 无线传书服务端与内置流式上传网页
  - `ui/theme/Theme.kt` & `ui/components/ArtworkAndIcons.kt`：暖纸书卷配色、字体排版与自定义矢量图标组件
  - `ui/screens/`：`LibraryPane.kt`（含跨目录定位当前播放）、`PlayerPane.kt`、`MiniPlayerBar.kt`、`PlayerSheets.kt`（含队列自动定位）、`ListeningLogScreen.kt`（清爽分栏与本机音频过滤）、`GitHubSyncScreen.kt`、`WiFiTransferScreen.kt`（平板一屏适配）

## 版本号递增规范（强制执行）
每次修改代码并重新构建安装包时，**必须同步递增** `android/app/build.gradle.kts` 中的语义化版本号（`versionName = "MAJOR.MINOR.PATCH"`）与整数构建号（`versionCode`），严禁复用旧版本号：
- **MAJOR（主版本号，如 `1.x.x → 2.0.0`）**：架构重构、不兼容的本地数据变更或产品大改版。
- **MINOR（次版本号，如 `1.0.0 → 1.1.0`）**：新增独立功能模块或多项核心体验升级。
- **PATCH（修订号，如 `1.1.0 → 1.1.1`）**：Bug 修复、UI 细节微调、文案或性能优化。
- **产物命名**：构建出的 APK 自动命名为 `QuietPlayer-v<versionName>.apk`。

## 改动交付与发版工作流（与知识库 `Git推送策略/个人项目.md` `auto-push → main` 一致）
- **页面样式修改**：凡涉及 UI 视觉、排版、配色或页面布局改动，先生成一个**独立自包含的 HTML 预览页**（中文命名落盘于 `docs/设计预览/`，不入 Git；**不要生成图片**，节约图片生成配额）发给用户确认；用户确认后再正式发版。
- **功能修改**：功能代码修改与静态校验完成后，自动按规范递增 `android/app/build.gradle.kts` 中的 `versionCode` 与 `versionName`，直接自动执行 `git commit`、`git push origin main`，通过 `gh run watch` 等待 GitHub Actions 构建完成，自动将产物下载到本地 `build/QuietPlayer-v<versionName>.apk` 并校验完整性（含 `APK Sig Block 42`），全部完成后再通知用户。
- **混合改动（样式 + 功能）**：先出 HTML 样式预览页待用户确认，确认后再自动执行递增版本号 → 提交推送 → 云端构建 → 下载校验 APK 的完整链路。
