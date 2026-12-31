package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import kotlinx.coroutines.withContext
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One main-thread playback owner shared by the activity and the media service. */
internal class DevicePlayback private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val history = PlaybackHistory()
    private val recentPreferences = context.getSharedPreferences("stars_player_recent_tracks", Context.MODE_PRIVATE)
    var recentTrackIds by mutableStateOf(decodeRecentTracks(recentPreferences.getString("track_ids", null)))
        private set
    var recentHomeRecords by mutableStateOf(decodeHomeRecent(recentPreferences.getString("home_recent", null), recentTrackIds))
        private set
    var browsePlays by mutableStateOf(decodeBrowsePlays(recentPreferences.getString("browse_plays", null)))
        private set
    private val chartPreferences = context.getSharedPreferences("stars_player_chart_stats", Context.MODE_PRIVATE)
    var browseChartStats by mutableStateOf(restoreBrowseChartStats())
        private set

    private fun restoreBrowseChartStats(): Map<Long, ChartTrackStats> {
        if (chartPreferences.getBoolean("initialized", false)) {
            val recentStats = chartStatsFromPlays(browsePlays)
            val migrated = mutableMapOf<Long, ChartTrackStats>()
            val restored = chartPreferences.all.mapNotNull { (key, value) ->
                val id = key.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                val raw = value as? String ?: return@mapNotNull null
                val decoded = decodeChartTrackStats(raw) ?: return@mapNotNull null
                val stats = if (raw.count { it == ':' } == 4) migrateLegacyChartHot(decoded, recentStats[id]).also { migrated[id] = it } else decoded
                id to stats
            }.toMap()
            if (migrated.isNotEmpty()) chartPreferences.edit { migrated.forEach { (id, stats) -> putString(id.toString(), stats.encode()) } }
            return restored
        }
        // Migrate only real recorded starts. Never invent past listening counts.
        val initial = chartStatsFromPlays(browsePlays)
        chartPreferences.edit {
            initial.forEach { (id, stats) -> putString(id.toString(), stats.encode()) }
            putBoolean("initialized", true)
        }
        return initial
    }

    private val recommendationPreferences = context.getSharedPreferences("stars_player_recommendations", Context.MODE_PRIVATE)
    private var reducedSongs by mutableStateOf(SavedSongs.decode(recommendationPreferences.getString("reduced_track_ids", null)))
    val reducedSongIds: Set<Long> get() = reducedSongs.ids

    fun toggleReducedRecommendation(id: Long) {
        val next = if (id in reducedSongIds) reducedSongs.remove(id) else reducedSongs.add(id)
        if (next == reducedSongs) return
        reducedSongs = next
        recommendationPreferences.edit { putString("reduced_track_ids", next.encode()) }
        // Only generated upcoming suggestions are refreshed. Do not change current playback,
        // the manually selected collection, history, exclusions or repeat state.
        val reranked = queue.rerankAutoplay(mediaCatalog, reducedSongIds)
        if (reranked != queue) updateQueue(reranked)
    }

    private val favoritePreferences = context.getSharedPreferences("stars_player_favorites", Context.MODE_PRIVATE)
    private var favorites by mutableStateOf(SavedSongs.decode(favoritePreferences.getString("track_ids", null)))
    val favoriteIds: Set<Long> get() = favorites.ids
    val favoriteTrackIds: List<Long> get() = favorites.newestFirst
    private var favoritePlaylistTimes by mutableStateOf(FavoritePlaylistTimes.restore(
        favoritePreferences.getLong("playlist_created", 0L),
        favoritePreferences.getLong("playlist_updated", 0L),
        favorites.ids.isNotEmpty(), System.currentTimeMillis()).also { times ->
            if (times.created > 0 && favoritePreferences.getLong("playlist_created", 0L) == 0L) {
                favoritePreferences.edit { putLong("playlist_created", times.created); putLong("playlist_updated", times.updated) }
            }
        })
    val favoritePlaylistCreatedAt: Long get() = favoritePlaylistTimes.created
    val favoritePlaylistUpdatedAt: Long get() = favoritePlaylistTimes.updated

    var onSongFavorited: ((Long) -> Unit)? = null

    fun toggleFavorite(id: Long) {
        val add = id !in favoriteIds
        setFavorite(id, add)
        if (add) onSongFavorited?.invoke(id)
    }

    fun setFavorite(id: Long, favorite: Boolean) {
        val next = if (favorite) favorites.add(id) else favorites.remove(id)
        if (next == favorites) return
        favorites = next
        favoritePlaylistTimes = favoritePlaylistTimes.changed(next.ids.isNotEmpty(), System.currentTimeMillis())
        favoritePreferences.edit {
            putString("track_ids", favorites.encode())
            putLong("playlist_created", favoritePlaylistTimes.created)
            putLong("playlist_updated", favoritePlaylistTimes.updated)
        }
    }

    fun clearFavoriteTracks() {
        favorites = SavedSongs.decode(null)
        favoritePlaylistTimes = FavoritePlaylistTimes()
        favoritePreferences.edit {
            remove("track_ids")
            remove("playlist_created")
            remove("playlist_updated")
        }
    }

    fun clearRecentTracks() {
        recentTrackIds = emptyList()
        recentHomeRecords = emptyList()
        browsePlays = emptyList()
        browseChartStats = emptyMap()
        chartPreferences.edit { clear(); putBoolean("initialized", true) }
        recentPreferences.edit { remove("track_ids"); remove("browse_plays"); remove("home_recent") }
    }

    private fun noteTrackStarted(id: Long) {
        val next = updateRecentTracks(recentTrackIds, id)
        val now = System.currentTimeMillis()
        browsePlays = recordBrowsePlay(browsePlays, id, now)
        val chart = recordChartStart(browseChartStats[id], now)
        browseChartStats = browseChartStats + (id to chart)
        chartPreferences.edit { putString(id.toString(), chart.encode()) }
        recentTrackIds = next
        val home = recordHomeRecent(recentHomeRecords, id, queue.source)
        val homeChanged = home != recentHomeRecords
        if (homeChanged) recentHomeRecords = home
        recentPreferences.edit {
            putString("track_ids", next.joinToString(","))
            putString("browse_plays", encodeBrowsePlays(browsePlays))
            if (homeChanged) putString("home_recent", encodeHomeRecent(home))
        }
    }

    private val sessionPreferences = context.getSharedPreferences("stars_player_playback", Context.MODE_PRIVATE)
    val lyricAnnotationPreferences = PlayerLyricAnnotationPreferences(sessionPreferences)
    private val checkpointCache = PlaybackCheckpointCache()
    private var pendingRestore = StoredPlaybackSession.decode(
        sessionPreferences.getString("session", null),
        sessionPreferences.getString("session_progress", null),
    )
    var isRestoringSession by mutableStateOf(pendingRestore != null)
        private set

    fun finishRestoreWait() { isRestoringSession = false }
    private var lastMediaIds: Set<Long>? = null
    private var mediaCatalog: List<DeviceSong> = emptyList()
    private var retainedPosition = 0L
    private var checkpointJob: Job? = null
    private var recovery: Job? = null
    private var transitionJob: Job? = null
    private val deckGains = java.util.WeakHashMap<ExoPlayer, MixPcmGain>()
    private var transitionGeneration = 0L
    private var tempoJob: Job? = null
    private var pendingDeck: ExoPlayer? = null
    // After the displayed song switches, the previous deck keeps fading until
    // the very end of the overlap. It is never an independently queued song.
    private var fadingDeck: ExoPlayer? = null
    private var pendingId: Long? = null
    private var pendingPlan: SmartTransitionPlan? = null
    private var pendingBridge:MixPcmBridge?=null
    // Logical queue handoff is distinct from the physical Media3 item boundary.
    private var bridgePublished=false
    private var failedTransitionPair: Pair<Long,Long>? = null
    private var overlapStarted = false
    var transitionSettings by mutableStateOf(SongTransitionSettings(
        enabled = sessionPreferences.getBoolean("smart_mix_enabled",true),
        style = songTransitionStyleFromPreference(sessionPreferences.getString("song_transition_style",null)),
        crossfadeSeconds = sessionPreferences.getInt("song_crossfade_seconds",DefaultCrossfadeSeconds),
    ).normalized())
        private set
    val smartMixEnabled: Boolean get() = transitionSettings.enabled
    var smartMixActive by mutableStateOf(false)
        private set

    fun toggleSmartMix() = updateTransitionSettings(transitionSettings.copy(enabled = !smartMixEnabled))

    fun updateTransitionSettings(requested: SongTransitionSettings) {
        val next = requested.normalized()
        val old = transitionSettings
        if (next == old) return
        transitionSettings = next
        sessionPreferences.edit {
            putBoolean("smart_mix_enabled", next.enabled)
            putString("song_transition_style", next.style.name)
            putInt("song_crossfade_seconds", next.crossfadeSeconds)
        }
        if (old.enabled != next.enabled || old.style != next.style ||
            (next.style == SongTransitionStyle.Crossfade && old.crossfadeSeconds != next.crossfadeSeconds)) {
            failedTransitionPair = null
            cancelTransition()
            if (next.enabled) scheduleTransition()
        }
    }
    var onChanged: (() -> Unit)? = null
    var beforePlay: (() -> Unit)? = null
    private val mutableQueue = mutableStateOf(initialPlaybackQueue(pendingRestore?.autoplay))
    val queueState: androidx.compose.runtime.State<PlaybackQueue> = mutableQueue
    val queue get() = mutableQueue.value
    var pendingQueueReplacement by mutableStateOf<PlaybackQueue?>(null)
        private set

    fun requestNewPlayback(target: PlaybackQueue, rowSourceKey: String? = null) {
        if (target.current == null) return
        val selection = target.copy(rowSourceKey = rowSourceKey)
        if (requiresQueueReplacementConfirmation(queue, selection)) pendingQueueReplacement = selection
        else playQueue(selection, true)
    }

    fun cancelQueueReplacement() { pendingQueueReplacement = null }

    fun confirmQueueReplacement() {
        val target = pendingQueueReplacement ?: return
        pendingQueueReplacement = null
        playQueue(target, true)
    }
    private val mutablePlayer = mutableStateOf<ExoPlayer?>(null)
    val playerState: androidx.compose.runtime.State<ExoPlayer?> = mutablePlayer
    val player get() = mutablePlayer.value
    var isPlaying by mutableStateOf(false)
        private set
    var prepared by mutableStateOf(false)
        private set
    var externalSeekRevision by mutableLongStateOf(0L)
        private set

    private fun clipOffset(deck:ExoPlayer):Long=(deck.currentMediaItem?.localConfiguration?.tag as? MixClipOffset)?.milliseconds ?: 0L
    private fun deckPosition(deck:ExoPlayer):Long=deck.currentPosition+clipOffset(deck)
    val positionMs: Long get() {
        val active=player ?: return retainedPosition
        val raw=deckPosition(active)
        val bridge=pendingBridge ?: return raw
        if(active.currentMediaItem?.mediaId==pendingId?.toString())return raw
        return if(bridgePublished)bridge.incomingPositionAt(raw) else bridge.outgoingPositionAt(raw)
    }
    fun currentOutputBands(): Int {
        val active = player ?: return 0
        if (!isPlaying || !prepared || active.volume <= 0f) return 0
        return deckGains[active]?.meter?.read(deckPosition(active)) ?: 0
    }

    /** Original AMLBG 48-band spectrum, not the four-band row indicator. */
    fun currentAmlbgBands(): Int {
        val active = player ?: return 0
        if (!isPlaying || !prepared || active.volume <= 0f) return 0
        return deckGains[active]?.amlbgSpectrum?.read(deckPosition(active)) ?: 0
    }

    fun checkpoint(position: Long = positionMs) {
        if (queue.current == null) return
        retainedPosition = position.coerceAtLeast(0L)
        history.observe(retainedPosition)
        val update = checkpointCache.update(queue, retainedPosition, history.passedThreshold) ?: return
        sessionPreferences.edit {
            // A new structure and its playhead must land in the same preferences transaction.
            update.structure?.let { putString("session", it) }
            putString("session_progress", update.progress)
        }
    }

    private fun trackCheckpoints(playing: Boolean) {
        if (playing) {
            if (checkpointJob == null) checkpointJob = scope.launch {
                while (true) {
                    delay(2_000)
                    checkpoint()
                }
            }
        } else {
            checkpointJob?.cancel()
            checkpointJob = null
        }
    }

    fun onMediaSnapshot(songs: List<DeviceSong>) {
        finishRestoreWait()
        mediaCatalog = songs
        val ids = songs.mapTo(hashSetOf(), DeviceSong::id)
        val newlyAvailable = lastMediaIds?.let { ids - it }.orEmpty()
        lastMediaIds = ids
        if (queue.current != null) {
            val updated = queue.refresh(songs, newlyAvailable).replenishAutoplay(songs, reducedSongIds)
            if (updated != queue) updateQueue(updated)
            return
        }
        val saved = pendingRestore ?: return
        val restored = saved.restore(songs) ?: return
        val song = checkNotNull(restored.current)
        pendingRestore = null
        mutableQueue.value = restored.replenishAutoplay(songs, reducedSongIds)
        history.restore(saved.passedHistoryThreshold)
        retainedPosition = if (song.durationMs > 0L) saved.positionMs.coerceAtMost(song.durationMs) else saved.positionMs
        // Recreate the paused player, but don't start a new audio session or a new recent play.
        prepare(song, autoPlay = false, position = retainedPosition, recover = false)
    }

    fun updateQueue(updated: PlaybackQueue) {
        val oldAlbumPolicy = preserveAlbumSource(queue,queue.next(true))
        mutableQueue.value = updated.withCappedHistory().replenishAutoplay(mediaCatalog, reducedSongIds)
        val following = queue.next(true)
        if(pendingId!=null){
            val changed=if(bridgePublished) queue.current?.id!=pendingId
                else following?.current?.id!=pendingId || oldAlbumPolicy!=preserveAlbumSource(queue,following)
            if(changed)cancelTransition()
        }
        scheduleTransition()
        checkpoint()
        onChanged?.invoke()
    }

    private var stationRequestGeneration = 0L

    fun createArtistStation(song: DeviceSong) {
        songStationArtistRoute(song)?.let(::createArtistStation)
    }

    fun createArtistStation(artist: HubGroup) = createArtistStation(artist.route)

    private fun createArtistStation(route: String) {
        val request = ++stationRequestGeneration
        val songs = mediaCatalog
        val reduced = reducedSongIds
        scope.launch {
            val mix = withContext(Dispatchers.Default) {
                val catalog = HubCatalog(songs)
                catalog.groups[route]?.let { buildArtistRadioMix(catalog, it, reduced) }
            } ?: return@launch
            if (request != stationRequestGeneration) return@launch
            requestNewPlayback(artistRadioQueue(queue, mix, context.getString(R.string.home_artist_mix, mix.artist.title),
                reducedSongs = reducedSongIds))
        }
    }

    fun replayHistory(song: DeviceSong) {
        if (queue.current == null) return
        playQueue(queue.replayHistory(song), autoPlay = true, preservePending = true)
    }

    fun playQueue(target: PlaybackQueue, autoPlay: Boolean) = playQueue(target, autoPlay, preservePending = false)

    private fun playQueue(target: PlaybackQueue, autoPlay: Boolean, preservePending: Boolean) {
        stationRequestGeneration++
        val song = target.current ?: return
        failedTransitionPair = null
        val previousPosition=positionMs
        cancelTransition(restoreFocus=false)
        pendingRestore = null
        finishRestoreWait()
        val transitioned = history.transition(queue, target, previousPosition)
        mutableQueue.value = if (preservePending) transitioned else transitioned.replenishAutoplay(mediaCatalog, reducedSongIds)
        retainedPosition = 0L
        recovery?.cancel()
        recovery = null
        if (autoPlay) prepareService()
        prepare(song, autoPlay, 0L, recover = true)
        checkpoint()
    }

    fun next() {
        queue.next(automatic = false)?.let { playQueue(it, isPlaying) }
    }

    fun previous() {
        val current = queue.current ?: return
        val previous = queue.previous(positionMs)
        if (player != null && previous.current?.id == current.id) seek(0L)
        else playQueue(previous, isPlaying)
    }

    fun seek(position: Long) {
        val song = queue.current ?: return
        val duration = song.durationMs
        val target = if (duration > 0L) position.coerceIn(0L, duration) else position.coerceAtLeast(0L)
        val active = player
        if(bridgePublished){
            // Logical seek addresses the incoming song, not the original decoder.
            val resume=active?.playWhenReady==true
            history.observe(positionMs)
            cancelTransition(restoreFocus=false)
            prepare(song,resume,target,recover=true)
            checkpoint(target);externalSeekRevision++;onChanged?.invoke();return
        }
        if (overlapStarted || tempoJob != null || pendingPlan != null || pendingDeck != null || pendingBridge!=null) cancelTransition()
        if(active!=null && clipOffset(active)>0L){
            val resume=active.playWhenReady
            history.observe(positionMs)
            prepare(song,resume,target,recover=true)
            checkpoint(target);externalSeekRevision++;onChanged?.invoke();return
        }
        if (active == null || !active.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) {
            // The media service can release a paused decoder while its retained
            // queue and position remain visible. A seek must not require Play
            // to recreate the decoder, and must never start playback itself.
            if (isPlaying || active?.playWhenReady == true) return
            recovery?.cancel()
            recovery = null
            history.observe(positionMs)
            checkpoint(target)
            prepare(song, autoPlay = false, position = target, recover = false)
            externalSeekRevision++
            onChanged?.invoke()
            return
        }
        // Capture both sides even when another gesture follows before Media3 dispatches a callback.
        history.observe(deckPosition(active))
        active.seekTo(target)
        scheduleTransition()
        checkpoint(target)
        externalSeekRevision++
        onChanged?.invoke()
    }

    fun toggle() {
        requestPlaying(player?.playWhenReady != true)
    }

    fun requestPlaying(playing: Boolean) {
        if (!playing) {
            player?.playWhenReady=false
            if(pendingBridge==null)cancelTransition()
        }
        val active = player
        if (active == null) {
            val song = queue.current
            if (playing && song != null) {
                prepareService()
                prepare(song, autoPlay = true, position = retainedPosition, recover = true)
            }
            return
        }
        if (playing && !active.playWhenReady) prepareService()
        active.playWhenReady = playing
        isPlaying = playing
        if (playing) scheduleTransition() else checkpoint()
        onChanged?.invoke()
    }

    private fun prepareService() {
        // During a notification/lock screen resume, become foreground before requesting audio focus.
        beforePlay?.let { it(); return }
        PlaybackMediaService.start(context)
    }

    private fun dropPlayer() {
        cancelTransition(restoreFocus=false)
        trackCheckpoints(false)
        val old = player
        mutablePlayer.value = null // Ignore late callbacks from the previous decoder.
        prepared = false
        old?.release()
    }

    fun stop() {
        recovery?.cancel()
        recovery = null
        checkpoint()
        dropPlayer()
        isPlaying = false
    }

    // Custom FFmpeg renderers use Media3's opt-in renderer configuration.
    @OptIn(UnstableApi::class)
    private fun prepare(song: DeviceSong, autoPlay: Boolean, position: Long, recover: Boolean) {
        dropPlayer()
        retainedPosition = position
        isPlaying = autoPlay
        try {
            val active = createDeck(true)
            mutablePlayer.value = active
            attachPrimaryListener(active, song, recover)
            setDeckMedia(active, song, position)
            active.playWhenReady = autoPlay
            active.prepare()
        } catch (error: Exception) {
            Log.e("StarsPlayer", "Unable to prepare media", error)
            dropPlayer()
            isPlaying = false
        }
        onChanged?.invoke()
    }

    @OptIn(UnstableApi::class)
    private fun createDeck(focus: Boolean): ExoPlayer {
        val gain = MixPcmGain()
        val renderers = object : NextRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? =
                super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)?.let { MixGainAudioSink(it,gain) }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
            // Preserve native high-resolution PCM when supported. Single-clock AutoMix
            // renders its own variable tempo; float sinks never receive Sonic ramps.
            .setEnableAudioFloatOutput(true)
            .setEnableAudioOutputPlaybackParameters(false)
        return ExoPlayer.Builder(context).setRenderersFactory(renderers).build().apply {
            deckGains[this] = gain
            val owner=this
            addAnalyticsListener(object : AnalyticsListener {
                private fun mixInProgress() = pendingDeck!=null || fadingDeck!=null || pendingBridge!=null || smartMixActive || tempoJob?.isActive==true
                private fun deckName() = if (player === owner) "primary" else if (fadingDeck === owner) "fading" else "pending"
                override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                    if (mixInProgress()) Log.w("StarsAutoMix","Audio underrun deck=${deckName()} id=${owner.currentMediaItem?.mediaId} bufferMs=$bufferSizeMs sinceFeedMs=$elapsedSinceLastFeedMs speed=${owner.playbackParameters.speed}")
                }
                override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
                    if (mixInProgress()) Log.w("StarsAutoMix","Audio sink error deck=${deckName()}",audioSinkError)
                }
                override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
                    if (mixInProgress()) Log.i("StarsAutoMix","AudioTrack initialized deck=${deckName()} rate=${audioTrackConfig.sampleRate} encoding=${audioTrackConfig.encoding} buffer=${audioTrackConfig.bufferSize}")
                }
                override fun onAudioTrackReleased(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
                    if (mixInProgress()) Log.i("StarsAutoMix","AudioTrack released deck=${deckName()} rate=${audioTrackConfig.sampleRate} encoding=${audioTrackConfig.encoding}")
                }
            })
            setAudioAttributes(AudioAttributes.DEFAULT, focus)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
        }
    }

    private fun setDeckMedia(deck: ExoPlayer, song: DeviceSong, position: Long) {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.id)
        deck.setMediaItem(MediaItem.Builder().setMediaId(song.id.toString()).setUri(uri).build(), position)
    }

    private fun attachPrimaryListener(active: ExoPlayer, song: DeviceSong, recover: Boolean, alreadyNoted: Boolean = false) {
        var currentSong=song
        var notedTrackStart = alreadyNoted
        active.addListener(object : Player.Listener {
                override fun onEvents(source: Player, events: Player.Events) {
                    if (player !== active) return
                    if(pendingBridge!=null && source.currentMediaItem?.mediaId==pendingId?.toString() && source.currentMediaItem?.mediaId!=currentSong.id.toString()) {
                        val incoming=if(bridgePublished)queue else queue.next(true)
                        if(incoming?.current?.id==pendingId){
                            currentSong=checkNotNull(incoming?.current)
                            completePcmBridge(active,checkNotNull(incoming))
                            notedTrackStart=true
                            if(player!==active)return
                        }
                    }
                    prepared = source.playbackState == Player.STATE_READY
                    isPlaying = source.playWhenReady
                    if (checkpointJob != null && !source.isPlaying) checkpoint()
                    trackCheckpoints(source.isPlaying)
                    if (source.isPlaying && !notedTrackStart) {
                        notedTrackStart = true
                        noteTrackStarted(currentSong.id)
                    }
                    if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) &&
                        source.playbackState == Player.STATE_ENDED) {
                        if(bridgePublished && pendingBridge!=null){
                            val selected=queue.current
                            val landed=positionMs
                            if(selected!=null){
                                prepare(selected,source.playWhenReady,landed,recover=true)
                                checkpoint(landed);externalSeekRevision++;return
                            }
                        }
                        val next = if (source.playWhenReady) queue.next(automatic = true) else null
                        if (next != null && promoteDeck(active, next)) return
                        when {
                            next == null -> {
                                active.pause()
                                isPlaying = false
                                active.seekTo(0)
                                externalSeekRevision++
                            }
                            next.current?.id == currentSong.id -> {
                                noteTrackStarted(currentSong.id)
                                updateQueue(next)
                                active.seekTo(0)
                                externalSeekRevision++
                            }
                            else -> {
                                playQueue(next, true)
                                return
                            }
                        }
                    }
                    if (source.isPlaying) scheduleTransition()
                    else if (source.playbackState != Player.STATE_ENDED && (!source.playWhenReady || source.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) && pendingBridge==null) cancelTransition()
                    onChanged?.invoke()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (player !== active) return
                    if(pendingBridge!=null){
                        Log.i("StarsAutoMix","Bridge position discontinuity reason="+reason+" old="+oldPosition.positionMs+" new="+newPosition.positionMs)
                        if(reason!=Player.DISCONTINUITY_REASON_AUTO_TRANSITION)checkpoint()
                        return
                    }
                    history.observe(oldPosition.positionMs+clipOffset(active))
                    checkpoint(newPosition.positionMs+clipOffset(active))
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (player !== active) return
                    Log.e("StarsPlayer", "Media playback failed: ${error.errorCodeName}", error)
                    val resume = isPlaying
                    val lastPosition = positionMs
                    val recoverSong=queue.current ?: currentSong
                    checkpoint(lastPosition)
                    dropPlayer()
                    isPlaying = false
                    onChanged?.invoke()
                    if (recover) {
                        recovery?.cancel()
                        recovery = scope.launch {
                            delay(1_000)
                            if (queue.current?.id == recoverSong.id && player == null) {
                                prepare(recoverSong, resume, lastPosition, recover = false)
                            }
                        }
                    }
                }
        })
    }


    private fun cancelTransition(restoreFocus: Boolean = true) {
        val oldBridge=pendingBridge
        val oldPublished=bridgePublished
        val resumeSong=if(oldPublished && restoreFocus)queue.current else null
        val resumePosition=if(resumeSong!=null && resumeSong.id==pendingId)positionMs else 0L
        val resumePlaying=player?.playWhenReady==true
        pendingBridge=null
        bridgePublished=false
        if(oldBridge!=null) player?.let { active ->
            deckGains[active]?.bridge=null
            if(active.mediaItemCount>active.currentMediaItemIndex+1)active.removeMediaItems(active.currentMediaItemIndex+1,active.mediaItemCount)
            if(restoreFocus && oldBridge.rendered && !oldPublished)active.seekTo(active.currentPosition)
        }
        transitionGeneration++
        transitionJob?.cancel()
        transitionJob = null
        tempoJob?.cancel()
        tempoJob = null
        val deck = pendingDeck
        val fading = fadingDeck
        pendingDeck = null
        fadingDeck = null
        pendingId = null
        pendingPlan = null
        overlapStarted = false
        deck?.release()
        fading?.release()
        player?.let {
            // Release the old focus owner before enabling focus on the new deck.
            if (fading!=null && restoreFocus) it.setAudioAttributes(AudioAttributes.DEFAULT,true)
            clearDeckGain(it)
            if (it.playbackParameters != PlaybackParameters.DEFAULT) it.playbackParameters = PlaybackParameters.DEFAULT
        }
        smartMixActive = false
        if(resumeSong!=null){
            prepare(resumeSong,resumePlaying,resumePosition,recover=true)
            checkpoint(resumePosition)
            externalSeekRevision++
        }
    }

    private fun clearDeckGain(deck: ExoPlayer) {
        deckGains[deck]?.envelope = null
        deck.volume = 1f
    }

    private fun armDeckGain(deck: ExoPlayer, envelope: MixGainEnvelope) {
        deckGains[deck]?.envelope = envelope
    }

    private fun applyFallbackGain(deck: ExoPlayer, value: Float) {
        val target=if (deckGains[deck]?.pcmSupported == true) 1f else value.coerceIn(0f,1f)
        if (kotlin.math.abs(deck.volume-target) >= .001f) deck.volume=target
    }

    private fun applyMixTempo(deck: ExoPlayer, speed: Float, exact: Boolean = false) {
        val current = deck.playbackParameters
        if (current.pitch != 1f || mixTempoNeedsUpdate(current.speed,speed,exact)) {
            deck.playbackParameters = PlaybackParameters(speed,1f)
        }
    }

    @OptIn(UnstableApi::class)
    private fun scheduleTransition() {
        val outgoing = player ?: return
        if (!smartMixEnabled || transitionJob?.isActive == true || pendingDeck != null || fadingDeck != null || pendingBridge!=null ||
            !outgoing.isPlaying || tempoJob?.isActive == true) return
        val current = queue.current ?: return
        val nextQueue = queue.next(true) ?: return
        val next = nextQueue.current ?: return
        if (current.id == next.id || current.durationMs < 1000 || failedTransitionPair == (current.id to next.id)) return
        val generation = ++transitionGeneration
        pendingId = next.id
        val preserve = preserveAlbumSource(queue,nextQueue) || excludesSongTransitionGenre(current,next)
        val settings = transitionSettings
        transitionJob = scope.launch {
            var deckForCompletion: ExoPlayer? = null
            var recoveryForCompletion = 0L
            try {
                var plan = if (settings.style == SongTransitionStyle.Crossfade)
                    planFixedCrossfade(current,next,preserve,settings.crossfadeSeconds)
                    else if (preserve) planSmartTransition(current,next,true,null,null)
                    else {
                        val a = analyzeMixTrack(context,current)
                        val b = analyzeMixTrack(context,next)
                        withContext(Dispatchers.Default) { planSmartTransition(current,next,false,a,b) }
                    }
                if (generation != transitionGeneration || !smartMixEnabled || player !== outgoing || pendingId != next.id ||
                    queue.next(true)?.current?.id != next.id) return@launch
                pendingPlan = plan
                recoveryForCompletion = plan.tempoRecoveryMs
                Log.i("StarsAutoMix","Plan ${plan.kind} ${current.id}->${next.id} start=${plan.startMs} end=${plan.endMs} incoming=${plan.incomingMs} outSpeed=${plan.outgoingSpeed} inSpeed=${plan.incomingSpeed} rampStart=${plan.tempoRampStartMs} recoveryMs=${plan.tempoRecoveryMs}")
                // Prepare bounded native-rate PCM while the current song continues.
                // The primary AudioSink emits the overlap on its own sample clock;
                // the appended clipped item continues on the same Media3 timeline.
                // Analysis is small; defer the larger PCM region allocation
                // until the transition is close, rather than during cold launch.
                if(plan.intelligent){
                    while(player===outgoing && outgoing.isPlaying &&
                        deckPosition(outgoing)<plan.tempoRampStartMs-30_000L)delay(500)
                    if(generation!=transitionGeneration || player!==outgoing || !outgoing.isPlaying)return@launch
                }
                if(plan.intelligent && outgoing.duration>0L &&
                    deckPosition(outgoing)<plan.startMs-9000L) {
                    val control=deckGains[outgoing]
                    val format=control?.format
                    val bridge=if(format!=null)prepareMixPcmBridge(context,current,next,plan,
                        outgoing.duration+clipOffset(outgoing),format,control.streamOffsetUs) else null
                    if(generation!=transitionGeneration || player!==outgoing || pendingId!=next.id ||
                        queue.next(true)?.current?.id!=next.id || !outgoing.playWhenReady)return@launch
                    if(bridge!=null && control?.format==bridge.format &&
                        deckPosition(outgoing)<bridge.startMs-3000L && control.streamOffsetUs==bridge.streamOffsetUs) {
                        val uri=ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,next.id)
                        val item=MediaItem.Builder().setMediaId(next.id.toString()).setUri(uri)
                            .setTag(MixClipOffset(bridge.nextStartMs)).build()
                        pendingBridge=bridge
                        bridgePublished=false
                        control.bridge=bridge
                        val spliceUs=bridge.nativeSpliceUs
                        if(spliceUs!=null){
                            // ClippingMediaPeriod otherwise signals an initial discontinuity
                            // for ALAC, flushing and recreating the AudioTrack at the boundary.
                            // The bridge ends at an exact independently decodable packet, so
                            // there are no pre-start samples to discard via a renderer reset.
                            val source=ClippingMediaSource.Builder(DefaultMediaSourceFactory(context).createMediaSource(item))
                                .setStartPositionUs(spliceUs)
                                .setEnableInitialDiscontinuity(false).build()
                            outgoing.addMediaSource(source)
                        }else{
                            outgoing.addMediaItem(item.buildUpon().setClippingConfiguration(
                                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(bridge.nextStartMs).build()).build())
                        }
                        Log.i("StarsAutoMix","Single PCM bridge armed technique="+bridge.technique+" frames="+bridge.frames+" rate="+bridge.format.rate+" nextStart="+bridge.nextStartMs+" twoTempo="+(bridge.outgoing!=null)+" delayMs="+bridge.mixDelayMs)
                        while(player===outgoing && pendingBridge===bridge && generation==transitionGeneration){
                            if(!bridge.rendered && deckPosition(outgoing)>bridge.startMs+350L){
                                Log.w("StarsAutoMix","PCM bridge did not reach the sink; restoring the original queue")
                                failedTransitionPair=current.id to next.id
                                cancelTransition();return@launch
                            }
                            if(bridge.rendered && deckPosition(outgoing)>=bridge.startMs+bridge.mixDelayMs && outgoing.isPlaying && !smartMixActive){
                                smartMixActive=true
                                Log.i("StarsAutoMix","Single PCM mix started at "+deckPosition(outgoing))
                                onChanged?.invoke()
                            }
                            if(smartMixActive && !bridgePublished && outgoing.isPlaying &&
                                deckPosition(outgoing)>=bridge.displayHandoffMs){
                                val target=queue.next(true)
                                if(target?.current?.id==pendingId)publishBridgeDisplay(outgoing,checkNotNull(target),bridge)
                            }
                            delay(40)
                        }
                        return@launch
                    }
                    Log.i("StarsAutoMix","Single PCM bridge unavailable; retaining verified legacy transport")
                }
                // High-resolution output bypasses Sonic. A failed single-clock
                // preparation must not report a beat match or initiate ineffective
                // rate changes on a float AudioTrack.
                if(plan.kind==SmartTransitionKind.BeatMatch && deckGains[outgoing]?.format?.encoding==C.ENCODING_PCM_FLOAT){
                    plan=SmartTransitionPlan(SmartTransitionKind.Crossfade,
                        (plan.endMs-minOf(plan.durationMs,6000L)).coerceAtLeast(0L),plan.endMs,0L)
                    pendingPlan=plan;recoveryForCompletion=0L
                    Log.i("StarsAutoMix","Float/native bridge unavailable; ordinary crossfade, no smart mix badge")
                }
                // Decode the next track shortly before the transition; keep only one
                // playback decoder alive during the rest of the song.
                while (player === outgoing && outgoing.isPlaying &&
                    deckPosition(outgoing) < plan.startMs - 7000) delay(100)
                if (player !== outgoing || !outgoing.isPlaying) return@launch
                val deck = createDeck(false)
                deckForCompletion = deck
                pendingDeck = deck
                deck.playWhenReady = false
                val beatMatch = plan.kind == SmartTransitionKind.BeatMatch
                val incomingEnvelope = MixGainEnvelope(plan.incomingMs*1000L,plan.incomingEndMs*1000L,true,plan.intelligent,plan.technique,plan.energyBalance,plan.echoDelayMs)
                if (plan.overlaps) armDeckGain(deck,incomingEnvelope)
                val outgoingEnvelope = MixGainEnvelope(plan.startMs*1000L,plan.endMs*1000L,false,plan.intelligent,plan.technique,plan.energyBalance,plan.echoDelayMs)
                var gainArmed = false
                val preroll = plan.beatPreroll()
                val capture = BeatMixCapture(plan)
                val needsOutgoingRamp = beatMatch && kotlin.math.abs(plan.outgoingSpeed-1f)>.002f
                var actualRampStart = -1L
                var lastTempoUpdate = -1L
                var lastCaptureCorrection = -1L
                var lastCaptureError: Long? = null
                var beatDeckStarted = false
                var observedOverlapStartNs = 0L
                var observedOutgoingStart = 0L
                var observedIncomingStart = 0L
                // Arm tempo BEFORE preparing the incoming recording. For a
                // BeatMatch start in existing intro material before the anchor:
                // both the original PCM envelope and the actual AudioTrack
                // volume keep it inaudible until a real clock match is confirmed.
                if (beatMatch) deck.volume = 0f
                setDeckMedia(deck,next,preroll.incomingStartMs)
                if (beatMatch) applyMixTempo(deck,plan.incomingSpeed,true)
                deck.prepare()
                while ((player === outgoing && pendingDeck === deck) ||
                    (player === deck && fadingDeck === outgoing)) {
                    if (deck.playerError != null) break
                    if (!outgoing.isPlaying) {
                        if (outgoing.playbackState == Player.STATE_ENDED) break
                        // The fading deck keeps focus through the audible mix.
                        // Honor external focus loss even after metadata handoff.
                        if (player === deck && fadingDeck === outgoing &&
                            (!outgoing.playWhenReady || outgoing.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE)) {
                            requestPlaying(false)
                            return@launch
                        }
                        delay(40); continue
                    }
                    val position = deckPosition(outgoing)
                    if (!overlapStarted && (if (beatMatch) plan.missedBeatCapture(position) else plan.missedOverlapStart(position))) {
                        if (beatMatch) Log.i("StarsAutoMix","Beat capture rejected while incoming still muted; phaseErrorMs=$lastCaptureError")
                        break
                    }
                    if (beatMatch && !overlapStarted && position >= plan.tempoRampStartMs &&
                        deck.playbackState == Player.STATE_READY) {
                        // Output must be decoded PCM for pitch-preserving stretching.
                        if (deckGains[outgoing]?.pcmSupported != true || deckGains[deck]?.pcmSupported != true ||
                            deckGains[deck]?.format?.encoding==C.ENCODING_PCM_FLOAT) break
                        if (needsOutgoingRamp && actualRampStart < 0) {
                            // A seek or delayed decoder may leave insufficient time to
                            // approach tempo smoothly. Skip the match, not the song's intro.
                            if (plan.startMs-position < 850L) break
                            actualRampStart = position
                            Log.i("StarsAutoMix","Tempo ramp armed out=${plan.outgoingSpeed} in=${plan.incomingSpeed} pitch=1")
                        }
                        if (actualRampStart >= 0 && position >= plan.startMs-180L) {
                            // Settle the final Sonic update before both recordings
                            // are audible, then retain the shared tempo.
                            applyMixTempo(outgoing,plan.outgoingSpeed,true)
                        } else if (actualRampStart >= 0 &&
                            (lastTempoUpdate < 0 || position-lastTempoUpdate >= AudibleMixTempoStepMs)) {
                            val progress = (position-actualRampStart).toFloat()/(plan.startMs-actualRampStart).coerceAtLeast(1L)
                            applyMixTempo(outgoing,mixTempoRamp(1f,plan.outgoingSpeed,progress))
                            lastTempoUpdate = position
                        }
                    }
                    if (beatMatch && !overlapStarted) {
                        // Complete the outgoing ramp at the formal anchor even if
                        // the incoming deck is still in the brief, silent capture.
                        if (position >= plan.startMs) {
                            if (needsOutgoingRamp && actualRampStart<0) break
                            applyMixTempo(outgoing,plan.outgoingSpeed,true)
                        }
                        if (!beatDeckStarted && position >= preroll.outgoingTriggerMs &&
                            deck.playbackState == Player.STATE_READY) {
                            if (needsOutgoingRamp && actualRampStart<0) break
                            beatDeckStarted=true
                            deck.volume=0f // applyFallbackGain would unmute PCM decks.
                            deck.playWhenReady=true
                            Log.i("StarsAutoMix","Beat preroll started out=$position inStart=${preroll.incomingStartMs} trigger=${preroll.outgoingTriggerMs} silentWallMs=${preroll.silentWallMs}")
                        }
                        if (beatDeckStarted) {
                            val incomingPosition=deck.currentPosition
                            val errorMs=incomingPosition-plan.expectedIncomingPosition(position)
                            lastCaptureError=errorMs
                            val bothPlaying=deck.isPlaying && outgoing.isPlaying &&
                                deckGains[outgoing]?.pcmSupported==true && deckGains[deck]?.pcmSupported==true
                            val captured=capture.observe(position,incomingPosition,bothPlaying)
                            // Arm the outgoing gain only after pre-roll has found a
                            // reliable phase. Until then, the original stays intact.
                            if (capture.stablePhase && !gainArmed) {
                                // Final matched rate while incoming still silent.
                                applyMixTempo(deck,plan.incomingSpeed,true)
                                armDeckGain(outgoing,outgoingEnvelope)
                                gainArmed=true
                            }
                            if (captured) {
                                // Both clocks are actually advancing on the same
                                // beat and the formal overlap has begun. Commit
                                // without a seek, unmute, and latch the real badge.
                                applyMixTempo(outgoing,plan.outgoingSpeed,true)
                                applyMixTempo(deck,plan.incomingSpeed,true)
                                if(!gainArmed) { armDeckGain(outgoing,outgoingEnvelope); gainArmed=true }
                                overlapStarted=true
                                smartMixActive=true
                                deck.volume=1f
                                Log.i("StarsAutoMix","Beat sync captured out=$position in=$incomingPosition phaseErrorMs=$errorMs")
                                Log.i("StarsAutoMix","Overlap started ${plan.kind}, pcm=${deckGains[outgoing]?.pcmSupported}/${deckGains[deck]?.pcmSupported}, out=${outgoing.playbackParameters}, in=${deck.playbackParameters}")
                            } else if (bothPlaying && !capture.stablePhase && (lastCaptureCorrection<0 || position-lastCaptureCorrection>=SilentMixTempoStepMs)) {
                                // The incoming track is completely silent. Make
                                // a small, pitch-preserving rate correction rather
                                // than seeking and risking another decoder stall.
                                val correction=(-errorMs/1500f).coerceIn(-.07f,.07f)
                                applyMixTempo(deck,(plan.incomingSpeed + if(kotlin.math.abs(errorMs)>25L) correction else 0f)
                                    .coerceIn(.80f,1.20f))
                                lastCaptureCorrection=position
                            }
                        }
                    } else if (!beatMatch) {
                        // Preserve fixed and fallback crossfade behavior. Its gain
                        // envelopes are not a synchronized beat mix and show no badge.
                        if (plan.overlaps && !gainArmed && position >= plan.startMs-1400 &&
                            position <= plan.startMs+450 && deck.playbackState == Player.STATE_READY) {
                            armDeckGain(outgoing,outgoingEnvelope)
                            gainArmed = true
                        }
                        if (position >= plan.startMs && deck.playbackState == Player.STATE_READY) {
                            if (!plan.overlaps) {
                                if (plan.kind == SmartTransitionKind.TrimSilence && position >= plan.endMs) {
                                    queue.next(true)?.let { promoteDeck(outgoing,it) }
                                    return@launch
                                }
                            } else if (!overlapStarted && position <= plan.startMs+450) {
                                overlapStarted = true
                                val late=(position-plan.startMs).coerceAtLeast(0)
                                if (late>25) deck.seekTo(plan.incomingMs+plan.incomingMediaOffset(late))
                                if(!gainArmed) { armDeckGain(outgoing,outgoingEnvelope); gainArmed=true }
                                applyFallbackGain(deck,0f)
                                deck.playWhenReady=true
                                Log.i("StarsAutoMix","Overlap started ${plan.kind}, pcm=${deckGains[outgoing]?.pcmSupported}/${deckGains[deck]?.pcmSupported}, out=${outgoing.playbackParameters}, in=${deck.playbackParameters}")
                            }
                        }
                    }
                    if (overlapStarted) {
                        if (deck.playbackState == Player.STATE_ENDED || deck.playerError != null) break
                        // If the next decoder stalls before handoff, abandon the mix
                        // rather than continue fading the only audible track.
                        if (player === outgoing && !deck.isPlaying && position > plan.startMs+600) break
                        if (deck.isPlaying) {
                            val fraction = ((position-plan.startMs).toFloat()/plan.durationMs).coerceIn(0f,1f)
                            val gains = styledMixGains(fraction,plan.technique,plan.energyBalance,plan.intelligent)
                            applyFallbackGain(outgoing,gains.first)
                            applyFallbackGain(deck,gains.second)
                            if(plan.kind==SmartTransitionKind.AdaptiveMix && !smartMixActive &&
                                deckGains[outgoing]?.pcmSupported==true && deckGains[deck]?.pcmSupported==true){
                                smartMixActive=true;onChanged?.invoke()
                            }
                            if (beatMatch) {
                                // Rates were captured before opening the mute
                                // gate. Keep both steady while audible: every
                                // Sonic change drains the processor pipeline.
                                // Avoid vendor EQ reconfiguration and seeks.
                                val expected = plan.expectedIncomingPosition(position)
                                val errorMs = deck.currentPosition-expected
                                if (fraction >= .38f && fraction < .52f && observedOverlapStartNs == 0L) {
                                    observedOverlapStartNs = System.nanoTime()
                                    observedOutgoingStart = position
                                    observedIncomingStart = deck.currentPosition
                                }
                                if (observedOverlapStartNs > 0L && fraction >= .90f) {
                                    val elapsedMs=(System.nanoTime()-observedOverlapStartNs)/1_000_000.0
                                    if (elapsedMs>=350) {
                                        Log.i("StarsAutoMix","Tempo clocks out=${(position-observedOutgoingStart)/elapsedMs} in=${(deck.currentPosition-observedIncomingStart)/elapsedMs} phaseErrorMs=$errorMs")
                                        observedOverlapStartNs=-1L
                                    }
                                }
                            }
                            if (player === outgoing && fraction >= .5f && fraction < 1f) {
                                // Switch title, artwork, queue, progress and media session at
                                // the equal-gain point, not at the end of the audible mix.
                                val target = queue.next(true)
                                if (target != null && target.current?.id == pendingId) {
                                    pendingDeck = null
                                    pendingId = null
                                    pendingPlan = null
                                    fadingDeck = outgoing
                                    publishIncomingDeck(outgoing, deck, target, keepOutgoing = true)
                                    Log.i("StarsAutoMix","Mix display handoff ${target.current?.id}, fraction=$fraction, active=$smartMixActive")
                                }
                            }
                            if (fraction >= 1f) {
                                if (player === outgoing) queue.next(true)?.let { promoteDeck(outgoing,it) }
                                return@launch
                            }
                        }
                    }
                    delay(if (beatMatch && !overlapStarted && position >= preroll.outgoingTriggerMs-120L) 12L else 25L)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (error: Exception) { Log.w("StarsAutoMix","Transition unavailable",error) }
            finally {
                // If the title has already switched, finish the actual audio mix
                // before removing its indicator (even if the outgoing reaches EOF).
                if(pendingBridge!=null && player===outgoing) {
                    // A live bridge owns its appended item; handoff or cancellation clears it.
                } else if (generation == transitionGeneration && fadingDeck === outgoing && player === deckForCompletion) {
                    val incoming = checkNotNull(player)
                    fadingDeck = null
                    overlapStarted = false
                    outgoing.release()
                    // System audio focus is transferred only after the old
                    // fully faded deck has released its AudioTrack/focus.
                    incoming.setAudioAttributes(AudioAttributes.DEFAULT,true)
                    clearDeckGain(incoming)
                    transitionJob = null
                    finishMixedDeck(incoming, true, incoming.playbackParameters.speed, recoveryForCompletion)
                } else if (generation == transitionGeneration && pendingId == next.id && player === outgoing) {
                    if (outgoing.isPlaying) failedTransitionPair = current.id to next.id
                    pendingDeck?.release()
                    pendingDeck = null; pendingId = null; pendingPlan = null
                    overlapStarted = false
                    clearDeckGain(outgoing)
                    val speed = outgoing.playbackParameters.speed
                    transitionJob = null
                    smartMixActive = false
                    // A failed overlap must not leave the current recording at a
                    // changed tempo. Return from any partial ramp without a jump.
                    if (outgoing.isPlaying && kotlin.math.abs(speed-1f)>.002f)
                        finishMixedDeck(outgoing,true,speed,1_600L)
                    else applyMixTempo(outgoing,1f,true)
                }
            }
        }
    }

    private fun publishBridgeDisplay(active:ExoPlayer,target:PlaybackQueue,bridge:MixPcmBridge){
        if(bridgePublished || pendingBridge!==bridge)return
        val song=checkNotNull(target.current)
        val raw=deckPosition(active)
        val previous=bridge.outgoingPositionAt(raw)
        bridgePublished=true
        mutableQueue.value=history.transition(queue,target,previous).replenishAutoplay(mediaCatalog,reducedSongIds)
        retainedPosition=bridge.incomingPositionAt(raw)
        noteTrackStarted(song.id)
        externalSeekRevision++
        checkpoint(retainedPosition)
        Log.i("StarsAutoMix","Single PCM display handoff id="+song.id+" transport="+raw+
            " crossover="+bridge.displayHandoffMs+" incoming="+retainedPosition+" active="+smartMixActive)
        onChanged?.invoke()
    }

    /** A playlist item transition, not a second-player handoff. The clip
     * tag translates UI time back to the original file's media clock. */
    private fun completePcmBridge(active:ExoPlayer,target:PlaybackQueue){
        val song=checkNotNull(target.current)
        val bridge=checkNotNull(pendingBridge)
        val alreadyPublished=bridgePublished
        deckGains[active]?.bridge=null
        pendingBridge=null;pendingId=null;pendingPlan=null;bridgePublished=false
        transitionGeneration++
        transitionJob?.cancel();transitionJob=null
        smartMixActive=false
        overlapStarted=false
        failedTransitionPair=null
        if(!alreadyPublished)mutableQueue.value=history.transition(queue,target,queue.current?.durationMs ?: bridge.startMs+bridge.overlapMs)
            .replenishAutoplay(mediaCatalog,reducedSongIds)
        retainedPosition=deckPosition(active)
        if(active.currentMediaItemIndex>0)active.removeMediaItems(0,active.currentMediaItemIndex)
        if(!bridge.rendered || bridge.renderedThrough<bridge.frames-bridge.format.rate/20){
            Log.w("StarsAutoMix","Incomplete PCM bridge; restarting incoming song rather than skipping material")
            retainedPosition=0L
            prepare(song,active.playWhenReady,0L,recover=true)
            checkpoint(0);externalSeekRevision++;return
        }
        if(!alreadyPublished){
            noteTrackStarted(song.id)
            externalSeekRevision++
        }
        checkpoint(retainedPosition)
        Log.i("StarsAutoMix","Single PCM handoff "+song.id+" pos="+retainedPosition+" rendered="+bridge.rendered+" technique="+bridge.technique)
    }

    private fun promoteDeck(outgoing: ExoPlayer, target: PlaybackQueue): Boolean {
        val song = target.current ?: return false
        val deck = pendingDeck ?: return false
        if (pendingId != song.id || deck.playbackState != Player.STATE_READY || deck.playerError != null) return false
        val wasOverlap = overlapStarted
        val recoveryMs = pendingPlan?.tempoRecoveryMs ?: 0L
        // If an overlap could not start in time, do not skip the original intro
        // or retain the tempo we had prepared for the planned beat match.
        if (!wasOverlap) {
            if (pendingPlan?.overlaps == true) deck.seekTo(0L)
            applyMixTempo(deck,1f,true)
        }
        val previousSpeed = deck.playbackParameters.speed
        pendingDeck = null
        pendingId = null
        pendingPlan = null
        overlapStarted = false
        transitionGeneration++
        transitionJob?.cancel()
        transitionJob = null
        publishIncomingDeck(outgoing, deck, target, keepOutgoing = false)
        finishMixedDeck(deck, wasOverlap, previousSpeed, recoveryMs)
        return true
    }

    private fun publishIncomingDeck(outgoing: ExoPlayer, deck: ExoPlayer, target: PlaybackQueue, keepOutgoing: Boolean) {
        val song = checkNotNull(target.current)
        val position = deckPosition(outgoing)
        failedTransitionPair = null
        mutableQueue.value = history.transition(queue,target,position).replenishAutoplay(mediaCatalog, reducedSongIds)
        retainedPosition = deck.currentPosition
        mutablePlayer.value = deck
        prepared = true
        trackCheckpoints(false)
        if (!keepOutgoing) {
            outgoing.release()
            deck.setAudioAttributes(AudioAttributes.DEFAULT,true)
        }
        attachPrimaryListener(deck,song,true,alreadyNoted = true)
        if (!keepOutgoing) clearDeckGain(deck)
        deck.playWhenReady = true
        isPlaying = true
        noteTrackStarted(song.id)
        trackCheckpoints(deck.isPlaying)
        externalSeekRevision++
        checkpoint(deck.currentPosition)
        Log.i("StarsAutoMix","Handoff ${song.id}, pos=${deck.currentPosition}, fading=$keepOutgoing")
        onChanged?.invoke()
    }

    private fun finishMixedDeck(deck: ExoPlayer, wasOverlap: Boolean, previousSpeed: Float, recoveryMs: Long) {
        if(wasOverlap && kotlin.math.abs(previousSpeed-1f)>.002f){
            val recoveryDuration = recoveryMs.takeIf { it > 0 } ?: 2_400L
            tempoJob=scope.launch {
                try {
                    var elapsed = 0L
                    while (elapsed < recoveryDuration) {
                        delay(AudibleMixTempoStepMs)
                        if (player!==deck || !deck.playWhenReady) return@launch
                        // Buffering must not consume the recovery ramp.
                        if (!deck.isPlaying) continue
                        elapsed += AudibleMixTempoStepMs
                        applyMixTempo(deck,mixTempoRamp(previousSpeed,1f,elapsed.toFloat()/recoveryDuration))
                    }
                } finally {
                    if (tempoJob === kotlinx.coroutines.currentCoroutineContext()[Job]) {
                        if(player===deck){
                            deck.playbackParameters=PlaybackParameters.DEFAULT
                            smartMixActive=false
                            Log.i("StarsAutoMix","Mix finished after tempo recovery")
                        }
                        tempoJob=null
                        scheduleTransition()
                    }
                }
            }
        }else{
            deck.playbackParameters=PlaybackParameters.DEFAULT
            smartMixActive=false
            if (wasOverlap) Log.i("StarsAutoMix","Mix finished")
            scheduleTransition()
        }
        onChanged?.invoke()
    }

    companion object {
        private var instance: DevicePlayback? = null

        fun get(context: Context): DevicePlayback =
            instance ?: DevicePlayback(context.applicationContext).also { instance = it }
    }
}
