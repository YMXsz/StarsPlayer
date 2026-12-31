package mx.starsplayer.music

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.capsule.Continuity
import com.kyant.capsule.continuities.G1Continuity
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlin.math.roundToInt
import kotlin.math.min

/** Source geometry is read only when the user actually long presses. */
internal class ContextPreviewSource {
    private var coordinates: LayoutCoordinates? = null
    var lifted by mutableFloatStateOf(0f)
    var rise by mutableFloatStateOf(0f)
    var dragging by mutableStateOf(false)
        private set
    var dragOffset by mutableStateOf(Offset.Zero)
        private set
    private var dragTarget: Rect? = null
    private var dragKind = ContextPreviewKind.Song
    private var miniScreenMidY = 0f
    var returningToMenu by mutableStateOf(false)
        private set
    private var closePreview: (() -> Unit)? = null
    private var pendingWindowPoint: Offset? = null
    private var pendingFinish = false
    var directDrag by mutableStateOf(false)
        private set
    var directOpener: (() -> Boolean)? = null
    val ownsGesture: Boolean get() = closePreview != null || directDrag
    fun attach(target: Rect, kind: ContextPreviewKind, miniMidY: Float = 0f, close: () -> Unit) {
        dragTarget = target; dragKind = kind; miniScreenMidY = miniMidY; closePreview = close
        pendingWindowPoint?.let { dragOffset = constrainContextDrag(kind, it - target.center) }
        pendingWindowPoint = null
        if (pendingFinish) close()
    }
    fun release() {
        lifted = 0f; rise = 0f; dragging = false; directDrag = false; returningToMenu = false
        dragOffset = Offset.Zero; dragTarget = null; closePreview = null
        pendingWindowPoint = null; pendingFinish = false
    }
    fun beginDirectDrag(local: Offset): Boolean {
        val opener = directOpener ?: return false
        val coordinate = coordinates?.takeIf { it.isAttached } ?: return false
        pendingWindowPoint = coordinate.localToWindow(local)
        directDrag = true; dragging = true
        if (!opener()) { release(); return false }
        return true
    }
    fun dragTo(local: Offset) {
        val coordinate = coordinates?.takeIf { it.isAttached } ?: return
        val point = coordinate.localToWindow(local)
        dragging = true
        val target = dragTarget
        if (target == null) pendingWindowPoint = point
        else dragOffset = constrainContextDrag(dragKind, point - target.center)
    }
    fun dragBy(delta: Offset, visibleDragFraction: Float = 1f) {
        if (returningToMenu) {
            dragOffset *= visibleDragFraction
            returningToMenu = false
        }
        dragging = true
        dragOffset = constrainContextDrag(dragKind, dragOffset + delta)
    }
    fun finishMenuReturn() {
        if (returningToMenu && !dragging) {
            dragOffset = Offset.Zero
            returningToMenu = false
        }
    }
    fun finishDrag() {
        if (!dragging) return
        val target = dragTarget
        if (dragKind == ContextPreviewKind.Mini && target != null &&
            contextMiniReturnsToMenu(target.center.y + dragOffset.y, miniScreenMidY)) {
            // Upper-half landing returns to the info card/menu, not the mini strip.
            returningToMenu = true
            dragging = false
            return
        }
        val closer = closePreview
        if (closer != null) closer() else if (directDrag) pendingFinish = true
    }
    private val transitionPaint by lazy(LazyThreadSafetyMode.NONE) { Paint() }
    fun paint(alpha: Float): Paint = transitionPaint.apply { this.alpha = alpha }
    fun place(value: LayoutCoordinates) { coordinates = value }
    fun bounds(): Rect? = coordinates?.takeIf { it.isAttached }?.let {
        val p = it.positionInWindow()
        Rect(p.x, p.y, p.x + it.size.width, p.y + it.size.height).takeUnless { rect -> rect.isEmpty }
    }
}

internal fun Modifier.contextPreviewSource(source: ContextPreviewSource, hideSource: Boolean = true): Modifier =
    onGloballyPositioned(source::place).pointerInput(source) {
        // Continue observing the same down stream after the contextual menu takes ownership.
        // Before long press activation, never consume the ordinary scroll/swipe/tap.
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            var anchor = down.position
            var armed = false
            var eligibleDirect = true
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        if (source.dragging) change.consume()
                        break
                    }
                    if (!source.ownsGesture) {
                        val moved = (change.position - down.position).getDistance() >= viewConfiguration.touchSlop
                        if (moved && eligibleDirect) {
                            // Immediate motion belongs to scrolling/swiping;
                            // a stationary hold followed by motion picks up the item.
                            val held = change.uptimeMillis - down.uptimeMillis
                            if (held >= 280L && source.beginDirectDrag(change.position)) {
                                armed = true
                                change.consume()
                                continue
                            }
                            eligibleDirect = false
                        }
                        anchor = change.position
                        continue
                    }
                    if (!armed && (change.position - anchor).getDistance() >= viewConfiguration.touchSlop) armed = true
                    if (armed) {
                        source.dragTo(change.position)
                        change.consume()
                    }
                }
            } finally { if (armed) source.finishDrag() }
        }
    }.then(if (!hideSource) Modifier else Modifier.drawWithContent {
        val alpha = 1f - source.lifted.coerceIn(0f, 1f)
        val rise = source.rise
        when {
            alpha >= 1f && rise == 0f -> drawContent() // Idle rows require no dedicated graphics layer.
            alpha <= 0f -> Unit
            else -> {
                val canvas = drawContext.canvas
                canvas.save()
                try {
                    canvas.translate(0f, -4.dp.toPx() * rise)
                    if (alpha >= 1f) drawContent() else {
                        canvas.saveLayer(Rect(Offset.Zero, size), source.paint(alpha))
                        try { drawContent() } finally { canvas.restore() }
                    }
                } finally { canvas.restore() }
            }
        }
    })

internal enum class ContextPreviewKind { Song, Cover, Mini }

internal fun constrainContextDrag(kind: ContextPreviewKind, offset: Offset): Offset =
    if (kind == ContextPreviewKind.Mini) Offset(0f, offset.y) else offset

private fun contextLerp(a: Float, b: Float, t: Float) = a + (b - a) * t

// All expanded information cards share one outer radius; source tiles,
// live mini strips, dragged rows and artwork retain their own geometry.
internal val ContextInfoCardCorner = 24.dp
internal fun contextInfoCardRadius(sourceRadius: Dp, progress: Float): Dp =
    sourceRadius + (ContextInfoCardCorner - sourceRadius) * progress.coerceIn(0f, 1f)
private fun contextRectLerp(a: Rect, b: Rect, t: Float) =
    Rect(contextLerp(a.left, b.left, t), contextLerp(a.top, b.top, t),
        contextLerp(a.right, b.right, t), contextLerp(a.bottom, b.bottom, t))

internal fun contextCoverBounds(source: Rect): Rect {
    val side = min(source.width, source.height)
    return Rect(source.left, source.top, source.left + side, source.top + side)
}

/** Release uses the screen midpoint; size is a spatial mapping independent of it. */
internal fun contextMiniReturnsToMenu(centerY: Float, screenMidY: Float): Boolean =
    centerY < screenMidY

internal const val ContextMiniCompactScale = .70f
// Reference frame measurements (640px high): center 201 -> 378, width 172 -> 120.
// The card contracts continuously throughout the travel, then remains at 70%.
internal const val ContextMiniCompactEndScreenFraction = .59f

internal fun contextMiniDragScale(centerY: Float, initialCenterY: Float, screenMidY: Float): Float {
    val endY = maxOf(initialCenterY + 1f, screenMidY * 2f * ContextMiniCompactEndScreenFraction)
    val fraction = ((centerY - initialCenterY) / (endY - initialCenterY)).coerceIn(0f, 1f)
    return contextLerp(1f, ContextMiniCompactScale, fraction)
}
internal fun contextDraggedBounds(kind: ContextPreviewKind, source: Rect, target: Rect, offset: Offset,
    miniScale: Float = 1f): Rect {
    val center = target.center + constrainContextDrag(kind, offset)
    val (width, height) = when (kind) {
        ContextPreviewKind.Song -> source.width * .62f to source.height
        ContextPreviewKind.Cover -> (min(source.width, source.height) * .62f).let { it to it }
        ContextPreviewKind.Mini -> target.width * miniScale to target.height * miniScale
    }
    return Rect(center.x - width / 2f, center.y - height / 2f, center.x + width / 2f, center.y + height / 2f)
}
internal data class ContextMenuPreview(
    val source: ContextPreviewSource,
    val original: Rect,
    val title: String,
    val subtitle: String,
    val detail: String? = null,
    val cover: Uri?,
    val player: Boolean = false,
    val open: (() -> Unit)? = null,
    val kind: ContextPreviewKind = ContextPreviewKind.Song,
    val sourceArtSize: Dp = 40.dp,
    val sourceInset: Dp = 18.dp,
    val trackNumber: Int? = null,
    val miniPlaying: Boolean = false,
    val miniHasNext: Boolean = true,
    val matchMenuWidth: Boolean = false,
    val pinnedAlbumRoute: String? = null,
)

internal fun ContextPreviewSource.songPreview(song: DeviceSong, player: Boolean = false, open: (() -> Unit)? = null,
    kind: ContextPreviewKind = ContextPreviewKind.Song, sourceArtSize: Dp = 40.dp, sourceInset: Dp = 18.dp,
    trackNumber: Int? = null, miniPlaying: Boolean = false, miniHasNext: Boolean = true) =
    bounds()?.let { ContextMenuPreview(this, it, song.title, song.artist, song.album.takeIf { !song.albumTitleMissing },
        albumArtworkUri(song.albumId), player, open, kind, sourceArtSize, sourceInset, trackNumber, miniPlaying, miniHasNext) }

/** Only the drag-away animation clips the artist line; resting metadata uses natural text height. */
internal fun contextArtistSubtitleHeightLimit(visible: Float, contentScale: Float, fontScale: Float): Dp? =
    if (visible >= .999f) null else 18.dp * visible.coerceIn(0f, 1f) * contentScale * fontScale

internal data class ContextPreviewPlacement(val card: Rect, val menuHeight: Float, val menuLeft: Float)

/** Keep both cards inside the safe window, leaving the menu itself scrollable. */
internal fun contextualPreviewPlacement(source: Rect, viewport: Rect, cardWidth: Float, cardHeight: Float,
    menuWidth: Float, requestedMenuHeight: Float, gap: Float, inset: Float,
    alignMenuRight: Boolean = false,
): ContextPreviewPlacement {
    val leftLimit = viewport.left + inset
    val rightLimit = (viewport.right - inset - cardWidth).coerceAtLeast(leftLimit)
    val cardLeft = (source.center.x - cardWidth / 2f).coerceIn(leftLimit, rightLimit)
    val menuHeight = min(requestedMenuHeight, (viewport.height - cardHeight - gap - inset * 2).coerceAtLeast(1f))
    val topLimit = viewport.top + inset
    val bottomLimit = (viewport.bottom - inset - cardHeight - gap - menuHeight).coerceAtLeast(topLimit)
    val top = (source.center.y - cardHeight / 2f).coerceIn(topLimit, bottomLimit)
    val menuLeft = (cardLeft + (cardWidth - menuWidth) * (if (alignMenuRight) 1f else .5f)).coerceIn(leftLimit,
        (viewport.right - inset - menuWidth).coerceAtLeast(leftLimit))
    return ContextPreviewPlacement(Rect(cardLeft, top, cardLeft + cardWidth, top + cardHeight), menuHeight, menuLeft)
}

/** Measure only the active preview, not the rows in the list. A long album credit
 * expands the card rather than forcing the menu to change size. */
@Composable
internal fun contextPreviewWidth(preview: ContextMenuPreview, menuWidth: Float, viewportWidth: Float): Float {
    if (preview.matchMenuWidth) return menuWidth
    val density = LocalDensity.current
    val text = rememberTextMeasurer()
    return remember(preview, menuWidth, viewportWidth, density, text) {
        fun width(value: String, size: Int, weight: FontWeight = FontWeight.Normal): Float =
            text.measure(AnnotatedString(value), style = TextStyle(fontSize = size.sp, fontWeight = weight),
                softWrap = false, maxLines = 1).size.width.toFloat()
        val detailWidth = preview.detail?.let { width(it, 11) / 2f } ?: 0f
        val textWidth = maxOf(width(preview.title, 14, FontWeight.SemiBold), width(preview.subtitle, 12), detailWidth)
        val decoration = with(density) { (76.dp + 22.dp + 18.dp + if (preview.open != null) 14.dp else 0.dp).toPx() }
        val maximum = maxOf(menuWidth, minOf(viewportWidth * .78f, viewportWidth - with(density) { 24.dp.toPx() }))
        (textWidth + decoration).coerceIn(menuWidth, maximum)
    }
}

/** The menu spring is allowed to bounce, but ownership may not bounce with it. */
internal class ContextMiniProgress {
    private var value = 0f
    fun sample(raw: Float, expanded: Boolean): Float {
        val clamped = raw.coerceIn(0f, 1f)
        value = if (expanded) maxOf(value, clamped) else minOf(value, clamped)
        return value
    }
}

internal data class ContextMiniLandingFrame(val flight: Float, val sourceHidden: Float, val proxyAlpha: Float)

/** The proxy lands first. While it is still opaque, expose the actual glass
 * underneath. Fade only the top proxy; never fade both surfaces simultaneously. */
internal fun contextMiniLandingFrame(progress: Float): ContextMiniLandingFrame {
    val t = progress.coerceIn(0f, 1f)
    return ContextMiniLandingFrame(
        flight = ((t - .20f) / .80f).coerceIn(0f, 1f),
        sourceHidden = if (t > .16f) 1f else 0f,
        proxyAlpha = (t / .09f).coerceIn(0f, 1f),
    )
}

/** Derive the uniform layer scale from the very same displayed displacement as
 * position. There is no independent size animator, so a stationary finger
 * cannot cause the card to keep shrinking and reversal is exactly reversible. */
internal fun contextMiniLayerScale(initialCenterY: Float, offsetY: Float,
    screenMidY: Float, dragFraction: Float, flight: Float): Float {
    val centerY = initialCenterY + offsetY * dragFraction
    val dragScale = contextMiniDragScale(centerY, initialCenterY, screenMidY)
    return contextLerp(1f, dragScale, flight.coerceIn(0f, 1f))
}
@Composable
private fun MiniContextPreviewUnderlay(
    preview: ContextMenuPreview, target: Rect, progress: () -> Float, expanded: Boolean, close: () -> Unit,
) {
    val sourceState = preview.source
    val latestClose by rememberUpdatedState(close)
    val screenMidY = LocalWindowInfo.current.containerSize.height / 2f
    DisposableEffect(sourceState, target, screenMidY) {
        sourceState.attach(target, ContextPreviewKind.Mini, miniMidY = screenMidY) { latestClose() }
        onDispose { sourceState.release() }
    }
    val clock = remember(sourceState) { ContextMiniProgress() }
    val frame = contextMiniLandingFrame(clock.sample(progress(), expanded))
    val flight = frame.flight
    val currentFlight by rememberUpdatedState(flight)
    SideEffect {
        // Coordinates at the landing must be exactly those of the live mini strip.
        sourceState.rise = 0f
        sourceState.lifted = frame.sourceHidden
    }
    // Only the release/initial pickup position uses a time-based animation.
    // Size while dragging is a draw-layer function of that same position.
    val dragState = animateFloatAsState(if (sourceState.dragging) 1f else 0f,
        if (sourceState.returningToMenu) spring(dampingRatio = .74f, stiffness = 260f)
        else tween(260, easing = FastOutSlowInEasing),
        label = "contextMiniDragTranslation",
        finishedListener = { if (it == 0f) sourceState.finishMenuReturn() })
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = flight * .25f }.background(Color.Black))
    val density = LocalDensity.current
    val source = preview.original
    val rect = contextRectLerp(source, target, flight)
    val width = with(density) { rect.width.toDp() }
    val height = with(density) { rect.height.toDp() }
    val radius = contextInfoCardRadius(with(density) { (source.height / 2f).toDp() }, flight)
    val shape = ContinuousRoundedRectangle(radius)
    val dark = GlasmioTheme.colors.isDark
    val surface = if (dark) Color(0xFF2C2C2E) else Color(0xFFFDFDFD)
    val miniSurface = if (dark) Color(0xFF242426) else Color(0xFFF2F2F4)
    val rowInk = GlasmioTheme.colors.content
    val cardInk = if (dark) Color.White else Color(0xFF171717)
    val ink = androidx.compose.ui.graphics.lerp(rowInk, cardInk, flight)
    val art = (preview.sourceArtSize * (1f - flight) + 76.dp * flight).coerceAtMost(height)
    val start = preview.sourceInset * (1f - flight) + 11.dp * flight
    val end = 8.dp * (1f - flight) + 11.dp * flight
    val controls = 1f - flight
    val nextRest = remember { mutableFloatStateOf(1f) }
    Box(
        Modifier.absoluteOffset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
            .size(width, height)
            .graphicsLayer {
                val scale = contextMiniLayerScale(target.center.y, sourceState.dragOffset.y, screenMidY, dragState.value, flight)
                scaleX = scale; scaleY = scale
                translationX = 0f
                translationY = sourceState.dragOffset.y * dragState.value * flight
                alpha = frame.proxyAlpha
            }
            .shadow(14.dp * flight, shape, clip = false).clip(shape)
            .background(androidx.compose.ui.graphics.lerp(miniSurface, surface, flight))
            .pointerInput(sourceState) {
                detectDragGestures(
                    onDragEnd = { sourceState.finishDrag() },
                    onDragCancel = { sourceState.finishDrag() },
                ) { change, delta ->
                    change.consume()
                    // Pointer deltas are in the scaled card's local coordinates.
                    val screenScale = contextMiniLayerScale(target.center.y, sourceState.dragOffset.y, screenMidY, dragState.value, currentFlight)
                    sourceState.dragBy(Offset(0f, delta.y * screenScale), visibleDragFraction = dragState.value)
                }
            }
            .then(if (preview.open != null) Modifier.clickable(interactionSource = null, indication = null) {
                close(); preview.open.invoke()
            } else Modifier)
    ) {
        Row(Modifier.fillMaxSize().padding(start = start.coerceAtMost(width / 3), end = end),
            verticalAlignment = Alignment.CenterVertically) {
            ListArtworkThumbnail(preview.cover, Modifier.size(art),
                corner = 7.dp + 1.dp * flight, pixels = 256, darkOutline = dark)
            Column(Modifier.weight(1f).padding(start = if (flight == 0f) 2.dp else 10.dp - 1.dp * flight)) {
                if (flight == 0f) {
                    // The last proxy frame uses the actual mini strip's metadata
                    // renderer, including its native font padding, edge fade and ink.
                    MiniTrackLineText(preview.title, title = true, nowPlaying = false, panelHeader = false)
                    MiniTrackLineText(preview.subtitle, title = false, nowPlaying = false, panelHeader = false)
                } else {
                    MixedMusicText(preview.title, color = ink,
                        style = trackLineStyle(true, false, false).copy(
                            fontSize = (12f + 2f * flight).sp, lineHeight = (14f + 3f * flight).sp,
                            fontWeight = if (flight < .5f) FontWeight.Bold else FontWeight.SemiBold),
                        maxLines = if (flight > .6f) 2 else 1, overflow = TextOverflow.Ellipsis)
                    MixedMusicText(preview.subtitle, 
                        color = androidx.compose.ui.graphics.lerp(rowInk.copy(alpha = rowInk.alpha * .84f), cardInk.copy(alpha = .58f), flight),
                        style = trackLineStyle(false, false, false).copy(fontSize = (11f + flight).sp, lineHeight = (13f + flight).sp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!preview.detail.isNullOrBlank()) {
                    Box(Modifier.heightIn(max = 36.dp * flight).clipToBounds()
                        .graphicsLayer { alpha = flight }) {
                        MixedMusicText(preview.detail, color = cardInk.copy(alpha = .48f),
                            fontSize = 11.sp, maxLines = 3, lineHeight = 12.sp, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (controls > .001f) {
                Row(Modifier.width((if (preview.miniHasNext) 80.dp else 40.dp) * controls)
                    .clipToBounds().graphicsLayer { alpha = controls }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        SfIcon(if (preview.miniPlaying) "pause.fill" else "play.fill", null,
                            size = if (preview.miniPlaying) 18.dp else 16.dp, tint = rowInk, weight = FontWeight.SemiBold,
                            modifier = Modifier.offset(x = if (preview.miniPlaying) 0.dp else 1.dp))
                    }
                    if (preview.miniHasNext) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        MiniNextIcon(nextRest, size = 26.dp, tint = rowInk)
                    }
                }
            }
            if (preview.open != null && flight > .001f) {
                Box(Modifier.width(14.dp * flight).clipToBounds().graphicsLayer { alpha = flight },
                    contentAlignment = Alignment.Center) {
                    SfIcon("chevron.right", null, size = 14.dp, tint = cardInk.copy(alpha = .45f))
                }
            }
        }
    }
}
@Composable
internal fun ContextPreviewUnderlay(
    preview: ContextMenuPreview, target: Rect, progress: () -> Float, expanded: Boolean, close: () -> Unit,
) {
    if (preview.kind == ContextPreviewKind.Mini) {
        MiniContextPreviewUnderlay(preview, target, progress, expanded, close)
        return
    }
    val t = progress().coerceIn(0f, 1f)
    val density = LocalDensity.current
    val latestClose by rememberUpdatedState(close)
    val sourceState = preview.source
    DisposableEffect(sourceState, target, preview.kind) {
        sourceState.attach(target, preview.kind) { latestClose() }
        onDispose { sourceState.release() }
    }
    val dragMorph by animateFloatAsState(if (sourceState.dragging) 1f else 0f,
        tween(260, easing = FastOutSlowInEasing), label = "contextDragShape")
    // No disappearance between the information card and its original item:
    // the very same artwork/title travels back, then hands off at the matching bounds.
    val flight = ((t - .07f) / .93f).coerceIn(0f, 1f)
    val handoff = (t / .12f).coerceIn(0f, 1f)
    val rise = (t / .22f).coerceIn(0f, 1f) * (1f - dragMorph)
    SideEffect {
        sourceState.rise = rise
        sourceState.lifted = handoff * if (preview.kind == ContextPreviewKind.Cover) 1f - .35f * dragMorph else 1f
    }
    val dim = if (preview.kind == ContextPreviewKind.Mini) 1f else 1f - dragMorph
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = flight * .25f * dim }.background(Color.Black))
    val source = preview.original
    val original = if (preview.kind == ContextPreviewKind.Cover) contextCoverBounds(source) else source
    val drag = contextDraggedBounds(preview.kind, original, target, sourceState.dragOffset)
    // For ordinary menu dismissal the full-card geometry travels to the origin.
    // For a drag dismissal, return from the *actual* last dragged item rectangle.
    val destination = contextRectLerp(target, drag, dragMorph)
    val rect = contextRectLerp(original, destination, flight).translate(Offset(0f, with(density) { -4.dp.toPx() * rise * (1f - flight) }))
    val info = when (preview.kind) {
        ContextPreviewKind.Mini -> flight
        else -> flight * (1f - dragMorph)
    }
    val isCover = preview.kind == ContextPreviewKind.Cover
    val isMini = preview.kind == ContextPreviewKind.Mini
    val songDragAmount = if (!isMini && !isCover) dragMorph * flight else 0f
    val contentScale = 1f
    val sourceRadius = if (isMini) with(density) { (source.height / 2f).toDp() } else if (isCover) 8.dp else 6.dp * songDragAmount
    val radius = contextInfoCardRadius(sourceRadius, info)
    val coverArtRadius = sourceRadius + (16.dp * contentScale - sourceRadius) * info
    val shape = when {
        info <= 0f -> RoundedCornerShape(radius)
        info >= 1f -> ContinuousRoundedRectangle(radius)
        else -> ContinuousRoundedRectangle(radius, G1Continuity.lerp(Continuity.Default, info.toDouble()))
    }
    val side = with(density) { min(rect.width, rect.height).toDp() }
    val width = with(density) { rect.width.toDp() }
    val height = with(density) { rect.height.toDp() }
    val dark = !preview.player && GlasmioTheme.colors.isDark
    val surface = if (dark) Color(0xFF2C2C2E) else Color(0xFFFDFDFD)
    val rowInk = if (preview.player) Color.White else GlasmioTheme.colors.content
    val cardInk = if (dark) Color.White else Color(0xFF171717)
    val ink = androidx.compose.ui.graphics.lerp(rowInk, cardInk, info)
    val originalArt = if (isCover) side else preview.sourceArtSize.coerceAtMost(side)
    val art = (originalArt * (1f - info) + 76.dp * info * contentScale).coerceAtMost(side)
    val startInset = if (isCover) 0.dp else preview.sourceInset * (1f - songDragAmount) + 6.dp * songDragAmount
    val inset = if (isCover) 11.dp * info * contentScale else startInset * (1f - info) + 11.dp * info * contentScale
    val textGap = if (isCover) 9.dp * info * contentScale else (10.dp * (1f - songDragAmount) + 7.dp * songDragAmount) * (1f - info) + 9.dp * info * contentScale
    val compactText = (1f - info).coerceIn(0f, 1f)
    val subtitleAmount = 1f - songDragAmount
    val sourceAccessory = if (!preview.player && !isMini && !isCover) (1f - flight).coerceIn(0f, 1f) else 0f
    Box(
        Modifier.absoluteOffset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
            .size(width, height).graphicsLayer { alpha = handoff }
            .shadow(14.dp * flight, shape, clip = false).clip(shape)
            .background(if (isMini) androidx.compose.ui.graphics.lerp(
                if (dark) Color(0xFF242426) else Color(0xFFF2F2F4), surface, info) else surface)
            .pointerInput(sourceState) {
                detectDragGestures(
                    onDragEnd = { sourceState.finishDrag() },
                    onDragCancel = { sourceState.finishDrag() },
                ) { change, amount -> change.consume(); sourceState.dragBy(amount) }
            }
            .then(if (preview.open != null) Modifier.clickable(interactionSource = null, indication = null) {
                close(); preview.open.invoke()
            } else Modifier)
    ) {
        // Independent artwork geometry, rather than scaling the text and image
        // anisotropically with the background. A cover drag is only the square.
        Row(Modifier.fillMaxSize().padding(horizontal = inset.coerceAtMost(width / 3)),
            verticalAlignment = Alignment.CenterVertically) {
            if (preview.trackNumber != null && info < .08f) {
                MixedMusicText(preview.trackNumber.toString(), Modifier.width(22.dp), color = ink.copy(alpha = .58f),
                    fontSize = 13.sp, maxLines = 1)
            } else ListArtworkThumbnail(preview.cover, Modifier.size(art),
                corner = if (isCover) coverArtRadius else 5.dp + 3.dp * info, pixels = 256, darkOutline = dark)
            if (!isCover || info > .04f) {
                Column(Modifier.weight(1f).padding(start = textGap).graphicsLayer { alpha = if (isCover) info else 1f }) {
                    MixedMusicText(preview.title, color = ink, fontSize = ((15f - info) * contentScale).sp,
                        lineHeight = ((19f - info) * contentScale).sp,
                        fontWeight = if (isMini || info > .5f) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = if (info > .6f) 2 else 1, overflow = TextOverflow.Ellipsis)
                    val subtitleLimit = contextArtistSubtitleHeightLimit(subtitleAmount, contentScale, density.fontScale)
                    Box((if (subtitleLimit != null) Modifier.heightIn(max = subtitleLimit).clipToBounds() else Modifier)
                        .graphicsLayer { alpha = subtitleAmount }) {
                        MixedMusicText(preview.subtitle, color = ink.copy(alpha = .58f),
                            fontSize = ((13f - info) * contentScale).sp, lineHeight = ((17f - info) * contentScale).sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!preview.detail.isNullOrBlank() && info > .18f)
                        Box(Modifier.graphicsLayer { alpha = ((info - .18f) / .72f).coerceIn(0f, 1f) }
                            .then(if (info < .999f) Modifier.heightIn(max = 42.dp * info * contentScale * density.fontScale) else Modifier)) {
                            MixedMusicText(preview.detail, color = ink.copy(alpha = .48f),
                                fontSize = (11f * contentScale).sp, maxLines = 3, lineHeight = (14f * contentScale).sp, overflow = TextOverflow.Ellipsis)
                        }
                }
                if (isMini && compactText > .06f) {
                    Row(Modifier.width((if (preview.miniHasNext) 80.dp else 40.dp) * compactText)
                        .graphicsLayer { alpha = compactText }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SfIcon(if (preview.miniPlaying) "pause.fill" else "play.fill", null, size = 18.dp,
                                tint = rowInk)
                        }
                        if (preview.miniHasNext) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SfIcon("forward.fill", null, size = 23.dp, tint = rowInk)
                        }
                    }
                } else if (sourceAccessory > .02f) {
                    Box(Modifier.width(40.dp * sourceAccessory).graphicsLayer { alpha = sourceAccessory }, contentAlignment = Alignment.Center) {
                        SfIcon("ellipsis", null, size = 18.dp, tint = rowInk)
                    }
                } else if (preview.open != null && info > .15f) {
                    SfIcon("chevron.right", null, size = 14.dp * info, tint = ink.copy(alpha = .45f * info))
                }
            }
        }
    }
}

internal data class AlbumContextSession(val preview: ContextMenuPreview, val actions: AlbumDetailActions,
    val backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop, val context: CompositionLocalContext)
internal class AlbumContextMenuState {
    var session by mutableStateOf<AlbumContextSession?>(null)
        private set
    var expanded by mutableStateOf(false)
        private set
    fun open(value: AlbumContextSession) { if (session == null) { session = value; expanded = true } }
    fun dismiss() { expanded = false }
    fun close() { expanded = false; session = null }
}
internal data class AlbumContextMenuHooks(
    val open: (HubGroup, ContextMenuPreview, CompositionLocalContext) -> Unit,
    val play: (HubGroup, Boolean) -> Unit,
)
internal val LocalAlbumContextMenu = compositionLocalOf<AlbumContextMenuHooks?> { null }

@Composable
internal fun Modifier.albumPreviewAction(group: HubGroup, enabled: Boolean = true, onClick: () -> Unit): Modifier =
    albumPreviewAction(group, enabled, pinnedAlbum = false, onClick = onClick)

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun Modifier.albumPreviewAction(group: HubGroup, enabled: Boolean = true, pinnedAlbum: Boolean, onClick: () -> Unit): Modifier {
    val hooks = LocalAlbumContextMenu.current
    if (hooks == null || !isAlbumRoute(group.route)) return clickable(enabled = enabled, onClick = onClick)
    val preferences = if (pinnedAlbum) androidx.compose.ui.platform.LocalContext.current.applicationContext
        .getSharedPreferences("stars_player_song_library", android.content.Context.MODE_PRIVATE) else null
    val onTileClick: () -> Unit = {
        when (pinnedAlbumTapAction(preferences?.getString(pinnedAlbumTapActionKey(group.route), null))) {
            PinnedAlbumTapAction.Go -> onClick()
            PinnedAlbumTapAction.Play -> hooks.play(group, false)
            PinnedAlbumTapAction.Shuffle -> hooks.play(group, true)
        }
    }
    val source = remember(group.route) { ContextPreviewSource() }
    val locals = currentCompositionLocalContext
    val openPreview: () -> Boolean = {
        val bounds = source.bounds()
        if (!enabled || bounds == null) false
        else {
            hooks.open(group, ContextMenuPreview(source, bounds, group.title, group.subtitle,
                cover = albumArtworkUri(group.cover.albumId), open = onClick, kind = ContextPreviewKind.Cover,
                pinnedAlbumRoute = group.route.takeIf { pinnedAlbum }), locals)
            true
        }
    }
    SideEffect { source.directOpener = openPreview }
    return contextPreviewSource(source).combinedClickable(enabled = enabled, onClick = if (pinnedAlbum) onTileClick else onClick, onLongClick = { openPreview() })
}

@Composable
internal fun AlbumContextMenuHost(state: AlbumContextMenuState) {
    val session = state.session ?: return
    key(session) {
        CompositionLocalProvider(session.context) {
            val anchor = io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState()
            if (session.preview.pinnedAlbumRoute != null) {
                PinnedAlbumContextMenu(session.actions, state.expanded, { if (!it) state.dismiss() },
                    session.backdrop, session.preview, onClosed = state::close)
            } else AlbumDetailMoreMenu(session.actions, state.expanded, { if (!it) state.dismiss() }, anchor,
                session.backdrop, session.preview, onClosed = state::close)
        }
    }
}