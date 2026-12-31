package mx.starsplayer.music

internal fun artworkSampleSize(width: Int, height: Int, requested: Int): Int {
    require(requested > 0)
    val edge = minOf(width, height)
    var sample = 1
    while (edge / sample / 2 >= requested) sample *= 2
    return sample
}
// Quantize native pixels, not dp, so small layout/animation changes never
// invalidate the decode. A 4000px source only needs the visible screen pixels.
internal fun largeArtworkDecodeSize(visiblePixels: Int): Int =
    when {
        visiblePixels <= 768 -> 768
        visiblePixels <= 1024 -> 1024
        visiblePixels <= 1280 -> 1280
        visiblePixels <= 1536 -> 1536
        else -> 2048
    }

/** Keep the original aspect ratio, never upscale a genuinely smaller original. */
internal fun largeArtworkDimensions(width: Int, height: Int, target: Int): Pair<Int, Int> {
    require(width > 0 && height > 0 && target > 0)
    val edge = maxOf(width, height)
    if (edge <= target) return width to height
    return (width.toLong() * target / edge).toInt().coerceAtLeast(1) to
        (height.toLong() * target / edge).toInt().coerceAtLeast(1)
}

// Large grid cells resolve the native display budget after measurement. Small
// row thumbnails already have enough pixels and must not open media files.
internal fun gridArtworkDecodeSize(visiblePixels: Int): Int = when {
    visiblePixels < 280 -> 0
    visiblePixels <= 384 -> 384
    visiblePixels <= 512 -> 512
    visiblePixels <= 640 -> 640
    visiblePixels <= 768 -> 768
    visiblePixels <= 1024 -> 1024
    else -> largeArtworkDecodeSize(visiblePixels)
}
