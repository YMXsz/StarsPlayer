package io.github.neoruaa.glasmio.glass.render

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.neoruaa.glasmio.glass.LocalGlassLightingFraction
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.platform.LocalView
import java.util.function.Consumer

// One observer per owning window; a snapshot lookup also accommodates Dialog
// composition before its Window is registered. Only optical hosts read epochs.
private val glassDisplayObservers = mutableStateMapOf<View, GlassDynamicRangeObservation>()

/**
 * Tracks negotiated HDR headroom and invalidates the actual material surface after
 * a fresh HDR frame, not merely when the application regains foreground focus.
 * No system brightness or display policy is changed.
 */
class GlassDynamicRangeObservation internal constructor(
    private val window: Window,
    private val onChanged: (GlassDynamicRangeState) -> Unit,
) : AutoCloseable, View.OnAttachStateChangeListener {
    private val decor = window.decorView
    private var registeredDisplay: Display? = null
    private var focusObserver: ViewTreeObserver? = null
    private var closed = false
    private var hostActive = true
    private var wasForeground = false
    private val wakeContext = window.context.applicationContext
    private var screenReceiverRegistered = false
    private var lastForegroundExit = -10_000L
    private var wakeCandidate = false
    private var wakeUntil = 0L
    private var screenWakeDiagnosticUntil = 0L
    private val wakeExpiry = Runnable {
        wakeUntil = 0L
        refresh()
    }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    // Pause/focus-loss may precede SCREEN_OFF by a few hundred ms.
                    // Never prewarm an unrelated app window on a later launch.
                    wakeCandidate = wasForeground ||
                        SystemClock.uptimeMillis() - lastForegroundExit in 0L..700L
                    wakeUntil = 0L
                    screenWakeDiagnosticUntil = 0L
                    decor.removeCallbacks(wakeExpiry)
                }
                Intent.ACTION_SCREEN_ON -> {
                    if (!wakeCandidate) return
                    wakeCandidate = false
                    wakeUntil = SystemClock.uptimeMillis() + 3500L
                    screenWakeDiagnosticUntil = wakeUntil
                    decor.removeCallbacks(wakeExpiry)
                    decor.postDelayed(wakeExpiry, 3500L)
                    refresh()
                }
            }
        }
    }
    private var previousState: GlassDynamicRangeState? = null
    private val refreshBudget = HdrSurfaceRefreshBudget()
    private var headroomWaitFallback: Runnable? = null
    private var commitFallback: Runnable? = null
    private var surfaceGeneration = 0L
    private var commitPending = false

    internal val headroom = mutableFloatStateOf(1f)
    internal val outputRevision = mutableIntStateOf(0)
    internal val surfaceEpoch = mutableIntStateOf(0)

    private val ratioListener = Consumer<Display> { refresh() }
    private val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { refresh() }
    private val outputListeners = LinkedHashSet<(Boolean) -> Unit>()
    val activeRendererCount: Int get() = outputListeners.size

    internal fun observeOutput(listener: (Boolean) -> Unit): () -> Unit {
        outputListeners.add(listener)
        return { outputListeners.remove(listener) }
    }

    init {
        glassDisplayObservers[decor] = this
        decor.addOnAttachStateChangeListener(this)
        if (Build.VERSION.SDK_INT >= 33) {
            wakeContext.registerReceiver(screenReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            }, Context.RECEIVER_NOT_EXPORTED)
            screenReceiverRegistered = true
        }
        if (decor.isAttachedToWindow) registerFocusListener()
        refresh()
    }

    /** A one-shot diagnostic hint, not a separate HDR policy. */
    fun consumeScreenWakeResume(): Boolean {
        val waking = screenWakeDiagnosticUntil > SystemClock.uptimeMillis()
        screenWakeDiagnosticUntil = 0L
        return waking
    }

    /** Activities suspend their observer onPause; a Dialog follows its own focus. */
    fun setHostActive(active: Boolean) {
        if (closed || hostActive == active) return
        hostActive = active
        refresh()
    }

    private fun wakePrewarm(): Boolean = wakeUntil > SystemClock.uptimeMillis() &&
        wakeContext.getSystemService(PowerManager::class.java)?.isInteractive == true &&
        wakeContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false

    private fun foreground(): Boolean = !closed && hostActive &&
        decor.isAttachedToWindow && decor.isShown && (decor.hasWindowFocus() || wakePrewarm())

    /**
     * Rebind requests now wait for a valid HDR ratio, then one committed HDR frame.
     * In particular an SDR frame submitted immediately after Home is not sufficient.
     */
    fun refresh(rebindOutput: Boolean = false) {
        if (closed) return
        if (decor.hasWindowFocus() && wakeUntil != 0L) {
            wakeUntil = 0L
            decor.removeCallbacks(wakeExpiry)
        }
        if (!foreground()) {
            suspendOutput()
            if (previousState == null) {
                previousState = readGlassDynamicRange(window).also(onChanged)
            }
            return
        }
        if (!wasForeground) {
            refreshBudget.beginForeground()
            wasForeground = true
            if (!decor.hasWindowFocus() && wakePrewarm() &&
                (window.context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                Log.i("StarsGlassHDR", "Preparing HDR during screen-wake transition before focus")
            }
        }
        val display = decor.display ?: runCatching { window.context.display }.getOrNull()
        if (Build.VERSION.SDK_INT >= 34) {
            if (registeredDisplay?.displayId != display?.displayId ||
                (registeredDisplay != null && display?.isHdrSdrRatioAvailable != true)) unregister()
            if (registeredDisplay == null && display != null && display.isHdrSdrRatioAvailable) {
                try {
                    display.registerHdrSdrRatioChangedListener(window.context.mainExecutor, ratioListener)
                    registeredDisplay = display
                } catch (_: IllegalStateException) {
                    // A display may revoke availability during reconfiguration.
                }
            }
        }
        val state = readGlassDynamicRange(window)
        val ratio = if (state.hdrRequested) state.availableHeadroom ?: 1f else 1f
        val optical = nativeGlassOpticalHeadroom(ratio)
        val changed = headroom.floatValue != optical
        if (changed) {
            headroom.floatValue = optical
            outputListeners.toList().forEach { it(false) }
        }
        if (changed || rebindOutput || previousState == null) onChanged(state)
        previousState = state

        if (!ratio.isFinite() || ratio <= UsableHeadroom) {
            // SDR is a legitimate system state. Cancel an in-flight attempt;
            // never replenish a completed epoch or force brighter output.
            if (commitPending || headroomWaitFallback != null) cancelPendingCommit()
        } else if (refreshBudget.canStart(ratio)) requestPreferredCommit(ratio)
    }

    private fun suspendOutput() {
        if (wasForeground) lastForegroundExit = SystemClock.uptimeMillis()
        if (wasForeground || commitPending || headroomWaitFallback != null) cancelPendingCommit()
        wasForeground = false
        unregister()
    }

    private fun cancelPendingCommit() {
        surfaceGeneration++
        headroomWaitFallback?.let(decor::removeCallbacks)
        headroomWaitFallback = null
        commitFallback?.let(decor::removeCallbacks)
        commitFallback = null
        commitPending = false
    }

    private fun usableRatio(state: GlassDynamicRangeState): Float? =
        state.availableHeadroom?.takeIf { state.hdrRequested && it.isFinite() && it > UsableHeadroom }

    private fun requestPreferredCommit(ratio: Float) {
        if (!foreground() || commitPending) return
        if (refreshBudget.readyForCommit(ratio, waitExpired = false)) {
            requestUsableCommit(waitExpired = false)
        } else if (headroomWaitFallback == null) {
            // Wait once for the actual stock shader's full optical range. A device
            // that legitimately supplies less headroom still gets one fresh commit.
            val generation = surfaceGeneration
            headroomWaitFallback = Runnable {
                headroomWaitFallback = null
                if (generation == surfaceGeneration && foreground())
                    requestUsableCommit(waitExpired = true)
            }.also { decor.postDelayed(it, OpticalHeadroomWaitMs) }
        }
    }

    private fun requestUsableCommit(waitExpired: Boolean) {
        if (!foreground() || commitPending) return
        val ratio = usableRatio(readGlassDynamicRange(window)) ?: return
        if (!refreshBudget.readyForCommit(ratio, waitExpired)) return
        headroomWaitFallback?.let(decor::removeCallbacks)
        headroomWaitFallback = null
        val generation = ++surfaceGeneration
        commitPending = true

        // Once the negotiated optical range is ready and a frame commits, replace the retained
        // optical host once. Later ratio changes update shaders only; there is
        // no delayed second host rebuild (which caused a visible flash).
        fun finish(committedFrame: Boolean) {
            if (generation != surfaceGeneration || !commitPending || !foreground()) return
            commitFallback?.let(decor::removeCallbacks)
            commitFallback = null
            commitPending = false
            val ready = readGlassDynamicRange(window)
            val readyRatio = usableRatio(ready) ?: return
            if (!refreshBudget.complete(readyRatio)) return
            outputRevision.intValue++
            surfaceEpoch.intValue++
            outputListeners.toList().forEach { it(true) }
            onChanged(ready)
            if ((window.context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                Log.i("StarsGlassHDR", "HDR-ready surface epoch=${surfaceEpoch.intValue}, phase=early, lowCapFallback=$waitExpired, committed=$committedFrame, ratio=$readyRatio, renderers=$activeRendererCount")
            }
        }
        if (decor.isHardwareAccelerated && decor.viewTreeObserver.isAlive) {
            decor.viewTreeObserver.registerFrameCommitCallback { decor.post { finish(true) } }
            decor.postInvalidateOnAnimation()
            // The one-shot fallback competes for the same attempt. A delivered
            // commit cancels it, and the generation guard rejects late callbacks.
            commitFallback = Runnable { finish(false) }.also { decor.postDelayed(it, 500L) }
        } else decor.postOnAnimation { finish(false) }
    }
    private fun unregister() {
        if (Build.VERSION.SDK_INT >= 34) registeredDisplay?.unregisterHdrSdrRatioChangedListener(ratioListener)
        registeredDisplay = null
    }

    private fun registerFocusListener() {
        val observer = decor.viewTreeObserver
        if (focusObserver === observer) return
        unregisterFocusListener()
        if (observer.isAlive) {
            observer.addOnWindowFocusChangeListener(focusListener)
            focusObserver = observer
        }
    }

    private fun unregisterFocusListener() {
        focusObserver?.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(focusListener)
        focusObserver = null
    }

    override fun onViewAttachedToWindow(v: View) {
        registerFocusListener()
        refresh(rebindOutput = true)
    }

    override fun onViewDetachedFromWindow(v: View) {
        unregisterFocusListener()
        suspendOutput()
    }

    override fun close() {
        if (closed) return
        closed = true
        unregisterFocusListener()
        suspendOutput()
        decor.removeOnAttachStateChangeListener(this)
        decor.removeCallbacks(wakeExpiry)
        if (screenReceiverRegistered) {
            wakeContext.unregisterReceiver(screenReceiver)
            screenReceiverRegistered = false
        }
        outputListeners.clear()
        if (glassDisplayObservers[decor] === this) glassDisplayObservers.remove(decor)
    }
}

/** Observe after configuring the window; both stock and calibrated source sets share this path. */
fun observeGlassDynamicRange(
    window: Window,
    onChanged: (GlassDynamicRangeState) -> Unit = {},
): GlassDynamicRangeObservation {
    glassDisplayObservers[window.decorView]?.close()
    return GlassDynamicRangeObservation(window, onChanged)
}

internal fun observedNativeGlassHeadroom(view: View): Float? {
    val observer = glassDisplayObservers[view.rootView] ?: return null
    observer.outputRevision.intValue
    return observer.headroom.floatValue
}

internal fun nativeGlassOutputRevision(view: View): Int {
    if ((view.rootView.layoutParams as? WindowManager.LayoutParams)?.colorMode != ActivityInfo.COLOR_MODE_HDR) return 0
    return glassDisplayObservers[view.rootView]?.outputRevision?.intValue ?: 0
}

/** Key only a glass optical host, not the page or its navigation state. */
@Composable
fun glassSurfaceOutputEpoch(): Int {
    // A covered resident control has no optical lighting. Keep its existing
    // owner until it is uncovered rather than recreating it behind a sheet.
    val retained = remember { intArrayOf(0) }
    if (LocalGlassLightingFraction.current() > 0f) {
        retained[0] = glassDisplayObservers[LocalView.current.rootView]?.surfaceEpoch?.intValue ?: 0
    }
    return retained[0]
}

/** One window-level callback multiplexes attached renderers; no per-view display listener. */
internal fun observeNativeGlassOutput(view: View, listener: (Boolean) -> Unit): (() -> Unit)? =
    glassDisplayObservers[view.rootView]?.observeOutput(listener)