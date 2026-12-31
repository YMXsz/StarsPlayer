# 2026-12-25 GPU pipeline cache miss: adaptive bottom chrome

## Primary references

- Android AGSL overview: https://developer.android.com/develop/ui/views/graphics/agsl
  Android generates the GPU fragment pipeline from drawing geometry, clipping,
  paint shader, color filter, and blend functions. Different combinations can
  require new native graphics programs; constructing a RuntimeShader alone
  does not establish that the driver's final program has been compiled.
- Skia Ganesh Vulkan pipeline builder:
  https://skia.googlesource.com/skia.git/+/d2b9e48baf1697760afc1dc8ea3ad40110b8cacc/src/gpu/ganesh/vk/GrVkPipelineStateBuilder.cpp
  The persisted shader representation and fully assembled Vulkan pipeline are
  distinct. A cached intermediate is not proof that a final pipeline exists.
- Android HWUI Vulkan frame flush:
  https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/libs/hwui/pipeline/skia/SkiaVulkanPipeline.cpp
- HardwareBufferRenderer:
  https://developer.android.com/reference/android/graphics/HardwareBufferRenderer
  A separate hardware renderer shares RenderThread resources; offscreen
  rendering into a different blend/clip combination is not proof of matching
  the actual UI pipeline.

## Causal evidence, not a visual downgrade

On the same vivo test phone and with separate fresh installs of the isolated
arm64 R8 build, draw nothing for one or both bottom components ONLY in the
Library root. The real app is not modified; the probe is removed before release.

| Diagnostic | Frames / app deadline misses | Max frame | Slow compile keys |
|---|---:|---:|---|
| Previous full chrome, candidate | 318 / 16 | 184.03ms | both |
| Suppress Tab + mini | 330 / 7 | 33.02ms | neither |
| Suppress Tab only | 336 / 9 | 97.78ms | 8db1fe6c053c0adb5ae55205843ded84 (61.78ms) |
| Suppress mini only | 330 / 12 | 99.36ms | b9d0d43c0d9c207c8434e9981ced9a6c (77.76ms) |

Added temporary Trace sections for newly acquired RuntimeShader programs.
The baseline full-chrome run establishes the immediate sequence on gesture 2:

- 373837.763s: Tab NativeAtlas material topology 64 -> 66
  (field hash 2054371206; mixed-appearance bit 2 toggles).
- 373837.768s: mini NativeAtlas material topology 0 -> 2
  (field hash -375876951; same mixed-appearance bit).
- 373837.780s: Vulkan compile b9d0... 76.37ms.
- 373837.859s: Vulkan compile 8db1... 58.40ms.

This is a source-level cause, not slow scrolling Kotlin or AMLBG. The
NavigationMaterialRecipe Float overload previously returned a specialized
light or dark recipe at exactly 0 and 1, but a two-appearance recipe for
intermediate fractions. NativeGlassCompletionTopology then specializes the
shader differently. A newly sampled backdrop shade changes the bottom chrome
tone; the GPU compiles both mixed variants during a visible frame.

## Retained correction

Opt the resident bottom navigation and mini-player shared glass into a
stable two-appearance recipe from the first frame. All original material
parameters, light/dark endpoints, gradient fraction and spring/tween timings
are unchanged. Evaluate only the active endpoint at 0 or 1; intermediate
fractions retain the original blend. Static non-opt-in controls keep their
specialized programs. Apply the same code to stock and calibrated material
source sets. No hidden duplicate controls, surface resolution change,
driver setting change or debug-only feature in the production APK.

New tests cover the original endpoint recipe equivalence, identical topology
at all fractions for both press-glow capabilities, and preservation of the
ordinary endpoint specialization.

## Fresh-install measurements (full chrome visible)

| Scenario | Instrumented baseline | Stable A | Stable B |
|---|---:|---:|---:|
| Startup max / deadline misses | 231.93ms / 9 of 40 | 226.00ms / 9 of 39 | 229.72ms / 9 of 40 |
| Cold library scroll max / misses | 94.09ms / 9 of 336* | 89.76ms / 11 of 337 | 98.75ms / 11 of 335 |
| Gesture 2 max reported | 31.83ms* | 24.96ms | 29.18ms |
| Gesture 2 longest driver compile | 76.37 + 58.40ms | neither | neither |
| Warm library scroll max / misses | not sampled | 42.72ms / 5 of 343 | 49.80ms / 5 of 352 |

* FrameTimeline underreported the baseline gesture 2 DrawFrame in this
  instrumented recording, but the two actual compile slices and their
  enclosing Vulkan finish frame were present. Previous repeated fresh-install
  full-chrome runs measured 180-188ms FrameTimeline maxima. Do not compare
  the underreported baseline FrameTimeline to the stable runs as if all
  jank rates improved; the meaningful success is both known compile keys
  disappearing and the now-stable program topology.

Neither new candidate compiles the 66 or 2 material variant during gesture 2:
they are acquired at startup. Startup maxima are comparable to instrumented
baseline. The original first gesture still has several different pipeline
cache misses (largest 27-30ms individually, combined max 90-99ms). These have
no corresponding first acquisition of a new AGSL program in the trace; the
exact Skia draw/paint combination remains to be localized. No claim that
all cold rendering stalls are eliminated.

## Visual check

Compared the same Library root pose at 504x1120 excluding the status bar:
mini-player mean max-channel absolute difference 0.047 / 255 (maximum 1),
Tab mean 0.082 / 255 (6 of 9102 sampled pixels > 3), content mean 0.005 / 255.
This validates the sampled light resting endpoint and the layout, not every
possible dark or animated frame. Original source recipe equality tests cover
both endpoints. The underlying glass, background, and animations are intact.

All test instrumentation was removed before building both production variants.

## Player-sheet scope check

The first stable candidate, while functionally opening and closing the album
and idle player correctly, also kept the mixed material program during the
full-player size morph. An additional idle-player test (three cycles) exposed
a new two-rate completion variant with topology 2 and 59/53ms compilation
slices; it was not acceptable to extend the root fix to this different
rendering pipeline. In the final source, the mini-player opt-in is true only
when the full-player scene is not being captured. The original specialized
full-player morph is used through expansion and collapse. The resident Tab
keeps the stable appearance program. Other SharedChromeSurface callers
default to the original behavior.

Album and idle-player tests in this intermediate run were functional
(smoke tests, not controlled performance A/B); the observed cold peaks
remain separate from the root's confirmed two-variant cause.

## Final no-instrumentation flavor (11:42 build)

Fresh isolated Release, real Tab and mini visible: cold root 11/325
application deadline misses, maximum 94.46ms; gesture 2 maximum 29.67ms,
no original b9d0/8db1 cache miss. Largest remaining individual compiler slice
31.17ms on gesture 1. Third successful fresh-install check.

The verified idle-player test used the expanded mini-player at its actual
screen position, not the earlier ambiguous test entry from a partially
collapsed root. Three successful open/close cycles, maximum 73.63ms
(open 1), 9/228 app deadline misses; open 2/3 maximum 29.29/40.23ms.
The two unwanted intermediate player shader keys 5700d422... and
1d14dd38... are absent. The remaining first open compiles the original
38a1d0e6... pipeline for 41.61ms. The intermediate candidate's first
close was 153.99ms, so keeping the original player pipeline avoids that
new regression. This is an idle-player check, not a claim of fully
jank-free playback with a populated queue.

Final production build 11:42:15; all 797 unit tests passed. All six APKs
contain the eight AMLBG assets; no diagnostic trace or component-suppression
strings are included. The isolated APK was removed, original Apple package
lastUpdateTime unchanged (07:28:37), phone sleep state verified Asleep.
