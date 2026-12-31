package mx.starsplayer.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion
import kotlinx.coroutines.flow.first

internal fun homePresentationMayPublish(
    visible: Boolean, pendingAlbum: Boolean, sourceRoute: String,
    targetRoute: Any?, phase: GlasmioNavigationPhase, absent: Boolean = false,
): Boolean = !pendingAlbum && phase == GlasmioNavigationPhase.Idle &&
    ((visible && targetRoute == sourceRoute) || (absent && targetRoute != sourceRoute))

/** Keep the actual source layout for a cover's entire round trip. Playback history
 * still records immediately; only the presented list waits for the nav handoff. */
@Composable
internal fun <T> rememberHomeListPresentation(
    latest: T, visible: Boolean, pendingAlbum: Boolean,
    sourceRoute: String, navigation: GlasmioNavHeaderMotion, absent: Boolean = false,
): State<T> {
    val presented = remember(sourceRoute, navigation) { mutableStateOf(latest) }
    LaunchedEffect(latest, visible, pendingAlbum, sourceRoute, navigation, absent) {
        if ((!visible && !absent) || pendingAlbum) return@LaunchedEffect
        fun canPublish(): Boolean {
            val frame = navigation.frame.value
            return homePresentationMayPublish(visible, pendingAlbum, sourceRoute, frame.toEntryKey, frame.phase, absent)
        }
        // The idle navigation frame first hands the flying artwork back to its
        // thumbnail; reordering on the same frame can move the receiver away.
        while (true) {
            snapshotFlow { canPublish() }.first { it }
            withFrameNanos { }
            if (canPublish()) {
                presented.value = latest
                break
            }
        }
    }
    return presented
}
