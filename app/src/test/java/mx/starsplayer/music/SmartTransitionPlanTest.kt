package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SmartTransitionPlanTest {
    private val first=DeviceSong(1,"Song 1",listOf("Artist"),90_000,1,"A",genre="Pop")
    private val second=DeviceSong(2,"Song 2",listOf("Artist"),120_000,2,"B",genre="Pop")

    private fun segment(start:Long,period:Int=50,phase:Int=0,quiet:Boolean=false):MixSegment{
        val e=FloatArray(3600){i->
            val t=(i+phase)%period
            val pulse=if(t<4) .5f*(1-t/4f) else .035f
            pulse * if(quiet && i>3300) .12f else 1f
        }
        return MixSegment(start,e,e.copyOf())
    }

    @Test fun regularAudioFindsBeatPeriodAndPhase(){
        val grid=segment(0).beats()
        assertNotNull(grid)
        assertTrue(abs(grid!!.periodMs-500)<=10)
        assertTrue(grid.confidence>=.30)
        assertTrue(abs(grid.atOrBefore(3010)-3000)<=50)
    }

    @Test fun preservesAlbumAndFallsBackWithoutAnalysis(){
        val analysis=MixTrackAnalysis(segment(0),segment(54_000))
        assertEquals(SmartTransitionKind.Gapless,planSmartTransition(first,second,true,analysis,analysis).kind)
        assertEquals(SmartTransitionKind.Gapless,planSmartTransition(first,second,false,null,null).kind)
    }

    @Test fun albumSourceBypassesMixingEvenWhenShuffled(){
        val a=first.copy(albumTrack=1)
        val b=second.copy(albumId=1,albumTrack=2)
        val c=second.copy(albumId=1,albumTrack=4)
        val album=PlaybackQueue().select(a,listOf(a,c),PlaybackQueueSource(PlaybackSourceKind.Album,"A"))
        assertTrue(preserveAlbumSource(album,album.next(true)))
        val shuffled=album.copy(shuffle=true)
        assertTrue(preserveAlbumSource(shuffled,shuffled.next(true)))
        val playlist=PlaybackQueue().select(a,listOf(a,b),PlaybackQueueSource(PlaybackSourceKind.Playlist,"P"))
        assertFalse(preserveAlbumSource(playlist,playlist.next(true)))
        val songs=PlaybackQueue().select(a,listOf(a,b))
        assertFalse(preserveAlbumSource(songs,songs.next(true)))
    }

    @Test fun autoplayTakeoverRestoresTransitionFromAlbum(){
        val a=first.copy(albumTrack=1)
        val c=second.copy(id=3,albumId=1,albumTrack=2)
        val album=PlaybackQueue().select(a,listOf(a,second),PlaybackQueueSource(PlaybackSourceKind.Album,"A"))
            .copy(autoplay=true,autoplayUpcoming=listOf(c))
        // Ordinary album tracks remain protected, even with autoplay preloaded.
        val last=checkNotNull(album.next(true))
        assertTrue(preserveAlbumSource(album,last))
        val takeover=checkNotNull(last.next(true))
        assertNull(takeover.source)
        assertTrue(takeover.autoplayStarted)
        assertFalse(preserveAlbumSource(last,takeover))
        assertEquals(SmartTransitionKind.Crossfade,planFixedCrossfade(second,c,false,4).kind)
    }

    @Test fun compatibleRhythmProducesBeatAlignedOverlap(){
        val a=MixTrackAnalysis(segment(0),segment(54_000))
        val b=MixTrackAnalysis(segment(0,51),segment(84_000,51))
        val plan=planSmartTransition(first,second,false,a,b)
        assertEquals(SmartTransitionKind.BeatMatch,plan.kind)
        assertTrue(plan.overlaps)
        assertEquals(1.02f,plan.incomingSpeed,.035f)
        assertTrue(plan.durationMs in 2600L..6500L)
    }

    @Test fun sharedTempoStretchesBothDecksAndMapsTheirMediaClocks(){
        val tempo=checkNotNull(sharedBeatMixTempo(500,600))
        assertTrue(tempo.outgoingSpeed < .98f)
        assertTrue(tempo.incomingSpeed > 1.02f)
        assertEquals(500.0/tempo.outgoingSpeed,600.0/tempo.incomingSpeed,.01)
        val a=MixTrackAnalysis(segment(0,50),segment(54_000,50))
        val b=MixTrackAnalysis(segment(0,60),segment(84_000,60))
        val plan=planSmartTransition(first,second,false,a,b)
        assertEquals(SmartTransitionKind.BeatMatch,plan.kind)
        assertEquals(tempo.outgoingSpeed,plan.outgoingSpeed,.005f)
        assertEquals(tempo.incomingSpeed,plan.incomingSpeed,.005f)
        assertTrue(plan.tempoRampStartMs < plan.startMs)
        assertTrue(plan.tempoRecoveryMs >= 2400)
        assertEquals(1f,plan.outgoingTempoAt(plan.tempoRampStartMs),.0001f)
        assertEquals(plan.outgoingSpeed,plan.outgoingTempoAt(plan.startMs),.0001f)
        assertTrue(abs(plan.incomingMediaOffset(500)-600L)<=1L)
        assertEquals(plan.incomingMs+plan.incomingMediaOffset(plan.durationMs),plan.incomingEndMs)
        assertTrue(plan.hasSynchronizedBeatMix(80))
        assertFalse(plan.hasSynchronizedBeatMix(130))
        assertTrue(plan.hasSynchronizedBeatMix(130,true))
        assertTrue(plan.hasSynchronizedBeatMix(220,true)) // committed status is latched
        assertTrue(plan.missedOverlapStart(plan.startMs+451L))
    }

    @Test fun tempoRampsAreSmoothReversibleAndBounded(){
        assertEquals(1f,mixTempoRamp(.91f,1f,1f),.00001f)
        assertEquals(.91f,mixTempoRamp(.91f,1f,0f),.00001f)
        assertEquals(1f,mixTempoRamp(1.08f,1f,2f),.00001f)
        assertEquals(.91f,mixTempoRamp(.91f,1f,-2f),.00001f)
        val samples=(0..100).map {mixTempoRamp(1f,.91f,it/100f)}
        assertTrue(samples.zipWithNext().all { (x,y)-> y<=x })
        assertTrue(abs(samples[1]-samples[0]) < abs(samples[50]-samples[49]))
        assertTrue(abs(samples[100]-samples[99]) < abs(samples[50]-samples[49]))
    }

    @Test fun wildlyDifferentTemposOrUnreliableLocalRhythmDoNotStretch(){
        assertNull(sharedBeatMixTempo(400,700))
        assertEquals(400L,checkNotNull(segment(0,40).beats()).periodMs)
        val a=MixTrackAnalysis(segment(0,40),segment(54_000,40))
        val b=MixTrackAnalysis(segment(0,70),segment(84_000,70))
        val fallback=planSmartTransition(first,second,false,a,b)
        assertNotEquals(SmartTransitionKind.BeatMatch,fallback.kind)
        assertEquals(1f,fallback.outgoingSpeed,.0001f)
        assertEquals(1f,fallback.incomingSpeed,.0001f)
        val tail=segment(54_000)
        val quietTail=tail.copy(energy=tail.energy.copyOf(),bass=tail.bass.copyOf())
        for (i in 2750 until quietTail.energy.size) {
            quietTail.energy[i]=.08f
            quietTail.bass[i]=.08f
        }
        val unreliable=planSmartTransition(first,second,false, a.copy(tail=quietTail),MixTrackAnalysis(segment(0),segment(84_000)))
        assertNotEquals(SmartTransitionKind.BeatMatch,unreliable.kind)
    }

    private fun realClockPlan() = SmartTransitionPlan(
        SmartTransitionKind.BeatMatch,157_713L,161_913L,570L,
        incomingSpeed=.91287094f,outgoingSpeed=1.0954452f,
        tempoRampStartMs=155_313L,tempoRecoveryMs=4_382L,
    )

    @Test fun prerollStartsInExistingIntroAndAccountsForAudioStartupLatency(){
        val plan=realClockPlan()
        val preroll=plan.beatPreroll()
        assertEquals(400L,preroll.silentWallMs)
        assertEquals(205L,preroll.incomingStartMs)
        assertEquals(157_100L,preroll.outgoingTriggerMs)
        assertTrue(preroll.incomingStartMs in 0L..plan.incomingMs)
        assertEquals(plan.incomingMs,plan.expectedIncomingPosition(plan.startMs))
        assertTrue(plan.expectedIncomingPosition(preroll.outgoingTriggerMs)<preroll.incomingStartMs)
        val noIntro=plan.copy(incomingMs=120L)
        assertEquals(noIntro.incomingMs,noIntro.beatPreroll().incomingStartMs)
        assertEquals(noIntro.startMs,noIntro.beatPreroll().outgoingTriggerMs)
        assertEquals(0L,noIntro.beatPreroll().silentWallMs)
    }

    @Test fun synchronizedCaptureRequiresAdvancingClocksAndLatchesThroughDrift(){
        val plan=realClockPlan()
        val capture=BeatMixCapture(plan)
        for (offset in listOf(-180L,-120L,-60L)) {
            val p=plan.startMs+offset
            assertFalse(capture.observe(p,plan.expectedIncomingPosition(p),true))
        }
        assertTrue(capture.observe(plan.startMs,plan.incomingMs,true))
        assertTrue(capture.committed)
        // Once audible after three valid phase observations, a transient 159-ms
        // drift cannot make the Smart Mix indicator disappear/reappear.
        val later=plan.startMs+1_000
        assertTrue(capture.observe(later,plan.expectedIncomingPosition(later)-159L,true))
        assertTrue(capture.committed)
    }

    @Test fun stalledOrOutOfPhaseIncomingNeverCommitsAndFallbackHasNoBadge(){
        val plan=realClockPlan()
        val stalled=BeatMixCapture(plan)
        for (i in -180L..300L step 60L)
            assertFalse(stalled.observe(plan.startMs+i,plan.incomingMs,true))
        assertFalse(stalled.committed)
        val late=BeatMixCapture(plan)
        for (i in -180L..300L step 60L) {
            val p=plan.startMs+i
            assertFalse(late.observe(p,plan.expectedIncomingPosition(p)-159L,true))
        }
        assertTrue(plan.missedBeatCapture(plan.startMs+301L))
        assertFalse(late.observe(plan.startMs+301L,plan.expectedIncomingPosition(plan.startMs+301L),true))
        val fallback=planFixedCrossfade(first,second,false,4)
        val ordinary=BeatMixCapture(fallback)
        for(i in 0L..300L step 60L)
            assertFalse(ordinary.observe(fallback.startMs+i,fallback.incomingMs+i,true))
        assertFalse(ordinary.committed)
        assertFalse(fallback.hasSynchronizedBeatMix(0,true))
    }

    @Test fun audibleTempoUpdatesAvoidTinyRepeatedSonicDrains(){
        assertTrue(AudibleMixTempoStepMs>=350L)
        assertTrue(SilentMixTempoStepMs>=200L)
        assertFalse(mixTempoNeedsUpdate(1f,1.002f))
        assertTrue(mixTempoNeedsUpdate(1f,1.01f))
        assertTrue(mixTempoNeedsUpdate(1f,1.002f,exact=true))
        assertFalse(mixTempoNeedsUpdate(1f,1f,exact=true))
    }

    @Test fun fixedCrossfadeNeverRetimesEitherRecording(){
        val fixed=planFixedCrossfade(first,second,false,4)
        assertEquals(SmartTransitionKind.Crossfade,fixed.kind)
        assertEquals(1f,fixed.outgoingSpeed,.0001f)
        assertEquals(1f,fixed.incomingSpeed,.0001f)
        assertEquals(4_000L,fixed.incomingMediaOffset(fixed.durationMs))
        assertEquals(0L,fixed.tempoRecoveryMs)
        assertFalse(fixed.hasSynchronizedBeatMix(0,true))
        assertFalse(fixed.missedOverlapStart(fixed.startMs+450L))
        assertTrue(fixed.missedOverlapStart(fixed.startMs+451L))
    }

    @Test fun silenceAndSteadyTonesDoNotInventBeatMatching(){
        val head=FloatArray(3600){if(it<70)0f else .12f}
        val tail=FloatArray(3600){if(it>=3490)0f else .12f}
        val a=MixTrackAnalysis(MixSegment(0,head,head),MixSegment(54_000,tail,tail))
        val b=MixTrackAnalysis(MixSegment(0,head,head),MixSegment(84_000,tail,tail))
        assertNull(a.tail.beats())
        val plan=planSmartTransition(first,second,false,a,b)
        assertEquals(SmartTransitionKind.TrimSilence,plan.kind)
        assertTrue(plan.incomingMs>=650)
        assertTrue(plan.endMs<90_000)
    }

    private fun spectralFixture(mid:Float=.70f):MixMusicFeatures =
        MixMusicFeatures(floatArrayOf(1f,0f,.3f,0f,.8f,.3f,0f,.8f,0f,.2f,0f,.1f),.65f,mid,.2f)

    private fun regions(start:Long,music:MixMusicFeatures)=
        (0 until 18).map{MixRegionFeatures(start+it*2000L,start+(it+1)*2000L,music,1.0)}

    @Test fun localSpectrumMeasuresChangingBandsInTheSameFftPass(){
        val rate=11025
        val analysis=MixSpectrumAnalysis(rate)
        repeat(rate*4){i->
            val frequency=if(i<rate*2)100.0 else 1000.0
            analysis.accept((.3*sin(2*PI*frequency*i/rate)).toFloat(),i*1000L/rate)
        }
        val bins=analysis.localFeatures()
        assertEquals(2,bins.size)
        assertTrue(bins.first().features.midFraction<.15f)
        assertTrue(bins.last().features.midFraction>.85f)
        assertTrue(analysis.finish()!!.midFraction in .30f.. .70f)
    }

    @Test fun overlapTechniqueUsesLocalBandsRatherThanUnrelatedEarlierSections(){
        val global=spectralFixture(.20f)
        val local=spectralFixture(.75f)
        val energy=FloatArray(3600){.12f}
        val bass=FloatArray(3600){.02f}
        val a=MixSegment(54000L,energy,bass,global,regions(54000L,local))
        val b=MixSegment(0L,energy,bass,global,regions(0L,local))
        assertEquals(MixTechnique.VocalHandoff,chooseMixTechnique(a,b,84000,90000,0,6000,0))
        assertNotEquals(MixTechnique.VocalHandoff,chooseMixTechnique(a.copy(regions=emptyList()),
            b.copy(regions=emptyList()),84000,90000,0,6000,0))
    }

    @Test fun candidateRankingAvoidsSimultaneousStrongMidbandAttacks(){
        val music=spectralFixture()
        val aEnergy=FloatArray(3600){i->if(54000L+i*10L in 86970L..87710L).8f else .025f}
        val bEnergy=FloatArray(3600){i->if(i*10L in 1870L..2440L).7f else .025f}
        val a=MixSegment(54000,aEnergy,FloatArray(3600){aEnergy[it]*.32f},music,regions(54000,music))
        val b=MixSegment(0,bEnergy,FloatArray(3600){bEnergy[it]*.32f},music,regions(0,music))
        fun plan(length:Long)=SmartTransitionPlan(SmartTransitionKind.BeatMatch,90000-length,90000,0,
            energyBalance=MixEnergyBalance(a.mean(90000-length,90000),b.mean(0,length)))
        val nominal=plan(4800);val staggered=plan(5600)
        assertTrue(mixWindowPenalty(a,b,staggered)+.04<mixWindowPenalty(a,b,nominal))
        assertEquals(staggered,selectMixWindow(a,b,listOf(nominal,staggered)))
        assertEquals(nominal,selectMixWindow(a.copy(regions=emptyList()),b,listOf(nominal,staggered)))
        assertEquals(nominal.endMs,staggered.endMs)
        assertEquals(nominal.incomingMs,staggered.incomingMs)
    }

    @Test fun adaptiveWindowDoesNotDiscardLongQuietButAudibleFade(){
        val music=spectralFixture(.35f)
        val tail=FloatArray(3600){i->
            if(i<2400).25f else (.004f+.246f*(1-(i-2400)/1199f).pow(3))
        }
        val head=FloatArray(3600){i->if(i<70)0f else .12f}
        val a=MixSegment(54000,tail,FloatArray(3600){tail[it]*.20f},music,regions(54000,music))
        val b=MixSegment(0,head,FloatArray(3600){head[it]*.20f},music,regions(0,music))
        val plan=planSmartTransition(first,second,false,MixTrackAnalysis(b,a),MixTrackAnalysis(b,a))
        assertEquals(SmartTransitionKind.AdaptiveMix,plan.kind)
        assertEquals(90000L,plan.endMs)
        assertTrue(plan.incomingMs<=700L)
        assertTrue(plan.durationMs in 2600..7600)
        assertEquals(1f,plan.incomingSpeed,0f)
    }

    @Test fun totalGainDoesNotClipAndEndpointsAreExact(){
        assertEquals(1f,smartMixGains(0f).first,.0001f)
        assertEquals(1f,smartMixGains(1f).second,.0001f)
        for(i in 0..100){
            val (a,b)=smartMixGains(i/100f)
            assertTrue(a>=-.000001f && b>=-.000001f)
            assertTrue(a+b<=1.00001f)
        }
    }
}
