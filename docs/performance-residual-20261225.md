# 2026-12-25 residual rendering performance audit

## Test setup

vivo V2426A; isolated arm64 R8 perfRelease package; fresh installation for each
variant; same 21-song local playlist and same scripted interaction. The real
Apple package and its library were not modified. FrameTimeline app misses and
maximum frame lengths are from Perfetto, not estimated video frame rates.
Fresh installation does not guarantee that all GPU-driver cache state is
identical. The cold samples are single runs and warmed samples are repeated.

## Retained fixes

- Move the transitioning chrome darkness read out of the MainActivity root
  and into the specific glass controls that consume the tone. The exact
  interpolation function, brightness, and transitions remain unchanged.
- AlbumPageClipShape supplies the same moving round-rectangle geometry through
  Outline.Rounded instead of a generic path. A geometry regression test
  compares the viewport and radius. No change to the entrance or return timing.

| Journey | Baseline frames / app misses | Candidate frames / app misses | Max frame baseline -> candidate |
| --- | ---: | ---: | ---: |
| Library cold root scroll | 321 / 17 | 318 / 16 | 180.77 -> 184.03 ms |
| Populated playlist cold open/close | 241 / 37 | 249 / 53 | 159.34 -> 94.34 ms |
| Populated playlist warmed open/close | 501 / 18 | 509 / 11 | 60.89 -> 54.45 ms |
| Populated playlist scroll | 317 / 3 | 316 / 3 | 43.19 -> 46.87 ms |

Warmed playlist frames over 50 ms fell from five to two. Cold open/close
frames over 50 ms fell from 14 to 11; the worst action P95 fell from 122.81
to 68.87 ms. Cold deadline misses increased; do not represent this as a
complete cold-entry fix. Recomposer mean 2.96 -> 2.47 ms,
draw maximum 39.74 -> 26.0 ms, prepareTree max 11.5 -> 4.4 ms.

## Remaining reproducible cold issue

On first root scrolling, the second gesture triggers two Skia/Vulkan
FillRectOp graphics-pipeline cache misses with identical keys on repeated fresh
install runs: b9d0d43c0d9c207c8434e9981ced9a6c and
8db1fe6c053c0adb5ae55205843ded84. Candidate compiler slices lasted 86.48
and 56.40 ms. This is on the RenderThread, inside Vulkan finish frame, not
evidence of a slow Kotlin scroll or lyric algorithm. The exact draw-material
variant responsible for those keys has not been mapped to a specific source
call, so assigning it to a particular control is still a hypothesis.

A temporary actual compact-navigation/mini-player prewarm experiment was
built and run on another fresh install. Root scroll remained 16/314 missed
frames, maximum 188.06 ms; the same keys still compiled for 87.76 and 59.02 ms.
Startup had 13/51 missed frames, maximum 225.30 ms, including initialization.
No benefit was demonstrated and the experiment was removed from the source.
Do not ship hidden duplicate controls or lower effect quality to conceal the
measured spike.

Next diagnostic: isolate the exact DrawFrame/FillRectOp producer by comparing
targeted real-material passes and live shader variants under identical
conditions. Avoid changing spring, image resolution, lyrics glow or visual
appearance unless explicit user approval and A/B evidence warrant it.
