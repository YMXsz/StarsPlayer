package io.github.zennmn.lyrickt

/**
 * Display-only alignment of a full Japanese word reading over its Han base.
 * The lyric and the original timed Ruby fragments remain unchanged.
 */
internal data class JapaneseRubyPlacement(
    val text: String,
    val baseStart: Int,
    val baseEnd: Int,
    val readingStart: Int,
    val readingEnd: Int,
    val readingLength: Int,
    val baseLength: Int,
) {
    fun baseOffset(readingOffset: Int): Float = when {
        readingOffset <= readingStart -> readingOffset.toFloat()
        readingOffset >= readingEnd -> (baseEnd + readingOffset - readingEnd).toFloat()
        else -> baseStart + (baseEnd - baseStart).toFloat() *
            (readingOffset - readingStart) / (readingEnd - readingStart)
    }.coerceIn(0f, baseLength.toFloat())
}

private fun isHan(char: Char) = Character.UnicodeScript.of(char.code) == Character.UnicodeScript.HAN || char == '\u3005'
private fun isKana(char: Char) = char in '\u3041'..'\u3096' || char in '\u30A1'..'\u30FA' || char == '\u30FC'
private fun kanaKey(char: Char) = if (char in '\u30A1'..'\u30F6') (char.code - 0x60).toChar() else char

/**
 * Only infer a range if the surrounding written kana match the annotation exactly.
 * An uninterrupted compound (e.g. 今日) is a single Ruby base; do not guess how to
 * distribute its reading among individual characters. Multiple Han runs likewise
 * need explicit alignment from the source rather than a guessed dictionary reading.
 */
internal fun japaneseRubyPlacement(base: String, reading: String): JapaneseRubyPlacement? {
    val start = base.indexOfFirst(::isHan)
    val end = base.indexOfLast(::isHan) + 1
    if (start < 0 || start == 0 && end == base.length || base.substring(start, end).any { !isHan(it) }) return null
    val prefix = base.substring(0, start)
    val suffix = base.substring(end)
    if ((prefix + suffix).any { !isKana(it) } || reading.any { !isKana(it) }) return null
    if (reading.length <= prefix.length + suffix.length) return null
    if (prefix.map(::kanaKey) != reading.take(prefix.length).map(::kanaKey) ||
        suffix.map(::kanaKey) != reading.takeLast(suffix.length).map(::kanaKey)) return null
    val readEnd = reading.length - suffix.length
    return JapaneseRubyPlacement(reading.substring(prefix.length, readEnd),
        start, end, prefix.length, readEnd, reading.length, base.length)
}
// Keep the natural font proportions and the authored base centers. A short Ruby
// leaves extra room for its wider neighbor: only the *sum* of the two half-widths
// can collide. Reserve a pixel per side for the integer StaticLayout width.
internal fun rubyFitScales(centers: List<Float>, naturalWidths: List<Float>, available: Float): List<Float> {
    require(centers.size == naturalWidths.size)
    val scales = naturalWidths.map { (available / it.coerceAtLeast(1f)).coerceAtMost(1f) }.toMutableList()
    for (i in 1 until centers.size) {
        val combinedWidth = naturalWidths[i - 1] + naturalWidths[i]
        val space = 2f * (centers[i] - centers[i - 1])
        if (combinedWidth <= space || combinedWidth <= 0f) continue
        val fit = ((space - 2f).coerceAtLeast(1f) / combinedWidth).coerceAtMost(1f)
        scales[i - 1] = minOf(scales[i - 1], fit)
        scales[i] = minOf(scales[i], fit)
    }
    return scales
}
