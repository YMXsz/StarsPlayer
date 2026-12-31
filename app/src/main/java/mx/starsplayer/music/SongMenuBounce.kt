package mx.starsplayer.music

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

internal fun firmMenuResistance(raw: Float, limit: Float, resistance: Float): Float =
    if (raw == 0f) 0f else sign(raw) * limit * abs(raw) / (resistance + abs(raw))

/** Shared menu-only edge spring; normal page scrolling does not inherit it. */
@Composable
internal fun FirmSongMenuBounce(
    enabled: Boolean, onPull: (Float) -> Unit,
    downwardOnly: Boolean = false, content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val enabledState = rememberUpdatedState(enabled)
    val report = rememberUpdatedState(onPull)
    val limit = with(density) { (if (downwardOnly) 184.dp else 232.dp).toPx() }
    val resistance = with(density) { (if (downwardOnly) 152.dp else 175.dp).toPx() }
    var offset by remember { mutableFloatStateOf(0f) }
    val stationary = rememberScrollableState { 0f }
    val connection = remember(scope, limit, resistance, downwardOnly) {
        object : NestedScrollConnection {
            private var raw = 0f
            private var rebound: Job? = null

            private fun pull(next: Float) {
                rebound?.cancel()
                raw = next
                offset = firmMenuResistance(raw, limit, resistance)
                report.value(offset)
            }

            private fun release() {
                if (raw == 0f) return
                raw = 0f
                val releaseSide = sign(offset)
                rebound?.cancel()
                rebound = scope.launch {
                    animate(offset, 0f, animationSpec = spring(dampingRatio = .86f, stiffness = if (downwardOnly) 390f else 540f)) { value, _ ->
                        offset = if (value * releaseSide > 0f) value else 0f
                        report.value(offset)
                    }
                    offset = 0f
                    report.value(0f)
                }
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!enabledState.value || source != NestedScrollSource.UserInput || raw * available.y >= 0f) {
                    return Offset.Zero
                }
                val consumed = available.y.coerceIn(-abs(raw), abs(raw))
                pull(raw + consumed)
                return Offset(0f, consumed)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!enabledState.value || source != NestedScrollSource.UserInput || available.y == 0f) {
                    return Offset.Zero
                }
                if (downwardOnly && available.y <= 0f) return Offset.Zero
                pull(raw + available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                release()
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                release()
                return Velocity.Zero
            }
        }
    }
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        Box(Modifier.fillMaxSize().nestedScroll(connection).scrollable(stationary, Orientation.Vertical, enabled = enabled).graphicsLayer {
            translationY = if (enabledState.value) offset else 0f
        }) { content() }
    }
}