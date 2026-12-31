package mx.starsplayer.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.zIndex

/** One resident chrome slot, outside the animated destination tree. */
@Composable
internal fun StarsAppBottomChrome(
    playerModal: Boolean,
    backdropProgress: BoxWithConstraintsScope.() -> Float = { 0f },
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Keep the actual Tab/player nodes composed. While the player morphs, the
        // transparent part of the modal must not send touches to tabs or the page.
        if (playerModal) Box(Modifier.fillMaxSize().zIndex(PlayerModalShieldLayer)
            .starsModalBackdrop { backdropProgress() }
            .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent().changes.forEach { it.consume() }
            }
        })
        content()
    }
}

// A fully opaque, stationary player can skip the covered navigation draw tree.
// Keep it composed and laid out so scroll position and all transition state survive.
internal fun playerFullyOccludesNavigation(
    expanded: Boolean, closing: Boolean, dragging: Boolean,
    expansion: Float, dragOffsetPx: Float, ready: Boolean,
): Boolean = expanded && ready && !closing && !dragging && expansion >= 1f && dragOffsetPx <= 0f

/** The player menu source isn't needed by the cover-only moving shell.
 * Queue/lyrics keep their live sampling; menus use the fully exposed player. */
internal fun playerBackdropCaptureNeeded(expanded: Boolean, closing: Boolean, controlsReady: Boolean,
    queue: Boolean, lyrics: Boolean, menu: Boolean): Boolean =
    expanded && !closing && (controlsReady || queue || lyrics || menu)

// A black overlay at 25% leaves 75% of the original background; it never paints over the sheet.
private const val ModalBackdropDimAmount = .25f

internal fun modalBackdropProgress(visibility: Float, pullFraction: Float): Float =
    visibility.coerceIn(0f, 1f) * (1f - pullFraction.coerceIn(0f, 1f))

internal fun modalBackdropDimAlpha(progress: Float): Float =
    ModalBackdropDimAmount * progress.coerceIn(0f, 1f)

internal fun Modifier.starsModalBackdrop(progress: () -> Float): Modifier = drawBehind {
    val dimAlpha = modalBackdropDimAlpha(progress())
    if (dimAlpha > 0f) drawRect(Color.Black, alpha = dimAlpha)
}

private const val PlayerModalShieldLayer = 1f
private const val PlayerSurfaceLayer = 2f
private const val ChromeTransientLayer = 40f

internal fun Modifier.starsAppTabLayer(blocked: Boolean): Modifier =
    if (blocked) clearAndSetSemantics { hideFromAccessibility() } else this

internal fun Modifier.starsAppPlayerLayer(): Modifier = zIndex(PlayerSurfaceLayer)

internal fun Modifier.starsAppTransientLayer(): Modifier = zIndex(ChromeTransientLayer)

/** The original grouped fade is required until the native frame is opaque and while a sampled fluid layer is needed. */
internal fun useFixedNativePlayerBackgroundAlpha(visible: Boolean, opaque: Boolean, queue: Boolean, annotationCapture: Boolean): Boolean =
    visible && opaque && !queue && !annotationCapture
