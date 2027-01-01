# Third-party notices

Glasmio was extracted from the reusable UI implementation in [MeiloX](https://github.com/NEORUAA/MeiloX). Original Glasmio code is Copyright 2026 NEORUAA and licensed under Apache-2.0. Existing third-party notices in source files remain applicable to those files and portions.

| Project | Use | License |
| --- | --- | --- |
| [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass), Kyant and contributors | Adapted refraction math, interaction utilities, and the `MagnifierContent` optics in `GlasmioMagnifier`, including notices retained in `GlassMorphRenderer`, `NavigationContactRefraction`, `DragGestureInspector`, and `IosMagnifier` | Apache-2.0 |
| [Backdrop / AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass), Kyant and contributors | Backdrop recording and optical effects | Apache-2.0 |
| [Capsule](https://github.com/Kyant0/Capsule), Kyant and contributors | Continuous rounded geometry | Apache-2.0 |
| [Shapes](https://github.com/Kyant0/Shapes), Kyant and contributors | Capsule outlines and shape utilities | Apache-2.0 |
| [SFCompose](https://github.com/Nevodev/SFCompose), Bill Heitbrink and contributors | Static legacy symbol renderer | Apache-2.0 |
| [Cupertino Icons](https://github.com/flutter/packages/tree/main/third_party/packages/cupertino_icons), Vladimir Kharlampidi | MIT-licensed vector outlines | MIT |
| [AndroidX](https://android.googlesource.com/platform/frameworks/support), Google and contributors | Compose, Material, lifecycle, activity, vector fallback icons | Apache-2.0 |
| [Reorderable](https://github.com/Calvin-LL/Reorderable), Calvin Liang and contributors | Drag reordering | Apache-2.0 |
| [Miuix](https://github.com/compose-miuix-ui/miuix), Miuix contributors | Display-cutout safe-area repair, overscroll, draggable scroll bar, and the Sample's Navigation3 transitions | Apache-2.0 |

The Apache-2.0 license text is included in [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt). Dependencies also retain the notices in their own distributions.

Apple's iOS and iPadOS 27 Figma library is a design reference. The Sample includes the original light and dark iPhone wallpapers exported from that library; those Apple assets remain subject to Apple's terms and are not covered by Glasmio's Apache-2.0 license. Their source nodes and checksums are recorded in [docs/design-reference.md](docs/design-reference.md). They are not included in the published library AARs.

Glasmio does not distribute rendered design screenshots as component artwork. SF Symbols names are accepted by the symbol resolver. Library artifacts contain no Apple fonts. The listening-mode artwork below is included in `glasmio-icons`. The Demo APK bundles host-supplied SF Pro, its SF Symbols glyphs, and real italic faces; these Apple assets remain subject to Apple's terms and are not covered by Glasmio's Apache-2.0 license. The font source files are excluded from Git and library artifacts. Debug builds accept optional local fonts, while Demo builds require both font inputs.

Stars Player restores its former SFCompose general icon renderer to preserve the original visual behavior. The static geometry packaged from Glasmio originates from Apple CoreGlyphs and is not covered by the renderer license; public redistribution has not been cleared. The alternative MIT-licensed Cupertino vectors and independently designed variants remain available and are used by the approved player fallback scope. The Cupertino Icons copyright and license are included in [licenses/Cupertino-MIT.txt](licenses/Cupertino-MIT.txt).

## Tapback artwork

The six `glasmio-ui/src/main/res/drawable-nodpi/glasmio_tapback_*.webp` resources
contain the original classic Tapback frames from the user-authorized local iOS 27.0
Simulator build `24A434`, `ChatKit.framework/Assets.car`. Heart, thumbs up, thumbs down,
HAHA (ENG), exclamation, and question sequences were decoded through CoreUI and
losslessly encoded at the native 60 FPS. Apple Inc. retains copyright; these images
are not covered by Glasmio's Apache-2.0 license. Extraction and pixel comparison
receipts are stored in `.local-research/ios/message-context/`.

## Listening-mode symbols

The adaptive audio icon now uses an independently drawn generic person-and-sparkles vector instead of the previous CoreGlyphsPrivate image.

The Demo's ordinary listening-mode symbols are copied from the same authorized
iOS 27.0 Simulator extraction, without re-encoding. They are original 96 × 96
CoreUI-decoded renditions from `HeadphoneConfigs.framework/Assets.car`, 32 pt @3x.
The Off image retains its gray ring; dark appearance inverts its grayscale.
Apple Inc. retains copyright in these images, separately from Glasmio's code.

| Resource in `glasmio-icons/src/main/res/drawable-nodpi/` | Original rendition | SHA-256 |
| --- | --- | --- |
| `glasmio_listening_off.png` | `Off` | `9e0134932b97c94d2513559833a88dbc1dd56590cc63afa9910354b25c1aaf17` |
| `glasmio_listening_transparency.png` | `Transparency` | `bfd7056034d5a69fd7fa4ad71575c3f390b083d1d7fc474766e60b5b04dcd0c7` |
| `glasmio_listening_anc.png` | `Noise Cancellation` | `29e3ef950298e0599d217b57d164b1452aaa3cc271ee076f815ce384c2e3d7c0` |

Source catalog SHA-256: `cfa5d2d79c5e6c16c3f96c1b997a91a51c16f79d624f26436059f3a31cce8b10`.
