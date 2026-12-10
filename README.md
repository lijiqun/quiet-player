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
- **本机导入与多级目录管理**：支持从系统文件管理器导入音频文件或整个目录，支持重命名、拖动/长按多选批量删除。
- **文件夹内自定义排序**：支持按 **名称**（自然数字排序）、**时间**、**大小**、**时长** 进行 **正序 / 倒序** 排列，每个文件夹独立记忆并同步作用于播放队列顺序。
- **记忆进度、倍速与锁屏播控**：自动记忆每集播放位置、已听完状态、目录与全局最近播放；支持 `0.5x`~`3.0x` 倍速切集保留、圆点进度条拖动、`MediaSession` 通知栏与锁屏界面控制。
- **睡眠定时 + 系统解锁防误触**：支持“播完 N 集自动停止并定位到下一集开头”与“按分钟倒计时淡出停止”；触发定时停止后自动开启防误触锁定，下次播放时调用系统锁屏密码/生物识别确认。
- **收听日志（按年/月/日分类）**：按时间倒序记录每次收听的设备、时间与精确进度，支持年/月/日三级筛选，点击任意记录从当时位置继续播放。
- **GitHub 私有仓库多设备无感同步**：
  - 使用用户自己的 GitHub 私有仓库保存收听日志与播放进度（优先完整路径匹配，找不到时按本机唯一同名文件兜底续播，无文件时清晰提示 `本机无该音频文件`）。
  - 支持第一台设备生成「配置码」，新设备粘贴一键导入免重复输入。
  - 启动、切回前台、切后台、暂停、播完单集与睡眠定时停止时在后台静默异步执行，断网或超时绝不阻塞或打扰正常播放；另在首页 `+` 菜单提供 **「同步并退出」** 按钮，确保退出前完成上传再关闭任务。

## 工程结构

```text
.
├── .github/workflows/build-android-apk.yml   # GitHub Actions 自动构建 Release APK
├── assets/screenshots/                       # README 界面预览截图
├── android/
│   ├── build.gradle.kts / settings.gradle.kts
│   └── app/
│       ├── build.gradle.kts                  # 编译配置与版本信息 (v1.3.1 / versionCode=9)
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

## 版本封版

- 当前封版标签：**`v1.3.1`**（`versionCode = 9`）
- 已清理早期历史原型阶段遗留的 iOS/Mac 构建脚本与源码，仓库现已完整聚焦于 Android 原生应用。
