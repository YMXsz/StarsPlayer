package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class SongCreditRosterTest {
    private val default = listOf(
        SongCredit("A", SongCreditRole.Performer),
        SongCredit("B", SongCreditRole.Performer),
        SongCredit("A", SongCreditRole.Lyricist),
        SongCredit("A", SongCreditRole.Composer),
        SongCredit("A", SongCreditRole.Songwriter),
    )

    @Test fun defaultsAndExistingOverridesArePreserved() {
        val saved = SongCreditRoleOverride(listOf(SongCreditRole.Composer, SongCreditRole.Arranger), listOf("Custom"))
        val roster = defaultCreditRoster(default) { name, group ->
            saved.takeIf { name == "A" && group == SongCreditGroup.Composition }
        }
        assertEquals(listOf("A", "B"), roster[0].people.map { it.name })
        assertEquals(saved, roster[1].people.single().roles)
        assertEquals(listOf(SongCreditRole.Songwriter, SongCreditRole.Composer),
            defaultCreditRoster(default)[1].people.single().roles.common)
    }

    @Test fun reorderingCannotCrossCategoriesAndDoesNotMutateMetadata() {
        val roster = defaultCreditRoster(default)
        val changed = roster.moveCredit("Performers", "B", -1)
        assertEquals(listOf("B", "A"), changed[0].people.map { it.name })
        assertEquals(roster[1], changed[1])
        assertEquals(changed, changed.moveCredit("Performers", "B", -1))
        assertEquals(changed, changed.moveCredit("Composition", "B", 1))
        assertEquals(listOf("A", "B"), roster[0].people.map { it.name })
    }

    @Test fun customSectionAndEditedPeopleRoundTripIncludingEmptySections() {
        val roster = defaultCreditRoster(default)
        val category = CreditRosterSection("custom-1", null, "Engineering", emptyList())
        val added = (roster + category).putCredit("custom-1", null,
            CreditRosterPerson("New Artist", SongCreditRoleOverride(emptyList(), listOf("Engineer", "Mix | /"))))
        val changed = added.putCredit("Performers", "B",
            CreditRosterPerson("Renamed", SongCreditRoleOverride(listOf(SongCreditRole.Vocalist), emptyList())))
        assertEquals(changed, decodeCreditRoster(encodeCreditRoster(changed)))
        assertEquals(roster + category, decodeCreditRoster(encodeCreditRoster(roster + category)))
        assertEquals(emptyList<CreditRosterSection>(), decodeCreditRoster(encodeCreditRoster(emptyList())))
        assertNull(decodeCreditRoster("bad"))
        assertEquals(changed, changed.putCredit("Performers", null, changed[0].people.first()))
    }

    @Test fun metadataArtistsAndAuthorsKeepNamesAndCannotBeRemoved() {
        val base = defaultCreditRoster(default + SongCredit("P", SongCreditRole.Producer))
        val editedRoles = SongCreditRoleOverride(listOf(SongCreditRole.Vocalist), emptyList())
        val edited = base.putCredit("Performers", "A", CreditRosterPerson("Renamed", editedRoles), base)
        assertEquals("A", edited[0].people.first().name)
        assertEquals(editedRoles, edited[0].people.first().roles)
        assertEquals(edited, edited.removeCredit("Performers", "A", base))
        assertEquals(edited, edited.removeCredit("Composition", "A", base))
        assertEquals(listOf("B", "A"), edited.moveCredit("Performers", "A", 1)[0].people.map { it.name })
        val added = edited.putCredit("Performers", null, CreditRosterPerson("New", editedRoles), base)
        assertEquals(edited, added.removeCredit("Performers", "New", base))
        assertTrue(edited.removeCredit("Production", "P", base).last().people.isEmpty())
        val outdated = base.removeCredit("Performers", "A").filterNot { it.group == SongCreditGroup.Composition }
        val restored = outdated.restoreProtectedCredits(base)
        assertEquals(listOf("B", "A"), restored.first().people.map { it.name })
        assertEquals(base[1], restored.first { it.group == SongCreditGroup.Composition })
    }

    @Test fun editingBodyCanStartWhileTheMenuStillOwnsItsMoreAnchor() {
        assertFalse(creditToolbarShowsDone(editing = false, menuReturningToSource = false))
        assertFalse(creditToolbarShowsDone(editing = true, menuReturningToSource = true))
        assertTrue(creditToolbarShowsDone(editing = true, menuReturningToSource = false))
        assertFalse(creditToolbarShowsDone(editing = false, menuReturningToSource = true))
    }
    @Test fun editMenuOnlyOccursOnCreditsPageAndBetweenSpecifiedActions() {
        val ordinary = songMenuCommands(true, false, true, true, false)
        assertFalse(SongMenuCommand.EditCredits in ordinary)
        val credits = songMenuCommands(true, false, true, true, false, showCredits = false, editCredits = true)
        val index = credits.indexOf(SongMenuCommand.EditCredits)
        assertEquals(SongMenuCommand.AddPlaylist, credits[index - 1])
        assertEquals(SongMenuCommand.InsertNext, credits[index + 1])
        assertFalse(SongMenuCommand.Credits in credits)
    }
}