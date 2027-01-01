package mx.starsplayer.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionHost
import io.github.neoruaa.glasmio.glass.ToolbarActionTransform
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import mx.starsplayer.music.ui.theme.StarsGlass
import kotlin.math.roundToInt

internal fun toolbarGlassWidth(face: Float, units: Float, joinedGap: Float, splitGap: Float, split: Float): Float =
    face * units + joinedGap * (units - 1f).coerceAtLeast(0f) + (splitGap - joinedGap) * split

@Composable
internal fun rememberToolbarGlyphBlurEffects(): List<BlurEffect> {
    val density = LocalDensity.current
    return remember(density) {
        if (android.os.Build.VERSION.SDK_INT < 31) emptyList()
        else with(density) {
            List(16) { i ->
                val radius = StarsGlass.actionTransitionBlur.toPx() * (i + 1) / 16f
                BlurEffect(radius, radius, TileMode.Decal)
            }
        }
    }
}

internal fun Modifier.toolbarGlyphBlur(effects: List<BlurEffect>, fraction: () -> Float): Modifier =
    graphicsLayer {
        val index = (effects.size * fraction().coerceIn(0f, 1f)).roundToInt()
        renderEffect = effects.getOrNull(index - 1)
        outsets = if (renderEffect != null) LayerOutsets(12.dp, 12.dp, 12.dp, 12.dp)
            else LayerOutsets(0.dp, 0.dp, 0.dp, 0.dp)
    }

private class ToolbarLeg(
    val from: StarsToolbarScene, val to: StarsToolbarScene, val requested: StarsToolbarScene,
    val route: String, val progress: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    val sourceTitle:RootActionPresentation=RootActionPresentation(),
    val linked: Boolean = false,
) {
    // Linked legs render straight from the route clock. Retain a plain sample
    // only for interruption/reversal; do not run a second Animatable per frame.
    var lastLinkedProgress = progress.value
    fun currentProgress(): Float = if (linked) lastLinkedProgress else progress.value
}

/** One Glasmio outline and one animation clock for every right-hand toolbar action set. */
@Composable
internal fun StarsGlassToolbar(
    target: StarsToolbarScene,
    route: String,
    actionsEnabled: Boolean,
    modifier: Modifier = Modifier,
    buttonSize: androidx.compose.ui.unit.Dp = TopChromeControlHeight,
    joinedGap: androidx.compose.ui.unit.Dp = 0.dp,
    titleTranslation: () -> Int,
    titleAlpha: () -> Float,
    titleBlur: () -> Float,
    onAction: (StarsToolbarAction) -> Unit,
    anchorFor: (StarsToolbarAction) -> GlasmioMenuAnchorState?,
    secondaryAnchorFor: (StarsToolbarAction) -> GlasmioMenuAnchorState? = { null },
    routeProgress: (() -> Float)? = null,
    glyph: @Composable (StarsToolbarAction, Boolean) -> Unit,
) {
    // Keep each tab's title geometry on that tab. A root button that scrolled
    // away must not morph into another action or drag one toward its old spot.
    val rootSnapshots=remember { mutableMapOf<String,RootActionPresentation>() }
    val latestRouteProgress by rememberUpdatedState(routeProgress)
    val currentTitleAlpha by rememberUpdatedState(titleAlpha)
    val currentTitleTranslation by rememberUpdatedState(titleTranslation)
    val currentTitleBlur by rememberUpdatedState(titleBlur)
    fun sampleTitle()=RootActionPresentation(currentTitleTranslation().toFloat(),currentTitleAlpha(),currentTitleBlur())
    val titleOnscreen by remember { derivedStateOf { StarsToolbarMotion.rootActionVisible(currentTitleAlpha()) } }
    val rootUsable = !target.followsTitle || titleOnscreen
    SideEffect { if(target.followsTitle) rootSnapshots[target.tab]=sampleTitle() }

    var leg by remember { mutableStateOf(ToolbarLeg(target,target,target,route,Animatable(1f))) }
    var opticalHostKey by remember { mutableStateOf(Any()) }
    val pending = leg.requested != target || leg.route != route
    val snapshotsAtDeparture=remember(target,route) { rootSnapshots.toMap() }
    val effectiveDestination=remember(target,route) {
        StarsToolbarMotion.visibleScene(target,if(target.followsTitle) currentTitleAlpha() else 1f)
    }
    fun priorTitle(scene:StarsToolbarScene):RootActionPresentation =
        if(scene.followsTitle) snapshotsAtDeparture[scene.tab] ?: RootActionPresentation()
        else RootActionPresentation()
    fun candidateStart(old:ToolbarLeg):StarsToolbarScene =
        if(old.currentProgress() >= .5f) old.to else old.from
    fun effectiveStart(scene:StarsToolbarScene):StarsToolbarScene =
        StarsToolbarMotion.visibleSource(scene,effectiveDestination,priorTitle(scene).alpha)

    // Only empty-to-empty tab switches need no toolbar animation.
    val direct = pending && StarsToolbarMotion.useDirectSwitch(leg.requested,target)
    LaunchedEffect(target,route) {
        val old=leg
        if(old.requested==target && old.route==route) return@LaunchedEffect
        val previous=old.currentProgress()
        val reverse=old.from==effectiveDestination && old.from!=old.to && previous<1f &&
            old.from.actions.count>0
        val candidate=if(reverse) old.to else candidateStart(old)
        val start=effectiveStart(candidate)
        if(candidate.followsTitle && start.actions.count==0 || target.followsTitle && effectiveDestination.actions.count==0) {
            opticalHostKey=Any()
        }
        if(direct || (start.actions.count==0 && effectiveDestination.actions.count==0)) {
            leg=ToolbarLeg(target,target,target,route,Animatable(1f))
        } else {
            val run=Animatable(if(reverse) 1f-previous else 0f)
            val linked = old.route != route && old.requested.tab == target.tab && latestRouteProgress != null
            val running=ToolbarLeg(start,effectiveDestination,target,route,run,priorTitle(start),linked)
            leg=running
            if (linked) {
                // Use the exact same route progress as the back button and detached More.
                snapshotFlow { latestRouteProgress?.invoke()?.coerceIn(0f, 1f) ?: 1f }.first {
                    running.lastLinkedProgress = it
                    it >= .9995f
                }
            } else {
                run.animateTo(1f,tween(
                    durationMillis=(StarsGlass.actionMorphMillis*(1f-run.value)).toInt().coerceAtLeast(1),
                    easing=LinearEasing,
                ))
            }
            if(leg===running) leg=ToolbarLeg(target,target,target,route,run)
        }
    }
    val pendingCandidate=if(pending) effectiveStart(candidateStart(leg)) else leg.from
    val from=when {
        direct -> target
        pending -> pendingCandidate
        else -> leg.from
    }
    val to=when {
        direct -> target
        pending -> effectiveDestination
        else -> leg.to
    }
    val progress:()->Float=when {
        direct -> ({1f})
        pending -> ({0f})
        leg.linked -> ({ latestRouteProgress?.invoke() ?: leg.currentProgress() })
        else -> leg.progress::value
    }
    val frozenTitle=if(pending) priorTitle(pendingCandidate) else leg.sourceTitle
    // Normal title-scroll animation has completed. Remove the hit surface
    // and optical group entirely until these buttons scroll back into view.
    if (from==to && to==target && target.followsTitle && !rootUsable) return
    val fromActions = from.actions
    val toActions = to.actions
    if (fromActions.count == 0 && toActions.count == 0) return

    val one = with(LocalDensity.current) { buttonSize.roundToPx() }
    val accent = GlasmioTheme.colors.accent
    val gap = with(LocalDensity.current) { StarsGlass.toolbarActionGap.toPx() }
    val joined = with(LocalDensity.current) { joinedGap.toPx() }
    val entranceUnits = fromActions.count.coerceAtLeast(1)
    val destinationUnits = toActions.count.coerceAtLeast(1)
    val separation = {
        if (fromActions.separated == toActions.separated) {
            if (toActions.separated) 1f else 0f
        } else StarsToolbarMotion.separation(fromActions, toActions, progress())
    }
    // The equal-width capsule does not need to be measured on every animation
    // frame. Observe the route clock only if its actual layout size is changing.
    val width = {
        val units = if (entranceUnits == destinationUnits) destinationUnits.toFloat()
            else StarsToolbarMotion.width(fromActions, toActions, progress())
        toolbarGlassWidth(one.toFloat(), units, joined, gap, separation())
    }
    val split by remember(from, to, progress) {
        derivedStateOf { separation() }
    }
    val swell = { StarsToolbarMotion.swell(fromActions, toActions, progress()) }
    val visible = { if (fromActions.count > 0 && toActions.count > 0) 1f else StarsToolbarMotion.present(fromActions, toActions, progress()) }

    val atDestination by remember(from, to, target, progress) {
        derivedStateOf { to == target && (from == to || progress() >= .92f) }
    }
    val blurEffects = rememberToolbarGlyphBlurEffects()
    val glyphBlur = { StarsToolbarMotion.glyphBlur(fromActions, toActions, progress()) }
    // Done's separate accent fill is also recorded in the foreground, so in that
    // exceptional morph blur just the glyphs; ordinary toolbar swaps share one blur.
    val sharedInkBlur = fromActions.trailing != StarsToolbarAction.Done && toActions.trailing != StarsToolbarAction.Done
    val inkEffect = {
        blurEffects.getOrNull((blurEffects.size * glyphBlur()).roundToInt() - 1)
    }
    val content: @Composable (Boolean) -> Unit = { leading ->
        val source = if (leading) fromActions.leading else fromActions.trailing
        val dest = if (leading) toActions.leading else toActions.trailing
        val live = if (leading) target.actions.leading else target.actions.trailing
        Box {
            if (source != null || dest != null) {
                val interactive = live != null && dest == live && rootUsable && actionsEnabled && (atDestination || source == dest)
                val menuAnchor = if (interactive && live != null) anchorFor(live) else null
                val secondaryAnchor = if (interactive && live != null) secondaryAnchorFor(live) else null
                val activate = { if (interactive && live != null && (!target.followsTitle || StarsToolbarMotion.rootActionVisible(currentTitleAlpha()))) onAction(live) }
                StarsGlassIconButton(
                    onClick = activate, size = buttonSize, grouped = true,
                    modifier = (if (menuAnchor != null) Modifier.glasmioMenuAnchor(menuAnchor, activate.takeIf {
                            interactive && live != StarsToolbarAction.AddPlaylist
                        })
                        else Modifier)
                        .then(if (secondaryAnchor != null) Modifier.glasmioMenuAnchor(secondaryAnchor) else Modifier)
                        .then(if (interactive) Modifier else Modifier.clearAndSetSemantics {}),
                ) {
                    // The glass edge stays in focus. Only its ink swaps through blur.
                    Box(if (sharedInkBlur) Modifier else Modifier.toolbarGlyphBlur(blurEffects, glyphBlur), contentAlignment = Alignment.Center) {
                        if (source == dest) {
                            if (dest != null) glyph(dest, interactive)
                        } else {
                            if (source != null) Box(Modifier.graphicsLayer {
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                alpha = if (toActions.count == 0) 1f else StarsToolbarMotion.leaving(progress())
                            }, contentAlignment = Alignment.Center) { glyph(source, false) }
                            if (dest != null) Box(Modifier.graphicsLayer {
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                alpha = if (fromActions.count == 0) 1f else StarsToolbarMotion.entering(progress())
                            }, contentAlignment = Alignment.Center) { glyph(dest, interactive) }
                        }
                    }
                }
            }
        }
    }
    androidx.compose.runtime.key(opticalHostKey) { GlasmioToolbarActionHost(
        modifier = modifier.graphicsLayer {
            val liveTitle=if(target.followsTitle) sampleTitle() else RootActionPresentation()
            val stableRoot=from==to && to==target && target.followsTitle
            if(stableRoot) rootSnapshots[target.tab]=liveTitle
            val presentation=StarsToolbarMotion.titlePresentation(from,to,
                if(stableRoot) liveTitle else frozenTitle,liveTitle,progress())
            translationY=presentation.y
            alpha=visible()*presentation.alpha
            val titleRadius = presentation.blur
            // Title scrolling still blurs the whole presentation; route morph blurs ink only.
            renderEffect = if (titleRadius > .5f && alpha > 0f) BlurEffect(titleRadius, titleRadius, TileMode.Decal) else null
            // Reserve overflow for blur or an expanding/fading button; the resting lens must sample
            // from its actual layout bounds, not an expanded render layer.
            outsets = if (renderEffect != null || (visible() > 0f && visible() < 1f)) LayerOutsets(24.dp, 24.dp, 24.dp, 24.dp)
                else LayerOutsets(0.dp, 0.dp, 0.dp, 0.dp)
        },
        foregroundRenderEffect = if (sharedInkBlur) inkEffect else null,
        separationProgress = split,
        presentationBounds = { Rect(0f, 0f, width(), one.toFloat()) },
        presentationTransform = {
            val scale = swell() * StarsToolbarMotion.buttonScale(fromActions.count == 0 && toActions.count > 0, visible())
            ToolbarActionTransform(scale, scale, width() * (1f - scale) / 2f, one * (1f - scale) / 2f)
        },
    ) {
        Layout(
            content = { content(true); content(false) },
            modifier = Modifier.drawBehind {
                val blue = StarsToolbarMotion.blue(fromActions, toActions, progress())
                if (blue > .001f) {
                    // Tint the same outline; changing member material would split the Glasmio run.
                    val scale = swell() * StarsToolbarMotion.buttonScale(fromActions.count == 0 && toActions.count > 0, visible())
                    val w = width()
                    val h = one.toFloat()
                    val rim = .65.dp.toPx()
                    val fill = Size(w * scale - 2f * rim, h * scale - 2f * rim)
                    drawRoundRect(accent, topLeft = Offset(w * (1f - scale) / 2f + rim, h * (1f - scale) / 2f + rim),
                        size = fill, cornerRadius = CornerRadius(fill.height / 2f), alpha = blue * StarsGlass.actionAccentFill)
                }
            },
        ) { children, constraints ->
            val measured = children.map { it.measure(Constraints.fixed(one, one)) }
            val span = width().roundToInt().coerceIn(one, constraints.maxWidth.coerceAtLeast(one))
            layout(span, one) {
                measured[0].placeRelative(0, 0)
                measured[1].placeRelative(span - one, 0)
            }
        }
    }
}
}

