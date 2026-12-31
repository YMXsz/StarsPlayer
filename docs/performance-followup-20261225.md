# Performance follow-up — 2026-12-25

Physical vivo V2426A; R8-minified isolated Release, regular and Apple installations retained. Performance harness only, no playback/lyric/background quality changes. FrameTimeline counts are application deadlines; actual display cadence can differ across cases (including OEM 60/90Hz policy). Perfetto traces and per-action markers remain in the local analysis folder `stars-perf-pipeline-20261225`.

## Extended 11:42 baseline

| Journey | Frames / app misses | Maximum |
|---|---:|---:|
| Fresh-install Library scroll | 338 / 10 | 98.07ms |
| Library scroll, same process after caches | 346 / 6 | 48.48ms |
| Library scroll after force-stop/restart with caches | 344 / 4 | 35.29ms |
| Tab switch | 483 / 12 | 110.18ms |
| Playlist collection entry | 285 / 12 | 55.67ms |
| Empty playlist open/close | 176 / 12 | 76.75ms |
| Empty playlist scroll | 347 / 8 | 47.26ms |
| 21-track playlist open/close (cold) | 255 / 79 | 77.27ms |
| 21-track playlist open/close (warm) | 509 / 18 | 55.63ms |
| 21-track playlist scroll | 339 / 0 | 34.66ms |
| Populated player open/close | 266 / 11 | 112.88ms |
| Lyrics toggle | 296 / 14 | 35.79ms |
| Queue toggle | 283 / 6 | 40.81ms |
| Actual timed lyric advance for 23.5s | 1523 / 2 | 29.40ms |

The cache-persisted process restart has zero `CreateGraphicsPipeline-CompileAfterCacheMiss` slices, unlike first fresh-install gesture (15 compiles = 152.92ms cumulative). It also has 46 cache lookups, max 0.64ms. First installation GPU pipeline compilation is distinct from a recurring scroll regression; the player first open still has its original expensive pipeline (37.39ms individual compiler slice). Don't conceal a first-install pause by changing the animation or lower-resolution background.

References: Android Compose [CompositingStrategy](https://developer.android.com/reference/kotlin/androidx/compose/ui/graphics/CompositingStrategy), [HWUI ShaderCache](https://android.googlesource.com/platform/frameworks/base/+/main/libs/hwui/pipeline/skia/ShaderCache.cpp), [Skia Vulkan pipeline key](https://skia.googlesource.com/skia/+/refs/heads/main/src/gpu/ganesh/vk/GrVkCaps.cpp). A new pipeline may reflect different render state rather than a new AGSL source program.

## Rejected / candidate experiments

- Tab icon and label ModulateAlpha experiment rejected: fresh install root peak 121.14ms, 17 compiler slices totaling 215.78ms; baseline 98.07ms, 15 totaling 152.92ms. Exact previous GlassBottomBar.kt restored (SHA256 matched).
- AlbumCard dim overlay: replace alpha-modulated full-viewport graphics layer surrounding a single gradient with a direct brush draw of identical opacity. No clipping, pose, animation duration or formula changes. Mixed results, not a proven general frame-time gain. Isolated same-fixture cold/three-repetitions 178/12, peak61.94ms; warm 183/5, peak60.88ms; visible back button 178/9, peak67.08ms. The original baseline cold 176/12 peaked 76.75ms. The residual repeated back gap remains about 82ms P95 and >110ms max.
- Independent real-return defect: each back action draws around 12 app frames instead of ~45–49 entry frames; full-screen recording shows the page remains at full size almost until it disappears, with almost no return poses. In-app return and system return reproduce. Investigating the outgoing navigation timing, not background or lyrics. Screenrecord is for pose QA only; Perfetto was captured separately.
- Navigation shared-clock candidate: ordinary pop driven by Glasmio playTimeNanos rather than child visibility exit state. Rejected. Visible back 184/4, peak56.64ms but all three exits still 12 app frames and 117–139ms display gaps; video still shows no meaningful return contraction. Removed candidate (and its test) rather than claiming success from a lower deadline-miss count. Instrumentation restricted to next isolated APK.

- State probe found real cause of the snap: on ordinary playlist close, "route retained" flips false while navigation phase remains Idle, child visibility is Visible/Visible, exit clock and card progress remain 1.0; then child disappears. Host probe shows library depth1→2 runs its full 444ms navigation, but depth2→3 and 3→2 each dispose/remount SongPageNavDisplay with the same motion object at the same timestamp. The host is recreated for anchored detail routes, so neither clock has an outgoing animation. Increasing the placeholder alpha delta to .95 did not solve this and is rejected. Testing movable navigation ownership while preserving original .999 alpha and card curve.

- Confirmed fix: preserve the active tab navigation body with a single remembered movableContentOf owner above route-specific chrome. The key(selectedTab) remains inside, so true tab switches continue using their original behavior. In the physical isolated Release, host maps depth1→2→3→2 without disposal at the anchored edge (only real tab switching disposes); 46 exit progress observations from 1.0 to 0.0, Visible/PostExit, Pop/Settling 0–495ms, original curve and 0.999 placeholder unchanged. See https://developer.android.com/reference/kotlin/androidx/compose/runtime/package-summary#movableContentOf(kotlin.Function1). Removed temporary probes before final builds.

## Final no-instrumentation Release, 12:31:08

| Journey | App deadline misses / frames | Maximum | Active animation observation |
|---|---:|---:|---|
| Empty playlist (three open/back cycles) | 6 / 321 | 67.55ms | 53–54 app frames per back, previously 12; no >33.4ms presentation gap during the return animation |
| Populated playlist (three open/back cycles) | 4 / 412 | 57.18ms | 68–70 frames per back; no >33.4ms presentation gap during return animation |
| Populated playlist scroll (four swipes) | 4 / 337 | 52.93ms | All four missed deadlines on first swipe; subsequent three swipes zero, no >33.4ms presentation gap |
| Library root scroll | 1 / 346 | 24.81ms | No >50ms frames |
| Home album open/back | 10 / 414 | 49.71ms | No >50ms frames; final Home screenshot normal |
| Tab switch (six) | 8 / 392 | 55.24ms | Final Home screenshot normal |

The previous empty playlist had 102.8–122.3ms gaps at 287–303ms into return, then 177.8–200.2ms at 525–550ms. After the lifetime fix, the largest back gaps (88.9–91.7ms empty, 88.9–114ms populated) are at 783–991ms after action, after the 495ms animation has completed; not equivalent to the former in-motion gaps. Video confirms the page now visibly contracts back to the thumbnail, with title and rows moving in the same transform. No animation timing or AMLBG degradation. Perfetto final measurements were captured without probes and separately from screenrecord; the final folder also has older 11:42 traces, not counted in these current numbers.

The cache-related initial fresh-install GPU compilation remains a separate unresolved first-use peak (in particular first Browse or player opening, and some first scrolls). Cache persistence was directly confirmed. The one final populated-scroll peak was not a compiler stall (traversal 30.51ms, postAndWait 25.09ms); occasional single long frames are not yet eliminated. Do not claim every abnormal frame has vanished. Recurring navigation snap is fixed and confirmed. Existing signed Apple install deliberately retained.

Both production Release packages compiled in one Gradle invocation, 797 tests passed (app 520, glass 8, lyrics 269), six APKs with all 8 AMLBG assets and no temporary probe tags. Previous packages archived in previousRelease-20261225-1142.
