package mx.starsplayer.music

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

internal fun resolveTabletBottomNavigationInset(
    reported: Dp, platformBottom: Dp, lastValid: Dp?, gestural: Boolean,
): Dp {
    val measured = maxOf(reported, platformBottom, 0.dp)
    if (measured > 0.dp || !gestural) return measured
    return lastValid?.takeIf { it > 0.dp } ?: 32.dp
}

/**
 * On OEM tablets Recents can submit zero for all three inset sources for a few
 * frames, despite the navigation bar still occupying the same physical space.
 * Reusing the previous measured inset for that one missing sample avoids a
 * 32dp fallback jump. New non-zero values stay immediate; the cache is scoped
 * to the actual window bounds, orientation, density, display and nav mode.
 */
@Composable
internal fun rememberTabletBottomNavigationInset(reported: Dp, platformBottom: Dp): Dp {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resolver = context.contentResolver
    fun readMode(): Int = runCatching {
        Settings.Secure.getInt(resolver, "navigation_mode", -1)
    }.getOrDefault(-1)
    var mode by remember(resolver) { mutableIntStateOf(readMode()) }
    DisposableEffect(resolver, lifecycle) {
        val modeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                mode = readMode()
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(Settings.Secure.getUriFor("navigation_mode"), false, modeObserver)
        }.isSuccess
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) mode = readMode()
        }
        lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycle.removeObserver(lifecycleObserver)
            if (registered) resolver.unregisterContentObserver(modeObserver)
        }
    }
    val displayId = view.display?.displayId
    // Container size invalidates the query on a genuine multi-window resize;
    // it is not itself the cache key because Recents may transiently report
    // an intermediate Compose layout while the real task bounds are unchanged.
    val containerSize = LocalWindowInfo.current.containerSize
    val bounds = remember(context, displayId, containerSize, config.screenWidthDp,
        config.screenHeightDp, config.orientation, config.densityDpi) {
        runCatching {
            context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds
                ?.let { it.width() to it.height() }
        }.getOrNull() ?: (config.screenWidthDp to config.screenHeightDp)
    }
    var lastValid by remember(bounds, displayId, config.orientation, config.densityDpi, mode) {
        mutableStateOf<Dp?>(null)
    }
    val measured = maxOf(reported, platformBottom, 0.dp)
    SideEffect {
        // Never publish an abandoned composition as the last visible inset.
        if (measured > 0.dp && measured != lastValid) lastValid = measured
    }
    return resolveTabletBottomNavigationInset(reported, platformBottom, lastValid, mode == 2)
}