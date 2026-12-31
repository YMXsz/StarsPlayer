package mx.starsplayer.music

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** Explicitly opt-in, read-only real-library verification. It runs the same
 * analysis and planner as normal playback, without opening a player, accessing
 * the playback service, changing the queue, requesting permissions, exporting
 * audio, or reading lyrics. Ordinary instrumentation suites skip this probe. */
@RunWith(AndroidJUnit4::class)
class SmartMixProbeTest {
    private data class Analyzed(val song: DeviceSong, val analysis: MixTrackAnalysis)
    private data class Match(val out: Analyzed, val incoming: Analyzed, val plan: SmartTransitionPlan)

    @Test fun probeLocalBeatMatches() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Explicitly set instrumentation argument probe=true", args.getString("probe") == "true")
        val context = instrumentation.targetContext
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        assumeTrue("The app must already have permission to read local music",
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)

        fun report(message: String) {
            Log.i("StarsMixProbe", message)
            instrumentation.sendStatus(2, Bundle().apply { putString("stream", "\n$message\n") })
        }

        val limit = (args.getString("probe_limit")?.toIntOrNull() ?: 12).coerceIn(8,12)
        val ids = args.getString("probe_ids").orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }.distinct()
        val catalog = readCatalog(context).filterNot { excludesSongTransitionGenre(it,it) }
        val preferred = catalog.filter { it.durationMs in 45_000L..480_000L }
        val pool = (preferred + catalog).distinctBy { it.id }
        if (pool.isEmpty()) {
            report("No eligible local MediaStore tracks; no audio analyzed.")
            return@runBlocking
        }
        val ranked = pool.sortedWith(compareByDescending<DeviceSong> { rhythmScore(it.genre) }
            .thenByDescending { it.durationMs in 45_000L..480_000L }
            .thenBy { it.albumId }.thenBy { it.id })
        val selected = mutableListOf<DeviceSong>()
        for (id in ids) ranked.firstOrNull { it.id == id }?.let { if (selected.size < limit) selected += it }
        for (track in ranked) {
            if (selected.size >= limit) break
            if (selected.none { it.id == track.id || sameAlbum(it,track) }) selected += track
        }
        for (track in ranked) {
            if (selected.size >= limit) break
            if (selected.none { it.id == track.id }) selected += track
        }

        report("Read-only probe: analyzing ${selected.size} eligible tracks; no playback or library changes.")
        val analyzed = mutableListOf<Analyzed>()
        for (track in selected) {
            val analysis = analyzeMixTrack(context,track)
            if (analysis == null) {
                report("ANALYSIS_UNAVAILABLE id=${track.id} title=${track.title}")
                continue
            }
            analyzed += Analyzed(track,analysis)
            val head = analysis.head.beats()
            val tail = analysis.tail.beats()
            report("ANALYZED id=${track.id} title=${track.title} albumId=${track.albumId} genre=${track.genre} head=${head?.periodMs}/${head?.confidence} tail=${tail?.periodMs}/${tail?.confidence}")
        }

        val outcomes = linkedMapOf<SmartTransitionKind,Int>()
        val matches = mutableListOf<Match>()
        for (out in analyzed) for (incoming in analyzed) {
            if (out.song.id == incoming.song.id || sameAlbum(out.song,incoming.song) ||
                excludesSongTransitionGenre(out.song,incoming.song)) continue
            val plan = planSmartTransition(out.song,incoming.song,false,out.analysis,incoming.analysis)
            outcomes[plan.kind] = (outcomes[plan.kind] ?: 0) + 1
            if (plan.kind == SmartTransitionKind.BeatMatch) matches += Match(out,incoming,plan)
        }
        report("RESULT analyzed=${analyzed.size} candidateOutcomes=$outcomes realBeatMatches=${matches.size}")
        for (match in matches.sortedByDescending { abs(it.plan.outgoingSpeed-1f)+abs(it.plan.incomingSpeed-1f) }.take(12)) {
            val p=match.plan
            report("BEAT_MATCH outId=${match.out.song.id} outTitle=${match.out.song.title} inId=${match.incoming.song.id} inTitle=${match.incoming.song.title} rampStart=${p.tempoRampStartMs} start=${p.startMs} end=${p.endMs} incomingMs=${p.incomingMs} outSpeed=${p.outgoingSpeed} inSpeed=${p.incomingSpeed} recoveryMs=${p.tempoRecoveryMs}")
        }
        if (matches.isEmpty()) report("No BeatMatch was identified in this sample; this does not establish actual dual-deck tempo playback.")
    }

    private fun sameAlbum(a: DeviceSong,b: DeviceSong): Boolean =
        if(a.albumId>0 && b.albumId>0) a.albumId==b.albumId
        else a.album.isNotBlank() && b.album.isNotBlank() && a.album.equals(b.album,true)

    private fun rhythmScore(genre: String): Int {
        val text = genre.lowercase()
        return when {
            listOf("dance","electronic","house","disco","techno","edm","hip hop","rap","电子","舞曲","说唱").any { it in text } -> 3
            listOf("pop","rock","流行","摇滚","r&b","soul").any { it in text } -> 2
            else -> 1
        }
    }

    private fun readCatalog(context: Context): List<DeviceSong> {
        val m=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cols=arrayOf(MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,MediaStore.Audio.Media.ALBUM_ID,MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DATE_ADDED)
        val genreColumn=MediaStore.Audio.Media.GENRE
        val selection="${MediaStore.Audio.Media.IS_MUSIC}!=0 AND ${MediaStore.Audio.Media.DURATION}>=12000 AND ${MediaStore.Audio.Media.DURATION}<=600000"
        fun query(projection:Array<String>) = context.contentResolver.query(m,projection,selection,null,
            "${MediaStore.Audio.Media._ID} ASC")
        val cursor=try {query(cols+genreColumn)} catch (_:IllegalArgumentException) {query(cols)}
        return cursor?.use { c ->
            fun value(column:String)=c.getColumnIndexOrThrow(column)
            fun string(column:String)=c.getString(value(column)).orEmpty()
            fun long(column:String)=c.getLong(value(column))
            val genreIndex=c.getColumnIndex(genreColumn)
            buildList {
                while(c.moveToNext()) add(DeviceSong(
                    id=long(MediaStore.Audio.Media._ID),
                    title=string(MediaStore.Audio.Media.TITLE),
                    artists=listOf(string(MediaStore.Audio.Media.ARTIST)),
                    durationMs=long(MediaStore.Audio.Media.DURATION),
                    albumId=long(MediaStore.Audio.Media.ALBUM_ID),
                    album=string(MediaStore.Audio.Media.ALBUM),
                    dateAdded=long(MediaStore.Audio.Media.DATE_ADDED),
                    genre=if(genreIndex>=0)c.getString(genreIndex).orEmpty() else "",
                ))
            }
        }.orEmpty()
    }
}