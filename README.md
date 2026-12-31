<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.webp" width="112" alt="Stars Player 图标">

# Stars Player

**让音乐成为界面本身。**

一款注重视觉体验、逐字歌词动画和音乐资料库管理的 Android 音乐播放器。

`Android 12+` · `Kotlin` · `Jetpack Compose` · `1.0.0-beta.1`

[English](README.en.md) · [功能](#功能) · [界面预览](#界面预览) · [构建](#构建)

</div>

> 当前处于 Beta 开发阶段，尚未正式发布。Stars Player 是独立项目，不隶属于 Apple，也不是 Apple Music 的客户端。

## 界面预览

### 手机

<div align="center">
  <img src="docs/screenshots/phone-home.jpg" width="23%" alt="主页推荐与玻璃导航栏">
  <img src="docs/screenshots/phone-player.jpg" width="23%" alt="正在播放与专辑封面">
  <img src="docs/screenshots/phone-lyrics.jpg" width="23%" alt="逐字歌词、日语音译及翻译">
  <img src="docs/screenshots/phone-album.jpg" width="23%" alt="专辑详情与动态取色">
</div>

<p align="center"><sub>主页 · 播放页 · 实时歌词 · 专辑详情</sub></p>

### 平板

<div align="center">
  <img src="docs/screenshots/tablet-library.jpg" width="96%" alt="平板侧栏与多列专辑资料库">
  <p><sub>可切换的侧栏导航与多列资料库</sub></p>
  <img src="docs/screenshots/tablet-queue.jpg" width="96%" alt="平板横屏双栏播放页及播放队列">
  <p><sub>横屏双栏播放与继续播放队列</sub></p>
  <img src="docs/screenshots/tablet-lyrics.jpg" width="96%" alt="平板横屏双栏歌词">
  <p><sub>封面、播放控制与实时歌词同屏</sub></p>
</div>

以上截图为 Stars Player 实机测试画面；平板布局使用 4:3 测试分辨率。展示曲目、歌词及专辑插画属于各自权利人，不随应用提供音乐文件。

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

在项目根目录构建普通版本：

```powershell
.\gradlew.bat :app:assembleRelease
```

构建两种应用包变体：

```powershell
.\gradlew.bat assembleBothRelease
```

普通版本为 `mx.starsplayer.music`；另一个包名兼容变体为 `com.apple.android.music`，二者共享应用源代码。双版本 APK 汇总于 `build/outputs/apk/bothRelease`，签名配置需由开发者单独设置。请注意包名兼容变体可能与设备上的同包名应用冲突。

运行主要模块的单元测试：

```powershell
.\gradlew.bat :app:testDebugUnitTest :lyrics:testDebugUnitTest
```

## 项目结构

| 模块 | 职责 |
| --- | --- |
| `app` | 音乐资料库、播放器、播放服务、应用界面与数据处理 |
| `appApple` | 共享源码的应用包名兼容变体 |
| `third_party/lyrickt/lyrics` | 原生 TTML 解析、逐字歌词排版、渲染及动画 |
| `glasmioUi` / `glasmioIcons` / `glasmioGlass` | 玻璃材质、交互组件和图标 |
| `docs` | 架构、性能优化、歌词组件和实现记录 |

歌词引擎默认采用项目维护的 LyricKt 实现（`stars.lyricsEngine=legacy`）。试验性上游对比源码、生成的 APK、设备脚本及签名配置不纳入仓库。

## 第三方组件与致谢

- [AndroidX Media3](https://github.com/androidx/media) — Android 媒体播放基础。
- [LyricKt](https://github.com/Zennmn/LyricKt) — Kotlin 原生逐字歌词组件。
- [AMLL](https://github.com/amll-dev/applemusic-like-lyrics) 与 [MelismaKit](https://github.com/kmgcc/melismakit) — 歌词相关渲染、动画和布局实现的参考及适配，具体范围见 [第三方声明](third_party/lyrickt/THIRD_PARTY_NOTICES.md)。
- Glasmio — 玻璃材质及 UI 组件。

第三方组件与资源遵循各自的许可及声明。请参阅组件目录、[LyricKt 许可证](third_party/lyrickt/LICENSE) 和应用资源中的许可文件。本仓库的说明不授予 Stars Player 自身代码额外的开源许可。

---

<div align="center"><sub>Stars Player · Music, in focus.</sub></div>
