# 绘光导图（Huiguang）

<p align="center"><img src="docs/icon.png" width="180" alt="绘光导图图标"></p>

Android 原生思维导图 App，Kotlin + Jetpack Compose，包名 `com.huiguang.mindmap`。
极简、安静的界面，手机与 12.4" 平板同一套代码，所有布局由窗口宽度推导。

## 界面

<p align="center">
  <img src="docs/screenshots/01-home.png" width="45%" alt="首页">
  <img src="docs/screenshots/02-editor.png" width="45%" alt="编辑器">
</p>
<p align="center">
  <img src="docs/screenshots/03-settings.png" width="45%" alt="设置">
  <img src="docs/screenshots/04-ai.png" width="45%" alt="AI 辅助">
</p>
<p align="center">
  <img src="docs/screenshots/05-chat.png" width="45%" alt="对话">
</p>

## 功能

- 思维导图 / 树形图 / 组织结构图 / 时间轴 四种结构
- 选中、拖拽换位、拖拽改归属、增删、内联编辑、撤销/重做、折叠、节点样式、节点内表格
- 大纲视图；宽屏画布 + 大纲双栏
- 首页资料库：文件夹、收藏、回收站、最近打开、真实封面缩略图
- 导出 Markdown / PNG / PDF 并一键分享（写入 `下载/绘光/`）
- 4 种画纸纹理 + 每张文档独立底色 + 调色盘（RGB / HSV / CMYK / HEX）
- 端侧模型管理：OCR / 视觉 / 文本三类；断点续传、SHA-256 校验、本地导入
- 3 套主题色、深浅色、动态玻璃材质

## 端侧模型

模型**不随安装包分发**。在「设置 → AI 辅助 → 管理」里按需下载，或从
`下载/绘光/AI模型/` 本地导入（可在一台设备下载后拷到另一台）。全部走 LiteRT / LiteRT-LM。

| 类别 | 模型 | 大小 | 许可 |
|---|---|---|---|
| OCR | PP-OCRv6 Small（检测 + 识别 + 字符表） | ~55 MB（含 960 宽行包 ~77 MB） | Apache-2.0 |
| 视觉 | Gemma 4 E4B | 3.41 GB | Apache-2.0 / Gemma Terms |
| 视觉 | Gemma 4 E2B | 2.41 GB | Apache-2.0 / Gemma Terms |
| 视觉 | Qwen2-VL 2B | 1.66 GB | Apache-2.0 |
| 视觉 | Qwen3.5 2B VL | 2.94 GB | Apache-2.0 |
| 文本 | Qwen3 0.6B | 585 MB | Apache-2.0 |
| 文本 | Qwen3 1.7B | 1.63 GB | Apache-2.0 |
| 文本 | Qwen2.5 1.5B | 1.49 GB | Apache-2.0 |
| 文本 | Qwen3 4B Thinking | 2.31 GB | Apache-2.0 |
| 文本 | Qwen3.5 2B | 1.97 GB | Apache-2.0 |
| 文本 | Qwen3.5 4B | 2.57 GB | Apache-2.0 |

模型规格（URL / 字节数 / SHA-256）在 `ui/.../ai/ModelCatalog.kt`，都是逐个 HEAD 核对过的真实值。

## 构建

```powershell
cd Huiguang
.\gradlew.bat :app:assembleRelease
```

- 工具链：JDK 17 / AGP 9.1.1 / Gradle 9.3.1 / Kotlin 2.4.21 / compileSdk 37 / minSdk 33
- NDK `28.2.13676358`、CMake `3.31.6`（端侧 llama.cpp 用）
- release 用 debug 签名（可与 debug 包互相覆盖安装），产物默认在 `app/build/outputs/apk/release/`
- `--offline` 只在有暖缓存的开发机上有效；公开 clone 请联网构建并去掉 `--offline`
- 本机 JDK / 构建目录 / CMake staging 目录可按需重定位（可选，普通 clone 无需设置）：
  - `org.gradle.java.home`：指定 JDK（缺省用环境里的 JDK）
  - `buildDirOverride` / `cxxStagingDirOverride`：把构建产物与 CMake staging 挪出源码目录
  - 三者可写进 `~/.gradle/gradle.properties`，或用 `-P...=` 命令行参数、环境变量 `HUIGUANG_BUILD_DIR` / `HUIGUANG_CXX_DIR`

## 模块

```
:app               壳：MainActivity、路由、清单/资源
:ui                Compose 页面、组件、主题令牌、AI 模型页
:core              纯 Kotlin：树/排版/文档/模型规格/平台接口（零 android.*）
:platform-android  Toast/日志/文件/MediaStore/模型下载（唯一平台实现）
```

## 开发

此项目由 AI 编译并构建：DeepSeek-v4.0-Pro、DeepSeek-v4.1-Flash、Kimi-k3.1-Pro、MiniMax-M4。

## 许可

本项目以 **GNU General Public License v3.0** 发布，完整文本见 [LICENSE](LICENSE)。

第三方组件与模型权重的许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
模型权重不随本仓库或 APK 分发。
