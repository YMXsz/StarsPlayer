<div align="center">

<img src="docs/brand/stars-player.svg" width="112" alt="Stars Player 图标">

# Stars Player

**让音乐成为界面本身。**

一款注重视觉体验、逐字歌词动画和资料库管理的类Apple Music风格Android音乐播放器。

`Android 12+` · `Kotlin` · `Jetpack Compose` · `0.1.0-beta.1`

[English](README.en.md) · [下载](#下载) · [功能](#功能) · [界面预览](#界面预览) · [构建](#构建)

</div>

> 当前为 Beta 公开测试阶段，尚未达到正式稳定版。Stars Player 是独立项目，不隶属于 Apple，也不是 Apple Music 的客户端。

## 下载

**[下载 Stars Player 0.1.0-beta.1](https://github.com/YMXsz/StarsPlayer/releases/tag/v0.1.0-beta.1)**

- Android 12（API 31）及以上。
- 大多数安卓手机和平板选择 `arm64-v8a`；不确定设备架构时选择 `universal`。
- 其余架构版本适用于相应设备或模拟器。仅发布普通包名 `mx.starsplayer.music`。
- 这是首个公开测试版，个别机型可能存在显示、性能或兼容性问题。欢迎通过 [Issues](https://github.com/YMXsz/StarsPlayer/issues) 反馈，附上设备、系统版本、复现步骤和截图（请勿附上私人信息）。

## 界面预览

### 手机

<div align="center">
  <img src="docs/screenshots/phone-home.png" width="23%" alt="主页推荐与玻璃导航栏">
  <img src="docs/screenshots/phone-player.png" width="23%" alt="正在播放与专辑封面">
  <img src="docs/screenshots/phone-lyrics.png" width="23%" alt="逐字歌词、日语音译及翻译">
  <img src="docs/screenshots/phone-album.png" width="23%" alt="专辑详情与动态取色">
</div>

<p align="center"><sub>主页 · 播放页 · 实时歌词 · 专辑详情</sub></p>

### 平板

<div align="center">
  <img src="docs/screenshots/tablet-library.png" width="96%" alt="平板侧栏与多列专辑资料库">
  <p><sub>可切换的侧栏导航与多列资料库</sub></p>
  <img src="docs/screenshots/tablet-queue.png" width="96%" alt="平板横屏双栏播放页及播放队列">
  <p><sub>横屏双栏播放与继续播放队列</sub></p>
  <img src="docs/screenshots/tablet-lyrics.png" width="96%" alt="平板横屏双栏歌词">
  <p><sub>封面、播放控制与实时歌词同屏</sub></p>
</div>

## 功能

| 功能 | 说明 |
| --- | --- |
| **流动视觉** | 封面取色、动态背景、全屏插画、玻璃导航与自然的交互过渡。 |
| **实时歌词** | 支持 TTML、LRC 和文本歌词，提供逐字高亮、歌词滚动、背景和声、翻译及独立音译/注音。 |
| **音乐资料库** | 按专辑、艺人、歌曲及播放列表整理设备中的音乐，支持收藏、置顶、搜索和排序。 |
| **专属推荐** | 基于资料库和播放记录提供专属推荐、相似艺人电台及播放榜单。 |
| **播放与队列** | 插播、随后播放、自动连播、循环与随机播放；支持跨曲智能过渡、普通淡入淡出与无缝播放策略。 |
| **音质信息** | 根据歌曲的音频信息展示无损及高解析度无损等标识，支持系统媒体控制与后台播放。 |
| **自适应布局** | 手机与平板采用对应的导航、播放页和歌词布局；平板支持横竖屏和可切换侧栏。 |

## 构建

### 环境要求

- Android Studio
- Android SDK Platform 37（minor API 1）
- Java 25 Gradle daemon（项目附带 Gradle Wrapper 和 JVM 工具链配置）
- 运行设备：Android 12（API 31）及以上

在项目根目录构建 Release（同时生成 Apple 包名兼容版）：

```powershell
.\gradlew.bat :app:assembleRelease
```

也可使用汇总任务构建：

```powershell
.\gradlew.bat assembleBothRelease
```

普通版本为 `mx.starsplayer.music`；另一个包名兼容变体为 `com.apple.android.music`，二者是同一个 app 模块的产品变体，共享应用源代码。普通版保留 arm64-v8a、armeabi-v7a、x86_64、x86 及通用 APK，Apple 版仅生成 arm64-v8a APK。双版本 APK 汇总于 `build/outputs/apk/bothRelease`，签名配置需由开发者单独设置。请注意包名兼容变体可能与设备上的同包名应用冲突。

运行主要模块的单元测试：

```powershell
.\gradlew.bat :app:testDebugUnitTest :lyrics:testDebugUnitTest
```

## 项目结构

| 模块 | 职责 |
| --- | --- |
| `app` | 音乐资料库、播放器、播放服务、应用界面与数据处理；包含 standard 与 apple 两个构建变体 |
| `third_party/lyrickt/lyrics` | 原生 TTML 解析、逐字歌词排版、渲染及动画 |
| `glasmioUi` / `glasmioIcons` / `glasmioGlass` | 玻璃材质、交互组件和图标 |
| `docs` | 架构、性能优化、歌词组件和实现记录 |

歌词引擎默认采用项目维护的 LyricKt 实现（`stars.lyricsEngine=legacy`）。试验性上游对比源码、生成的 APK、设备脚本及签名配置不纳入仓库。

## 第三方组件与致谢

- [AndroidX Media3](https://github.com/androidx/media) — Android 媒体播放基础。
- [LyricKt](https://github.com/Zennmn/LyricKt) — Kotlin 原生逐字歌词组件。
- [AMLL](https://github.com/amll-dev/applemusic-like-lyrics) 与 [MelismaKit](https://github.com/kmgcc/melismakit) — 歌词相关渲染、动画和布局实现的参考及适配，具体范围见 [第三方声明](third_party/lyrickt/THIRD_PARTY_NOTICES.md)。
- [Glasmio](https://github.com/NEORUAA/Glasmio) 与 [SFCompose](https://github.com/Nevodev/SFCompose) — 玻璃材质、UI 及符号渲染。
- [Lyricify Backgrounds](https://github.com/WXRIW/Lyricify-Backgrounds)、[Pear Wall](https://github.com/Nevodev/Pear-Wall) — 动态背景参考与适配。

本项目源码采用 [GNU AGPL-3.0-only](LICENSE) 许可证。第三方组件与资源遵循各自许可，详见 [LyricKt 许可证](third_party/lyrickt/LICENSE)、[第三方声明](third_party/lyrickt/THIRD_PARTY_NOTICES.md) 及[完整第三方声明](THIRD_PARTY_NOTICES.md)。项目许可证不授予 Apple 或其他第三方图标、商标及视觉资源的独立授权。

---

<div align="center"><sub>Stars Player · Music, in focus.</sub></div>
