<div align="center">

<img src="docs/brand/stars-player.svg" width="112" alt="Stars Player icon">

# Stars Player

**Music, in focus.**

An Apple Music-inspired Android music player focused on visual experience, word-by-word lyric animations, and music library management.

`Android 12+` · `Kotlin` · `Jetpack Compose` · `0.1.0-beta.1`

[简体中文](README.md) · [Download](#download) · [Features](#features) · [Build](#build)

</div>

> Stars Player is a public beta, not a stable release. It is an independent project, not affiliated with Apple or an Apple Music client.

## Download

**[Download Stars Player 0.1.0-beta.1](https://github.com/YMXsz/StarsPlayer/releases/tag/v0.1.0-beta.1)**

- Requires Android 12 (API 31) or newer.
- Choose `arm64-v8a` for most Android phones and tablets, or `universal` if uncertain.
- Other ABI builds are available for compatible devices and emulators. Only the standard application package `mx.starsplayer.music` is distributed.
- This is the first public beta. Report device-specific display, performance or compatibility issues via [Issues](https://github.com/YMXsz/StarsPlayer/issues). Include your device, OS version, and reproduction steps; remove private information from screenshots.

## Screenshots

<div align="center">
  <img src="docs/screenshots/phone-home.png" width="23%" alt="Home">
  <img src="docs/screenshots/phone-player.png" width="23%" alt="Now Playing">
  <img src="docs/screenshots/phone-lyrics.png" width="23%" alt="Timed lyrics">
  <img src="docs/screenshots/phone-album.png" width="23%" alt="Album detail">
  <p><sub>Home · Now Playing · Lyrics · Album detail</sub></p>
  <img src="docs/screenshots/tablet-library.png" width="96%" alt="Tablet library with sidebar">
  <p><sub>Tablet library and sidebar navigation</sub></p>
  <img src="docs/screenshots/tablet-queue.png" width="96%" alt="Landscape player with queue">
  <p><sub>Dual-pane landscape playback and queue</sub></p>
  <img src="docs/screenshots/tablet-lyrics.png" width="96%" alt="Landscape player with lyrics">
  <p><sub>Lyrics and artwork in a dual-pane layout</sub></p>
</div>

## Features

- **Immersive visuals:** artwork-driven colors, animated backgrounds, full-screen artwork and glass UI.
- **Native timed lyrics:** TTML, LRC and text, word highlighting, animated scrolling, backing vocals, translations and pronunciation.
- **Music library:** browse music on the device by album, artist, track and playlist; search, sort, pin and favorite items.
- **Discovery:** personalized recommendations, similar-artist radio and playback charts based on the library and listening history.
- **Playback & queue:** Play Next, queue management, autoplay, shuffle, repeat, adaptive mixing and crossfade/gapless playback strategies.
- **Audio information:** lossless/high-resolution audio indicators based on track metadata, system media controls and background playback.
- **Adaptive UI:** phone and tablet layouts, portrait/landscape playback, and a switchable sidebar.

## Build

Requirements: Android Studio, Android API 37 (minor API 1), Java 25 Gradle daemon. Minimum supported Android version: 12 (API 31).

```powershell
.\gradlew.bat :app:assembleRelease
.\gradlew.bat assembleBothRelease
.\gradlew.bat :app:testDebugUnitTest :lyrics:testDebugUnitTest
```

The standard application is `mx.starsplayer.music`. A package-name compatibility variant, `com.apple.android.music`, is a release-only product flavor of the same app module, and may conflict with another app with that package name. Standard builds retain arm64-v8a, armeabi-v7a, x86_64, x86 and universal APKs; Apple builds only the arm64-v8a APK. Normal Release builds also create the Apple companion. Both release builds are gathered in `build/outputs/apk/bothRelease`; signing is configured separately.

The default lyrics engine is the maintained LyricKt implementation under `third_party/lyrickt` (`stars.lyricsEngine=legacy`). Experimental upstream checkouts, generated APKs, device tooling and signing/SDK configuration are excluded.

## Credits and licenses

- [AndroidX Media3](https://github.com/androidx/media)
- [LyricKt](https://github.com/Zennmn/LyricKt)
- [AMLL](https://github.com/amll-dev/applemusic-like-lyrics)
- [MelismaKit](https://github.com/kmgcc/melismakit)
- [Glasmio](https://github.com/NEORUAA/Glasmio) and [SFCompose](https://github.com/Nevodev/SFCompose) — glass UI and symbol rendering.
- [Lyricify Backgrounds](https://github.com/WXRIW/Lyricify-Backgrounds) and [Pear Wall](https://github.com/Nevodev/Pear-Wall) — background adaptations.

See the [third-party notices](third_party/lyrickt/THIRD_PARTY_NOTICES.md), [LyricKt license](third_party/lyrickt/LICENSE) and individual component/asset license files. Third-party components retain their respective licenses. Stars Player source code is licensed under [GNU AGPL-3.0-only](LICENSE). Third-party assets retain their respective terms. See the [complete third-party notices](THIRD_PARTY_NOTICES.md). The project license does not grant separate rights to Apple or other third-party icons, trademarks or visual assets.

---

<div align="center"><sub>Stars Player · Music, in focus.</sub></div>
