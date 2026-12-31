package mx.starsplayer.music

import kotlin.math.*

internal const val MixFrameMs = 10
internal const val MixAnalysisWindowMs = 36_000L
internal enum class SmartTransitionKind { Gapless, TrimSilence, Crossfade, BeatMatch, AdaptiveMix }
internal enum class SongTransitionStyle { Automatic, Crossfade }

internal const val DefaultCrossfadeSeconds = 4
internal val CrossfadeSecondsRange = 1..12

internal data class SongTransitionSettings(
    val enabled: Boolean = true,
    val style: SongTransitionStyle = SongTransitionStyle.Automatic,
    val crossfadeSeconds: Int = DefaultCrossfadeSeconds,
) {
    fun normalized() = copy(crossfadeSeconds = crossfadeSeconds.coerceIn(CrossfadeSecondsRange))
}

internal fun songTransitionStyleFromPreference(value: String?): SongTransitionStyle =
    SongTransitionStyle.entries.firstOrNull { it.name == value } ?: SongTransitionStyle.Automatic

/** Fixed crossfade deliberately does not analyze tempo or skip the intro. */
internal fun planFixedCrossfade(
    outgoing: DeviceSong, incoming: DeviceSong, preserveAlbum: Boolean, seconds: Int,
): SmartTransitionPlan {
    val end = outgoing.durationMs.coerceAtLeast(0L)
    val noTransition = excludesSongTransitionGenre(outgoing,incoming)
    val overlap = minOf(seconds.coerceIn(CrossfadeSecondsRange)*1000L, end/2, incoming.durationMs/2)
    return if (preserveAlbum || noTransition || overlap < 1000L)
        SmartTransitionPlan(SmartTransitionKind.Gapless,end,end)
    else SmartTransitionPlan(SmartTransitionKind.Crossfade,end-overlap,end)
}
internal data class MixBeatGrid(val periodMs: Long, val anchorMs: Long, val confidence: Float, val meter: Int = 4) {
    fun atOrBefore(position: Long): Long = anchorMs + Math.floorDiv(position - anchorMs, periodMs) * periodMs
    fun atOrAfter(position: Long): Long = atOrBefore(position).let { if (it < position) it + periodMs else it }
}
internal data class MixSegment(val startMs: Long, val energy: FloatArray, val bass: FloatArray,
    val music: MixMusicFeatures? = null,val regions:List<MixRegionFeatures> = emptyList()) {
    /** Time-overlap and energy-weighted spectral evidence for one candidate. */
    fun features(from:Long,to:Long):MixMusicFeatures?{
        if(regions.isEmpty() || to<=from)return music
        var covered=0L
        var weight=0.0
        var tonal=0.0
        var mid=0.0
        var flux=0.0
        val chroma=DoubleArray(12)
        for(region in regions){
            val overlap=(min(to,region.endMs)-max(from,region.startMs)).coerceAtLeast(0L)
            if(overlap==0L || region.power<=0.0 || !region.power.isFinite())continue
            val w=region.power*overlap/(region.endMs-region.startMs).coerceAtLeast(1L)
            val f=region.features
            covered+=overlap;weight+=w
            tonal+=w*f.tonalStrength;mid+=w*f.midFraction;flux+=w*f.spectralFlux
            for(i in 0 until min(12,f.chroma.size))chroma[i]+=w*f.tonalStrength*f.chroma[i]
        }
        if(covered<(to-from)/2 || weight<=1e-9)return music
        val sum=chroma.sum().coerceAtLeast(1e-9)
        return MixMusicFeatures(FloatArray(12){(chroma[it]/sum).toFloat()},
            (tonal/weight).toFloat(),(mid/weight).toFloat(),(flux/weight).toFloat())
    }
    val endMs get() = startMs + energy.size * MixFrameMs
    private val gate get() = max(.0018f, (energy.maxOrNull() ?: 0f) * .012f)
    fun firstSound(): Long? {
        val threshold = gate
        return (0 until (energy.size - 2).coerceAtLeast(0)).firstOrNull { i ->
            energy[i] > threshold && energy[i + 1] > threshold && energy[i + 2] > threshold
        }?.let { startMs + it * MixFrameMs }
    }
    fun lastSound(): Long? {
        val threshold = gate
        return (energy.lastIndex downTo 2).firstOrNull { i ->
            energy[i] > threshold && energy[i - 1] > threshold && energy[i - 2] > threshold
        }?.let { min(endMs, startMs + (it + 3) * MixFrameMs) }
    }
    fun mean(from: Long, to: Long): Float {
        val a = ((from - startMs) / MixFrameMs).toInt().coerceIn(0, energy.size)
        val b = ((to - startMs) / MixFrameMs).toInt().coerceIn(a, energy.size)
        if (a == b) return 0f
        var total = 0f
        for (i in a until b) total += energy[i]
        return total / (b - a)
    }

    /** A tempo detected elsewhere in a 36-second analysis is not enough: at
     * least some attacks must actually follow its grid in the chosen overlap. */
    fun hasBeatCoverage(grid: MixBeatGrid, firstBeatMs: Long, beats: Long): Boolean {
        val from=((firstBeatMs-startMs)/MixFrameMs).toInt().coerceAtLeast(3)
        val end=((firstBeatMs+grid.periodMs*beats-startMs)/MixFrameMs).toInt().coerceAtMost(energy.lastIndex)
        if (end<=from) return false
        fun onset(i: Int): Float {
            if (i !in 3 until energy.size) return 0f
            val a=ln(1f+90f*energy[i])-ln(1f+90f*energy[i-3])
            val b=ln(1f+110f*bass[i])-ln(1f+110f*bass[i-3])
            return .42f*max(0f,a)+.58f*max(0f,b)
        }
        var peak=0f
        for (i in from..end) peak=max(peak,onset(i))
        if (peak<.025f) return false
        val gate=max(.025f,peak*.14f)
        var hits=0
        for (beat in 0L until beats) {
            val center=((firstBeatMs+beat*grid.periodMs-startMs)/MixFrameMs).toInt()
            val radius=(grid.periodMs/6/MixFrameMs).toInt().coerceIn(4,8)
            if ((center-radius..center+radius).any { onset(it)>=gate }) hits++
        }
        return hits*2>=beats
    }

    /** Autocorrelate positive spectral/envelope changes, then fit phase to the actual attacks. */
    fun beats(): MixBeatGrid? {
        if (energy.size < 650) return null
        val onset = FloatArray(energy.size)
        var avg = 0f
        for (i in 3 until energy.size) {
            val a = ln(1f + 90f * energy[i]); val b = ln(1f + 90f * energy[i - 3])
            val low = ln(1f + 110f * bass[i]); val oldLow = ln(1f + 110f * bass[i - 3])
            val v = max(0f, a - b) * .42f + max(0f, low - oldLow) * .58f
            avg += (v - avg) * .02f
            onset[i] = max(0f, v - avg * .65f)
        }
        val mass = onset.sum()
        if (mass < 1f || onset.count { it > .035f } < 10) return null
        fun correlation(lag: Int): Float {
            var ab = 0.0; var aa = 0.0; var bb = 0.0
            for (i in lag until onset.size) {
                val a = onset[i].toDouble(); val b = onset[i-lag].toDouble()
                ab += a*b; aa += a*a; bb += b*b
            }
            return if (aa * bb > 1e-10) (ab / sqrt(aa*bb)).toFloat() else 0f
        }
        var bestLag = 0; var best = 0f
        val scores = FloatArray(83)
        for (lag in 33..82) {
            val score = correlation(lag) * .7f + correlation(lag * 2) * .3f
            scores[lag] = score
            if (score > best) { best = score; bestLag = lag }
        }
        if (bestLag == 0 || best < .27f) return null
        // An actual 400-ms beat also correlates at 800 ms. Tiny edge effects
        // must not win the octave and make an incompatible 150 BPM song look
        // like a compatible 75 BPM song. Favor the shorter fundamental only if
        // its evidence is essentially as strong as the doubled period.
        if (bestLag >= 66) {
            val half = bestLag / 2
            val fundamental = ((half-1).coerceAtLeast(33)..(half+1))
                .maxByOrNull { scores[it] }
            if (fundamental != null && scores[fundamental] >= best*.97f) {
                bestLag = fundamental
                best = scores[fundamental]
            }
        }
        var bestPhase = 0; var phaseMass = 0f
        var maxTimingWeight = 0f
        for (phase in 0 until bestLag) {
            var score = 0f
            for (i in onset.indices) {
                val remainder = Math.floorMod(i - phase, bestLag)
                val distance = min(remainder, bestLag - remainder)
                if (distance <= 5) score += onset[i] * (1f - distance / 6f)
            }
            if (score > phaseMass) { phaseMass = score; bestPhase = phase }
        }
        maxTimingWeight = phaseMass / mass
        if (maxTimingWeight < .20f) return null
        // Prefer four beats unless a stable three-beat accent pattern has
        // substantially stronger evidence. Score per attack, not total count.
        fun accents(meter:Int): Pair<Int,Float> {
            val sums=FloatArray(meter); val counts=IntArray(meter)
            var beat=0; var i=bestPhase
            while(i<bass.size) {
                for(j in max(0,i-2)..min(bass.lastIndex,i+3)) sums[beat%meter]+=bass[j]
                counts[beat%meter]++;beat++;i+=bestLag
            }
            val means=FloatArray(meter){sums[it]/counts[it].coerceAtLeast(1)}
            val best=means.indices.maxByOrNull{means[it]} ?: 0
            return best to (means[best]/means.average().toFloat().coerceAtLeast(.00001f)-1f)
        }
        val four=accents(4)
        val three=accents(3)
        val meter=if(three.second>.20f && three.second>four.second+.13f) 3 else 4
        val bestBar=if(meter==3) three.first else four.first
        return MixBeatGrid(bestLag * MixFrameMs.toLong(),
            startMs + (bestPhase + bestBar * bestLag) * MixFrameMs,
            min(best, maxTimingWeight * 1.45f),meter)
    }
}

internal data class MixTrackAnalysis(val head: MixSegment, val tail: MixSegment)
/** The queue's source, not the individual track's album metadata, determines
 * album playback. Autoplay clears that source as it takes over. */
internal fun preserveAlbumSource(queue: PlaybackQueue, next: PlaybackQueue?): Boolean =
    queue.source?.kind == PlaybackSourceKind.Album &&
        next?.source?.kind == PlaybackSourceKind.Album && !next.autoplayStarted

internal fun excludesSongTransitionGenre(outgoing:DeviceSong,incoming:DeviceSong):Boolean =
    listOf(outgoing.genre,incoming.genre).any { genre ->
        listOf("classical","spoken","podcast","古典","有声","朗读","播客","朗诵").any { genre.contains(it,ignoreCase=true) }
    }

internal data class BeatMixTempo(val outgoingSpeed: Float, val incomingSpeed: Float, val periodMs: Double)

/** A shared target tempo splits the stretch between the recordings instead of
 * forcing the incoming song alone to match the outgoing song's original BPM.
 * Both ratios are bounded to preserve the original musical character. */
internal fun sharedBeatMixTempo(outgoingPeriodMs: Long, incomingPeriodMs: Long): BeatMixTempo? {
    if (outgoingPeriodMs <= 0 || incomingPeriodMs <= 0) return null
    val target = sqrt(outgoingPeriodMs.toDouble() * incomingPeriodMs)
    val outgoing = (outgoingPeriodMs / target).toFloat()
    val incoming = (incomingPeriodMs / target).toFloat()
    if (outgoing !in .88f..1.12f || incoming !in .88f..1.12f) return null
    return BeatMixTempo(outgoing, incoming, target)
}

// Media3's software Sonic playback-parameter change drains and rebuilds its
// audio processor pipeline. Use coarse, smoothly distributed steps during
// audible ramps, and keep the matched BPM fixed once the overlap is audible.
internal const val AudibleMixTempoStepMs = 400L
internal const val SilentMixTempoStepMs = 220L
internal fun mixTempoNeedsUpdate(current: Float, target: Float, exact: Boolean = false): Boolean =
    abs(current-target) >= if (exact) .00001f else .006f

internal fun mixTempoRamp(from: Float, to: Float, fraction: Float): Float {
    val x = fraction.coerceIn(0f, 1f)
    val eased = x*x*(3f-2f*x)
    return from + (to-from)*eased
}

internal data class SmartTransitionPlan(
    val kind: SmartTransitionKind,
    val startMs: Long,
    val endMs: Long,
    val incomingMs: Long = 0L,
    val incomingSpeed: Float = 1f,
    val outgoingSpeed: Float = 1f,
    val tempoRampStartMs: Long = startMs,
    val tempoRecoveryMs: Long = 0L,
    val technique: MixTechnique = MixTechnique.BeatBlend,
    val energyBalance:MixEnergyBalance=MixEnergyBalance(),
    val echoDelayMs:Long=380L,
) {
    val overlaps get() = kind == SmartTransitionKind.Crossfade || kind == SmartTransitionKind.BeatMatch || kind == SmartTransitionKind.AdaptiveMix
    val intelligent get() = kind==SmartTransitionKind.BeatMatch || kind==SmartTransitionKind.AdaptiveMix
    val durationMs get() = (endMs-startMs).coerceAtLeast(1)
    /** Gain envelopes and synchronization operate in the original media clocks.
     * The two media clocks advance at different speeds during the overlap. */
    fun incomingMediaOffset(outgoingMediaOffsetMs: Long): Long =
        signedIncomingOffset(outgoingMediaOffsetMs.coerceAtLeast(0L))
    private fun signedIncomingOffset(outgoingMediaOffsetMs: Long): Long =
        (outgoingMediaOffsetMs.toDouble()*incomingSpeed/outgoingSpeed).roundToLong()
    val incomingEndMs get() = incomingMs + incomingMediaOffset(durationMs)

    /** During pre-roll this can legitimately precede the formal incoming anchor. */
    fun expectedIncomingPosition(outgoingPositionMs: Long): Long =
        incomingMs + signedIncomingOffset(outgoingPositionMs-startMs)

    /** An overlap not yet started must not begin late or leave a deck retimed. */
    fun missedOverlapStart(positionMs: Long): Boolean = overlaps && positionMs > startMs + 450L

    /** Beat synchronization must be captured while the incoming deck is silent. */
    fun missedBeatCapture(positionMs: Long): Boolean =
        kind == SmartTransitionKind.BeatMatch && positionMs > startMs+300L

    fun beatPreroll(): BeatMixPreroll {
        val disabled = BeatMixPreroll(incomingMs,startMs,0L)
        if (kind != SmartTransitionKind.BeatMatch || incomingMs <= 0L) return disabled
        // Consume only existing, previously skipped intro material. Keep this
        // below the official anchor and at least 300 ms of wall time; allow
        // ~160 ms for an independently started Android audio track to advance.
        val mediaLead = min(incomingMs,(400.0*incomingSpeed).roundToLong())
        val silentWall = (mediaLead/incomingSpeed).roundToLong()
        if (silentWall < 300L) return disabled
        val outgoingLead = ((silentWall+160L)*outgoingSpeed).roundToLong()
        if (startMs < outgoingLead) return disabled
        return BeatMixPreroll(incomingMs-mediaLead,startMs-outgoingLead,silentWall)
    }

    /** Once synchronization is captured and audible, status is latched until
     * completion/cancellation; one transient clock observation is not a toggle. */
    fun hasSynchronizedBeatMix(phaseErrorMs: Long, wasActive: Boolean = false): Boolean =
        kind == SmartTransitionKind.BeatMatch && (wasActive || abs(phaseErrorMs) <= 90L)

    fun outgoingTempoAt(positionMs: Long): Float {
        val fraction = (positionMs-tempoRampStartMs).toFloat()/(startMs-tempoRampStartMs).coerceAtLeast(1L)
        return if (positionMs >= startMs) outgoingSpeed else mixTempoRamp(1f,outgoingSpeed,fraction)
    }
}

internal data class BeatMixPreroll(val incomingStartMs: Long, val outgoingTriggerMs: Long, val silentWallMs: Long)

/** Verify a real media clock is advancing, not merely playWhenReady. Three
 * successive on-grid samples at >=45ms spacing are required; startup stalls,
 * phase jumps and repeated observations cannot establish synchronization. */
internal class BeatMixCapture(private val plan: SmartTransitionPlan) {
    private var lastOut: Long? = null
    private var lastIn: Long = 0L
    private var stableSamples = 0
    var committed = false
        private set
    val stablePhase get() = stableSamples >= 3

    fun observe(outgoingMs: Long,incomingMs: Long,bothPlaying: Boolean): Boolean {
        if (committed) return true
        if (plan.kind != SmartTransitionKind.BeatMatch || plan.missedBeatCapture(outgoingMs)) return false
        if (!bothPlaying) {
            lastOut=null
            stableSamples=0
            return false
        }
        val error = incomingMs-plan.expectedIncomingPosition(outgoingMs)
        if (!plan.hasSynchronizedBeatMix(error)) stableSamples=0
        val previous=lastOut
        if (previous == null || outgoingMs < previous) {
            lastOut=outgoingMs
            lastIn=incomingMs
            stableSamples=0
            return false
        }
        val deltaOut=outgoingMs-previous
        if (deltaOut>=45L) {
            val deltaIn=incomingMs-lastIn
            val expectedDelta=plan.incomingMediaOffset(deltaOut)
            val advances=deltaIn>0 && deltaIn>=expectedDelta*.30f && deltaIn<=expectedDelta*2f+20L
            stableSamples=if(advances && plan.hasSynchronizedBeatMix(error)) stableSamples+1 else 0
            lastOut=outgoingMs
            lastIn=incomingMs
        }
        if (outgoingMs>=plan.startMs && stablePhase) committed=true
        return committed
    }
}

internal fun planSmartTransition(
    outgoing: DeviceSong, incoming: DeviceSong, preserveAlbum: Boolean,
    a: MixTrackAnalysis?, b: MixTrackAnalysis?,
): SmartTransitionPlan {
    val duration = outgoing.durationMs.coerceAtLeast(0L)
    fun gapless() = SmartTransitionPlan(SmartTransitionKind.Gapless, duration, duration)
    if (duration < 12_000 || incoming.durationMs < 12_000 || preserveAlbum ||
        excludesSongTransitionGenre(outgoing,incoming) || a == null || b == null) return gapless()
    val last = a.tail.lastSound()?.coerceIn(duration - min(duration, 5000L), duration) ?: return gapless()
    val first = b.head.firstSound()?.coerceIn(0, 5000) ?: return gapless()
    val genreA = outgoing.genre.trim().lowercase()
    val genreB = incoming.genre.trim().lowercase()
    val incompatible = genreA.isNotBlank() && genreB.isNotBlank() && genreA != genreB

    val outGrid = a.tail.beats()
    val inGrid = b.head.beats()
    // Genre tags alone do not establish compatibility (the same song can have
    // multiple tags). When tags disagree, require more compelling rhythm evidence.
    val confidenceFloor = if (incompatible) .46f else .30f
    if (outGrid != null && inGrid != null &&
        min(outGrid.confidence,inGrid.confidence) >= confidenceFloor && outGrid.meter == inGrid.meter) {
        val tempo = sharedBeatMixTempo(outGrid.periodMs,inGrid.periodMs)
        if (tempo != null) {
            val outEnd = outGrid.atOrBefore(last)
            val inStart = inGrid.atOrAfter(first)
            // Keep the usable ending almost intact. Align the bar accent as well
            // as the beat by choosing a 6–10-beat phrase nearest eight beats.
            val outEndBeat = Math.floorDiv(outEnd-outGrid.anchorMs,outGrid.periodMs)
            val inStartBeat = Math.floorDiv(inStart-inGrid.anchorMs,inGrid.periodMs)
            val meter = outGrid.meter.toLong()
            val musicalCandidates = if(a.tail.music!=null && b.head.music!=null)
                listOf(meter*8,meter*4,meter*2).flatMap{listOf(it,it-1,it+1)}.distinct() else (6L..10L).toList()
            val candidates = musicalCandidates.sortedWith(compareBy<Long> {
                Math.floorMod(outEndBeat-it-inStartBeat,meter) != 0L
            }.thenBy { if(a.tail.music!=null && b.head.music!=null) -it else abs(it-8L) })
            val feasible=ArrayList<Pair<Boolean,SmartTransitionPlan>>()
            if (last-outEnd < 850 && inStart-first <= 850) for (beats in candidates) {
                val overlap = beats*outGrid.periodMs
                val outStart = outEnd-overlap
                val wallOverlap = overlap/tempo.outgoingSpeed
                val incomingEnd = inStart+beats*inGrid.periodMs
                val maxOverlap=if(a.tail.music!=null && b.head.music!=null) 16_000f else 6500f
                if (outStart < duration-20_000 || outStart < 0 || wallOverlap !in 2600f..maxOverlap ||
                    incomingEnd >= incoming.durationMs || !a.tail.hasBeatCoverage(outGrid,outStart,beats) ||
                    !b.head.hasBeatCoverage(inGrid,inStart,beats)) continue
                val rampStart = (outStart-4*outGrid.periodMs).coerceAtLeast(a.tail.startMs).coerceAtLeast(0)
                if (outStart-rampStart < outGrid.periodMs*2) continue
                val plan=SmartTransitionPlan(
                    SmartTransitionKind.BeatMatch,outStart,outEnd,inStart,
                    incomingSpeed=tempo.incomingSpeed,outgoingSpeed=tempo.outgoingSpeed,
                    tempoRampStartMs=rampStart,
                    tempoRecoveryMs=(tempo.periodMs*8).roundToLong().coerceIn(2_400L,6_000L),
                    technique=chooseMixTechnique(a.tail,b.head,outStart,outEnd,inStart,incomingEnd,beats),
                    energyBalance=MixEnergyBalance(a.tail.mean(outStart,outEnd),b.head.mean(inStart,incomingEnd)),
                )
                val barAligned=Math.floorMod(outEndBeat-beats-inStartBeat,meter)==0L
                feasible+=barAligned to plan
            }
            // Keep bar-accent priority, then rank several valid overlap lengths
            // by their local envelopes instead of always selecting the longest.
            val aligned=feasible.filter{it.first}.ifEmpty{feasible}.map{it.second}
            selectMixWindow(a.tail,b.head,aligned)?.let{return it}
        }
    }
    // Beat matching is one optional technique, not a prerequisite for
    // intelligent mixing. Inspect actual ending/intro energy, tonality and
    // bands even when no reliable tempo was detected.
    val tailMean = a.tail.mean(max(0,last - 1800),last)
    val tailPeak = a.tail.energy.maxOrNull() ?: 0f
    val headMean = b.head.mean(first,first+1800)
    val headPeak = b.head.energy.maxOrNull() ?: 0f
    val quietTail = tailMean < tailPeak * .26f
    val quietHead = headMean < headPeak * .26f
    val meaningfulGate = max(.012f,tailPeak*.035f)
    var audibleEnd = last
    while (audibleEnd > duration-10_000 && a.tail.mean(audibleEnd-400,audibleEnd) < meaningfulGate) {
        audibleEnd -= 100
    }
    val fade = if (quietTail && quietHead) 8400L else 5600L
    val end = audibleEnd.coerceAtLeast(duration-10_000).coerceAtMost(last)
    if(a.tail.music!=null && b.head.music!=null && tailPeak>.012f && headPeak>.012f){
        val shortFade=when{
            !quietTail && !quietHead -> 3400L
            quietTail && quietHead -> 6000L
            else -> 4200L
        }
        // Regional evidence allows longer quiet but still audible musical
        // endings to survive. Only silence confirmed by lastSound is removed.
        val preserveEnding=a.tail.regions.isNotEmpty() && b.head.regions.isNotEmpty()
        val mixEnd=if(preserveEnding)last else end
        val inStart=first.coerceAtMost(2500L)
        val durations=if(preserveEnding)
            listOf(shortFade,shortFade-800L,shortFade+800L,shortFade-1600L,shortFade+1600L)
                .map{it.coerceIn(2600L,7600L)}.distinct()
            else listOf(shortFade)
        val feasible=ArrayList<SmartTransitionPlan>()
        for(candidateDuration in durations){
        val start=(mixEnd-candidateDuration).coerceAtLeast(0)
        val inEnd=inStart+mixEnd-start
        if(start<a.tail.startMs || inEnd>b.head.endMs || inEnd>=incoming.durationMs)continue
        val selected=chooseMixTechnique(a.tail,b.head,start,mixEnd,inStart,inEnd,0L)
        val outMusic=a.tail.features(start,mixEnd) ?: continue
        val inMusic=b.head.features(inStart,inEnd) ?: continue
        val keyA=outMusic.key();val keyB=inMusic.key()
        val conflictingKeys=keyA!=null && keyB!=null && !keyA.compatible(keyB)
        val rhythmicConflict=outGrid!=null && inGrid!=null &&
            (outGrid.meter!=inGrid.meter || sharedBeatMixTempo(outGrid.periodMs,inGrid.periodMs)==null)
        // Echo Out is one scored style, not the universal fallback. A
        // usable final repetition and room in the entrance are essential.
        val echoMaterial=a.tail.mean(max(start,mixEnd-1100L),max(start,mixEnd-200L))>tailPeak*.11f &&
            (outMusic.spectralFlux in .08f.. .55f || outMusic.tonalStrength>.30f) &&
            outMusic.midFraction<.62f
        val echoRoom=quietHead || (inMusic.midFraction<.56f && headMean<headPeak*.88f)
        val keyCompatible=keyA!=null && keyB!=null && keyA.compatible(keyB)
        val levelContrast=abs(tailMean-headMean)>max(tailMean,headMean)*.23f
        val bandContrast=abs(a.tail.bassShare(start,mixEnd)-b.head.bassShare(inStart,inEnd))>.18f
        val technique:MixTechnique?=when{
            selected==MixTechnique.VocalHandoff && !conflictingKeys && (!rhythmicConflict || quietHead || quietTail) -> selected
            selected==MixTechnique.BassSwap && (!rhythmicConflict || quietHead || quietTail) && !conflictingKeys -> selected
            selected==MixTechnique.FilterSweep && (quietHead || quietTail) -> selected
            !conflictingKeys && !rhythmicConflict && (keyCompatible || levelContrast || bandContrast || quietHead || quietTail) -> MixTechnique.EnergyBridge
            echoMaterial && echoRoom && (conflictingKeys || rhythmicConflict || !quietHead && !quietTail) -> MixTechnique.EchoOut
            else -> null
        }
        if(technique!=null){
            feasible+=SmartTransitionPlan(SmartTransitionKind.AdaptiveMix,start,mixEnd,inStart,technique=technique,
                energyBalance=MixEnergyBalance(a.tail.mean(start,mixEnd),b.head.mean(inStart,inEnd)),
                echoDelayMs=outGrid?.periodMs?.coerceIn(250L,800L) ?: 380L)
        }
        }
        selectMixWindow(a.tail,b.head,feasible)?.let{return it}
    }
    // No useful analysis: preserve strong endings and never manufacture a mix.
    if(!quietTail && !quietHead){
        return if(duration-last>=240 || first>=240)
            SmartTransitionPlan(SmartTransitionKind.TrimSilence,last,last,first.coerceAtMost(2500)) else gapless()
    }
    val fallbackEnd=if(a.tail.regions.isNotEmpty() && b.head.regions.isNotEmpty())last else end
    return SmartTransitionPlan(SmartTransitionKind.Crossfade, (fallbackEnd-fade).coerceAtLeast(0),fallbackEnd,first.coerceAtMost(2500))
}

/** Equal-power overlap, with headroom when correlated tracks sum. */
internal fun smartMixGains(progress: Float, reserveBeatHeadroom: Boolean = false): Pair<Float, Float> {
    val fraction = progress.coerceIn(0f,1f)
    // Smooth start and finish avoid audible gain steps.
    val t = fraction * fraction * (3f - 2f * fraction)
    val a = cos(t * PI.toFloat() / 2)
    val b = sin(t * PI.toFloat() / 2)
    val headroom = max(1f, a + b)
    // Independently clocked, retimed recordings can have slightly different
    // instantaneous gain phases; reserve ~1 dB around their shared peak.
    // Ordinary fixed/fallback crossfade and non-overlapping endpoints are unchanged.
    val reserve = if (reserveBeatHeadroom && fraction>0f && fraction<1f)
        1f-.12f*sin(fraction*PI.toFloat()) else 1f
    return a / headroom * reserve to b / headroom * reserve
}
