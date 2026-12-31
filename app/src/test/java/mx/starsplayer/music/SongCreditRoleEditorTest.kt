package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SongCreditRoleEditorTest {
    @Test fun overridesPreserveMultipleCommonAndCustomLabels() {
        val value = SongCreditRoleOverride(listOf(SongCreditRole.Vocalist, SongCreditRole.Conductor),
            listOf("钢琴", "Guitar | Rhythm", "Sound + FX"))
        assertEquals(value, SongCreditRoleOverride.decode(value.encode(), SongCreditGroup.Performers))
    }

    @Test fun keysSeparateSongsAndGroupsWithoutSplittingArtistCaseVariants() {
        val a = songCreditRoleOverrideKey(1L, "HOYO-MiX", SongCreditGroup.Performers)
        assertEquals(a, songCreditRoleOverrideKey(1L, "hoyo-mix", SongCreditGroup.Performers))
        assertNotEquals(a, songCreditRoleOverrideKey(2L, "HOYO-MiX", SongCreditGroup.Performers))
        assertNotEquals(a, songCreditRoleOverrideKey(1L, "HOYO-MiX", SongCreditGroup.Composition))
    }

    @Test fun customTagsAcceptChineseAndLatinSeparators() {
        assertEquals(listOf("钢琴", "吉他", "Backing vocals"), parseCustomCreditRoles(" 钢琴、吉他，Backing vocals; 钢琴 "))
    }
}