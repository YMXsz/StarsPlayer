package mx.starsplayer.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.CircleShape
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme

internal data class LibraryNotice(val label: Int, val sequence: Int)

@Composable
internal fun LibraryActionNotice(notice: LibraryNotice?, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = notice?.label,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(tween(170)) + slideInVertically(tween(170)) { it / 3 } togetherWith
                (fadeOut(tween(135)) + slideOutVertically(tween(135)) { it / 4 })).using(null)
        },
        label = "library notice",
    ) { label ->
        if (label == R.string.queue_notice_next || label == R.string.queue_notice_later || label == R.string.queue_notice_added) {
            Row(Modifier.shadow(7.dp, RoundedCornerShape(12.dp))
                .background(GlasmioTheme.colors.elevatedBackground, RoundedCornerShape(12.dp))
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(if (label == R.string.queue_notice_next) R.drawable.icon_menu_album_play_next else R.drawable.icon_menu_album_play_later), null, Modifier.size(17.dp), tint = GlasmioTheme.colors.content)
                Text(stringResource(label), color = GlasmioTheme.colors.content, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        } else if (label != null) Text(
            stringResource(label),
            Modifier.shadow(7.dp, CircleShape)
                .background(GlasmioTheme.colors.elevatedBackground, CircleShape)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 19.dp, vertical = 10.dp),
            color = GlasmioTheme.colors.content, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        )
    }
}