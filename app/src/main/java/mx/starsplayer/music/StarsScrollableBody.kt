package mx.starsplayer.music

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import io.github.neoruaa.glasmio.scaffold.GlasmioOverscrollHost

/**
 * Default for every scrollable page/sheet body. Its fallback takes boundary drags even
 * when Compose has no scroll range (short or empty data). Keep fixed controls as siblings.
 */
@Composable
internal fun StarsScrollableBody(
    modifier: Modifier = Modifier,
    fadeBottomInWindow: (() -> Float)? = null,
    singlePassStatusFade: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) = GlasmioOverscrollHost(modifier.statusBarContentFade(fadeBottomInWindow, singlePassStatusFade)) {
    CompositionLocalProvider(LocalStatusBarContentFadeApplied provides true, content = { content() })
}