# Stars Player

Android music player with native timed lyrics, adaptive phone/tablet layouts, media-library management and playback controls.

## Build

Open the project in Android Studio with the Android SDK installed. The Gradle wrapper is included. The current configuration uses Android API 37 (minor API 1) and a Java 25 Gradle daemon; application/library output targets are defined by the individual modules.

Build both release variants from the project root:

```powershell
.\gradlew.bat assembleBothRelease
```

The standard app (`mx.starsplayer.music`) and Apple-package variant (`com.apple.android.music`) share application source. Release APKs are gathered under `build/outputs/apk/bothRelease`; signing is configured separately.

Run the primary application and lyric unit tests:

```powershell
.\gradlew.bat :app:testDebugUnitTest :lyrics:testDebugUnitTest
```

The default lyrics engine is the maintained, customized LyricKt compatibility implementation in `third_party/lyrickt`. Temporary upstream comparison checkouts, device-specific test tools, generated APKs and local signing/SDK settings are kept outside version control.

## Third-party components

Third-party code and assets retain their respective licenses and notices, including LyricKt, AMLL/MelismaKit adaptations and the Glasmio modules. See the license and notice files in those components and the application's asset-license directories. This private project snapshot does not grant a new license for Stars Player's own code.
