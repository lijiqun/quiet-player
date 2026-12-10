# QuietPlayer（静听）项目规范

## 项目定位
原生极简 iPad/iOS 本地音频播放器（SwiftUI + AVFoundation + Network），支持：
- 局域网 Wi-Fi HTTP 无线传书（文件夹浏览/新建/删除、多文件与整文件夹流式上传）
- 本地文件与多级文件夹导入、自然排序
- 播放进度持久化与单集/目录/全局续播
- 倍速播放（切集保留倍速）
- 锁屏后台播放与控制中心联动
- 睡眠定时：主推“播完 N 集自动停止”，辅以“按分钟倒计时淡出停止”

## 工程与构建约定
- **零第三方依赖**：仅使用 Apple 系统框架（`SwiftUI`、`AVFoundation`、`MediaPlayer`、`Network`、`UniformTypeIdentifiers`）。
- **XcodeGen 单 Target 管理**：工程配置唯一来源为 `project.yml`，切勿手改或提交 `.xcodeproj`。
- **语言与系统兼容基线**：
  - `SWIFT_VERSION: "5.0"`
  - `IPHONEOS_DEPLOYMENT_TARGET: 16.0`（支持 iPhone 与 iPad，`TARGETED_DEVICE_FAMILY: "1,2"`）
  - **严禁使用 iOS 17+ 专属 API**（如 `@Observable`、`ContentUnavailableView`、`.sensoryFeedback`、双参数 `.onChange(of:) { old, new in }`），统一使用 `ObservableObject` / `@Published` / `@StateObject` / `@ObservedObject` 与单参数 `.onChange(of:) { newValue in }`。
- **云端编译**：通过 `.github/workflows/build-ipa.yml` 在 `macos-15` Runner 上编译无签名 `.ipa`（`CODE_SIGNING_ALLOWED=NO`），供 Sideloadly / SideStore 侧载安装。

## 目录结构
- `project.yml`：XcodeGen 工程配置
- `.github/workflows/build-ipa.yml`：GitHub Actions 自动构建脚本
- `Sources/QuietPlayerApp.swift`：应用入口与全局依赖注入
- `Sources/Models/`：数据模型与格式化工具
- `Sources/Services/`：进度持久化、文件库管理、音频播放器、HTTP 传书服务器及内嵌网页
- `Sources/Views/`：SwiftUI 界面组件
- `Sources/Assets.xcassets/`：图标与强调色资源
- `Sources/Info.plist`：后台音频、文件共享与局域网权限声明
- `android/`：Android 原生端工程（Kotlin + Jetpack Compose + Material 3 + AndroidX Media3 ExoPlayer，支持手机单栏与平板横屏双栏）
- `.github/workflows/build-android-apk.yml`：GitHub Actions 自动构建 Android Release `.apk`

## Android 子工程约定
- **兼容性基线**：`minSdk = 26`、`compileSdk = 35`、`targetSdk = 35`（兼顾 HarmonyOS 3.0 API 29、vivo Pad 与 Android 16 手机）。
- **暖纸书卷极简风 Design Tokens**：主背景 `#F7F3EB`、象牙白表面 `#FFFDF9`、次级底色 `#EFE9DC`、描边 `#E5DDD0`、主文字 `#1E2430`、次文字 `#687082`、深墨蓝 `#26467A`、琥珀暖金 `#C68B3C`、青苔绿 `#3E8E6E`（定义于 `android/app/src/main/res/values/colors.xml` 与 `Theme.kt`）。
- **后台锁屏播放**：通过 `PlaybackService : MediaSessionService` 托管前台媒体服务，切集保留倍速、支持按集数自动停止与按分钟淡出停止。
- **固定自签名**：Release 签名由 GitHub Repository Secrets 注入（本地备份于 `build/keystore/quietplayer-release.jks`，不入 Git），保证升级可直接覆盖安装。

## 版本号递增规范（强制执行）
每次修改代码并重新构建安装包时，**必须同步递增**语义化版本号（`MAJOR.MINOR.PATCH`）与整数构建号（Android `versionCode` / iOS `CURRENT_PROJECT_VERSION`），严禁复用旧版本号：
- **MAJOR（主版本号，如 `1.x.x → 2.0.0`）**：架构重构、不兼容的本地数据变更或产品大改版。
- **MINOR（次版本号，如 `1.0.0 → 1.1.0`）**：新增独立功能模块或多项核心体验升级（例如批量删除、系统解锁校验、播放器核心交互新增等）。
- **PATCH（修订号，如 `1.1.0 → 1.1.1`）**：Bug 修复、UI 细节微调、文案或性能优化。
- **产物命名**：Android 构建出的 APK 自动命名为 `QuietPlayer-v<versionName>.apk`。
