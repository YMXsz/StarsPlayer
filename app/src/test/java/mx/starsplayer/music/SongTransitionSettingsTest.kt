package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class SongTransitionSettingsTest {
    private val a=DeviceSong(1,"A",listOf("Artist"),90_000,1,"A",genre="Pop")
    private val b=DeviceSong(2,"B",listOf("Artist"),120_000,2,"B",genre="Pop")

    @Test fun defaultsAndSavedSelection(){
        assertTrue(SongTransitionSettings().enabled)
        assertEquals(SongTransitionStyle.Automatic,SongTransitionSettings().style)
        assertEquals(4,SongTransitionSettings().crossfadeSeconds)
        assertEquals(SongTransitionStyle.Crossfade,songTransitionStyleFromPreference("Crossfade"))
        assertEquals(SongTransitionStyle.Automatic,songTransitionStyleFromPreference("unknown"))
        assertEquals(1,SongTransitionSettings(crossfadeSeconds=0).normalized().crossfadeSeconds)
        assertEquals(12,SongTransitionSettings(crossfadeSeconds=99).normalized().crossfadeSeconds)
    }

    @Test fun fixedModeUsesExactSettingAndDoesNotSkipIntroOrStretch(){
        for(s in 1..12){
            val plan=planFixedCrossfade(a,b,false,s)
            assertEquals(SmartTransitionKind.Crossfade,plan.kind)
            assertEquals(s*1000L,plan.durationMs)
            assertEquals(90_000L,plan.endMs)
            assertEquals(0L,plan.incomingMs)
            assertEquals(1f,plan.incomingSpeed,0f)
        }
    }

    @Test fun albumSequenceAndSpokenAudioRemainUnmixed(){
        assertEquals(SmartTransitionKind.Gapless,planFixedCrossfade(a,b,true,4).kind)
        assertEquals(SmartTransitionKind.Gapless,planFixedCrossfade(a,b.copy(genre="Podcast"),false,4).kind)
        val tail=FloatArray(3600){if(it<3400).15f else 0f}
        val analysis=MixTrackAnalysis(MixSegment(0,tail,tail),MixSegment(54_000,tail,tail))
        assertEquals(SmartTransitionKind.Gapless,planSmartTransition(a,b.copy(genre="Podcast"),false,analysis,analysis).kind)
        assertEquals(SmartTransitionKind.Gapless,planFixedCrossfade(a.copy(durationMs=1200),b,false,4).kind)
        assertEquals(2000L,planFixedCrossfade(a,b.copy(durationMs=4000),false,12).durationMs)
    }
}