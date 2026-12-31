package io.github.zennmn.lyrickt

import android.icu.text.BreakIterator
import java.text.Normalizer
import java.util.Locale

/**
 * Pair supplied, untimed Latin readings with timed East Asian source tokens. Japanese exporters
 * often separate the reading into morae rather than the source's characters: match known kana
 * first, then allocate only the intervening kanji runs using their authored token durations.
 * Never alter the caller's text or clock, generate a reading, or guess an unrelated whole line.
 */
internal fun pairUntimedPronunciation(tokens: List<ParsedToken>, reading: String, language: String = ""): List<ParsedToken>? {
    val source = tokens.indices.filter { !tokens[it].text.isLyricBlank() }
    if (source.isEmpty() || source.size > 256 || source.any {
            val token = tokens[it]
            !token.isTimed || token.end < token.begin || token.ruby.isNotEmpty()
        }) return null
    val pieces = readingPieces(reading)
    if (pieces.isEmpty() || pieces.size > 256) return null
    val bodies = source.map { kanaNormalized(tokens[it].text.trimLyricSpace()) }
    if (bodies.none { body -> body.any { isHan(it) || isKana(it) || isHangul(it) } }) return null
    if (source.size == 1) return tokens.mapIndexed { i, token ->
        if (i == source.first()) token.copy(pronunciation = reading) else token
    }

    val japanese = language.substringBefore('-').equals("ja", ignoreCase = true) || bodies.any { it.any(::isKana) }
    fun separated(index: Int): Boolean {
        if (index == source.lastIndex) return true
        val left = tokens[source[index]]
        val right = tokens[source[index + 1]]
        return left.spaceAfter || left.text.lastOrNull()?.isLyricSpace() == true ||
            right.text.firstOrNull()?.isLyricSpace() == true || source[index + 1] > source[index] + 1
    }
    fun grouped(first: Int, last: Int, value: String): List<ParsedToken> {
        val start = source[first]
        val end = source[last]
        return tokens.mapIndexed { i, token ->
            if (i == start) token.copy(pronunciation = value,
                pronunciationGroup = LyricPronunciationGroup(end - start + 1, token.begin, tokens[end].end))
            else token
        }
    }
    // A single supplied romanized word can describe a Japanese compound with a clock
    // per character. Preserve it intact, rather than allocating characters by duration.
    if (japanese && pieces.size == 1 && (0 until source.lastIndex).none(::separated) &&
        (bodies.all { it.all(::isHan) } ||
            bodies.all { it.all(::isKana) } && readingKey(reading) in kanaVariants(bodies.joinToString("")))) {
        return grouped(0, source.lastIndex, reading)
    }

    // For Chinese/Hangul without kana anchors, use only an unambiguous supplied one-to-one track.
    if (bodies.none { it.any(::isKana) }) {
        if (japanese) return null // No reliable lexical boundary for other all-kanji readings.
        if (pieces.size != source.size || bodies.any { it.length != 1 || !isHan(it[0]) && !isHangul(it[0]) }) return null
        val paired = tokens.toMutableList()
        for (i in source.indices) paired[source[i]] = paired[source[i]].copy(pronunciation = pieces[i])
        return paired
    }

    val units = buildReadingUnits(bodies, readingKey(reading), ::separated)
    if (units.isEmpty()) return null
    val durations = source.map { (tokens[it].end - tokens[it].begin).coerceAtLeast(1L).toDouble() }
    val totalDuration = durations.sum()
    val normalized = pieces.map(::readingKey)
    val costs = Array(units.size + 1) { DoubleArray(pieces.size + 1) { Double.POSITIVE_INFINITY } }
    val choices = Array(units.size) { IntArray(pieces.size + 1) { -1 } }
    costs[units.size][pieces.size] = 0.0
    for (i in units.lastIndex downTo 0) {
        val unit = units[i]
        val duration = (unit.from until unit.until).sumOf { durations[it] }
        val expected = (pieces.size * duration / totalDuration).coerceAtLeast(.5)
        for (j in pieces.indices.reversed() + pieces.size) {
            val limit = minOf(pieces.size - j, if (unit.han) unit.size * 6 else maxOf(3, unit.size * 3))
            var value = ""
            for (count in 0..limit) {
                if (count > 0) value += normalized[j + count - 1]
                val kind = unit.match(value, count) ?: continue
                if (!costs[i + 1][j + count].isFinite()) continue
                val error = (count - expected) * (count - expected) / expected
                val missing = if (unit.han && count < unit.size) (unit.size - count) * 2.0 else 0.0
                val cost = costs[i + 1][j + count] + error + missing + if (kind == ReadingMatch.APPROXIMATE) 1000.0 else 0.0
                if (cost < costs[i][j]) {
                    costs[i][j] = cost
                    choices[i][j] = count
                }
            }
        }
    }
    if (!costs[0][0].isFinite()) return null

    // Do not use a whole-line guess. Only allow a small exceptional local group within an
    // otherwise phonetic-anchored path (foreign words, variant romanization, joined sounds).
    var offset = 0
    var exact = 0
    var approximate = 0
    var omittedLatin = 0
    for ((i, unit) in units.withIndex()) {
        val count = choices[i][offset]
        if (count < 0) return null
        val value = (offset until offset + count).joinToString("") { normalized[it] }
        when (unit.match(value, count)) {
            ReadingMatch.EXACT -> if (!unit.punctuation) exact++
            ReadingMatch.APPROXIMATE -> approximate++
            ReadingMatch.OMITTED_LATIN -> omittedLatin++
            else -> Unit
        }
        offset += count
    }
    if (offset != pieces.size || exact == 0 || approximate > maxOf(1, exact / 3) || omittedLatin > 0 && approximate > 0) return null

    val paired = tokens.toMutableList()
    offset = 0
    for ((i, unit) in units.withIndex()) {
        val count = choices[i][offset]
        if (count > 0) {
            val readingWord = pieces.subList(offset, offset + count).joinToString("")
            val target = source[unit.from]
            val through = source[unit.until - 1]
            paired[target] = paired[target].copy(
                pronunciation = readingWord,
                pronunciationGroup = if (target == through) null else
                    LyricPronunciationGroup(through - target + 1, tokens[target].begin, tokens[through].end),
            )
        }
        offset += count
    }
    // A guard against dropping punctuation or whitespace fragments while allocating readings.
    return paired.takeIf { it.joinToString("") { token -> token.pronunciation } == reading }
}

private enum class ReadingMatch { EXACT, HAN, APPROXIMATE, OMITTED_LATIN }

private data class ReadingUnit(
    val from: Int,
    val until: Int,
    val han: Boolean = false,
    val variants: Set<String> = emptySet(),
    val punctuation: Boolean = false,
    val optionalLatin: Boolean = false,
) {
    val size get() = until - from
    fun match(value: String, count: Int): ReadingMatch? = when {
        han -> if (count > 0) ReadingMatch.HAN else null
        optionalLatin && count == 0 -> ReadingMatch.OMITTED_LATIN
        value in variants && (count > 0 || value.isEmpty()) -> ReadingMatch.EXACT
        !punctuation && count in 1..(size + 2) -> ReadingMatch.APPROXIMATE
        else -> null
    }
}

private fun buildReadingUnits(bodies: List<String>, reading: String, separated: (Int) -> Boolean): List<ReadingUnit> = buildList {
    var i = 0
    while (i < bodies.size) {
        val body = bodies[i]
        var end = i + 1
        if (body.all(::isHan)) {
            while (end < bodies.size && !separated(end - 1) && bodies[end].all(::isHan)) end++
            add(ReadingUnit(i, end, han = true))
        } else {
            // Small kana, gemination and long-vowel markers are one phonetic unit, but the
            // individual authored lyric spans remain unchanged after the reading is assigned.
            if (body == "\u3063" && end < bodies.size && !separated(end - 1) && bodies[end].all(::isKana)) end++
            while (end < bodies.size && !separated(end - 1) && bodies[end].all { it in smallKana || it == '\u30fc' }) end++
            val value = bodies.subList(i, end).joinToString("")
            val punctuation = value.none(Char::isLetterOrDigit) && !value.any(::isKana)
            val variants = when {
                punctuation -> setOf(readingKey(value), "")
                value.all(::isKana) -> kanaVariants(value)
                value.all { it.isLetterOrDigit() && it.code < 128 } -> setOf(readingKey(value))
                else -> emptySet()
            }
            val optionalLatin = value.all { it in 'a'..'z' || it in 'A'..'Z' } && !reading.contains(readingKey(value))
            add(ReadingUnit(i, end, variants = variants, punctuation = punctuation, optionalLatin = optionalLatin))
        }
        i = end
    }
}

/** Each supplied syllable retains its following separator; offsets never invent a syllable. */
private fun readingPieces(reading: String): List<String> {
    val starts = ArrayList<Int>()
    for (i in reading.indices) if (!reading[i].isLyricSpace() && (i == 0 || reading[i - 1].isLyricSpace())) starts += i
    return starts.indices.map { i -> reading.substring(if (i == 0) 0 else starts[i], starts.getOrElse(i + 1) { reading.length }) }
}

private fun isHan(c: Char): Boolean = c == '\u3005' || Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HAN
private fun isHangul(c: Char): Boolean = Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HANGUL
private fun isKana(c: Char): Boolean = c in '\u3041'..'\u3096' || c in '\u30a1'..'\u30fa' || c == '\u30fc'
private fun kanaNormalized(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC).map {
    if (it in '\u30a1'..'\u30f6') (it.code - 96).toChar() else it
}.joinToString("")
private fun readingKey(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .filter { it.isLetterOrDigit() }

private const val smallKana = "\u3041\u3043\u3045\u3047\u3049\u3083\u3085\u3087\u308e"
private val kanaReadings: Map<Char, List<String>> = buildMap {
    fun row(kana: String, latin: String) {
        kana.toList().zip(latin.split(' ')).forEach { (k, value) -> put(k, value.split('/')) }
    }
    row("\u3042\u3044\u3046\u3048\u304a", "a i u e o")
    row("\u304b\u304d\u304f\u3051\u3053", "ka ki ku ke ko")
    row("\u3055\u3057\u3059\u305b\u305d", "sa shi/si su se so")
    row("\u305f\u3061\u3064\u3066\u3068", "ta chi/ti tsu/tu te to")
    row("\u306a\u306b\u306c\u306d\u306e", "na ni nu ne no")
    row("\u306f\u3072\u3075\u3078\u307b", "ha/wa hi fu/hu he/e ho")
    row("\u307e\u307f\u3080\u3081\u3082", "ma mi mu me mo")
    row("\u3084\u3086\u3088", "ya yu yo")
    row("\u3089\u308a\u308b\u308c\u308d", "ra ri ru re ro")
    row("\u308f\u3090\u3091\u3092\u3093", "wa wi we wo/o n/m")
    row("\u304c\u304e\u3050\u3052\u3054", "ga gi gu ge go")
    row("\u3056\u3058\u305a\u305c\u305e", "za ji/zi zu ze zo")
    row("\u3060\u3062\u3065\u3067\u3069", "da ji/di zu/du de do")
    row("\u3070\u3073\u3076\u3079\u307c", "ba bi bu be bo")
    row("\u3071\u3074\u3077\u307a\u307d", "pa pi pu pe po")
    row("\u3094", "vu")
    row(smallKana, "a i u e o ya yu yo wa")
}

/** Alternatives are used only for matching: the output always uses the original reading. */
private fun kanaVariants(value: String): Set<String> {
    var result = setOf("")
    var i = 0
    while (i < value.length) {
        val geminate = value[i] == '\u3063'
        if (geminate) i++
        if (i == value.length) return result.flatMap { prefix -> listOf("", "k", "s", "t", "p", "c").map { prefix + it } }.toSet()
        val current = value[i++]
        if (current == '\u30fc') {
            result = result.flatMap { prefix -> listOf(prefix, prefix + (prefix.lastOrNull { it in "aeiou" } ?: 'u'), "${prefix}u") }.toSet()
            continue
        }
        var readings = kanaReadings[current].orEmpty()
        if (readings.isEmpty()) return emptySet()
        if (i < value.length && value[i] in smallKana) {
            val suffix = kanaReadings.getValue(value[i++]).first()
            readings = readings.flatMap { base ->
                val stem = base.dropLast(1)
                val combined = stem + if (suffix.startsWith('y') && stem in setOf("sh", "ch", "j")) suffix.drop(1) else suffix
                listOf(combined, base + suffix)
            }
        }
        if (geminate) readings = readings.flatMap { base ->
            listOf(base, base.first() + base, if (base.startsWith("ch")) "t$base" else base)
        }
        result = result.flatMap { prefix -> readings.map { prefix + it } }.take(64).toSet()
    }
    return result
}

/**
 * Reassemble supplied syllables by Japanese lexical word, after the timing alignment succeeds.
 * Explicit timestamped reading spans stay authoritative; only inferred, untimed annotations may
 * join neighbouring source spans. Keep actual source-token clocks for the main text sweep.
 */
internal fun formatJapanesePronunciation(
    tokens: List<ParsedToken>,
    language: String,
    inferred: Boolean,
): List<ParsedToken> {
    val japanese = language.substringBefore('-').equals("ja", ignoreCase = true) ||
        tokens.any { token -> token.text.any(::isKana) }
    if (!japanese || tokens.none { it.pronunciation.isNotBlank() }) return tokens
    val offsets = IntArray(tokens.size + 1)
    val text = buildString {
        for ((i, token) in tokens.withIndex()) {
            offsets[i] = length
            append(token.text)
            if (token.spaceAfter) append(' ')
        }
        offsets[tokens.size] = length
    }
    val dictionary = if (inferred) BreakIterator.getWordInstance(Locale.JAPANESE).apply { setText(text) } else null
    val result = tokens.toMutableList()
    fun endOf(start: Int) = (start + (tokens[start].pronunciationGroup?.sourceTokenCount ?: 1))
        .coerceAtMost(tokens.size)
    fun japaneseWord(start: Int, end: Int): Boolean {
        val value = text.substring(offsets[start], offsets[end]).trimLyricSpace()
        return value.isNotEmpty() && value.all { isHan(it) || isKana(it) }
    }
    fun joinAt(start: Int, boundary: Int, nextEnd: Int): Boolean {
        if (dictionary == null || !japaneseWord(start, nextEnd)) return false
        if (tokens[boundary].pronunciation.isBlank() || tokens[boundary].ruby.isNotEmpty() ||
            tokens[boundary - 1].end > tokens[boundary].begin) return false
        if (tokens[boundary - 1].spaceAfter ||
            tokens[boundary - 1].text.lastOrNull()?.isLyricSpace() == true ||
            tokens[boundary].text.firstOrNull()?.isLyricSpace() == true) return false
        val offset = offsets[boundary]
        // Japanese word-break dictionaries are lexical, not morphological: an inflected
        // verb's kana may be reported as several dictionary words (or individual kana).
        // A recognizable complete conjugation takes priority over those internal breaks.
        val inflectionEnd = japaneseInflectionEnd(text, offsets[start])
        if (offset < inflectionEnd && offsets[nextEnd] <= inflectionEnd) return true
        val next = tokens[boundary].text.trimLyricSpace()
        val stem = text.substring(offsets[start], offset)
        // A following independent single-kana particle does not become part of a Han
        // reading even when the dictionary treats the combined phrase as one entry.
        if (stem.any(::isHan) && next in japaneseParticles &&
            (next != "\u306b" || stem.all(::isHan) || dictionary.isBoundary(offset))) return false
        if (!dictionary.isBoundary(offset)) return true
        // ICU may separate an inflection/auxiliary from its stem. Attach those short
        // conjugating suffixes only to an existing Japanese stem, never other particles.
        val nextWordEnd = dictionary.following(offset)
        if (nextWordEnd == BreakIterator.DONE) return false
        val suffix = text.substring(offset, nextWordEnd)
        return stem.any(::isHan) && suffix in japaneseInflectionSuffixes
    }
    var i = 0
    while (i < tokens.size) {
        val first = tokens[i]
        var end = endOf(i)
        if (first.pronunciation.isBlank() || !japaneseWord(i, end) || first.ruby.isNotEmpty()) {
            i = end
            continue
        }
        while (end < tokens.size && joinAt(i, end, endOf(end))) end = endOf(end)
        val reading = tokens.subList(i, end).joinToString("") { it.pronunciation }
        val left = reading.indexOfFirst { !it.isLyricSpace() }
        val right = reading.indexOfLast { !it.isLyricSpace() } + 1
        if (left >= 0 && '\n' !in reading) {
            // Preserve separators at word edges, not between morae of the same word.
            val joined = reading.substring(0, left) +
                reading.substring(left, right).filterNot { it.isLyricSpace() } + reading.substring(right)
            val group = if (end == endOf(i)) first.pronunciationGroup else
                LyricPronunciationGroup(end - i, first.begin, tokens[end - 1].end)
            result[i] = first.copy(pronunciation = joined, pronunciationGroup = group)
            for (j in i + 1 until end) {
                result[j] = result[j].copy(pronunciation = "", pronunciationGroup = null)
            }
        }
        i = end
    }
    return result
}

// Auxiliary/inflected endings may have their own dictionary entry, unlike the following
// independent subject/object/location particles.
private val japaneseInflectionSuffixes = setOf(
    "\u3089\u308c", "\u308c", "\u3055\u308c", "\u305b", "\u3055\u305b", "\u3066", "\u305f",
    "\u306a\u3044", "\u306a\u304b\u3063", "\u307e\u3059", "\u307e\u3057", "\u307e\u305b\u3093", "\u308b",
)


// Independently pronounced case, topic, possessive and similar particles. A conditional
// て/でも is handled by the complete conjugating chain before checking these boundaries.
private val japaneseParticles = setOf(
    "\u306b", "\u3078", "\u3092", "\u304c", "\u306f", "\u306e", "\u3084", "\u3068", "\u3082", "\u3067",
)

// Recognize productive kana endings, not individual words or songs. In particular a
// progressive/continuative ている form and passive/causative chain have several morphemes
// which ICU may expose as distinct dictionary units. The optional conditional tail belongs
// to that same conjugation; an ordinary following particle does not.
private val japaneseConjugationPatterns = listOf(
    Regex("^[\u3044\u304d\u3057\u3061\u306b\u3073\u307f\u308a\u3063\u3093]?[\u3066\u3067](?:(?:\u3044(?:\u308b|\u305f|\u3066|\u306a\u3044|\u306a\u304b\u3063\u305f|\u307e\u3059|\u307e\u3057\u305f))|(?:\u304a(?:\u304f|\u3044\u305f|\u3044\u3066))|(?:\u307f(?:\u308b|\u305f|\u3066))|(?:\u3057\u307e(?:\u3046|\u3063\u305f|\u3063\u3066)))?\u3082?"),
    Regex("^(?:\u3089\u308c|\u3055\u308c|\u3055\u305b|\u308c|\u305b)+(?:\u306a\u304b\u3063\u305f|\u306a\u3044|\u307e\u3057\u305f|\u307e\u3059|\u308b|\u305f|\u3066)\u3082?"),
)

private fun japaneseInflectionEnd(text: String, start: Int): Int {
    var suffixStart = start
    while (suffixStart < text.length && isHan(text[suffixStart])) suffixStart++
    if (suffixStart == start || suffixStart == text.length) return start
    val tail = text.substring(suffixStart).takeWhile(::isKana)
    // Avoid consuming a short matching prefix of a different following kana word. Only
    // complete forms or forms followed by a recognized independent particle qualify.
    return japaneseConjugationPatterns.mapNotNull { pattern ->
        val match = pattern.find(tail) ?: return@mapNotNull null
        val length = match.value.length
        if (length == tail.length || tail[length].toString() in japaneseParticles) suffixStart + length
        else null
    }.maxOrNull() ?: start
}
