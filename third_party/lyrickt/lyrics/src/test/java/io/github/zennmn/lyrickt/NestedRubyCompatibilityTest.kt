package io.github.zennmn.lyrickt

import android.os.SystemClock
import android.text.StaticLayout
import android.view.View.MeasureSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NestedRubyCompatibilityTest {
    @Test
    fun nestedBasesAndLiteralSuffixKeepTheirClocksAndIndependentRomanWord() = runBlocking {
        val line = TtmlLyricsParser.parse(FIXTURE, "ja").lines.single()
        val words = line.main.tokens
        assertEquals(listOf("\u6f22", "\u5b57", "\u3092", "\u5c71"), words.map { it.text.trim() })
        assertEquals(listOf(1000L to 1600L, 1600L to 2000L, 2000L to 2500L, 2500L to 3500L),
            words.map { it.begin to it.end })
        assertEquals(listOf(LyricRuby("\u304b", 1000, 1200), LyricRuby("\u3093", 1200, 1600)), words[0].ruby)
        assertEquals(listOf(LyricRuby("\u3058", 1600, 2000)), words[1].ruby)
        assertEquals("kanjiwo", words[0].pronunciation.trim())
        assertEquals(LyricPronunciationGroup(3, 1000, 2500), words[0].pronunciationGroup)
        val roman = timedReadingTokens(words).filter { it.text.isNotBlank() }
        assertEquals(listOf("kanjiwo", "yama"), roman.map { it.text })
        assertEquals(listOf(1000L to 2500L, 2500L to 3500L), roman.map { it.begin to it.end })
    }

    @Test
    fun separateRubyBlocksAlignToTheirOwnCharacterAndSurviveRomanWordWrap() = runBlocking {
        val line = TtmlLyricsParser.parse(FIXTURE, "ja").lines.single()
        for (width in listOf(720, 165)) {
            val view = LyricInkView(RuntimeEnvironment.getApplication()).apply {
                setTypography(LyricTypography(mainTextSizeSp = 34f, pronunciationTextSizeSp = 14f,
                    inlinePronunciationLayout = InlinePronunciationLayout.AMLL))
                bind(line, timing = "Word", credits = "", attribution = "", interlude = false,
                    translation = false, pronunciation = true, fontWeight = 0)
                reduceMotion = true
                setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis())
                measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                layout(0, 0, measuredWidth, measuredHeight)
            }
            val blocks = (field(view, "blocks") as List<*>).filterNotNull()
            val ruby = blocks.filter { field(it, "motionRuby") == true }
            assertTrue("stationary Ruby uses native ink", ruby.all { field(it, "directFixedInk") == true })
            val reading = blocks.filter { field(it, "pronunciation") == true }
            assertEquals(listOf("\u304b\u3093", "\u3058"), ruby.map { field(it, "text") })
            assertEquals(listOf("kanjiwo", "yama"), reading.map { (field(it, "text") as String).trim() })
            val body = blocks.singleOrNull { (field(it, "text") as String).trim() == "\u6f22\u5b57\u3092" }
            // When a single complete body column does not fit, the renderer falls back
            // to the same individually timed source spans with a separately wrapped
            // Roman word. Both geometries must preserve each Ruby's actual base.
            if (width == 720) assertNotNull("wide layout must keep one complete Roman word column", body)
            for ((i, run) in ruby.withIndex()) {
                val base = body ?: blocks.single { (field(it, "text") as String).trim() == listOf("\u6f22", "\u5b57")[i] }
                val start = if (body != null) i else 0
                val baseLayout = field(base, "layout") as StaticLayout
                val runLayout = field(run, "layout") as StaticLayout
                val baseCenter = (field(base, "x") as Float) +
                    (baseLayout.getPrimaryHorizontal(start) + baseLayout.getPrimaryHorizontal(start + 1)) / 2f * (field(base, "scaleX") as Float)
                val rubyCenter = (field(run, "x") as Float) + runLayout.width / 2f * (field(run, "scaleX") as Float)
                assertEquals(baseCenter, rubyCenter, 1f)
            }
            assertNotNull(field(view, "mainSweep"))
            assertNotNull(field(view, "mainReadingSweep"))
            if (width == 165) {
                val primary = blocks.filter { field(it, "motionRuby") == false && field(it, "pronunciation") == false }
                assertTrue("narrow layout must wrap at least one of the two text flows",
                    reading.map { field(it, "y") }.distinct().size > 1 || primary.map { field(it, "y") }.distinct().size > 1)
            }
        }
    }

    @Test
    fun rubyBlocksPersistAtFullOpacityThroughoutRomanCollapseAndExpansion() = runBlocking {
        val original = TtmlLyricsParser.parse(FIXTURE, "ja").lines.single()
        val line = original.copy(begin = 100L, main = original.main.copy(text = "",
            tokens = listOf(LyricToken(100L, 900L, "A", spaceAfter = true, pronunciation = "extendedromanization")) +
                original.main.tokens))
        for (width in listOf(720, 165)) {
            val view = transitionRow(line, width)
            for (visible in listOf(false, true)) {
                assertTrue(view.setAnnotations(false, visible, animateReflow = true))
                transitionMeasure(view, width)
                val motion = checkNotNull(field(view, "annotationReflow"))
                val startedAt = field(motion, "startedAt") as Long
                val items = (field(motion, "items") as List<*>).filterNotNull()
                val rubyItems = items.filter { field(checkNotNull(field(it, "block")), "motionRuby") == true }
                assertEquals("opening/closing must not duplicate, fade, or replace Ruby", 2, rubyItems.size)
                val capture = view.javaClass.getDeclaredMethod("captureAnnotationDrawing", java.lang.Long.TYPE).apply {
                    isAccessible = true
                }
                val halfway = (capture.invoke(view, startedAt + 160L) as List<*>).filterNotNull()
                for (item in rubyItems) {
                    val block = checkNotNull(field(item, "block"))
                    val from = checkNotNull(field(item, "from"))
                    val to = checkNotNull(field(item, "to"))
                    assertEquals(false, field(item, "outgoing"))
                    assertEquals(1f, field(from, "alpha") as Float, .001f)
                    assertEquals(1f, field(to, "alpha") as Float, .001f)
                    val mid = checkNotNull(field(halfway.single { field(it, "block") === block }, "pose"))
                    for (coordinate in listOf("x", "y")) {
                        val a = field(from, coordinate) as Float
                        val b = field(to, coordinate) as Float
                        assertEquals((a + b) / 2f, field(mid, coordinate) as Float, .01f)
                    }
                    assertEquals(1f, field(mid, "alpha") as Float, .001f)
                    if (width == 720) assertTrue(kotlin.math.abs((field(from, "x") as Float) -
                        (field(to, "x") as Float)) > 1f)
                }
                ShadowSystemClock.advanceBy(Duration.ofMillis(400))
            }
        }
    }

    @Test
    fun rubyAndOrdinaryRowsUseOneClockWithoutRegroupingOrdinaryHiddenText() = runBlocking {
        val rubyLine = TtmlLyricsParser.parse(FIXTURE, "ja").lines.single()
        val ordinary = LyricLine(1000L, 2500L, LyricVoice(tokens = listOf(
            LyricToken(1000L, 1500L, "\u7532", pronunciation = "jiayi",
                pronunciationGroup = LyricPronunciationGroup(2, 1000L, 2500L)),
            LyricToken(1500L, 2500L, "\u4e59"),
        )))
        val rubyView = transitionRow(rubyLine, 720)
        val ordinaryView = transitionRow(ordinary, 720)
        fun body(view: LyricInkView): List<String> = (field(view, "blocks") as List<*>).filterNotNull()
            .filter { field(it, "motionRuby") == false && field(it, "pronunciation") == false }
            .map { field(it, "text") as String }
        assertEquals(listOf("\u7532\u4e59"), body(ordinaryView))
        val clock = LyricInkView.AnnotationReflowClock()
        assertTrue(rubyView.setAnnotations(false, false, animateReflow = true, reflowClock = clock))
        assertTrue(ordinaryView.setAnnotations(false, false, animateReflow = true, reflowClock = clock))
        transitionMeasure(rubyView, 720)
        ShadowSystemClock.advanceBy(Duration.ofMillis(70))
        transitionMeasure(ordinaryView, 720)
        val rubyMotion = checkNotNull(field(rubyView, "annotationReflow"))
        val ordinaryMotion = checkNotNull(field(ordinaryView, "annotationReflow"))
        assertEquals(field(rubyMotion, "startedAt"), field(ordinaryMotion, "startedAt"))
        assertEquals(listOf("\u7532", "\u4e59"), body(ordinaryView))
    }

    @Test
    fun wideExplicitRubyRetainsGlyphAspectAndBaseCentersOnPhoneAndTablet() {
        val line = LyricLine(1000L, 3000L, LyricVoice(tokens = listOf(
            LyricToken(1000L, 3000L, "\u60c5\u5831", pronunciation = "jouhou", ruby = listOf(
                LyricRuby("\u3058\u3087\u3046", 1000L, 2000L, 0, 1),
                LyricRuby("\u307b\u3046", 2000L, 3000L, 1, 2),
            )),
        )))
        for (width in listOf(320, 720)) {
            val view = transitionRow(line, width)
            val blocks = (field(view, "blocks") as List<*>).filterNotNull()
            val main = blocks.single { field(it, "text") == "\u60c5\u5831" }
            val mainLayout = field(main, "layout") as StaticLayout
            val ruby = blocks.filter { field(it, "motionRuby") == true }
            assertEquals(2, ruby.size)
            var previousRight = Float.NEGATIVE_INFINITY
            for ((i, block) in ruby.withIndex()) {
                val layout = field(block, "layout") as StaticLayout
                val x = field(block, "x") as Float
                val scale = field(block, "scaleX") as Float
                assertEquals("Ruby must not be squeezed horizontally", 1f, layout.paint.textScaleX, .001f)
                assertEquals("ordinary width must not scale the column", 1f, scale, .001f)
                assertEquals(1, layout.lineCount)
                assertTrue("annotated neighbors must not overlap", x + 1f >= previousRight)
                previousRight = x + layout.width * scale
                val baseCenter = (field(main, "x") as Float) +
                    (mainLayout.getPrimaryHorizontal(i) + mainLayout.getPrimaryHorizontal(i + 1)) / 2f *
                    (field(main, "scaleX") as Float)
                assertEquals(baseCenter, (x + previousRight) / 2f, 1f)
            }
        }
    }

    @Test
    fun isolatedRubyOverhangDoesNotSpreadUnannotatedBodyCharacters() {
        val body = listOf(
            LyricToken(1000L, 1500L, "\u7532"),
            LyricToken(1500L, 2000L, "\u4e2d"),
            LyricToken(2000L, 2500L, "\u4e59"),
        )
        fun view(tokens: List<LyricToken>, width: Int) =
            transitionRow(LyricLine(1000L, 2500L, LyricVoice(tokens = tokens)), width)
        for (width in listOf(320, 720)) {
            val ordinary = view(body, width)
            val annotated = view(body.mapIndexed { i, token ->
                if (i == 1) token.copy(ruby = listOf(LyricRuby("\u3061\u3085\u3046", 1500L, 2000L, 0, 1))) else token
            }, width)
            fun blocks(v: LyricInkView) = (field(v, "blocks") as List<*>).filterNotNull()
            fun main(v: LyricInkView) = blocks(v).filter { field(it, "motionRuby") == false && field(it, "pronunciation") == false }
            val before = main(ordinary)
            val after = main(annotated)
            assertEquals(before.map { field(it, "text") }, after.map { field(it, "text") })
            assertEquals(before.map { field(it, "y") }.distinct().size, after.map { field(it, "y") }.distinct().size)
            for (i in 1 until before.size) {
                val beforeGap = (field(before[i], "x") as Float) - (field(before[i - 1], "x") as Float)
                val afterGap = (field(after[i], "x") as Float) - (field(after[i - 1], "x") as Float)
                assertEquals("an unannotated neighbor must not be pushed aside", beforeGap, afterGap, .01f)
            }
            val ruby = blocks(annotated).single { field(it, "motionRuby") == true }
            val rubyLayout = field(ruby, "layout") as StaticLayout
            val mainLayout = field(after[1], "layout") as StaticLayout
            assertTrue("allow actual overhang into unannotated neighbors", rubyLayout.width > mainLayout.width)
            assertEquals(1f, rubyLayout.paint.textScaleX, .001f)
            assertEquals((field(after[1], "x") as Float) + mainLayout.width / 2f,
                (field(ruby, "x") as Float) + rubyLayout.width / 2f, 1f)
        }
    }

    private fun transitionRow(line: LyricLine, width: Int) = LyricInkView(RuntimeEnvironment.getApplication()).apply {
        setTypography(LyricTypography(mainTextSizeSp = 34f, pronunciationTextSizeSp = 14f,
            inlinePronunciationLayout = InlinePronunciationLayout.AMLL))
        bind(line, timing = "Word", credits = "", attribution = "", interlude = false,
            translation = false, pronunciation = true, fontWeight = 0)
        setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis(), playing = false)
        transitionMeasure(this, width)
    }

    private fun transitionMeasure(view: LyricInkView, width: Int) {
        view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    @Test
    fun explicitBaseContainerPairsAreNotFlattenedIntoOneReading() = runBlocking {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:s="http://www.w3.org/ns/ttml#styling">
              <body><div><p begin="1" end="2"><span s:ruby="container">
                <span s:ruby="baseContainer"><span s:ruby="base">&#x6f22;</span><span s:ruby="base">&#x5b57;</span></span>
                <span s:ruby="textContainer"><span s:ruby="text" begin="1" end="1.5">&#x304b;&#x3093;</span><span s:ruby="text" begin="1.5" end="2">&#x3058;</span></span>
              </span></p></div></body>
            </tt>
        """.trimIndent()
        val ruby = TtmlLyricsParser.parse(xml, "ja").lines.single().main.tokens.single().ruby
        assertEquals(listOf(LyricRuby("\u304b\u3093", 1000, 1500, 0, 1), LyricRuby("\u3058", 1500, 2000, 1, 2)), ruby)
    }

    @Test
    fun optionalLocalFixtureRetainsFiveFirstLineRubyBases() = runBlocking {
        val path = System.getenv("STARS_TTML_PROBE_FILE")?.takeIf(String::isNotBlank) ?: return@runBlocking
        val first = TtmlLyricsParser.parse(File(path).readText(), "ja").lines.first { it.main.tokens.isNotEmpty() }.main.tokens
        assertEquals(5, first.count { it.ruby.isNotEmpty() })
        assertEquals(6, first.sumOf { it.ruby.size })
    }

    private fun field(owner: Any, name: String): Any? =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)

    companion object {
        private val FIXTURE = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:s="http://www.w3.org/ns/ttml#styling"
                xmlns:am="http://music.apple.com/lyric-ttml-internal" am:timing="Word" xml:lang="ja">
              <head><metadata><am:iTunesMetadata><am:transliterations><am:transliteration xml:lang="ja-Latn">
                <am:text for="L1"><span begin="1" end="2.5">kanjiwo</span> <span begin="2.5" end="3.5">yama</span></am:text>
              </am:transliteration></am:transliterations></am:iTunesMetadata></metadata></head>
              <body><div><p begin="1" end="3.5" am:key="L1"><span begin="1" end="2.5"><span s:ruby="container"><span s:ruby="base">&#x6f22;</span><span s:ruby="textContainer"><span s:ruby="text" begin="1" end="1.2">&#x304b;</span><span s:ruby="text" begin="1.2" end="1.6">&#x3093;</span></span></span><span s:ruby="container"><span s:ruby="base">&#x5b57;</span><span s:ruby="text" begin="1.6" end="2">&#x3058;</span></span>&#x3092;</span><span begin="2.5" end="3.5">&#x5c71;</span></p></div></body>
            </tt>
        """.trimIndent()
    }
}

