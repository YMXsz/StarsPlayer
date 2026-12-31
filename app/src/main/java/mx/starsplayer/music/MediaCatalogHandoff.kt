package mx.starsplayer.music

import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal class MediaCatalogFirstPaint {
    val pendingArtwork = mutableIntStateOf(0)
    var requestedDraw by mutableIntStateOf(1)
    var recordedDraw by mutableIntStateOf(0)
        private set
    var committedDraw by mutableIntStateOf(0)
        private set
    // These fields are UI-thread bookkeeping, never snapshot writes in draw.
    private var postedDraw = 0
    private var disposed = false
    private var commitObserver: ViewTreeObserver? = null
    private var commitCallback: Runnable? = null

    fun recordDraw(view: View, generation: Int) {
        if (disposed || generation <= postedDraw) return
        postedDraw = generation
        view.post {
            if (disposed) return@post
            recordedDraw = maxOf(recordedDraw, generation)
            // Generation one establishes which artwork is actually mounted.
            // The subsequent generation is the fully prepared content to reveal.
            if (generation <= 1) return@post
            cancelCommitCallback()
            val observer = view.viewTreeObserver
            if (view.isHardwareAccelerated && view.isAttachedToWindow && observer.isAlive) {
                val callback = Runnable {
                    view.post {
                        if (!disposed) committedDraw = maxOf(committedDraw, generation)
                    }
                }
                commitObserver = observer
                commitCallback = callback
                // Register after recording has completed, then request another frame.
                // This avoids attaching a callback to a potentially earlier draw.
                observer.registerFrameCommitCallback(callback)
                view.postInvalidateOnAnimation()
            } else {
                // Software rendering has no hardware commit callback.
                view.postOnAnimation {
                    if (!disposed) committedDraw = maxOf(committedDraw, generation)
                }
            }
        }
    }

    fun cancelCommitCallback() {
        val observer = commitObserver
        val callback = commitCallback
        if (observer != null && observer.isAlive && callback != null) {
            observer.unregisterFrameCommitCallback(callback)
        }
        commitObserver = null
        commitCallback = null
    }

    fun dispose() {
        disposed = true
        cancelCommitCallback()
    }
}
internal val LocalMediaCatalogFirstPaint = staticCompositionLocalOf<MediaCatalogFirstPaint?> { null }

@Composable
internal fun MediaCatalogHandoff(
    loading: Boolean,
    ground: Color,
    loader: @Composable () -> Unit,
    watchInitialArtwork: Boolean = true,
    onFirstContentReady: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var keepLoader by remember { mutableStateOf(loading) }
    var initialSettled by remember { mutableStateOf(false) }
    val cover = remember { Animatable(if (loading) 1f else 0f) }
    val contentReady by rememberUpdatedState(onFirstContentReady)
    val view = LocalView.current
    val firstPaint = remember(loading, view) { MediaCatalogFirstPaint() }
    val trackInitial = watchInitialArtwork && !initialSettled && !loading
    val automaticCover = trackInitial && firstPaint.pendingArtwork.intValue > 0
    val showCover = loading || keepLoader || automaticCover
    DisposableEffect(firstPaint, view) {
        onDispose { firstPaint.dispose() }
    }
    LaunchedEffect(automaticCover) {
        if (automaticCover && !keepLoader) keepLoader = true
    }
    LaunchedEffect(loading, firstPaint, keepLoader) {
        if (loading) {
            keepLoader = true
            cover.snapTo(1f)
        } else if (keepLoader) {
            cover.snapTo(1f)
            snapshotFlow { firstPaint.recordedDraw }.first { it >= 1 }
            // Only artwork mounted on this page participates; missing or slow art
            // may keep its normal placeholder without blocking the app indefinitely.
            withTimeoutOrNull(800) {
                snapshotFlow { firstPaint.pendingArtwork.intValue }.first { it == 0 }
            }
            val generation = firstPaint.requestedDraw + 1
            firstPaint.requestedDraw = generation
            snapshotFlow { firstPaint.recordedDraw }.first { it >= generation }
            // Wait for the actual frame submission, not just a Compose draw
            // recording. A missing vendor callback must never strand the page.
            withTimeoutOrNull(750) {
                snapshotFlow { firstPaint.committedDraw }.first { it >= generation }
            }
            firstPaint.cancelCommitCallback()
            initialSettled = true
            withFrameNanos { }
            cover.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
            keepLoader = false
        }
    }
    LaunchedEffect(trackInitial, firstPaint, keepLoader) {
        if (trackInitial && !keepLoader) {
            // A new page whose already prepared content has no pending artwork
            // never shows a spinner. Only its initial visible assets qualify;
            // scrolling later does not replay this handoff.
            snapshotFlow { firstPaint.recordedDraw }.first { it >= 1 }
            if (firstPaint.pendingArtwork.intValue > 0) keepLoader = true
            else {
                initialSettled = true
            }
        }
    }
    // The first frame underneath the loader has committed, but the page does
    // not accept touches until its reveal finishes. Only report actual usable
    // content then; revisit the idempotent callback when a retained tab regains
    // foreground, since the caller accepts notifications from the active tab.
    LaunchedEffect(initialSettled, showCover, watchInitialArtwork) {
        if (initialSettled && !showCover) contentReady?.invoke()
    }

    Box(Modifier.fillMaxSize()) {
        if (!loading) {
            val layer = (if (showCover) Modifier.semantics { hideFromAccessibility() } else Modifier)
                .then(if (keepLoader || trackInitial) Modifier.drawWithContent {
                    val generation = firstPaint.requestedDraw
                    drawContent()
                    if (trackInitial && !keepLoader && firstPaint.pendingArtwork.intValue > 0) {
                        // A first-mount DisposableEffect can discover artwork after
                        // composition and before draw. Mask that incomplete frame
                        // immediately, even before the loader is recomposed.
                        drawRect(ground)
                    }
                    if (size.width > 0f && size.height > 0f) {
                        firstPaint.recordDraw(view, generation)
                    }
                } else Modifier)
            Box(Modifier.matchParentSize().then(layer)) {
                CompositionLocalProvider(
                    LocalMediaCatalogFirstPaint provides firstPaint.takeIf { keepLoader || trackInitial },
                    content = content,
                )
            }
        }
        if (showCover) {
            // Composite the opaque loading page above the already rendered content.
            // Fading this one layer creates the complementary incoming opacity, with
            // no moment where an empty window can show through both pages.
            Box(Modifier.matchParentSize()
                .graphicsLayer { alpha = if (loading || automaticCover) 1f else cover.value }
                .background(ground)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                },
            ) {
                loader()
            }
        }
    }
}
