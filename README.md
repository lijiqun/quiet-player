# QuietPlayer（静听）

一款专为长音频与有声书打造的极简原生 **Android** 本地音频播放器，采用“暖纸书卷”视觉风格，支持手机竖屏单栏与平板横屏双栏自适应布局（兼容 HarmonyOS 3.0、vivo Pad 与 Android 16 手机）。

## 界面预览

### 手机端（竖屏单栏）

| 本地资料库 | 全屏播放页 | 睡眠定时 | Wi-Fi 无线传书 |
| :---: | :---: | :---: | :---: |
| <img src="assets/screenshots/01-mobile-library.png" width="200" alt="本地资料库" /> | <img src="assets/screenshots/02-mobile-player.png" width="200" alt="全屏播放页" /> | <img src="assets/screenshots/03-mobile-sleep-timer.png" width="200" alt="睡眠定时" /> | <img src="assets/screenshots/04-mobile-wifi-transfer.png" width="200" alt="Wi-Fi 无线传书" /> |

### 平板端（横屏双栏自适应）

<p align="center">
  <img src="assets/screenshots/05-tablet-landscape.png" width="820" alt="平板横屏双栏自适应布局" />
  <br />
  <sub>平板横屏双栏布局（左侧资料库 + 右侧播放器）</sub>
</p>

## 核心功能

- **Wi-Fi 无线传书**：内置轻量本地 HTTP 网页服务，同 Wi-Fi 下电脑/手机浏览器直接打开即可新建文件夹、上传多首音频或直接拖拽整个文件夹（保留目录结构）。
- **本机导入、持久存储与一键定位**：支持从系统文件管理器导入音频文件或整个目录，支持重命名、拖动/长按多选批量删除；音频持久保存在应用内部存储 `files/library`（非临时缓存），清理缓存不会丢失曲库；资料库与播放列表支持**一键定位当前播放**（支持跨目录跳转并高亮提示）。
- **平板横屏一屏适配**：针对平板横屏（`>= 720.dp`）全面优化，播放器、底部弹窗、Wi-Fi 传书、GitHub 同步与分栏收听日志均支持单屏紧凑展示，无需纵向拖拽即可直达全部核心操作。
- **文件夹内自定义排序**：支持按 **名称**（自然数字排序）、**时间**、**大小**、**时长** 进行 **正序 / 倒序** 排列，每个文件夹独立记忆并同步作用于播放队列顺序。
- **记忆进度、倍速与锁屏播控**：自动记忆每集播放位置、已听完状态、目录与全局最近播放；支持 `0.5x`~`3.0x` 倍速切集保留、圆点进度条拖动、`MediaSession` 通知栏与锁屏界面控制。
- **睡眠定时 + 人脸/系统解锁防误触**：支持“播完 N 集自动停止并定位到下一集开头”与“按分钟倒计时淡出停止”；触发定时停止后自动开启防误触锁定，下次播放时优先调用**人脸/生物识别免二次确认解锁**（`BIOMETRIC_WEAK`），并无缝回退系统锁屏密码（兼容无指纹平板与 HarmonyOS 3.0）。
- **清爽收听日志与多维筛选**：采用暖纸书卷时间线与 `2.5dp` 听书进度条，默认展示 **`最近`**（最新 10 条），底部提供 **`查看更多`** 一键直达日期筛选；支持折叠式 **今天 / 年月日 / 目录 / 关键词搜索** 多维筛选；**仅显示本机已有音频的记录**（自动隐藏其他设备独有音频，同时完整保留本地与云端记录）。
- **GitHub 私有仓库多设备无感同步**：
  - 采用 **按月分片 + v2 紧凑格式**（`quietplayer-sync-YYYY-MM.json`），日常每次只同步当月最新分片，跨月或首次升级自动无缝衔接历史分片与旧版单文件，并内置 Git Blobs >1MB 兜底。
  - 优先按完整路径匹配音频，找不到时按本机唯一同名文件兜底续播；日志仅展示当前设备存在的音频，但本地存储与云端同步会完整保留所有设备的记录且互不覆盖。
  - 支持第一台设备生成「配置码」，新设备粘贴一键导入免重复输入。
  - 启动、切回前台、切后台、暂停、播完单集与睡眠定时停止时在后台静默异步执行（本地日志与进度采用单线程异步写盘，日志上限提升至 3000 条），断网或超时绝不阻塞播放；另在首页 `+` 菜单提供 **「同步并退出」** 按钮。

## 工程结构

```text
.
├── .github/workflows/build-android-apk.yml   # GitHub Actions 自动构建 Release APK
├── assets/screenshots/                       # README 界面预览截图
├── android/
│   ├── build.gradle.kts / settings.gradle.kts
│   └── app/
│       ├── build.gradle.kts                  # 编译配置与版本信息 (v1.5.2 / versionCode=13)
│       └── src/main/
│           ├── AndroidManifest.xml
│           ├── res/                          # 图标、配色与矢量资源
│           └── java/com/quietplayer/android/
│               ├── QuietPlayerApplication.kt # 全局依赖注入与自动同步调度
│               ├── MainActivity.kt           # 自适应主界面、系统解锁与同步退出
│               ├── model/                    # 数据模型与格式化工具
│               ├── data/                     # 本地曲库、进度与收听日志持久化
│               ├── player/                   # ExoPlayer 播放引擎与前台 MediaSessionService
│               ├── sync/                     # GitHub Contents API 多设备同步管理器
│               ├── wifi/                     # 局域网 HTTP 传书服务与上传网页
│               └── ui/                       # Compose 主题、图标组件与各功能页面
├── AGENTS.md                                 # 项目开发与版本规范
└── CLAUDE.md                                 # 引用 @AGENTS.md
```

## 云端构建与固定签名（GitHub Actions）

无需本机安装 Android Studio，推送 `android/**` 变更到 `main` 分支（或手动触发 **Build Android APK**）即可在 `ubuntu-latest` 上打包出 `QuietPlayer-v<versionName>.apk`。

如需多次更新直接**覆盖安装**并保留本地音频与进度，请在 GitHub 仓库 `Settings → Secrets and variables → Actions` 配置以下 4 个密钥：
- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

（未配置时工作流会自动生成临时调试密钥，可正常打包测试。）

## 版本信息

- 当前最新版本：**`v1.5.2`**（`versionCode = 13`）
- 历史封版基线标签：**`v1.3.1`**（`versionCode = 9`）
- 已清理早期历史原型阶段遗留的 iOS/Mac 构建脚本与源码，仓库现已完整聚焦于 Android 原生应用。
