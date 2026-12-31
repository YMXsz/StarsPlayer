package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class CreditRosterDropSlotsTest {
    @Test fun variableHeightRowsShiftByLiftedHeightAndStayWithinSection() {
        val down = CreditRosterDropSlots(listOf(40, 68, 52), 0)
        assertEquals(0, down.target(-100f))
        assertEquals(2, down.target(1000f))
        assertEquals(68, down.destination(1))
        assertEquals(120, down.destination(2))
        assertEquals(-40, down.shift(1, 2))
        assertEquals(-40, down.shift(2, 2))
        val up = CreditRosterDropSlots(listOf(40, 68, 52), 2)
        assertEquals(0, up.destination(0))
        assertEquals(52, up.shift(0, 0))
        assertEquals(52, up.shift(1, 0))
        assertEquals(0, up.shift(0, 1))
        assertEquals(108, up.maxTop)
    }

    @Test fun conductorIsNotAnArtistPresetButActualConductorCreditSurvives() {
        assertFalse(SongCreditRole.Conductor in creditRosterRoleChoices(SongCreditGroup.Performers, emptyList()))
        assertTrue(SongCreditRole.Artist in creditRosterRoleChoices(SongCreditGroup.Performers, emptyList()))
        assertTrue(SongCreditRole.Conductor in creditRosterRoleChoices(SongCreditGroup.Performers, listOf(SongCreditRole.Conductor)))
        assertEquals(listOf(SongCreditRole.Conductor), defaultCreditRoster(listOf(SongCredit("Real conductor", SongCreditRole.Conductor))).single().people.single().roles.common)
    }
}