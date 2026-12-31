# LyricKt upstream

https://github.com/Zennmn/LyricKt/tree/5e09ab4c4ad609e9af7e0f92df3b2d5039409858

## StarsPlayer integration changes (2026-12-16)

- Adapted only the upstream Android module build script to the host's Android Gradle Plugin, built-in Kotlin, serialization plugin version, and compile SDK.
- StarsPlayer opts into exact line-start following and only resumes following from manual browsing when the new active line is visible. The playing position keeps updating during host scrollbar drags, but the viewport does not follow. The upstream defaults remain unchanged.
- StarsPlayer's Compose adapter and LRC import code live in the app module.
- The upstream LICENSE, THIRD_PARTY_NOTICES.md, and licenses directory are retained alongside the module.
