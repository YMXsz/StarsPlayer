package io.github.zennmn.lyrickt

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricAnnotationsTest {
    @Test
    fun inPlaceTranslationInsertsAndRemovesWithoutRestartingVisibleLyrics() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get()).apply { reflowAnnotationsInPlace = true }
            host.get().setContentView(view)
            view.showAnnotations(translation = false, pronunciation = false)
            val song = LyricSong(timing = "Word", duration = 4_000L, lines = (0..2).map { index ->
                val begin = 1_000L + index * 1_000L
                val end = begin + 1_000L
                val word = "MAIN " + index
                LyricLine(begin, end, LyricVoice(text = word, tokens = listOf(LyricToken(begin, end, word)),
                    translation = "TRANSLATION " + index))
            })
            view.setSong(song, positionMs = 1_500L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))
            fun secondRow() = checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView as LyricInkView
            val first = view.firstRow()
            val second = secondRow()
            val firstTop = first.y
            val secondTop = second.y
            val beforeHeight = first.height
            var rebinds = 0
            view.adapter!!.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() { rebinds++ }
                override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) { rebinds++ }
            })
            view.showAnnotations(translation = true, pronunciation = false)
            view.layoutImmediately()
            assertTrue(view.firstRow() === first)
            assertTrue(secondRow() === second)
            assertEquals(firstTop, first.y, 2f)
            assertEquals(secondTop, second.y, 2f)
            assertTrue(first.height > beforeHeight)
            assertTrue(first.contentDescription.contains("TRANSLATION"))
            assertEquals(1_500L, first.position)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))
            val expandedSecondTop = second.y
            assertTrue(expandedSecondTop > secondTop)
            view.showAnnotations(translation = false, pronunciation = false)
            view.layoutImmediately()
            assertEquals(firstTop, first.y, 2f)
            assertEquals(expandedSecondTop, second.y, 2f)
            assertEquals(beforeHeight, first.height)
            assertFalse(first.contentDescription.contains("TRANSLATION"))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))
            assertEquals(secondTop, second.y, 2f)
            assertEquals(1_500L, first.position)
            assertEquals(0, rebinds)
        }
    }
    @Test
    fun bothAnnotationTogglesReenterFromBelowWithoutRebindingTheList() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.showAnnotations(translation = false, pronunciation = false)
            view.setFocusCenter(320f)
            view.setSong(annotationSong(), positionMs = 1_500L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))

            val initialRow = view.firstRow()
            val collapsedHeight = initialRow.height
            assertEquals(1_500L, initialRow.position)
            assertFalse(initialRow.contentDescription.contains("TRANSLATION"))
            assertFalse(initialRow.contentDescription.contains("READING"))
            var rebinds = 0
            view.adapter!!.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() { rebinds++ }
                override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) { rebinds++ }
            })

            view.showAnnotations(translation = true, pronunciation = true)
            view.layoutImmediately()
            val expandedRow = view.firstRow()
            val expandedHeight = expandedRow.height
            assertTrue("annotation sublines did not affect measured height", expandedHeight > collapsedHeight)
            assertTrue(expandedRow.contentDescription.contains("TRANSLATION"))
            assertTrue(expandedRow.contentDescription.contains("READING"))
            assertEquals(1_500L, expandedRow.position)
            val startY = maxOf(view.height, view.rootView.height) * 2f
            assertEquals(startY, expandedRow.top + expandedRow.translationY, 1f)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(128))
            val movingRow = view.firstRow()
            assertTrue(movingRow.top + movingRow.translationY < startY)

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))
            val settledRow = view.firstRow()
            assertEquals(1_500L, settledRow.position)
            assertEquals(0f, settledRow.translationY, .01f)

            view.showAnnotations(translation = false, pronunciation = false)
            view.layoutImmediately()
            val collapsedRow = view.firstRow()
            assertEquals(collapsedHeight, view.firstRow().height)
            assertEquals(maxOf(view.height, view.rootView.height) * 2f,
                collapsedRow.top + collapsedRow.translationY, 1f)
            assertFalse(collapsedRow.contentDescription.contains("TRANSLATION"))
            assertEquals(1_500L, collapsedRow.position)
            assertEquals(0, rebinds)
        }
    }

    @Test
    fun unchangedAnnotationAvailabilityDoesNotRequestNewInkLayout() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val row = LyricInkView(host.get()).apply {
                bind(LyricLine(1_000L, 2_000L, LyricVoice(text = "MAIN")), timing = "Line",
                    credits = "", attribution = "", interlude = false, translation = false,
                    pronunciation = false, fontWeight = 0)
                layoutForTest()
            }
            assertFalse(row.setAnnotations(translation = true, pronunciation = true))
            assertFalse(row.isLayoutRequested)
        }
    }

    @Test
    fun switchingToInlineReadingCommitsTheNewLayoutInTheRebuildFrame() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val line = LyricLine(1_000L, 2_000L, LyricVoice(
                text = "MAIN",
                translation = "TRANSLATION",
                tokens = listOf(LyricToken(1_000L, 2_000L, "MAIN", pronunciation = "reading")),
            ))
            val row = LyricInkView(host.get())
            row.bind(line, timing = "Word", credits = "", attribution = "", interlude = false,
                translation = true, pronunciation = false, fontWeight = 0)
            row.layoutForTest()
            val translatedHeight = row.height
            assertTrue(row.contentDescription.contains("TRANSLATION"))
            assertTrue(row.setAnnotations(translation = false, pronunciation = true))
            row.layoutForTest()
            val readingHeight = row.height
            assertTrue(row.contentDescription.contains("reading"))
            assertFalse(row.contentDescription.contains("TRANSLATION"))
            assertTrue(row.setAnnotations(translation = true, pronunciation = true))
            row.layoutForTest()
            assertTrue(row.height > maxOf(translatedHeight, readingHeight))
        }
    }

    @Test
    fun translationFocusBrightensWithoutSweepWhileIndependentReadingFollowsTheMainVoice() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val line = LyricLine(
                1_000L,
                2_000L,
                LyricVoice(
                    text = "MAIN",
                    tokens = listOf(LyricToken(1_000L, 2_000L, "MAIN")),
                    translation = "TRANSLATION ".repeat(12),
                    pronunciation = "READING ".repeat(12),
                ),
            )
            val row = LyricInkView(host.get()).apply {
                bind(line, timing = "Word", credits = "", attribution = "", interlude = false,
                    translation = true, pronunciation = true, fontWeight = 0)
                measure(
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                layout(0, 0, measuredWidth, measuredHeight)
                reduceMotion = true
                setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis())
            }

            val frame = row.frame(2_000L)
            assertEquals(listOf("main", "reading", "translation"), row.annotationBlocks().map { it.first })
            assertTrue(row.peakFor(frame, "main") >= 248)
            assertTrue(row.peakFor(frame, "reading") >= 248)
            assertTrue(row.peakFor(frame, "translation") in 100..104)
            val early = row.frame(1_000L)
            assertTrue(row.peakFor(early, "translation") in 100..104)
            row.setLinePresentation(emphasized = false, snap = true, now = SystemClock.uptimeMillis())
            val inactive = row.frame(2_000L)
            assertTrue(row.peakFor(inactive, "translation") in 74..79)
        }
    }

    @Test
    fun lineModeReadingPrecedesTranslationAndInheritsWholeRowHighlight() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val line = LyricLine(1_000, 2_000, LyricVoice("MAIN", translation = "TRANSLATION", pronunciation = "READING"))
            val row = LyricInkView(host.get()).apply {
                bind(line, "Line", "", "", false, true, true, 0)
                reduceMotion = true
                setLinePresentation(true, true, SystemClock.uptimeMillis())
                layoutForTest()
            }
            assertEquals(listOf("main", "reading", "translation"), row.annotationBlocks().map { it.first })
            assertTrue(row.contentDescription.indexOf("READING") < row.contentDescription.indexOf("TRANSLATION"))
            val frame = row.frame(1_500)
            assertTrue(row.peakFor(frame, "main") >= 248)
            assertTrue(row.peakFor(frame, "reading") >= 248)
            assertTrue(row.peakFor(frame, "translation") in 74..79)

            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.showAnnotations(true, true)
            view.setSong(LyricSong(timing = "Line", duration = 4_000, lines = listOf(line,
                LyricLine(2_000, 4_000, line.main))), positionMs = 1_500, playing = false)
            view.layoutForTest()
            val active = view.firstRow()
            assertEquals(.85f, active.wrapperOpacity, .01f)
            val upcoming = checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView as LyricInkView
            assertEquals(.2f, upcoming.wrapperOpacity, .01f)
            assertEquals(listOf("main", "reading", "translation"), active.annotationBlocks().map { it.first })
        }
    }

    private fun LyricInkView.annotationBlocks(): List<Pair<String, IntRange>> {
        val blocks = javaClass.getDeclaredField("blocks").apply { isAccessible = true }.get(this) as List<*>
        return blocks.filterNotNull().map { block ->
            fun field(name: String) = block.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(block)
            val kind = when {
                field("translation") == true -> "translation"
                field("pronunciation") == true -> "reading"
                else -> "main"
            }
            val top = (field("y") as Float).toInt()
            val height = (field("layout") as android.text.StaticLayout).height
            kind to (top until top + height)
        }
    }

    private fun LyricInkView.peakFor(frame: Bitmap, kind: String): Int {
        val range = annotationBlocks().first { it.first == kind }.second
        var peak = 0
        for (y in range) if (y in 0 until frame.height) {
            for (x in 0 until frame.width) peak = maxOf(peak, Color.alpha(frame.getPixel(x, y)))
        }
        return peak
    }
    private fun annotationSong() = LyricSong(
        timing = "Word",
        duration = 3_000L,
        lines = listOf(
            LyricLine(
                1_000L,
                2_000L,
                LyricVoice(
                    text = "MAIN",
                    tokens = listOf(LyricToken(1_000L, 2_000L, "MAIN")),
                    translation = "TRANSLATION",
                    pronunciation = "READING",
                ),
            ),
        ),
    )

    private fun NativeLyricsView.layoutForTest() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        layoutImmediately()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
    }

    private fun NativeLyricsView.layoutImmediately() {
        measure(
            View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, 680, 1_000)
    }

    private fun LyricInkView.layoutForTest() {
        measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun NativeLyricsView.firstRow() =
        checkNotNull(findViewHolderForAdapterPosition(0)).itemView as LyricInkView

    private fun LyricInkView.frame(time: Long): Bitmap {
        position = time
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            .also { draw(Canvas(it)) }
    }

    private fun Bitmap.pixels(): IntArray =
        IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
}
