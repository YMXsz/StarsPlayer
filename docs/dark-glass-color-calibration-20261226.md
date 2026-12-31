# Dark neutral glass color calibration — 2026-12-26

Reference: user-provided IMG_0857.jpg, iOS Music Songs screen (707×1536). Sample medians of quiet face areas: page #000000, play/shuffle #1C1C1E, toolbar and back #1F1F1F, mini #1F1F1F, tab background #21–23 where the visible underlying text/artwork varies, selected tab #0A0A0A, secondary text high-coverage pixels around #8E8E8E, separator peak #262626. Compare like-for-like SDR screenshots, not physical panel HDR luminance.

Physical vivo V2426A isolated package. Before calibration neutral white-text play/shuffle was already #1B1B1D (the source token is #1C1C1E). Main discrepancy was glass (~#131313–151515) and secondary text (#A4A4AA); separator #2C2C2C. Do not flip the confirmed play/shuffle colors.

Three physical iterations, with the same Songs screen, normal HDR path and original test library:
- Initial neutral dark face black endpoint .125; upper toolbar #131313, back and mini #151515, Tab #131313, selected #040404.
- Trial .185 caused glass to be too light (#232323–2E2E2E); separate the shared bottom contact surface's recipe from ordinary regular surfaces.
- Ordinary black endpoint .165, shared bottom .150: toolbar/mini #1F1F1F, Tab #1B1B1B and selected #060606.
- Final ordinary .165 and shared bottom .158 produced back, toolbar and mini #1F1F1F; Tab #1D1D1D (empty black backdrop), selected #080808; secondary #8F8F8F on prior round; divider #252525; play/shuffle #1B1B1D unchanged. Under artwork and text the live glass remains refractive (Browse screenshot shows color and text through bottom glass). Tab source and resting surface use the same dedicated role; Clear, explicit tints, light recipes, white endpoint, shape, HDR edge and refraction are preserved. Neutral dark app theme uses #909090 for secondary content and 0x26FFFFFF separator; cover-derived palettes preserve their old contrast. Both stock and calibrated material source sets use the same helper. Regression test guards dark regular versus Clear/tinted/light endpoints and retained appearance topology.

The iOS sample under the Tab has artwork while the isolated Songs screen has a black empty backdrop, so exact overlap colors vary by source content. Device returned to original theme and Asleep. 837 unit tests passed (553 app, 15 glass, 269 lyric module).