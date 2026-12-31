package mx.starsplayer.music

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.neoruaa.glasmio.ui.glasmioMenuSelectionOutline
import io.github.zennmn.lyrickt.DefaultLyricInkTheme
import io.github.zennmn.lyrickt.LyricInkTheme

internal object PlayerLyricInkTheme : LyricInkTheme by DefaultLyricInkTheme {
    override val centeredRowHighlightInsetDp = 16f
    override val centeredRowHighlightPaddingDp = 11f
    override fun centeredRowHighlight(context: Context): Drawable = MenuLyricHighlight(context)
}

private class MenuLyricHighlight(context: Context) : Drawable() {
    private val density = context.resources.displayMetrics.let {
        Density(it.density, context.resources.configuration.fontScale)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val path = Path()
    private var shapeWidth = -1
    private var shapeHeight = -1

    override fun draw(canvas: Canvas) {
        val width = bounds.width()
        val height = bounds.height()
        if (width <= 0 || height <= 0 || paint.alpha == 0) return
        if (shapeWidth != width || shapeHeight != height) {
            shapeWidth = width
            shapeHeight = height
            path.reset()
            val size = Size(width.toFloat(), height.toFloat())
            when (val outline = glasmioMenuSelectionOutline(size, LayoutDirection.Ltr, density, radiusPx = 16f * density.density)) {
                is Outline.Generic -> path.addPath(outline.path.asAndroidPath())
                is Outline.Rounded -> path.addPath(
                    androidx.compose.ui.graphics.Path().apply { addRoundRect(outline.roundRect) }.asAndroidPath(),
                )
                is Outline.Rectangle -> path.addRect(
                    outline.rect.left, outline.rect.top, outline.rect.right, outline.rect.bottom, Path.Direction.CW,
                )
            }
        }
        val saved = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.drawPath(path, paint)
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }
    @Deprecated("Deprecated by Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
