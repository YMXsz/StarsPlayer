package io.github.neoruaa.glasmio.scaffold.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import kotlin.math.roundToInt
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplayTransitionEffects
import androidx.navigationevent.NavigationEvent
import kotlin.math.PI
import kotlin.math.exp

/** UIKit's navigation parallax: the covered page travels thirty percent of its width. */
internal const val IosNavigationParallax = 0.3f
const val IosNavigationDurationMillis = 250
private val IosNavigationOmega = 2.0 * PI / 0.3
internal val IosNavigationStiffness = (IosNavigationOmega * IosNavigationOmega).toFloat()
internal val IosNavigationTrackingStiffness = (2.0 * PI / 0.08).let { (it * it).toFloat() }
internal val IosNavigationEasing = Easing { iosNavigationPosition(it, IosNavigationDurationMillis * 1_000_000L) }

/** Retimed critical spring: finite visual duration, same acceleration/deceleration
 * profile, with the barely visible tail normalized to land exactly at the end.
 * The separate interactive settle spring below retains its original response. */
private fun navigationSpringShape(t: Double): Double {
    val time = t * 0.35
    return 1.0 - (1.0 + IosNavigationOmega * time) * exp(-IosNavigationOmega * time)
}
internal fun iosNavigationPosition(fraction: Float, durationNanos: Long): Float {
    if (durationNanos <= 0L) return fraction.coerceIn(0f, 1f)
    val elapsed = fraction.coerceIn(0f, 1f) * durationNanos.toDouble()
    val t = (elapsed / (IosNavigationDurationMillis * 1_000_000.0)).coerceIn(0.0, 1.0)
    return (navigationSpringShape(t) / navigationSpringShape(1.0)).toFloat().coerceIn(0f, 1f)
}
internal fun iosNavigationFraction(position: Float, durationNanos: Long = IosNavigationDurationMillis * 1_000_000L): Float {
    val target = position.coerceIn(0f, 1f)
    if (durationNanos <= 0L) return target
    var low = 0f
    var high = 1f
    repeat(22) {
        val middle = (low + high) / 2f
        if (iosNavigationPosition(middle, durationNanos) < target) low = middle else high = middle
    }
    return ((low + high) / 2f).coerceIn(0f, 1f)
}

internal fun iosNavigationParallaxOffset(widthPixels: Int, density: Float): Int =
    (widthPixels - (widthPixels / density * 0.7f).roundToInt() * density).roundToInt()

/** Native slide navigation with the window corner mask and native ten-percent dimming. */
val IosNavigationTransitionEffects = NavDisplayTransitionEffects(
    enableCornerClip = true,
    dimAmount = 0.1f,
    blockInputDuringTransition = true,
)

fun <T : Any> iosTransitionSpec(layoutDirection: LayoutDirection = LayoutDirection.Ltr, density: Float = 1f):
    AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform = {
    val sign = if (layoutDirection == LayoutDirection.Ltr) 1 else -1
    ContentTransform(
        slideInHorizontally(tween(IosNavigationDurationMillis, easing = IosNavigationEasing)) { it * sign },
        slideOutHorizontally(tween(IosNavigationDurationMillis, easing = IosNavigationEasing)) {
            -iosNavigationParallaxOffset(it, density) * sign
        },
    )
}

fun <T : Any> iosPopTransitionSpec(layoutDirection: LayoutDirection = LayoutDirection.Ltr, density: Float = 1f):
    AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform = {
    val sign = if (layoutDirection == LayoutDirection.Ltr) 1 else -1
    ContentTransform(
        slideInHorizontally(tween(IosNavigationDurationMillis, easing = IosNavigationEasing)) {
            -iosNavigationParallaxOffset(it, density) * sign
        },
        slideOutHorizontally(tween(IosNavigationDurationMillis, easing = IosNavigationEasing)) { it * sign },
    )
}

fun <T : Any> iosPredictivePopTransitionSpec(layoutDirection: LayoutDirection = LayoutDirection.Ltr, density: Float = 1f):
    AnimatedContentTransitionScope<Scene<T>>.(@NavigationEvent.SwipeEdge Int) -> ContentTransform = {
    val sign = if (layoutDirection == LayoutDirection.Ltr) 1 else -1
    ContentTransform(
        slideInHorizontally(tween(IosNavigationDurationMillis, easing = LinearEasing)) {
            -iosNavigationParallaxOffset(it, density) * sign
        },
        slideOutHorizontally(tween(IosNavigationDurationMillis, easing = LinearEasing)) { it * sign },
    )
}
