package mx.starsplayer.music

import android.icu.text.Transliterator
import java.text.Normalizer
import java.util.Locale

// LRC has no standardized multilingual track labels. Infer only clear scripts
// and phonetic correspondences; a foreign-language translation is not a reading.
internal class PlayerLrcAnnotations(
    private val preferredLanguage: String,
    private val phoneticTransliterator: ((String, String) -> String?)? = null,
) {
    private val transliterators = mutableMapOf<String, Transliterator?>()
    private fun transliterate(id: String, text: String): String? {
        if (phoneticTransliterator != null) return phoneticTransliterator.invoke(id, text)
        val translator = if (id in transliterators) transliterators[id] else
            runCatching { Transliterator.getInstance(id) }.getOrNull().also { transliterators[id] = it }
        return translator?.let { runCatching { it.transliterate(text) }.getOrNull() }
    }

    private val han = Character.UnicodeScript.HAN
    private val hira = Character.UnicodeScript.HIRAGANA
    private val kata = Character.UnicodeScript.KATAKANA
    private val hangul = Character.UnicodeScript.HANGUL
    private val latin = Character.UnicodeScript.LATIN
    private fun script(c: Char) = Character.UnicodeScript.of(c.code)
    private fun isKana(c: Char) = script(c) == hira || script(c) == kata || c == '\u30fc'
    private fun phoneticKey(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .filter(Char::isLetter)
    private fun hiragana(text: String) = text.map { if (it in '\u30a1'..'\u30f6') (it.code - 0x60).toChar() else it }.joinToString("")
    private fun letters(text: String) = text.filter { it.isLetter() || it == '\u30fc' }
    private fun inferredLanguage(text: String): String? {
        val chars = letters(text)
        return when {
            chars.any { script(it) == hangul } -> "ko"
            chars.any(::isKana) -> "ja"
            chars.any { script(it) == han } -> "zh"
            else -> null // Latin alone cannot establish a language.
        }
    }

    private fun tag(value: String?) = Locale.forLanguageTag(value.orEmpty().replace('_', '-'))
    private fun labelIsReading(label: String?, sourceLanguage: String?): Boolean {
        if (label == null || sourceLanguage !in listOf("ja", "zh", "ko")) return false
        val locale = tag(label)
        return locale.script in listOf("Latn", "Kana", "Hira") &&
            (locale.language.equals(sourceLanguage, true) || locale.language == "und" || locale.language.isBlank())
    }

    fun isReading(original: String, originalLabel: String?, candidate: String, candidateLabel: String?): Boolean {
        val sourceLanguage = originalLabel?.let { tag(it).language }?.takeIf { it.isNotBlank() } ?: inferredLanguage(original)
        if (candidateLabel != null) {
            // A Han-only unlabelled original may be Chinese or Japanese. The explicit
            // phonetic label resolves that ambiguity without a language guess.
            val candidateLanguage = tag(candidateLabel).language
            val readingLanguage = if (originalLabel == null && sourceLanguage == "zh" &&
                candidateLanguage == "ja") "ja" else sourceLanguage
            return labelIsReading(candidateLabel, readingLanguage)
        }
        if (sourceLanguage !in listOf("ja", "zh", "ko")) return false
        val source = letters(original)
        val reading = letters(candidate)
        if (source.isEmpty() || reading.isEmpty()) return false
        val roman = reading.all { script(it) == latin }
        if (sourceLanguage == "zh" || sourceLanguage == "ko") {
            // Require the actual source phonetics, not just the presence of Latin letters.
            if (!roman) return false
            val expected = transliterate(if (sourceLanguage == "zh") "Han-Latin" else "Hangul-Latin", source) ?: return false
            return phoneticKey(expected) == phoneticKey(reading)
        }
        val kanaReading = reading.all(::isKana)
        if (!roman && !kanaReading) return false
        // A Japanese mixed Han/kana reading must contain the known kana sounds
        // in their original order. Only the intervening Han reading is variable.
        // All-kanji Japanese without an explicit reading tag is intentionally ambiguous.
        if (source.any { script(it) != han && !isKana(it) } || source.none(::isKana)) return false
        val pattern = StringBuilder("^")
        var anchorLength = 0
        var kanaRuns = 0
        var offset = 0
        while (offset < source.length) {
            val start = offset
            val isHan = script(source[offset]) == han
            while (offset < source.length && (script(source[offset]) == han) == isHan) offset++
            val span = source.substring(start, offset)
            if (isHan) {
                pattern.append(if (roman) "[a-z]{1,${span.length * 8}}" else "[\\u3040-\\u309f\\u30fc]{1,${span.length * 6}}")
            } else {
                val kana = hiragana(span)
                val key = if (roman) phoneticKey(transliterate("Hiragana-Latin", kana) ?: return false) else kana
                if (key.isBlank()) return false
                val particle = if (roman) when (kana) {
                    "\u306f" -> "ha|wa"
                    "\u3078" -> "he|e"
                    "\u3092" -> "wo|o"
                    else -> null
                } else null
                pattern.append(if (particle == null) Regex.escape(key) else "(?:$particle)")
                anchorLength += key.length
                kanaRuns++
            }
        }
        val value = if (roman) phoneticKey(reading) else hiragana(reading)
        val hasHan = source.any { script(it) == han }
        if (!hasHan && !roman) return false // same-script text is not a separate annotation.
        if (hasHan && anchorLength < (if (roman) 5 else 2) && kanaRuns < 2) return false
        return Regex(pattern.append('$').toString()).matches(value)
    }

    fun matchesPreferred(text: String, label: String?): Boolean {
        val preferred = tag(preferredLanguage)
        if (label == null) return inferredLanguage(text) == preferred.language && preferred.language.isNotBlank()
        val candidate = tag(label)
        return candidate.language.isNotBlank() && candidate.language == preferred.language &&
            (candidate.script.isBlank() || preferred.script.isBlank() || candidate.script == preferred.script)
    }
}