# Display cadence and entry artwork follow-up — 2026-12-25

Physical vivo V2426A, isolated performance Release. User requested no lyric/AMLBG/animation/glass quality changes. No global display preference was changed; system peak setting 144.0, min unset. Panel current resolution 1260x2800, mode IDs 1=120, 2=144, 3=90, 4=72, 5=60. Source [Android adaptive refresh rate](https://developer.android.com/develop/ui/views/animations/adaptive-refresh-rate), [WindowManager.LayoutParams](https://developer.android.com/reference/android/view/WindowManager.LayoutParams), [Perfetto FrameTimeline](https://perfetto.dev/docs/data-sources/frametimeline).

## Why buffer wait matters

Existing 14:09 candidate first Browse, 59 VPM_displayRefresh samples: 28 around 11.1ms (90 Hz), 10 13.9ms (72), 7 16.7ms (60), 3 8.3ms (120), 3 22.2ms and other intervals. RenderThread waitForBufferRelease >1ms: 36 events totaling263.61ms max20.43. Repeated Browse:77/80 intervals around 11.1ms, zero >1ms wait. Playlist collection expanded open2 on original longer test: 10/45 at11.1ms,20 at13.9ms, 8 at16.7ms,7 waits totaling75.54ms/max18.39. Same candidate fresh process open2:48/51 at11.1ms, no >1ms wait. These are vendor observed display-interval counters, not proof that the device's reported physical mode changed; VSR reported 90Hz even during bad sequence. Distinguish actual display cadence from Android mode ID and CPU/GPU active work.

## Official API A/B/A experiment

One temporary isolated R8 APK (frame-rate-probe.apk), no production source changes retained. Request supported same-resolution mode ID, preferredRefreshRate, and Android 35+ numeric AndroidComposeView.requestedFrameRate; verify log and reported display mode. Reversible action, restore previous window/view values on disposal; did not modify settings. Both prior and post experiments use same test library and compile speed-profile. Boot fresh process and wait3s, run six Tab and six playlist collection actions. Actual mode remains 3=90 Hz even with confirmed requested120 mode1. 90 request still yielded mixed intervals and wait>19ms.

| Request | Tabs misses / frames, peak | Playlist collection misses / frames, peak |
|---|---:|---:|
| default A | 15/454,109.20ms | 7/291,52.34ms |
| 90 A | 24/455,61.78ms | 8/295,45.46ms |
| 120 A (reported mode 90) | 9/472,54.52ms | 13/293,46.08ms |
| default B | 2/472,54.87ms | 7/293,42.15ms |
| 90 B | 24/453,64.91ms | 10/293,41.39ms |

No stable gain: rejecting per-window fixed refresh preference. An app cannot assume OEM respects a preferred mode. No change to existing lyric-only frame pacing (previously independently verified). Exact MainActivity SHA-256 restored before next source change. Do not force system/device refresh settings to make a benchmark look good. The app can reduce workload but cannot guarantee elimination of device-compositor scheduling spikes.

## Targeted Browse artwork

Previous WarmBrowseEntryArtwork preloaded recent/newest songs at 512px, not necessarily the featured discovery banner and actual first visible row. Trace default A first Browse: 6 ImageDecoder decodes (five 176px, one384px), 21.29ms cumulative on Default workers, plus GPU texture uploads. [Android Bitmap.prepareToDraw](https://developer.android.com/reference/android/graphics/Bitmap.html) and [Compose image optimization](https://developer.android.com/develop/ui/compose/graphics/images/optimization) recommend early GPU preparation of an image about to be displayed. New pure BrowseEntryArtworkPlan selects real featured discovery album or playlist mosaic/custom cover sizes (512/384/704), frequent album448, first row176, limited to previous nominal 2*512^2 pixel budget, <=6 requests, sequential, delay250ms so visible Home can settle. No larger memory cache or image-size change. prepareToDraw only on newly acquired planned images, never on every image or lyrics; existing LRU unchanged. Three tests verify priority, deduplication/budget and mosaic/custom sizes. Candidate test in progress.

## Result / backout

| Trial | Tabs misses/frame, peak | Collection misses/frame, peak | First Browse decoder count/time |
|---|---:|---:|---:|
| prior default A | 15/454 109.20ms | 7/291 52.34ms | 6 / 21.29ms |
| prior default B | 2/472 54.87ms | 7/293 42.15ms | 6 / 17.88ms |
| targeted entry A | 24/466 57.46ms | 9/295 36.78ms | 5 / 11.28ms |
| targeted entry B | 19/459 58.37ms | 9/293 45.74ms | 5 / 14.21ms |
| 14:09 backout A | 6/473 56.08ms | not repeated | - |
| 14:09 backout B | 10/499 46.41ms | not repeated | - |

A/B/A demonstrated less decoder work (384px decode removed) but a worse end-to-end Tab frame deadline rate. Both candidate bad Browse traces had waitForBufferRelease totals269/327ms peaks18.66/17.7, while baseline default B can also exhibit wait248ms. Cannot assign all differences to the candidate, but no stable full-path benefit; reject exact-target+prepareToDraw experiment rather than ship regression. Restored identical hashes for MainActivity and ArtworkLoading to pre-turn 14:09 sources, removed two candidate-only source/test files. The three plan tests did pass before rejection. Previous final Release APKs remain at14:09:13; no new production candidate. No global refresh settings modified; peak144, min null unchanged; isolated package uninstalled, screen asleep. Need distinguish OEM display backpressure on another physical display/firmware versus application workload before a new change. Do not force a lower rate or degrade the glass to hide residual frames.
