package mx.starsplayer.music

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.PowerManager
import android.view.OrientationEventListener
import android.view.Surface
import androidx.core.content.ContextCompat

/** Keyguard can rotate its own window to portrait. Restore only the phone orientation it interrupted. */
internal class PhoneLandscapeLockRestore(private val activity: Activity) {
    private val decor get() = activity.window.decorView
    private val power = activity.getSystemService(PowerManager::class.java)
    private val keyguard = activity.getSystemService(KeyguardManager::class.java)
    private var lastRotation: Int? = null
    private var pending: Int? = null
    private var previousRequest: Int? = null
    private var focused = false
    private var portraitPending = false
    private val releasePortrait = Runnable {
        portraitPending = false
        if (focused && unlocked()) clearOverride()
    }
    private val orientation = object : OrientationEventListener(activity) {
        override fun onOrientationChanged(angle: Int) {
            if (!focused || previousRequest == null || !unlocked()) return
            if (angle >= 0 && (angle <= 25 || angle >= 335 || angle in 155..205)) {
                if (!portraitPending) {
                    portraitPending = true
                    decor.postDelayed(releasePortrait, 1_200L)
                }
            } else {
                portraitPending = false
                decor.removeCallbacks(releasePortrait)
            }
        }
    }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) pending = lastRotation
        }
    }

    fun register() = ContextCompat.registerReceiver(activity, screen, IntentFilter(Intent.ACTION_SCREEN_OFF),
        ContextCompat.RECEIVER_NOT_EXPORTED)

    private fun unlocked() = power?.isInteractive == true && keyguard?.isKeyguardLocked != true

    fun configurationChanged() {
        if (!focused || !unlocked()) return
        lastRotation = if (activity.resources.configuration.isPhoneLandscape())
            decor.display?.rotation?.takeIf { it == Surface.ROTATION_90 || it == Surface.ROTATION_270 }
        else null
    }

    fun focusChanged(hasFocus: Boolean) {
        focused = hasFocus
        if (!hasFocus) {
            orientation.disable()
            portraitPending = false
            decor.removeCallbacks(releasePortrait)
            return
        }
        if (!unlocked()) return
        val rotation = pending
        pending = null
        if (rotation != null && !activity.resources.configuration.isPhoneLandscape() &&
            activity.resources.configuration.smallestScreenWidthDp in 1 until 600 && orientation.canDetectOrientation()) {
            previousRequest = previousRequest ?: activity.requestedOrientation
            activity.requestedOrientation = if (rotation == Surface.ROTATION_270)
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        configurationChanged()
        if (previousRequest != null) orientation.enable()
    }

    private fun clearOverride() {
        val previous = previousRequest ?: return
        previousRequest = null
        orientation.disable()
        activity.requestedOrientation = previous
    }

    fun unregister() {
        decor.removeCallbacks(releasePortrait)
        orientation.disable()
        activity.unregisterReceiver(screen)
    }
}
