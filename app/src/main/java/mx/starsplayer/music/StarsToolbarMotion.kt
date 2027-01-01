package mx.starsplayer.music

import mx.starsplayer.music.ui.theme.StarsGlass
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationFrame
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase
import kotlin.math.PI
import kotlin.math.sin

/** The identity of an action, independent of the page or its button's current label. */
internal enum class StarsToolbarAction { Profile, AddPlaylist, CreatePlaylist, EntrySettings, Done, Filter, Share, More }

internal data class StarsToolbarActions(
    val leading: StarsToolbarAction? = null,
    val trailing: StarsToolbarAction? = null,
    val separated: Boolean = false,
) {
    val count: Int get() = (if (leading == null) 0 else 1) + (if (trailing == null) 0 else 1)
}

internal data class StarsToolbarScene(
    val tab: String,
    val actions: StarsToolbarActions,
    val followsTitle: Boolean = false,
)

/** Last visible title geometry belongs only to the tab that rendered it. */
internal data class RootActionPresentation(val y:Float=0f,val alpha:Float=1f,val blur:Float=0f)

internal object StarsToolbarMotion {
    fun rootActionVisible(alpha:Float):Boolean=alpha>.02f

    fun visibleScene(scene:StarsToolbarScene,rootActionAlpha:Float):StarsToolbarScene =
        if(scene.followsTitle && !rootActionVisible(rootActionAlpha))
            scene.copy(actions=StarsToolbarActions(),followsTitle=false)
        else scene

    fun titlePresentation(from:StarsToolbarScene,to:StarsToolbarScene,source:RootActionPresentation,
        destination:RootActionPresentation,progress:Float):RootActionPresentation {
        val a=if(from.followsTitle) source else RootActionPresentation()
        val b=if(to.followsTitle) destination else RootActionPresentation()
        val t=move(progress)
        return RootActionPresentation(mix(a.y,b.y,t),mix(a.alpha,b.alpha,t),mix(a.blur,b.blur,t))
    }
    fun useDirectSwitch(from: StarsToolbarScene, to: StarsToolbarScene): Boolean =
        from.tab != to.tab && from.actions.count == 0 && to.actions.count == 0

    /** A scrolled-off root action has no on-screen geometry to hand to its child. */
    fun visibleSource(from: StarsToolbarScene, to: StarsToolbarScene, rootActionAlpha: Float): StarsToolbarScene =
        if(from != to) visibleScene(from,rootActionAlpha) else from

    fun routeProgress(frame: GlasmioNavigationFrame, source: String, target: String): Float = when {
        source == target -> 1f
        frame.toEntryKey == target && frame.phase == GlasmioNavigationPhase.Idle -> 1f
        frame.fromEntryKey != source || frame.toEntryKey != target -> 0f
        frame.phase == GlasmioNavigationPhase.Tracking -> frame.gestureProgress.coerceIn(0f, 1f)
        else -> (frame.playTimeNanos / (StarsGlass.actionMorphMillis * 1_000_000f)).coerceIn(0f, 1f)
    }

    fun width(from: StarsToolbarActions, to: StarsToolbarActions, progress: Float): Float {
        val start = from.count.coerceAtLeast(1).toFloat()
        val end = to.count.coerceAtLeast(1).toFloat()
        return mix(start, end, ease(.16f, .79f, progress))
    }

    fun swell(from: StarsToolbarActions, to: StarsToolbarActions, progress: Float): Float =
        if (from.count == 0 || to.count == 0 || from == to || progress <= 0f || progress >= 1f) 1f
        else {
            // Zero velocity at both endpoints; no sudden change when a route starts or settles.
            val pulse = sin(PI * progress).toFloat()
            1f + StarsGlass.actionSwell * pulse * pulse
        }

    fun separation(from: StarsToolbarActions, to: StarsToolbarActions, progress: Float): Float =
        mix(bit(from.separated), bit(to.separated), ease(.16f, .79f, progress))

    fun blue(from: StarsToolbarActions, to: StarsToolbarActions, progress: Float): Float {
        val oldBlue = from.trailing == StarsToolbarAction.Done
        val newBlue = to.trailing == StarsToolbarAction.Done
        return if (oldBlue == newBlue) bit(newBlue)
        else mix(bit(oldBlue), bit(newBlue), ease(.24f, .77f, progress))
    }

    fun leaving(progress: Float) = 1f - move(progress)
    fun entering(progress: Float) = move(progress)
    fun blur(progress: Float) = ease(0f, .25f, progress) * (1f - ease(.62f, .98f, progress))
    fun present(from: StarsToolbarActions, to: StarsToolbarActions, progress: Float) =
        presence(from.count != 0, to.count != 0, progress)

    fun presence(from: Boolean, to: Boolean, progress: Float) = mix(bit(from), bit(to), move(progress))
    // Reference: the entering face shrinks from about 58px to 52px.
    // Exit has no independent lift: the retained press spring owns any enlargement.
    const val EnterButtonScale = 1.12f
    fun buttonScale(entering: Boolean, presence: Float): Float =
        if (entering) mix(EnterButtonScale, 1f, presence.coerceIn(0f, 1f)) else 1f
    fun visibilityBlur(presence: Float): Float = 1f - presence.coerceIn(0f, 1f)
    fun glyphBlur(from: StarsToolbarActions, to: StarsToolbarActions, progress: Float): Float =
        when {
            from == to -> 0f
            from.count == 0 || to.count == 0 -> visibilityBlur(present(from, to, progress))
            else -> blur(progress)
        }
    fun move(progress: Float) = ease(.0f, 1f, progress)

    private fun bit(value: Boolean) = if (value) 1f else 0f
    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun ease(start: Float, end: Float, value: Float): Float {
        val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
