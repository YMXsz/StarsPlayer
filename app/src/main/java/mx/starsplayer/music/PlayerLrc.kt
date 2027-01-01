package mx.starsplayer.music

import io.github.zennmn.lyrickt.LyricLine
import io.github.zennmn.lyrickt.LyricSong
import io.github.zennmn.lyrickt.LyricToken
import io.github.zennmn.lyrickt.LyricVoice

private const val playerLrcTime = """\d{1,6}:[0-5]?\d(?:[.:]\d{1,3})?"""
private val playerLrcStamp = Regex("""\[($playerLrcTime)]|<($playerLrcTime)>""")
private val playerLrcTimeParts = Regex("""(\d{1,6}):([0-5]?\d)(?:[.:](\d{1,3}))?""")
private val playerLrcLanguage = Regex("""^\[(?:lang|language|xml:lang):\s*([a-zA-Z]{2,3}(?:[-_][a-zA-Z0-9]{2,8})*)\s*]""", RegexOption.IGNORE_CASE)
private val playerLrcOffset = Regex("""(?im)^\s*\[offset:\s*([+-]?\d{1,9})\s*]""")
// [by:...] identifies the LRC file creator, not a songwriter.
private val playerLrcAuthor = Regex("""(?im)^\s*\[(?:au|lyricist|songwriter):\s*([^]\r\n]+)]\s*$""")

internal fun hasPlayerLrcTimestampPrefix(text: String): Boolean = playerLrcStamp.matchAt(text, 0) != null

/** Timing metadata never belongs to lyric ink or to a searchable excerpt. */
internal fun stripPlayerLyricTimestamps(text: String): String = playerLrcStamp.replace(text, "")

private fun MatchResult.lrcTimeMs(): Long {
    val value = groupValues[1].ifEmpty { groupValues[2] }
    val (minutes, seconds, fraction) = checkNotNull(playerLrcTimeParts.matchEntire(value)).destructured
    return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fraction.padEnd(3, '0').toLong()
}

private data class LrcPart(val begin: Long, val end: Long?, val text: String)
private data class LrcEntry(
    val text: String, val end: Long?, val parts: List<LrcPart>,
    // Keep the original per-row interval: offset clipping can make distinct
    // timestamps appear equal at zero and must not turn separate rows into translations.
    val authoredStart: Long, val authoredEnd: Long?, val validTiming: Boolean, val language: String? = null,
)

/**
 * A line may have just a start timestamp, start and trailing end timestamps,
 * or timestamped words (square or angle brackets). A trailing stamp delimiting
 * just one text span is a line end, not a karaoke word clock.
 */
private fun parseLrcEntry(start: Long, value: String): LrcEntry {
    val parts = ArrayList<LrcPart>()
    var cursor = 0
    var from = start
    var ordered = true
    var lastStamp: Long? = null
    for (stamp in playerLrcStamp.findAll(value)) {
        val to = stamp.lrcTimeMs()
        val text = value.substring(cursor, stamp.range.first)
        if (text.isNotEmpty()) parts += LrcPart(from, to, text)
        if (to < from) ordered = false
        cursor = stamp.range.last + 1
        from = to
        lastStamp = to
    }
    val tail = value.substring(cursor)
    if (tail.isNotEmpty()) parts += LrcPart(from, null, tail)
    val text = parts.joinToString("") { it.text }.trim()
    val end = lastStamp?.takeIf { tail.isBlank() && it > start }
    val timedWords = parts.filter { it.text.isNotBlank() }
    // Keep spaces between the timestamped spans; only the number of actual
    // sung spans decides whether the format is word-timed.
    val wordParts = if (ordered && timedWords.size > 1) parts else emptyList()
    return LrcEntry(text, end, wordParts, start, end, ordered && (lastStamp == null || tail.isNotBlank() || end != null))
}

internal fun parsePlayerLrc(source: String, durationMs: Long, preferredLanguage: String = "zh-Hans"): LyricSong {
    val annotations = PlayerLrcAnnotations(preferredLanguage)
    val offsetMs = playerLrcOffset.find(source)?.groupValues?.get(1)?.toLong() ?: 0L
    fun shifted(time: Long, delta: Long = 0L): Long = (time + delta - offsetMs).coerceAtLeast(0L)
    val entries = sortedMapOf<Long, MutableList<LrcEntry>>()
    val explicitSectionStarts = mutableSetOf<Long>()
    var afterBlank = false
    var sawText = false
    source.lineSequence().forEach { raw ->
        var remaining = raw.trim().removePrefix("\uFEFF")
        if (remaining.isBlank()) {
            if (sawText) afterBlank = true
            return@forEach
        }
        var language: String? = null
        fun consumeLanguageTag() {
            val match = playerLrcLanguage.find(remaining) ?: return
            language = match.groupValues[1]
            remaining = remaining.substring(match.range.last + 1).trimStart()
        }
        consumeLanguageTag()
        val starts = mutableListOf<Long>()
        while (true) {
            val stamp = playerLrcStamp.matchAt(remaining, 0) ?: break
            // Adjacent square stamps keep the usual repeated-line LRC syntax.
            // Once an angle stamp follows a line start, leave it to the word parser.
            if (starts.isNotEmpty() && stamp.value.startsWith('<')) break
            starts += stamp.lrcTimeMs()
            remaining = remaining.substring(stamp.range.last + 1).trimStart()
            if (stamp.value.startsWith('<')) break
        }
        if (starts.isEmpty()) return@forEach
        consumeLanguageTag()
        val first = starts.first()
        val parsed = parseLrcEntry(first, remaining)
        // For an authored repeated lyric row, reuse the relative timed spans
        // at each listed start, including its explicitly supplied duration.
        for (rawStart in starts) {
            val delta = rawStart - first
            val start = shifted(rawStart)
            val entry = LrcEntry(parsed.text, parsed.end?.let { shifted(it, delta) },
                parsed.parts.map { part ->
                    LrcPart(shifted(part.begin, delta), part.end?.let { shifted(it, delta) }, part.text)
                },
                authoredStart = rawStart, authoredEnd = parsed.authoredEnd?.plus(delta), validTiming = parsed.validTiming, language = language)
            // Blank timed rows remain boundaries but are not rendered.
            entries.getOrPut(start) { mutableListOf() }.add(entry)
        }
        if (parsed.text.isNotBlank()) {
            if (afterBlank) explicitSectionStarts.addAll(starts.map { shifted(it) })
            sawText = true
            afterBlank = false
        }
    }
    val starts = entries.keys.toList()
    var previousLyric = false
    var nextSection = false
    val lines = starts.mapIndexedNotNull { index, start ->
        val voices = entries.getValue(start).filter { it.text.isNotBlank() }.groupBy(LrcEntry::text).values.map { copies ->
            copies.maxWith(compareBy<LrcEntry>({ it.parts.isNotEmpty() }, { it.end != null }))
        }
        // Only rows with one identical raw start/end interval belong in a shared
        // annotation group. A malformed or dissimilar group keeps the old text.
        val grouped = voices.size >= 2 && voices.all {
            it.validTiming && it.authoredStart == voices[0].authoredStart && it.authoredEnd == voices[0].authoredEnd
        }
        val original = if (grouped) voices.first() else null
        val candidates = if (grouped) voices.drop(1) else emptyList()
        val readings = if (candidates.size >= 2 || candidates.any { it.language != null }) candidates.filter {
            val sourceRow = checkNotNull(original)
            annotations.isReading(sourceRow.text, sourceRow.language, it.text, it.language)
        } else emptyList()
        val reading = readings.singleOrNull()
        // Uncertain scripts are translation candidates, never guessed as pronunciation.
        // A sole unlabelled translation is the conventional bilingual LRC format.
        val translations = candidates.filterNot { it in readings }
        val translated = translations.firstOrNull { annotations.matchesPreferred(it.text, it.language) }
            ?: translations.singleOrNull()?.takeIf { it.language == null &&
                (candidates.size == 1 || reading != null) }
        val text = original?.text ?: voices.joinToString("\n") { it.text }
        val translation = translated?.text.orEmpty()
        if (text.isBlank()) {
            nextSection = previousLyric
            return@mapIndexedNotNull null
        }
        val authoredEnd = voices.mapNotNull(LrcEntry::end).filter { it > start }.maxOrNull()
        val inferredEnd = starts.getOrNull(index + 1) ?: if (durationMs > start) durationMs else start + 4_000
        // Unmatched multiple same-start texts keep their original grouping rather
        // than assigning another row's word clocks to a copied or ambiguous voice.
        val parts = original?.parts ?: voices.singleOrNull()?.parts.orEmpty()
        val translationParts = translated?.parts.orEmpty()
        val end = authoredEnd ?: maxOf(inferredEnd,
            parts.maxOfOrNull { it.end ?: it.begin } ?: 0L,
            translationParts.maxOfOrNull { it.end ?: it.begin } ?: 0L)
        fun tokens(parts: List<LrcPart>) = parts.map { part ->
            LyricToken(part.begin, (part.end ?: end).coerceAtLeast(part.begin), part.text)
        }
        val sectionBreak = previousLyric && (nextSection || start in explicitSectionStarts)
        previousLyric = true
        nextSection = false
        val bodyTokens = tokens(parts)
        val readingTokens = tokens(reading?.parts.orEmpty())
        // Preserve a word reading only when its actual authored clock matches;
        // otherwise keep the supplied pronunciation as a line annotation.
        val inlineReading = readingTokens.isNotEmpty() && bodyTokens.size == readingTokens.size &&
            bodyTokens.zip(readingTokens).all { (body, note) -> body.begin == note.begin && body.end == note.end }
        val annotatedTokens = if (inlineReading) bodyTokens.zip(readingTokens).map { (body, note) ->
            body.copy(pronunciation = note.text)
        } else bodyTokens
        LyricLine(begin = start, end = end, main = LyricVoice(text = text, tokens = annotatedTokens,
            translation = translation, pronunciation = reading?.text.orEmpty(),
            translationTokens = tokens(translationParts)), sectionBreakBefore = sectionBreak)
    }
    val credits = playerLrcAuthor.findAll(source).map { it.groupValues[1].trim() }.filter(String::isNotEmpty).distinct().toList()
    return LyricSong(
        timing = if (lines.any { it.main.tokens.isNotEmpty() || it.main.translationTokens.isNotEmpty() }) "Word" else "Line",
        duration = maxOf(durationMs, lines.maxOfOrNull { it.end } ?: 0L),
        lines = lines,
        credits = credits,
    )
}
