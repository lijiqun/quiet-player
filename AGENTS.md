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
