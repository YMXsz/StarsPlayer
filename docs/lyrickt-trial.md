# LyricKt A/B trial

The normal/default build remains on the existing Stars Player renderer. This is an isolated trial, not a replacement or a migration of user data.

## Source selections

- Legacy: `third_party/lyrickt/lyrics` (unchanged) and `app/src/lyricsLegacy/java` (three original app adapter files, moved byte-for-byte).
- Trial: upstream [3d77374](https://github.com/Zennmn/LyricKt/commit/3d773743c3e928061b81d4c2637004fa6670f069), separate checkout at `third_party/lyrickt-upstream-trial`, and `app/src/lyricsUpstream/java`.
- Both application modules select the same source set using `stars.lyricsEngine=legacy|upstream`. Invalid values fail settings evaluation. Omitted means legacy.

Upstream library adaptations are limited to the host-compatible Gradle configuration, data-only prepared-song metadata/equality and share DTO, plus exposing the existing voice alignment function needed by the separate static lyric viewer. All upstream rendering, layout, timing, seek and parser algorithms remain unmodified.

The trial retains the playback page shell, media file loading and LRC/TXT import, live player clock, seek confirmation, translation/pronunciation toggles, lifecycle, and measured viewport obstruction/insets. The old engraving/font sizes, row motion tuning, custom theme, custom fades, custom prewarm/cache, held/last-line focus, share flight, manual thumb/rebound and control-collapse gesture tuning aren't used by the trial renderer. The standalone lyric-reading/share page and playback background remain host UI, not renderer changes.

## Build and rollback

Build the isolated signed test package:

    .\gradlew.bat "-Pstars.lyricsEngine=upstream" "-Pstars.isolatedPerfTest=true" "-Pkotlin.daemon.jvmargs=-Xmx3072m" --max-workers=1 :lyrics:testDebugUnitTest :app:assemblePerfRelease --offline --console=plain

Normal build with no flag or explicit `-Pstars.lyricsEngine=legacy` selects the original renderer. To immediately roll back just the installed test package without deleting app data, install the prior APK with adb install -r:

    tools/lyrics-ab/legacy/StarsPlayer-legacy-arm64.apk

Legacy APK SHA-256: BF679CD26F51FBEBC0077D28CD112BCFA3E7338443A6A2C1860BFCA4C030AC1E.

Legacy host SHA-256:
- PlayerLyrics.kt: 0990F75DB28CFFAA5A85E36719A61209923BC4F69090A78009FD6F16B18CF057
- PlayerLyricsLoader.kt: F96B7598BA2941521B505ED73CD536804F4876F103D76582E8C0862BFAC1AC8F
- PlayerLyricInkTheme.kt: 992B67820E44BCDD6BAA283DBC8925FC25E96D6D015F896042C15B0DB052177E

Do not publish production artifacts using the trial flag until its behavior has been accepted. The normal and Apple package installations stay untouched during the trial.
## 2026-12-31 verification

- Upstream build: 305/305 unit tests, app perfRelease and appApple release Kotlin compiled, signed perfRelease APK installed in the existing perftest package.
- Legacy rollback build: 819/819 app unit tests and appApple release Kotlin compiled successfully after selecting legacy.
- Trial signed ARM64 APK: tools/lyrics-ab/upstream/StarsPlayer-LyricKt-3d77374-arm64.apk
- Trial APK SHA-256: D56BC8F45EEB62CC0F675D8DB3CB7E63E562238FBEF9E67181E19E75D5A8A356
- vivo V2426A: same-track and same-position comparison at 13-inch simulation; played/paused, manually scrolled, tapped a row and sought successfully. Japanese TTML pronunciation and Chinese translation displayed in landscape and portrait; switching pronunciation off reflowed rows.
- Observed trial difference: unhighlighted lyrics are significantly darker/more blurred; focused line uses upstream per-word ink rather than legacy full-line white base, larger native text/row spacing, centered inline readings rather than Stars Player's aligned word starts. This is an unmodified-upstream-rendering trial, not the final production design. Recommend keeping legacy as the production default while evaluating the trial.
## HDR compatibility investigation (10:37 CST)

The original trial's gray/yellow-looking word ink was not an intentional upstream lyric color. Confirmed the perftest window is COLOR_MODE_HDR. The existing legacy renderer already had an HDR-specific alpha-mask shader: the normal drawBitmap(ALPHA_8, paint) path can convert translucent white coverage into opaque-looking gray on this device. At the same displayed 2:34 in the Chinese test track, the unpatched trial contained 2,870 exact RGB(125,125,125) pixels in the current lyric ROI and 4,002 pixels with a blue component below the background. After restoring only the existing coverage-correct HDR shader and enabling it for HDR hardware canvases, both counts became zero. Normal SDR, upstream palette, motion, seek, wrapping and cache policy remain unchanged.

Rebuilt 305/305 upstream tests and perfRelease. Fixed test APK: tools/lyrics-ab/upstream/StarsPlayer-LyricKt-3d77374-HDR-arm64.apk; SHA-256 E385A3589EECFDC38ED3BECD6C4284E454153956549391DD4BED7AD1FFAA83CE. Previous unpatched trial and legacy APK remain stored separately. Verified same-position Chinese rendering, Japanese with annotations, and paused seek; no change to normal release default.
## Selective update decision (2026-12-31, 12:04 CST)

User rejected wholesale upstream behavior. The default and Apple builds retain the legacy adapter and customized engine; the 3d77374 candidate and its APKs remain available only for comparison. Legacy originals for all edited files are copied to tools/lyrics-ab/legacy/source-before-selective-20261231, with the original signed APK preserved.

Selective backport: TTML ms/s/m/h and safe malformed-time checks (preserve existing multi-token pronunciation, Latin-track recognition, and solo-vocal width logic); Ruby positioning over letters rather than decorative punctuation without changing existing Romanization spacing; keep primary breaks when inline annotation rows still fit using legacy fractional metrics; lyric offset updates and media-time click/long-press seek conversion; confirmed nonzero backward reader correction while retaining legacy smooth interpolation and the ordinary seek path. Prior animation/stagger springs, focus at lyric end, sweep, brightness, typeface, layout, gradients, host gestures, lifecycle and panel behavior remain intact. Old implementation already performs locale-specific BudouX and timed-token pause-aware wrapping, so no wholesale replacement of the planner or its cache. Existing drag preview and lifecycle support are retained, not reintroduced from upstream; progressive prefetch or new animation behavior are not included. Preserve applicable MelismaKit and LyricKt notices.

## Selective update verification and progressive preparation A/B (2026-12-31, 12:42 CST)

Selective legacy build: 312 lyric tests and 819 app tests, no failures/errors/skips. Both regular and Apple Release builds succeeded, six APKs in grouped release output. Installed signed perftest, verified native phone mode using 《唯有追赶风的方向》 and confirmed live backing vocals remain expanded with sweep paused. Final baseline APK SHA-256 649447FAB28A60E6A983A41A080F6EE1D7A4B978D67D558DD5544D5B6949321E.

A/B used the same isolated signed APK (SHA-256 DD3DE13EAB2BC34006B149FB30B74F64FE9312AF57909DB9C049FE8ACD7B9CEE), old typography/motion/gradient/host unchanged, device vivo V2426A at native 1260x2800/560dpi. A full-song preparation; B window of 20 rows near focus and prepared remaining geometry in short background batches (same line-break model, glyph cache and renderer). Existing initial viewport and entering glyph prewarm remain; no duplicated prefetch or renderer replacement. Mode selected via an app-specific external marker, with probe-enabled APK verified. Vivo did not expose the app's internal info-level stage logs, so measured visible end-to-end outcomes, not isolated CPU stage time.

《唯有追赶风的方向》 (33 TTML rows), 30 seconds paused, 3 A/3 B interleaved cold process launches. At 60fps sampled from native screen recordings, measure selected lyric-button half-contrast to active glyph half/90%-contrast. A readable 300/300/317 ms, B 333/300/300 ms (medians 300/300); A near stable 350/350/367 ms, B 367/350/350 ms (medians 350/350). Six identical scrolling gestures each run, Android gfxinfo P50 A 12/12/13, B 12/13/11 ms; P95 A 20/21/21, B 21/20/20 ms. All 0 reported jank. Warm switch from the same first song to 《在银河中孤独摇摆》, new cover template detection to new lyric template detection: A 83/67/100, B 83/83/67 ms (medians 83/83).

《祝福》 (49 TTML rows, Romanization and translation enabled), 26 seconds paused, 2 A/2 B. Readable A 317/317 ms, B 317/300 ms; near stable A 350/333, B 333/333 ms. P50 A 12/13, B 12/12 ms; P95 A 21/21, B 21/20 ms; one B run 2 janky frames (0.35%), all other runs 0. Final visual layout identical across matching frames. These differences are in the range of one recorded frame or run-to-run variation; no material user-visible speed gain demonstrated for these two tracks. Not a CPU/memory claim and not a general proof for extremely long lyrics.

Decision: retain existing full-song preparation and glyph warmup. Archived experiment source and raw numeric metrics under tools/lyrics-ab/progressive-trial-20261231; experiment APK retained for repeatable comparison. Restored pre-experiment source byte-for-byte and reinstalled the selective legacy baseline signed APK without clearing app data or modifying regular/Apple releases. Removed test marker and reset temporary logging property. Phone asleep.
