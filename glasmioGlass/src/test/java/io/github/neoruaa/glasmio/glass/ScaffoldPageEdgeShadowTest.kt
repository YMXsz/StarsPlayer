package io.github.neoruaa.glasmio.glass

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaffoldPageEdgeShadowTest {
    private fun pageRecipe(
        cached: Boolean = true,
        radius: Dp = 12.dp,
        offsetY: Dp = (-3).dp,
        alpha: Float = .04f,
        offsetX: Dp = 0.dp,
        color: Color = Color.Black,
        blend: BlendMode = BlendMode.SrcOver,
        native: Boolean = false,
        material: NavigationGlassMaterial? = null,
        scale: Float = 1f,
        sigma: Boolean = false,
    ) = isScaffoldPageEdgeShadow(
        cached, radius, offsetY, alpha, offsetX, color, blend, native, material, scale, sigma,
    )

    @Test fun movingPageUsesOnlyTheSingleBlackCoverageMask() {
        assertTrue(pageRecipe())
    }

    @Test fun glassAndOtherShadowRecipesKeepTheirOriginalCompositing() {
        assertFalse(pageRecipe(native = true))
        assertFalse(pageRecipe(material = NavigationGlassMaterial.RegularMedium))
        assertFalse(pageRecipe(scale = .5f))
        assertFalse(pageRecipe(cached = false))
        assertFalse(pageRecipe(radius = 15.dp))
        assertFalse(pageRecipe(offsetY = 8.dp))
        assertFalse(pageRecipe(offsetX = 3.dp))
        assertFalse(pageRecipe(alpha = 1f))
        assertFalse(pageRecipe(color = Color.White))
        assertFalse(pageRecipe(blend = BlendMode.Multiply))
        assertFalse(pageRecipe(sigma = true))
    }

    @Test fun perimeterTilesAreDisjointAndCoverOriginalStrokeBounds() {
        val tiles = scaffoldEdgeTiles(1260f, 2800f, 63f)
        assertTrue(tiles.size == 5)
        val bounds = tiles.reduce { a, b -> androidx.compose.ui.geometry.Rect(
            minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }
        assertTrue(bounds.left <= -63f && bounds.top <= -63f)
        assertTrue(bounds.right >= 1323f && bounds.bottom >= 2863f)
        val totalArea = tiles.sumOf { (it.width * it.height).toDouble() }
        assertTrue(totalArea == (bounds.width * bounds.height).toDouble())
        for (i in tiles.indices) for (j in i + 1 until tiles.size) {
            assertFalse(tiles[i].overlaps(tiles[j]))
        }
        // The four perimeter masks are narrow; the fifth is empty for a page contour.
        assertTrue(tiles.take(4).all { minOf(it.width, it.height) < 320f })
        assertTrue(scaffoldEdgeTiles(100f, 100f, 63f).isEmpty())
    }
    @Test fun directPageEdgeCoverageIsSubtleAndMonotone() {
        assertTrue(ScaffoldPageEdgeBands.asList().zipWithNext().all { (outer, inner) -> outer > inner })
        assertTrue(scaffoldEdgeBandAlpha(.04f, 1f) * ScaffoldPageEdgeBands.size <= 6)
        assertTrue(scaffoldEdgeBandAlpha(.04f, 0f) == 0)
    }
}
