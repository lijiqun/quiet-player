# QuietPlayer（静听）项目规范

## 项目定位
原生极简 Android 本地有声书与长音频播放器（Kotlin + Jetpack Compose + Material 3 + AndroidX Media3 ExoPlayer），支持手机竖屏单栏与平板横屏双栏自适应布局：
- **Wi-Fi 无线传书**：内置本地 HTTP 服务端（`ServerSocket`），同局域网浏览器可新建目录、批量/整文件夹流式上传，支持路径穿越校验与传输日志。
- **本机导入与文件库管理**：支持多文件与 `SAF` 整文件夹树导入、新建目录、重命名、批量拖动多选删除与自然数字排序。
- **文件夹内多属性排序**：按名称、修改时间、文件大小、音频时长支持正序/倒序，按目录独立持久化并同步作用于播放队列顺序。
- **播放核心与续播**：单集进度/目录最近集/全局续播持久化、切集保留倍速（`0.5x`~`3.0x`）、快退 15 秒 / 快进 30 秒、圆点进度条拖动、通知栏与锁屏 `MediaSession` 播控联动。
- **睡眠定时与防误触保护**：主推“播完 N 集自动停止并定位到下一集”，辅以“按分钟倒计时 2 秒淡出停止”；定时触发后开启系统锁屏/生物识别验证解锁，解锁弹窗中提示具体锁定原因。
- **按年/月/日分类的收听日志**：倒序时间线自动记录每次收听与 10 分钟内续听合并，支持年/月/日三级筛选、本机文件跳转续播及单条/批量清理。
- **GitHub 多设备无感同步**：通过 GitHub Contents REST API 同步收听日志与播放进度到用户私有仓库，支持路径优先 + 本机唯一文件名兜底匹配、配置码一键导出/导入、无感后台同步及首页「同步并退出」。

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
  - `MainActivity.kt`：响应式根布局（手机单栏 / 平板双栏）、系统解锁鉴权与「同步并退出」调度
  - `model/AudioModels.kt`：音频、进度、排序、睡眠定时、收听日志与 GitHub 同步数据模型及格式化工具
  - `data/ProgressStore.kt`：播放进度、倍速、默认定时集数、睡眠锁定、目录排序与跨设备进度合并持久化
  - `data/ListeningLogStore.kt`：按时间倒序的收听日志持久化（10 分钟同曲合并、设备标识与远端按 ID 合并）
  - `data/LibraryRepository.kt`：本地音频目录管理、SAF/多文件导入、时长异步提取、自然与多属性排序、路径+唯一文件名索引
  - `player/PlaybackEngine.kt` & `PlaybackService.kt`：ExoPlayer 封装、进度保存、睡眠定时（按集/按分钟）、节点自动同步与后台媒体服务
  - `sync/GitHubSyncManager.kt`：GitHub Contents API 双向同步引擎、无感后台超时隔离、并发冲突重试与多设备配置码导入导出
  - `wifi/WiFiTransferServer.kt` & `WebUploadPage.kt`：局域网 HTTP 无线传书服务端与内置流式上传网页
  - `ui/theme/Theme.kt` & `ui/components/ArtworkAndIcons.kt`：暖纸书卷配色、字体排版与自定义矢量图标组件
  - `ui/screens/`：`LibraryPane.kt`、`PlayerPane.kt`、`MiniPlayerBar.kt`、`PlayerSheets.kt`、`ListeningLogScreen.kt`、`GitHubSyncScreen.kt`、`WiFiTransferScreen.kt`

## 版本号递增规范（强制执行）
每次修改代码并重新构建安装包时，**必须同步递增** `android/app/build.gradle.kts` 中的语义化版本号（`versionName = "MAJOR.MINOR.PATCH"`）与整数构建号（`versionCode`），严禁复用旧版本号：
- **MAJOR（主版本号，如 `1.x.x → 2.0.0`）**：架构重构、不兼容的本地数据变更或产品大改版。
- **MINOR（次版本号，如 `1.0.0 → 1.1.0`）**：新增独立功能模块或多项核心体验升级。
- **PATCH（修订号，如 `1.1.0 → 1.1.1`）**：Bug 修复、UI 细节微调、文案或性能优化。
- **产物命名**：构建出的 APK 自动命名为 `QuietPlayer-v<versionName>.apk`。

## 改动交付与发版工作流（本项目专属约定，优先级高于默认不自动推送约定）
- **页面样式修改**：凡涉及 UI 视觉、排版、配色或页面布局改动，先生成一个**独立自包含的 HTML 预览页**（中文命名落盘于 `docs/设计预览/`，不入 Git；**不要生成图片**，节约图片生成配额）发给用户确认；用户确认后再正式发版。
- **功能修改**：功能代码修改与静态校验完成后，自动按规范递增 `android/app/build.gradle.kts` 中的 `versionCode` 与 `versionName`，直接自动执行 `git commit`、`git push origin main`，通过 `gh run watch` 等待 GitHub Actions 构建完成，自动将产物下载到本地 `build/QuietPlayer-v<versionName>.apk` 并校验完整性（含 `APK Sig Block 42`），全部完成后再通知用户。
- **混合改动（样式 + 功能）**：先出样式预览图待用户确认，确认后再自动执行递增版本号 → 提交推送 → 云端构建 → 下载校验 APK 的完整链路。
