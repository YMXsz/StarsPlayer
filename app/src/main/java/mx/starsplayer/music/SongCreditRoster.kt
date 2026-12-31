package mx.starsplayer.music

import android.content.Context
import androidx.compose.runtime.*
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

internal data class CreditRosterPerson(val name: String, val roles: SongCreditRoleOverride)
internal data class CreditRosterSection(
    val id: String,
    val group: SongCreditGroup?,
    val title: String,
    val people: List<CreditRosterPerson>,
)
internal fun creditPersonIdentity(name: String) = name.trim().lowercase(Locale.ROOT)

internal fun creditToolbarShowsDone(editing: Boolean, menuReturningToSource: Boolean): Boolean =
    editing && !menuReturningToSource

internal fun defaultCreditRoster(
    credits: List<SongCredit>,
    legacy: (String, SongCreditGroup) -> SongCreditRoleOverride? = { _, _ -> null },
): List<CreditRosterSection> = SongCreditGroup.entries.mapNotNull { group ->
    val people = credits.filter { it.role.group == group }.groupBy { creditPersonIdentity(it.name) }
        .values.map { entries ->
            val name = entries.first().name
            val songwriter = entries.any { it.role == SongCreditRole.Songwriter && it.explicitRole == null }
            val ordered = entries.filterNot { it.role == SongCreditRole.Lyricist && it.explicitRole == null && songwriter }
                .sortedBy { when (it.role) {
                    SongCreditRole.Arranger -> 0
                    SongCreditRole.Songwriter -> 1
                    SongCreditRole.Composer -> 2
                    else -> 3
                } }
            CreditRosterPerson(name, legacy(name, group) ?: SongCreditRoleOverride(
                ordered.filter { it.explicitRole == null }.map { it.role }.distinct(),
                ordered.mapNotNull { it.explicitRole }.distinct(),
            ))
        }
    if (people.isEmpty()) null else CreditRosterSection(group.name, group, "", people)
}

private fun creditEncode(value: String) = URLEncoder.encode(value, "UTF-8")
private fun creditDecode(value: String) = URLDecoder.decode(value, "UTF-8")

// A full local roster is intentionally independent of DeviceSong and its media tags.
internal fun encodeCreditRoster(sections: List<CreditRosterSection>): String = buildString {
    append("v1")
    sections.forEach { section ->
        append("\nS\t").append(creditEncode(section.id)).append('\t')
            .append(section.group?.name ?: "-").append('\t').append(creditEncode(section.title))
        section.people.forEach { person ->
            append("\nP\t").append(creditEncode(person.name)).append('\t').append(creditEncode(person.roles.encode()))
        }
    }
}

internal fun decodeCreditRoster(encoded: String): List<CreditRosterSection>? = runCatching {
    val lines = encoded.split('\n')
    require(lines.firstOrNull() == "v1")
    val sections = mutableListOf<CreditRosterSection>()
    lines.drop(1).forEach { line ->
        val fields = line.split('\t')
        when (fields[0]) {
            "S" -> {
                require(fields.size == 4)
                val id = creditDecode(fields[1])
                val group = fields[2].takeUnless { it == "-" }?.let { SongCreditGroup.valueOf(it) }
                require(id.isNotBlank() && sections.none { it.id == id })
                sections += CreditRosterSection(id, group, creditDecode(fields[3]), emptyList())
            }
            "P" -> {
                require(fields.size == 3 && sections.isNotEmpty())
                val section = sections.last()
                val name = creditDecode(fields[1]).trim()
                require(name.isNotBlank() && section.people.none { creditPersonIdentity(it.name) == creditPersonIdentity(name) })
                val roles = SongCreditRoleOverride.decode(creditDecode(fields[2]), section.group)
                sections[sections.lastIndex] = section.copy(people = section.people + CreditRosterPerson(name, roles))
            }
            else -> error("Invalid roster")
        }
    }
    sections.toList()
}.getOrNull()

internal fun List<CreditRosterSection>.moveCredit(sectionId: String, name: String, direction: Int): List<CreditRosterSection> =
    map { section ->
        if (section.id != sectionId) section else {
            val from = section.people.indexOfFirst { creditPersonIdentity(it.name) == creditPersonIdentity(name) }
            val to = from + direction
            if (from !in section.people.indices || to !in section.people.indices) section
            else section.copy(people = section.people.toMutableList().apply { add(to, removeAt(from)) })
        }
    }

private fun CreditRosterSection.protectsMetadataPeople(): Boolean =
    group == SongCreditGroup.Performers || group == SongCreditGroup.Composition

internal fun List<CreditRosterSection>.protectedCredit(sectionId: String, name: String): CreditRosterPerson? =
    firstOrNull { it.id == sectionId && it.protectsMetadataPeople() }?.people
        ?.firstOrNull { creditPersonIdentity(it.name) == creditPersonIdentity(name) }

// Older snapshots could omit or rename metadata credits. Restore the original names,
// preserving all existing labels, relative order, and separately added people.
internal fun List<CreditRosterSection>.restoreProtectedCredits(
    defaults: List<CreditRosterSection>,
): List<CreditRosterSection> {
    var result = this
    defaults.filter { it.protectsMetadataPeople() }.forEach { base ->
        val existing = result.firstOrNull { it.id == base.id }
        if (existing == null) result = result + base
        else {
            val people = existing.people.map { saved ->
                val original = base.people.firstOrNull { creditPersonIdentity(it.name) == creditPersonIdentity(saved.name) }
                if (original == null) saved else saved.copy(name = original.name)
            }
            val missing = base.people.filter { original ->
                people.none { creditPersonIdentity(it.name) == creditPersonIdentity(original.name) }
            }
            result = result.map { if (it.id == base.id) it.copy(people = people + missing) else it }
        }
    }
    return result
}

internal fun List<CreditRosterSection>.removeCredit(
    sectionId: String, name: String, protected: List<CreditRosterSection> = emptyList(),
): List<CreditRosterSection> {
    if (protected.protectedCredit(sectionId, name) != null) return this
    return map { section -> if (section.id == sectionId)
        section.copy(people = section.people.filterNot { creditPersonIdentity(it.name) == creditPersonIdentity(name) })
        else section }
}

internal fun List<CreditRosterSection>.putCredit(
    sectionId: String, oldName: String?, person: CreditRosterPerson,
    protected: List<CreditRosterSection> = emptyList(),
): List<CreditRosterSection> =
    map { section ->
        if (section.id != sectionId || person.name.isBlank()) section else {
            val locked = oldName?.let { protected.protectedCredit(sectionId, it) }
            val name = locked?.name ?: person.name.trim()
            val old = oldName?.let(::creditPersonIdentity)
            val next = creditPersonIdentity(name)
            val people = section.people.toMutableList()
            val index = people.indexOfFirst { creditPersonIdentity(it.name) == old }
            if (people.indices.any { it != index && creditPersonIdentity(people[it].name) == next }) section
            else if (index >= 0) section.copy(people = people.apply { this[index] = person.copy(name = name) })
            else if (oldName == null) section.copy(people = people + person.copy(name = name))
            else section
        }
    }

internal class SongCreditRosterEditor(private val context: Context) {
    private val prefs = context.getSharedPreferences("stars_song_credit_rosters", Context.MODE_PRIVATE)
    private val legacy = context.getSharedPreferences("stars_song_credit_role_overrides", Context.MODE_PRIVATE)
    private val defaults = mutableMapOf<Long, List<CreditRosterSection>>()
    private val rawDefaults = mutableMapOf<Long, List<CreditRosterSection>>()
    private var resetRequested = false
    private var revision by mutableIntStateOf(0)
    var editingSongId by mutableStateOf<Long?>(null)
        private set
    var draft by mutableStateOf<List<CreditRosterSection>>(emptyList())
        private set
    private var initial: List<CreditRosterSection> = emptyList()
    private var pending: Long? = null

    fun automatic(songId: Long, credits: List<SongCredit>): List<CreditRosterSection> {
        // Reset clears legacy labels as well as the full snapshot; observe the revision
        // so the view reloads directly from metadata instead of a stale legacy cache.
        val observed = revision
        return defaultCreditRoster(credits) { name, group ->
            legacy.getString(songCreditRoleOverrideKey(songId, name, group), null)?.let {
                SongCreditRoleOverride.decode(it, group)
            }?.takeIf { it.common.isNotEmpty() || it.custom.isNotEmpty() }
        }
    }

    fun register(songId: Long, sections: List<CreditRosterSection>, raw: List<CreditRosterSection>) {
        defaults[songId] = sections
        rawDefaults[songId] = raw
        if (pending == songId) begin(songId)
    }

    fun sections(songId: Long, automatic: List<CreditRosterSection>): List<CreditRosterSection> {
        val observed = revision
        return if (editingSongId == songId) draft
        else prefs.getString(songId.toString(), null)?.let(::decodeCreditRoster)
            ?.restoreProtectedCredits(automatic) ?: automatic
    }

    fun begin(songId: Long) {
        if (editingSongId == songId) return
        finish()
        val source = defaults[songId]
        if (source == null) { pending = songId; return }
        pending = null
        resetRequested = false
        initial = sections(songId, source)
        draft = initial
        editingSongId = songId
    }

    fun finish() {
        pending = null
        val song = editingSongId ?: return
        if (resetRequested) {
            // Clearing the specific song restores automatic metadata on later scans.
            // If the user edits again after resetting, only that new roster is saved.
            val oldLabels = legacy.edit()
            legacy.all.keys.filter { it.startsWith("$song:") }.forEach(oldLabels::remove)
            oldLabels.apply()
            val record = prefs.edit()
            if (draft == rawDefaults[song]) record.remove(song.toString())
            else record.putString(song.toString(), encodeCreditRoster(draft))
            record.apply()
            revision++
        } else if (draft != initial) {
            prefs.edit().putString(song.toString(), encodeCreditRoster(draft)).apply()
            revision++
        }
        resetRequested = false
        editingSongId = null
        draft = emptyList()
        initial = emptyList()
    }

    fun resetPage() {
        val song = editingSongId ?: return
        val original = rawDefaults[song] ?: return
        draft = original
        resetRequested = true
    }

    fun cancel() {
        resetRequested = false
        pending = null
        editingSongId = null
        draft = emptyList()
        initial = emptyList()
    }

    fun leaveUnless(songId: Long?) {
        if (editingSongId != null && editingSongId != songId) finish()
        if (pending != songId) pending = null
    }

    fun addSection(title: String, group: SongCreditGroup?) {
        val name = title.trim()
        if (name.isBlank() || draft.any { it.title.equals(name, true) || (group != null && it.group == group) }) return
        draft = draft + CreditRosterSection(group?.name ?: UUID.randomUUID().toString(), group,
            if (group == null) name else "", emptyList())
    }

    private fun protectedDefaults(): List<CreditRosterSection> =
        rawDefaults[editingSongId].orEmpty()

    fun isProtected(sectionId: String, name: String, songId: Long? = editingSongId): Boolean =
        rawDefaults[songId].orEmpty().protectedCredit(sectionId, name) != null

    fun removeSection(sectionId: String) {
        if (protectedDefaults().any { it.id == sectionId && it.protectsMetadataPeople() }) return
        draft = draft.filterNot { it.id == sectionId }
    }

    fun put(sectionId: String, original: String?, person: CreditRosterPerson) {
        draft = draft.putCredit(sectionId, original, person, protectedDefaults())
    }

    fun remove(sectionId: String, name: String) {
        draft = draft.removeCredit(sectionId, name, protectedDefaults())
    }

    fun move(sectionId: String, name: String, direction: Int): Boolean {
        val next = draft.moveCredit(sectionId, name, direction)
        if (next == draft) return false
        draft = next
        return true
    }
}