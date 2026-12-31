package mx.starsplayer.music

/** A stable, fractional-row axis shared by the thumb display and drag targeting. */
internal class LyricThumbTrack(rowCount: Int, viewportRows: Double) {
    private val lastRow = (rowCount - 1).coerceAtLeast(0).toDouble()
    private val range = (rowCount - viewportRows.coerceAtLeast(1.0))
        .coerceIn(0.0, lastRow)
        .let { if (it == 0.0) lastRow else it }

    fun fractionAt(row: Int, progressIntoRow: Double): Double =
        if (range == 0.0) 0.0 else ((row + progressIntoRow) / range).coerceIn(0.0, 1.0)

    fun positionAt(fraction: Float): Double = fraction.coerceIn(0f, 1f) * range
}


internal fun lyricThumbViewportHeight(fullHeight: Int, obstruction: Float, padding: Int): Int =
    (fullHeight - obstruction.coerceAtLeast(0f).toInt() - padding.coerceAtLeast(0)).coerceAtLeast(1)
