# Full-window first layout — 2026-12-26

## Cause and change
The Activity root is an edge-to-edge, fillMaxSize window. It previously composed the entire UI subtree through BoxWithConstraints during initial measurement. Android's [Compose phases](https://developer.android.com/develop/ui/compose/phases) and [backwards-write guidance](https://developer.android.com/develop/ui/compose/performance/backwards-write) explain the cost of subcomposition and recommend window-level sizing for window-level decisions. Use LocalWindowInfo.containerSize and LocalDensity to obtain width/height before layout, retaining a normal fillMaxSize Box and the exact same StarsMeasuredViewport, inner layouts, insets, transition clocks, glass, AMLBG, and artwork. [WindowInfo](https://developer.android.com/reference/kotlin/androidx/compose/ui/platform/WindowInfo) documents that this is the window size, not arbitrary constrained child size; this is ONLY applied to the full Activity root, not child boxes. Fallback to configuration size if the container is transiently empty.

## Device ABAB
vivo V2426A, isolated R8 Release, exact same test data and package, speed-profile, thermal status 0/portrait system rotation lock restored. Force-stop plus start -W, capture FrameTimeline, then open Browse and return Home. A = previous sort-reuse build; B = root viewport change. Reinstall exact A then exact B for A2/B2.
| Set | Run | start -W ms | first app frame ms | AndroidOwner:onMeasure ms | RenderThread DrawFrames ms | startup frames/miss |
|---|---:|---:|---:|---:|---:|---:|
| A | 1 | 288 | 103.29 | 36.54 | 30.03 | 55/4 |
| A | 2 | 225 | 97.61 | 34.18 | 34.25 | 55/4 |
| A | 3 | 208 | 94.42 | 31.41 | 30.12 | 55/4 |
| A | 4 | 221 | 102.09 | 32.94 | 28.06 | 37/5 |
| A | 5 | 237 | 110.39 | 37.73 | 33.81 | 55/4 |
| B | 1 | 308 | 106.30 | 14.12 | 32.63 | 55/4 |
| B | 2 | 232 | 104.13 | 11.80 | 42.06 | 56/5 |
| B | 3 | 205 | 85.01 | 10.39 | 26.99 | 55/4 |
| B | 4 | 196 | 91.12 | 10.54 | 33.77 | 56/3 |
| B | 5 | 210 | 85.76 | 15.31 | 28.42 | 55/3 |
| A2 | 1 | 216 | 88.40 | 27.41 | 30.85 | 54/4 |
| A2 | 2 | 199 | 93.23 | 31.01 | 27.35 | 56/3 |
| A2 | 3 | 187 | 77.48 | 26.23 | 27.39 | 56/5 |
| B2 | 1 | 202 | 88.63 | 13.47 | 27.38 | 57/5 |
| B2 | 2 | 223 | 104.83 | 14.95 | 31.51 | 56/4 |
| B2 | 3 | 206 | 95.44 | 16.54 | 32.24 | 56/4 |

Pooled A/A2 vs B/B2 medians: measure 32.175 → 13.795ms (57% lower); first frame 96.015 → 93.28ms (small/mixed); start -W 218.5 → 208ms (4.8% lower). No overlap in measure ranges (A 26.23–37.73ms, B 10.39–16.54ms), and backout recovered the higher cost. startup app misses 33 vs 32 (no meaningful change). Ordinary Browse misses 12 vs 0 (A outlier alone accounts for the 12), return Home 8 vs 4. Do not infer elimination of GPU jank. B2 initial VRI still has ~11–13ms Compose recompose, 27–32ms RenderThread draw, 5.8–9ms system buffer allocation, and ~8–10ms relayoutWindow. GPU cache misses after OTA in earlier traces remain a separate issue; no render quality reduction, animation change, or forced refresh rate.

## Visual regression verification
Actual screenshots and UI hierarchy for portrait Home, Search landing, Search with IME visible, paused Player, landscape Home and landscape Player. Every text/content-description and bounds entry matched (21/22/22/12/17/12 entries respectively; exact XML hashes matched Home, player, IME and landscape player). Pixel sample mean RGB absolute deltas out of 255: portrait Home 0.25, player 0.049, Search 0.003, IME 0.012. Landscape background/artwork animation is phase-dependent; control bounds remain exact. No media files changed. Original signed Apple installation retained; final isolated test APK installed at 09:54:20. Original app foreground restored, device Asleep, accelerometer_rotation=0 and user_rotation=0 unchanged.