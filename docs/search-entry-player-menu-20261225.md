# Search entry and player menu regression, 2026-12-25

## Player menu

On vivo V2426A, installed ordinary Debug, paused current song: the More menu actually rendered a pale pink glass panel with black text/icons, despite the enclosing PlayerGlassMenuTheme specifying dark. The in-window popup is hosted above the source scene; making the theme explicit at the actual popup layer corrects the material/foreground inheritance. `LocalFixedDarkMenu` is scoped only to `PlayerGlassMenuTheme`, captured by `GlasmioMenu` before it moves to the popup host, and `FixedDarkMenuAppearance` installs the dark colors, disables adaptive sampling, and provides a non-inherited material context at the popup. Other menus do not use the override. On device both the player More and artist menu are dark with white glyphs; no animation or backdrop quality changes.

## Search performance

FrameTimeline captures on the same phone, ordinary Debug, three open/back actions each; same first genre card and same HOYO album result. Expected deadline median 13.6ms in the compared baseline and first candidate. Actual frames, not screen-record estimates:

| Scenario | App deadline misses / frames | Worst open P95 | Peak |
|---|---:|---:|---:|
| Genre baseline | 47/269 | 43.23ms | 64.72ms |
| Genre cached rear display list | 21/268 | 47.10ms | 89.31ms |
| Album baseline | 65/255 | 37.78ms | 72.22ms |
| Album broad rear-display-list freeze | 88/200 | 53.12ms | 70.36ms |
| Album additionally retained results lambda, run 1 | 65/228 | 47.79ms | 66.54ms |
| Album additionally retained results lambda, run 2 | 58/240 | 52.07ms | 65.91ms |
| Album temporarily hide rear (diagnostic only) | 58/336 | 31.65ms | 66.68ms |
| Album force GPU offscreen layer, run 1 | 69/223 | 51.77ms | 72.04ms |
| Album force GPU offscreen layer, run 2 | 56/238 | 47.08ms | 63.25ms |

The genre result has fewer deadline misses and a lower typical traversal/readback cost (traversal mean 7.11→5.38ms, buffer-release-wait total 210.7→12.2ms), but occasional long peaks remain. Retain the cached source for genre paired navigation only, plus the pre-existing matched-cover policy. Do not change album flight geometry or source appearance. Actual removal of the rear draws increases frames and reduces open P95 to ~31ms, establishing a contributor but not the sole cause. Offscreen rasterization and retaining a search composable lambda do not demonstrate a stable improvement over the original album baseline. Removed all those experiments; normal album redraw policy restored. No diagnostic settings or hidden rear are retained in source or Releases. Next diagnostic should isolate the individual nested glass/render-node traversal cost versus the album flight rather than suppressing the visible source.

Raw Perfetto traces and marker windows are retained for repeated comparison. Same-package Release needs independently signed device acceptance; Debug is not proof of Release performance.
Android documentation distinguishes a recorded drawing-command list from an offscreen compositing pass: https://developer.android.com/develop/ui/compose/graphics/draw/modifiers ; the Offscreen strategy still renders into an intermediate before drawing the destination, not a guarantee of a single frozen raster. See https://developer.android.com/reference/kotlin/androidx/compose/ui/graphics/layer/CompositingStrategy and https://developer.android.com/topic/performance/hardware-accel. The measured offscreen A/B did not warrant shipping that change.

Final genre-only freeze after removing all additional album experiments: 20 deadline misses / 275 app frames, open P95 33.69–34.50ms, back P95 30.74–35.05ms, worst peak 86.59ms (so individual peaks remain). The final Debug was restored on vivo and screen turned off. Glasmio's existing detached hardware buffer capture is explicitly SDR/sRGB and limited to 2,000,000 pixels in its cross-window caller, so it cannot be adopted blindly as a full-resolution HDR search snapshot.

## Follow-up: native HDR freeze (22:21 onward)

Glasmio's existing HardwareBufferRenderer capture is extended with a separate 16-bit floating point, linear extended-sRGB path, retaining the original SDR caller unchanged. It is hardware-only, uses the real content's pixel size, has a 2M-pixel cap and no SDR/low-resolution fallback. An unsupported capture simply leaves the live render path intact.

Repeated ordinary Debug app frame captures, same HOYO album result and device, three opens per run:

| Open-only variant | Frames | App deadline misses | Per-open P95 ms | Peak ms |
|---|---:|---:|---|---:|
| Original |133|34|37.78,37.56,37.09|72.22|
| Full FP16, push-only A |167|38|36.86,36.92,32.21|72.50|
| Full FP16, push-only B |182|32|35.40,32.79,33.28|71.61|
| Header-only FP16 on demand A |167|41|45.31,35.54,33.02|79.42|
| Header-only FP16 on demand B |180|34|31.25,33.80,31.56|80.81|
| Header-only prepared before flight A |169|43|30.68,35.62,38.42|67.15|
| Header-only prepared before flight B |177|29|30.85,30.72,29.69|67.11|

Diagnostic Trace markers proved every open in the two prepared runs used the already-ready hardware image: 138 and 150 frozen header draws; ready markers appear after the prior search return, never inside the open. The small region contains only the nested search field/close/filter glass, not album thumbnails, so the tapped cover ownership and flight stay unchanged. Screen-record contact sheet verified the live search list and blue album page continue in the original positions; no evident new color jump. HDR screenrecord has global tone mapping, so this is not a colorimetric proof. The production variant keeps this prepared-only path, cancels jobs/version mismatches, uses live drawing for early taps, scrolling, unsupported capture, and return, releases the texture when covered; no diagnostic trace/log tags. No full-screen snapshot, media data, animation timing or optical parameters changed. Residual individual slow frames remain; these measurements are a reduction, not a claim of perfectly jank-free release.

Production regression: a direct-draw fallback refactor produced 46/88 missed return frames; it was withdrawn before combined release packaging. Retained the proven recorded-layer replay with serial-guarded cancellation and size/version checks. Final ordinary Debug, without simultaneous Gradle build, three opens per run: 37/167 and 38/175 app deadline misses vs original 34/133, open P95 34.38–40.27 and 34.56–36.92ms, peak 72.52 and 67.65ms. Three returns 28/100 and 22/106 vs original 31/122, so return P95 still varies and no return improvement is claimed. HardwareBuffer traces show the 1260x511 header image was allocated only after returns (934–963ms after return command, not during any of the six opens). Final fast tap reaches the real album detail and the ordinary search rows remain intact. 805 unit tests pass, added raster version/size test. No profiling/log markers retained. Device installed final ordinary Debug and turned off.
