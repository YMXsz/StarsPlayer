package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.LruCache
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

internal data class AlbumDetailMetadata(
    val releaseDate: LocalDate? = null,
    val audioQuality: PlaybackAudioQuality? = null,
    val copyright: String? = null,
    val preparedPresentation: PreparedAlbumPresentation? = null,
)

private data class AlbumTagKey(val coverId: Long, val trackIds: List<Long>, val revision: Int)

private val albumTags = LruCache<AlbumTagKey, AlbumDetailMetadata>(128)
private val albumTagLocks = Array(32) { Mutex() }
/** Album headers show tiers, not numbers. Hi-res is the highest displayable tier. */
internal fun bestAlbumAudioQuality(current: PlaybackAudioQuality?, format: SourceAudioFormat?): PlaybackAudioQuality? {
    val candidate = format?.quality
    return when {
        current == PlaybackAudioQuality.HiResLossless || candidate == PlaybackAudioQuality.HiResLossless ->
            PlaybackAudioQuality.HiResLossless
        current == PlaybackAudioQuality.Lossless || candidate == PlaybackAudioQuality.Lossless ->
            PlaybackAudioQuality.Lossless
        else -> null
    }
}

private fun albumTagKey(album: HubGroup, revision: Int) =
    AlbumTagKey(album.cover.id, album.tracks.map(DeviceSong::id), revision)

internal fun cachedAlbumDetailMetadata(album: HubGroup, revision: Int): AlbumDetailMetadata? =
    albumTags.get(albumTagKey(album, revision))

/** Read and cache a complete snapshot, including when tags are absent. No bitmap work is on this path. */
internal suspend fun prepareAlbumDetailMetadata(
    context: Context,
    album: HubGroup,
    revision: Int,
): AlbumDetailMetadata {
    val key = albumTagKey(album, revision)
    albumTags.get(key)?.let { return it }
    val lock = albumTagLocks[(key.hashCode() and Int.MAX_VALUE) % albumTagLocks.size]
    return withContext(Dispatchers.IO) {
        lock.withLock {
            albumTags.get(key)?.let { return@withLock it }
            val mediaRoot = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            var audioQuality: PlaybackAudioQuality? = null
            var date: LocalDate? = null
            var copyright: String? = null
            for (track in (sequenceOf(album.cover) + album.tracks.asSequence()).distinctBy(DeviceSong::id)) {
                yield()
                val source = track.sourceAudioKey(revision)
                val known = if (audioQuality != PlaybackAudioQuality.HiResLossless) sourceAudioHeaders.get(source) else null
                if (known != null) audioQuality = bestAlbumAudioQuality(audioQuality, known.format)
                if (date == null || copyright == null || (audioQuality != PlaybackAudioQuality.HiResLossless && known == null)) {
                    val uri = ContentUris.withAppendedId(mediaRoot, track.id)
                    try {
                        context.contentResolver.openFileDescriptor(uri, "r")?.let { fd ->
                            ParcelFileDescriptor.AutoCloseInputStream(fd).use { stream ->
                                if (audioQuality != PlaybackAudioQuality.HiResLossless && known == null) {
                                    val checked = sourceAudioHeaders.load(source) {
                                        // Inspect source headers, not the Android MIME type, file name or tags.
                                        runCatching { CheckedSourceAudio(readSourceAudioFormat(stream.channel)) }.getOrNull()
                                    }
                                    audioQuality = bestAlbumAudioQuality(audioQuality, checked?.format)
                                }
                                if (date == null) date = runCatching { readEmbeddedReleaseDate(stream.channel) }.getOrNull()
                                if (copyright == null) copyright = readEmbeddedCopyright(stream.channel)
                            }
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // A missing/inaccessible track doesn't prevent inspecting the rest of the album.
                    }
                }
                if (date != null && copyright != null && audioQuality == PlaybackAudioQuality.HiResLossless) break
            }
            // Build only immutable presentation values on the existing IO worker;
            // the real page consumes this exact snapshot, not a hidden composition.
            val tracks = buildAlbumTrackPresentation(album.tracks, date, curated = false)
            val yearLabel = tracks.year?.let { context.resources.getString(R.string.album_year, it) }
            val formatLabel = audioQuality?.let { context.resources.getString(
                if (it == PlaybackAudioQuality.HiResLossless) R.string.playback_hi_res_lossless
                else R.string.playback_lossless)
            }
            val header = buildAlbumHeaderPresentation(tracks.genre, yearLabel, formatLabel)
            AlbumDetailMetadata(date, audioQuality, copyright, PreparedAlbumPresentation(tracks, header))
                .also { albumTags.put(key, it) }
        }
    }
}

/** Keep the source mounted until all of the destination's size-changing content is ready. */
internal suspend fun openWithPreparedAlbumMetadata(
    read: suspend () -> AlbumDetailMetadata,
    stillAtSource: () -> Boolean,
    open: (AlbumDetailMetadata) -> Unit,
) {
    val tags = read()
    if (stillAtSource()) open(tags)
}
