# First detail entry and animation fixes — 2026-12-26

## Diagnosis and scope

On the physical vivo V2426A, the existing signed Apple Release installed at 22:10 was force-stopped and reopened, then the same Home album was opened twice. FrameTimeline peaks on the first entry were 42.29 and 50.65 ms; repeats were 34.05 and 34.85 ms. The first entry included ~15.8 ms recompose, ~9.8 ms measure/layout, background copying GC and RenderThread buffer waits. First-run graphics compilation is a separate source of delays.

- Two full-window album entry BoxWithConstraints were replaced by the normal Box using the existing measured Activity viewport. Preserve the cover flight, palette, geometry, gestures, list state and 320/250 ms curves.
- Replace the previous unconditional metadata scan 500 ms after catalog indexing with a bounded, priority-ordered idle warmup. Only the leading cards of the actual visible tab are selected, canonical full album metadata is cached, up to three full-size detail artwork variants use the same existing LRU and Bitmap.prepareToDraw, plus selected artist cover and up to two playlist palettes. Wait for the real initial rendering and a 350 ms quiet interval; cancel on navigating, scrolling, expanded player, active search, foreground lifecycle stop or permission loss. A native decode already in flight can complete; no extra background UI, textures or persistent caches are created.
- Android documentation: [slow rendering and bitmap upload](https://developer.android.com/topic/performance/vitals/render), [Compose SubcomposeLayout costs](https://developer.android.com/codelabs/jetpack-compose-performance), [Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles/overview).
- The first isolated R8 revision had a 56.05 ms outlier directly after reinstall: trace shows 17.24 ms CreateGraphicsPipeline-CompileAfterCacheMiss, JIT compiling GlassSurfaceKt and IosMenusKt at 18.86/15.76 ms, and RenderThread flush. Add five exact compiled-method rules (two observed JIT methods, AlbumDetail, AlbumCard, AlbumCoverFlights) to the shared baselineProfiles/first-entry-navigation.txt. No broad wildcard, forced refresh, image resolution loss or production runtime monitor. The AGP-produced DM can be installed with its matching APK to enable speed-profile during install. A standalone sideload may apply a profile later; the driver’s first actual GPU pipeline compile is not guaranteed to be eliminated by data prefetch/AOT.
- Parallel page closing: isolate the existing scaffold page-edge black-coverage shadow from native glass recipes, remove its extra blur-result layer and explicitly tint final coverage black. On vivo dark theme both button back and inside-screen horizontal swipe back showed no white gradient. Restore original theme afterwards.
- First-launch HDR: opt-in only for welcome buttons; retain size, tint, shape, and press interaction; cap super-white contribution on left/right normal directions in both glass shader variants, retaining vertical highlights. Both onboarding screens rendered on actual debug test device without shader crash. SDR screenshot cannot establish measured physical HDR luminance. Only isolated onboarding preference was temporarily backed up and exactly restored.
- Dynamic insertion audit: shared existing keyed item fade/placement used in Home, Browse, search, library grids, playlist suggestions/tracks, selectors, pinned entry and album extra sections; preserve the Tab exception and settled page gates. Same-row newly presented keys get fade without replaying on initial mount. This is a source audit of identified locations, not exhaustive visual proof of every insertion path.
- Neutral list play/shuffle uses shared dark elevatedBackground (#1C1C1E) instead of 6% white on black (#0F0F0F); light remains unchanged. User confirmed this color after actual device check. Album/tinted artwork-specific buttons are intentionally unaffected.

## Device measurement

Same isolated package/data, portrait 1260x2800, thermal status 0. A was an older optimized isolated Release (13:29, with longer card animation); C was the first combined candidate (22:29). The separate signed Apple Release reproduction above was not overwritten. This is a comparative check, not a single-change causal AB because animations and other fixes also changed.

| Variant | Run | First open peak ms/misses | Second open peak ms/misses | Library entry peak ms/misses |
|---|---:|---:|---:|---:|
| A | 1 | 44.45 / 1 | 29.74 / 0 | 41.63 / 3 |
| A | 2 | 41.88 / 2 | 43.02 / 0 | 44.78 / 1 |
| A | 3 | 33.93 / 2 | 36.17 / 2 | 29.73 / 3 |
| C | 1 | 56.05 / 3 | 32.81 / 0 | 53.81 / 2 |
| C | 2 | 38.09 / 0 | 34.38 / 0 | 31.96 / 1 |
| C | 3 | 40.37 / 0 | 37.70 / 0 | 44.66 / 3 |

The new candidate reduces first-entry misses from 5 to 3 and repeat misses from 2 to 0, but the first reinstall peak regresses due to compilation. Do not claim a fully eliminated first-entry stall.

Final variant D (22:39), including the shared dark button color and the targeted first-entry baseline profile, installed using the exact matching AGP-generated .dm. Device confirmed arm64 status=speed-profile, reason=install-dm, prior to first process start.

| Variant | Run | First open peak ms/misses | Second open peak ms/misses | Library entry peak ms/misses |
|---|---:|---:|---:|---:|
| D | 1 | 41.05 / 2 | 43.17 / 0 | 35.73 / 1 |
| D | 2 | 45.00 / 2 | 30.40 / 0 | 28.99 / 2 |
| D | 3 | 37.73 / 1 | 31.76 / 0 | 22.90 / 2 |

In the actual first opening after install, the prior ~17 ms GPU pipeline-miss slice and the two named JIT compilation slices did not recur (other JIT methods still ran). D cold peaks are 37.73–45 ms, no >50 ms first-entry frame in those three runs; D cold misses still total 5, so first-entry jank is not completely eliminated. D second entry all three zero application deadline misses. Compared with A the library-entry peak across rounds improved from 44.78 to 35.73 ms and misses 7 to 5. The new profile is not a promise that all driver or ART compile work disappears. Official documentation: https://developer.android.com/topic/performance/baselineprofiles/manually-create-measure.

553 app, 14 glasmioGlass, 269 lyrics unit tests successful (836 total). Final normal Debug/isolated R8/both production Release built successfully; original Apple app and standard app data retained.