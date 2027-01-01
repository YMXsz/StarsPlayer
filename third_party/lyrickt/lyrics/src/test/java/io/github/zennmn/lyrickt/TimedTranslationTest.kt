package io.github.zennmn.lyrickt

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimedTranslationTest {
    @Test
    fun inlineSubtitleRetainsIndependentAuthorTimes() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:am="http://music.apple.com/lyric-ttml-internal" am:timing="Word">
                <body><div><p begin="1s" end="4s">
                    <span begin="1s" end="3s">primary</span>
                    <span ttm:role="x-translation" xml:lang="en"><span begin="1.5s" end="2s">First</span> <span begin="2.6s" end="3.5s">second</span></span>
                    <span ttm:role="x-roman" xml:lang="en-Latn"><span begin="1s" end="3s">reading</span></span>
                </p></div></body>
            </tt>
        """.trimIndent(), "en")
        val voice = song.lines.single().main
        assertEquals("First second", voice.translation)
        assertEquals(listOf(1500L to 2000L, 2600L to 3500L),
            voice.translationTokens.map { it.begin to it.end })
        assertEquals(listOf("First", "second"), voice.translationTokens.map { it.text.trim() })
        assertEquals(1000L, voice.tokens.single().begin)
        assertEquals(3000L, voice.tokens.single().end)
        assertEquals("reading", voice.tokens.single().pronunciation.trim())
    }

    @Test
    fun headSubtitleAndBackgroundHaveDifferentTimedTracks() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:am="http://music.apple.com/lyric-ttml-internal" am:timing="Word">
              <head><metadata><am:iTunesMetadata><am:translations>
                <am:translation type="subtitle" xml:lang="en">
                  <am:text for="L1"><span begin="1.2s" end="2.3s">Front</span><span ttm:role="x-bg"><span begin="2.6s" end="3.6s">(Behind)</span></span></am:text>
                </am:translation></am:translations></am:iTunesMetadata></metadata></head>
              <body><div><p begin="1s" end="4s" am:key="L1">
                <span begin="1s" end="2.5s">main</span><span ttm:role="x-bg" begin="2.5s" end="4s"><span begin="2.5s" end="4s">(back)</span></span>
              </p></div></body>
            </tt>
        """.trimIndent(), "en")
        val line = song.lines.single()
        assertEquals("Front", line.main.translation)
        assertEquals("Behind", line.background.translation)
        assertEquals(1200L to 2300L, line.main.translationTokens.single().let { it.begin to it.end })
        assertEquals(2600L to 3600L, line.background.translationTokens.single().let { it.begin to it.end })
        assertEquals("Behind", line.background.translationTokens.single().text.trim())
    }

    @Test
    fun untimedTranslationRemainsPlainText() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div><p begin="1s" end="2s"><span begin="1s" end="2s">source</span><span ttm:role="x-translation">plain subtitle</span></p></div></body>
            </tt>
        """.trimIndent())
        assertEquals("plain subtitle", song.lines.single().main.translation)
        assertTrue(song.lines.single().main.translationTokens.isEmpty())
    }

    @Test
    fun stationaryTimedSubtitleUsesNativeInkWithoutLosingSweepOrAllocatingMasks() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val cache = LyricGlyphInk.Cache()
            val row = LyricInkView(host.get(), glyphInk = cache).apply {
                reduceMotion = true
                bind(LyricLine(1000L, 4000L, LyricVoice(text = "MAIN",
                    tokens = listOf(LyricToken(1000L, 4000L, "MAIN")),
                    translation = "ALPHA", translationTokens = listOf(LyricToken(2000L, 3000L, "ALPHA")))),
                    timing = "Word", credits = "", attribution = "", interlude = false,
                    translation = true, pronunciation = false, fontWeight = 0)
                measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                layout(0, 0, measuredWidth, measuredHeight)
                setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis())
            }
            fun field(owner: Any, name: String) =
                owner.javaClass.getDeclaredField(name).apply { isAccessible = true }
            val blocks = (field(row, "blocks").get(row) as List<*>).filterNotNull()
            val subtitle = blocks.single { field(it, "translation").getBoolean(it) }
            assertTrue(field(subtitle, "directFixedInk").getBoolean(subtitle))
            val y = (field(subtitle, "y").get(subtitle) as Float).toInt()
            fun peak(time: Long): Int {
                row.position = time
                val image = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888)
                row.draw(Canvas(image))
                var maximum = 0
                for (yy in y until image.height) for (xx in 0 until image.width) {
                    maximum = maxOf(maximum, image.getPixel(xx, yy) ushr 24)
                }
                image.recycle()
                return maximum
            }
            val before = peak(1500L)
            val after = peak(4000L)
            assertTrue("subtitle needs independent focus and sweep: before=$before after=$after",
                before in 90..125 && after > 220)
            val nativeMisses = cache.statsForTest().misses
            field(subtitle, "directFixedInk").setBoolean(subtitle, false)
            val legacyAfter = peak(4000L)
            assertTrue("native and previous raster path end at equal brightness", kotlin.math.abs(after - legacyAfter) <= 8)
            assertTrue("direct text must skip separate bitmap cache misses", cache.statsForTest().misses > nativeMisses)
        }
    }
    @Test
    fun timedTranslationHasItsOwnInkTrackWhilePlainTranslationDoesNot() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val voice = LyricVoice(
                text = "MAIN",
                tokens = listOf(LyricToken(1000L, 1800L, "MAIN")),
                translation = "ALPHA BETA",
                translationTokens = listOf(
                    LyricToken(2000L, 2400L, "ALPHA", spaceAfter = true),
                    LyricToken(3000L, 4000L, "BETA"),
                ),
            )
            val row = LyricInkView(host.get()).apply { reduceMotion = true }
            fun install(model: LyricVoice, show: Boolean) {
                row.bind(LyricLine(1000L, 4000L, model), timing = "Word", credits = "", attribution = "",
                    interlude = false, translation = show, pronunciation = false, fontWeight = 0)
                row.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                row.layout(0, 0, row.measuredWidth, row.measuredHeight)
                row.setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis())
            }
            fun field(name: String) = row.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(row)
            install(voice, true)
            val main = field("mainSweep") as LyricSweepTrack
            val subtitle = field("mainTranslationSweep") as LyricSweepTrack
            assertTrue(main.sample(1800L).distance > 0f)
            assertEquals(0f, subtitle.sample(1800L).distance, .001f)
            assertTrue(subtitle.sample(2200L).distance > 0f)
            assertEquals(subtitle.sample(2400L).distance, subtitle.sample(2800L).distance, .001f)
            assertTrue(subtitle.sample(3500L).distance > subtitle.sample(2800L).distance)
            assertTrue(row.contentDescription.contains("ALPHA BETA"))
            install(voice.copy(translationTokens = emptyList()), true)
            assertNull(field("mainTranslationSweep"))
            assertNotNull(field("mainSweep"))
            assertTrue(row.contentDescription.contains("ALPHA BETA"))
            install(voice, false)
            assertNull(field("mainTranslationSweep"))
            assertNotNull(field("mainSweep"))
        }
    }
}