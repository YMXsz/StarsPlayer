package mx.starsplayer.music

import android.app.Notification
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Publishes the same player/queue used by the playback screen to Android System UI. */
internal class PlaybackMediaService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var playback: DevicePlayback
    private lateinit var session: MediaSession
    private lateinit var appIntent: PendingIntent
    private lateinit var notifications: NotificationManager
    private var foreground = false
    private var artworkJob: Job? = null
    private var song: DeviceSong? = null
    private var artwork: Bitmap? = null
    private var lastCard: Card? = null

    override fun onCreate() {
        super.onCreate()
        playback = DevicePlayback.get(this)
        notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.media_notification_channel), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
        )
        appIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java)
                .setAction(OPEN_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession(this, "StarsPlayerPlayback").apply {
            setSessionActivity(appIntent)
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = playback.requestPlaying(true)
                override fun onPause() = playback.requestPlaying(false)
                override fun onSkipToPrevious() = playback.previous()
                override fun onSkipToNext() = playback.next()
                override fun onSeekTo(pos: Long) = playback.seek(pos)
                override fun onStop() = endSession()
            })
        }
        playback.onChanged = { publish() }
        playback.beforePlay = { publish(forceForeground = true) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (playback.queue.current == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        when (intent?.action) {
            START_MEDIA -> {
                // Satisfy the initial foreground-service start even if the user paused
                // before onStartCommand reached the main looper.
                publish(forceForeground = true)
                publish()
            }
            ACTION_PLAY -> playback.requestPlaying(true)
            ACTION_PAUSE -> playback.requestPlaying(false)
            ACTION_PREVIOUS -> playback.previous()
            ACTION_NEXT -> playback.next()
            ACTION_DISMISS -> if (!playback.isPlaying) endSession()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!playback.isPlaying) endSession() else playback.checkpoint()
        super.onTaskRemoved(rootIntent)
    }

    private fun endSession() {
        playback.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        foreground = false
        notifications.cancel(NOTIFICATION_ID)
        session.isActive = false
        stopSelf()
    }

    private fun publish(forceForeground: Boolean = false) {
        val current = playback.queue.current ?: return
        if (current != song) {
            artworkJob?.cancel()
            val reuse = song?.albumId == current.albumId && artwork != null
            song = current
            if (!reuse) artwork = null
            setMetadata(current)
            if (!reuse && current.albumId > 0) {
                val uri = ContentUris.withAppendedId(ALBUM_ART, current.albumId)
                artworkJob = scope.launch {
                    artwork = withContext(Dispatchers.IO) { loadArtwork(applicationContext, uri, 256) }
                    setMetadata(current)
                    publish()
                }
            }
        }

        val player = playback.player
        val intentToPlay = playback.isPlaying
        val canSkip = playback.queue.order.size > 1
        val seekable = player?.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) == true
        val state = systemPlaybackState(intentToPlay, player?.isPlaying == true, player?.playbackState)
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            (if (seekable) PlaybackState.ACTION_SEEK_TO else 0L) or
            (if (canSkip) PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SKIP_TO_NEXT
             else if (seekable) PlaybackState.ACTION_SKIP_TO_PREVIOUS else 0L)
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(actions)
            .setState(state, playback.positionMs,
                if (state == PlaybackState.STATE_PLAYING) 1f else 0f, SystemClock.elapsedRealtime())
            .build())
        session.isActive = true

        val card = Card(current, artwork, intentToPlay, canSkip, seekable)
        if ((forceForeground || intentToPlay) && !foreground) {
            try {
                startForeground(NOTIFICATION_ID, buildCard(card), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                foreground = true
                lastCard = card
            } catch (error: IllegalStateException) {
                // Android can deny a restart after background restrictions or force-stop.
                Log.w(TAG, "Cannot promote media playback", error)
            }
        } else if (!forceForeground && !intentToPlay && foreground) {
            stopForeground(STOP_FOREGROUND_DETACH)
            foreground = false
        }
        if (lastCard != card) {
            notifyMediaSession(card)
            lastCard = card
        }
    }

    // buildCard always attaches the active MediaSession token. Android 13's
    // POST_NOTIFICATIONS permission does not apply to media-session notifications.
    @SuppressLint("NotificationPermission")
    private fun notifyMediaSession(card: Card) {
        notifications.notify(NOTIFICATION_ID, buildCard(card))
    }

    private fun setMetadata(current: DeviceSong) {
        session.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, current.id.toString())
            .putString(MediaMetadata.METADATA_KEY_TITLE, current.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, current.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, current.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, current.durationMs.coerceAtLeast(0L))
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
            .build())
    }

    private fun buildCard(card: Card): Notification {
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(card.song.title)
            .setContentText(card.song.artist)
            .setLargeIcon(card.artwork)
            .setSmallIcon(R.drawable.ic_media_notification)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setContentIntent(appIntent)
            .setDeleteIntent(actionIntent(ACTION_DISMISS))
            .setOngoing(card.playing)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
        val showPrevious = card.canSkip || card.seekable
        if (showPrevious) builder.addAction(action(R.drawable.ic_media_previous, R.string.player_previous, ACTION_PREVIOUS))
        builder.addAction(if (card.playing) action(R.drawable.ic_media_pause, R.string.player_pause, ACTION_PAUSE)
            else action(R.drawable.ic_media_play, R.string.player_play, ACTION_PLAY))
        if (card.canSkip) builder.addAction(action(R.drawable.ic_media_next, R.string.player_next, ACTION_NEXT))
        builder.setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken)
            .setShowActionsInCompactView(*when {
                card.canSkip -> intArrayOf(0, 1, 2)
                showPrevious -> intArrayOf(0, 1)
                else -> intArrayOf(0)
            }))
        return builder.build()
    }

    private fun action(icon: Int, label: Int, command: String): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(this, icon), getString(label), actionIntent(command)).build()

    private fun actionIntent(command: String): PendingIntent =
        PendingIntent.getService(this, 0, Intent(this, PlaybackMediaService::class.java).setAction(command),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    override fun onDestroy() {
        playback.beforePlay = null
        playback.onChanged = null
        playback.stop()
        scope.cancel()
        session.release()
        notifications.cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    private data class Card(val song: DeviceSong, val artwork: Bitmap?, val playing: Boolean,
        val canSkip: Boolean, val seekable: Boolean)

    companion object {
        const val OPEN_PLAYER = "mx.starsplayer.music.OPEN_PLAYER"
        private const val TAG = "StarsPlayerMedia"
        private const val CHANNEL_ID = "media_playback"
        private const val NOTIFICATION_ID = 100
        private const val START_MEDIA = "media.start"
        private const val ACTION_PLAY = "media.play"
        private const val ACTION_PAUSE = "media.pause"
        private const val ACTION_PREVIOUS = "media.previous"
        private const val ACTION_NEXT = "media.next"
        private const val ACTION_DISMISS = "media.dismiss"
        private val ALBUM_ART = Uri.parse("content://media/external/audio/albumart")

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, PlaybackMediaService::class.java).setAction(START_MEDIA))
            } catch (error: IllegalStateException) {
                Log.w(TAG, "Cannot start media service from background", error)
            }
        }
    }
}
