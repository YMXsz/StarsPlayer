package io.github.zennmn.lyrickt

import kotlin.math.roundToInt

internal fun formatInlineWriterCredits(names: List<String>): String =
    names.map(String::trim).filter(String::isNotEmpty).distinct()
        .takeIf { it.isNotEmpty() }?.joinToString("、", prefix = "创作者： ") ?: ""

// Clear at focus, but quieter than sung or translated text and never swept.
internal fun inlineWriterCreditAlpha(focus: Float): Int =
    (38f + 19f * focus.coerceIn(0f, 1f)).roundToInt()

