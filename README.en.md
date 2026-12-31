<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.webp" width="112" alt="Stars Player icon">

# Stars Player

**Music, in focus.**

An Android music player built around immersive visuals, native timed lyrics, and an organized music library.

`Android 12+` · `Kotlin` · `Jetpack Compose` · `1.0.0-beta.1`

[简体中文](README.md) · [Features](#features) · [Build](#build)

</div>

> Stars Player is currently in beta development and has not been officially released. It is an independent project, not affiliated with Apple or an Apple Music client.

## Screenshots

<div align="center">
  <img src="docs/screenshots/phone-home.jpg" width="23%" alt="Home">
  <img src="docs/screenshots/phone-player.jpg" width="23%" alt="Now Playing">
  <img src="docs/screenshots/phone-lyrics.jpg" width="23%" alt="Timed lyrics">
  <img src="docs/screenshots/phone-album.jpg" width="23%" alt="Album detail">
  <p><sub>Home · Now Playing · Lyrics · Album detail</sub></p>
  <img src="docs/screenshots/tablet-library.jpg" width="96%" alt="Tablet library with sidebar">
  <p><sub>Tablet library and sidebar navigation</sub></p>
  <img src="docs/screenshots/tablet-queue.jpg" width="96%" alt="Landscape player with queue">
  <p><sub>Dual-pane landscape playback and queue</sub></p>
  <img src="docs/screenshots/tablet-lyrics.jpg" width="96%" alt="Landscape player with lyrics">
  <p><sub>Lyrics and artwork in a dual-pane layout</sub></p>
</div>

These are actual test-device screenshots, with a 4:3 simulated tablet display. Music, lyrics and artwork shown belong to their respective rights holders; songs are not bundled with the app.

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

The standard application is `mx.starsplayer.music`. A package-name compatibility variant, `com.apple.android.music`, shares the same source and may conflict with another app with that package name. Both release builds are gathered in `build/outputs/apk/bothRelease`; signing is configured separately.

The default lyrics engine is the maintained LyricKt implementation under `third_party/lyrickt` (`stars.lyricsEngine=legacy`). Experimental upstream checkouts, generated APKs, device tooling and signing/SDK configuration are excluded.

## Credits and licenses

- [AndroidX Media3](https://github.com/androidx/media)
- [LyricKt](https://github.com/Zennmn/LyricKt)
- [AMLL](https://github.com/amll-dev/applemusic-like-lyrics)
- [MelismaKit](https://github.com/kmgcc/melismakit)
- Glasmio UI, icons and glass modules.

See the [third-party notices](third_party/lyrickt/THIRD_PARTY_NOTICES.md), [LyricKt license](third_party/lyrickt/LICENSE) and individual component/asset license files. Third-party components retain their respective licenses. This repository description does not grant a new license for Stars Player's own code.

---

<div align="center"><sub>Stars Player · Music, in focus.</sub></div>
