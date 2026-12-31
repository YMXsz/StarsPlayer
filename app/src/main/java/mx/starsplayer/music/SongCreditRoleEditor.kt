package mx.starsplayer.music

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonLayout
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/** Overrides belong to one credit group in one song, never to the artist identity or source file. */
internal fun songCreditRoleOverrideKey(songId: Long, name: String, group: SongCreditGroup) =
    songId.toString() + ":" + group.name + ":" + name.trim().lowercase(Locale.ROOT)

internal data class SongCreditRoleOverride(
    val common: List<SongCreditRole>,
    val custom: List<String>,
) {
    fun encode(): String = (common.distinct().map { "r:" + it.name } +
        custom.map(String::trim).filter(String::isNotEmpty).distinct().map { "t:" + URLEncoder.encode(it, "UTF-8") })
        .joinToString("|")

    companion object {
        fun decode(value: String, group: SongCreditGroup?): SongCreditRoleOverride {
            val roles = mutableListOf<SongCreditRole>()
            val labels = mutableListOf<String>()
            value.split('|').forEach { entry ->
                when {
                    entry.startsWith("r:") -> SongCreditRole.entries.firstOrNull {
                        it.name == entry.drop(2) && it.group == group
                    }?.let(roles::add)
                    entry.startsWith("t:") -> runCatching { URLDecoder.decode(entry.drop(2), "UTF-8") }
                        .getOrNull()?.trim()?.takeIf(String::isNotEmpty)?.let(labels::add)
                }
            }
            return SongCreditRoleOverride(roles.distinct(), labels.distinct())
        }
    }
}

internal fun parseCustomCreditRoles(text: String): List<String> =
    text.split(Regex("[,，、;；\\n]+")).map(String::trim).filter(String::isNotEmpty).distinct()

internal fun SongCreditRole.editorStringId(): Int = when (this) {
    SongCreditRole.Artist -> R.string.song_credit_artist
    SongCreditRole.Performer -> R.string.song_credit_performer
    SongCreditRole.Vocalist -> R.string.song_credit_vocal
    SongCreditRole.Harmony -> R.string.song_credit_harmony
    SongCreditRole.Conductor -> R.string.song_credit_conductor
    SongCreditRole.Composer -> R.string.song_credit_composer
    SongCreditRole.Lyricist -> R.string.song_credit_lyricist
    SongCreditRole.Songwriter -> R.string.song_credit_songwriter
    SongCreditRole.Arranger -> R.string.song_credit_arranger
    SongCreditRole.Producer -> R.string.song_credit_producer
    SongCreditRole.Engineer -> R.string.song_credit_engineer
    SongCreditRole.Mixer -> R.string.song_credit_mixer
    SongCreditRole.MasteringEngineer -> R.string.song_credit_mastering
    SongCreditRole.Remixer -> R.string.song_credit_remixer
    SongCreditRole.Other -> R.string.song_credit_other
}

internal fun songCreditRoleChoices(group: SongCreditGroup): List<SongCreditRole> = when (group) {
    SongCreditGroup.Performers -> listOf(SongCreditRole.Vocalist, SongCreditRole.Performer, SongCreditRole.Harmony)
    SongCreditGroup.Composition -> listOf(SongCreditRole.Composer, SongCreditRole.Arranger, SongCreditRole.Lyricist)
    SongCreditGroup.Production -> emptyList()
}

/** Conducting is real metadata, not a generic artist-role preset. Existing
 * explicit conductor credits remain editable and survive a round trip. */
internal fun creditRosterRoleChoices(group: SongCreditGroup?, existing: List<SongCreditRole>): List<SongCreditRole> =
    group?.let { g ->
        (songCreditRoleChoices(g) + SongCreditRole.entries.filter { it.group == g && it != SongCreditRole.Conductor } +
            existing.filter { it.group == g }).distinct()
    }.orEmpty()
internal data class SongCreditRoleEditRequest(
    val name: String,
    val group: SongCreditGroup,
    val initial: SongCreditRoleOverride,
    val original: SongCreditRoleOverride,
)

internal class SongCreditRoleEditor(private val context: Context, private val songId: Long) {
    private val preferences = context.getSharedPreferences("stars_song_credit_role_overrides", Context.MODE_PRIVATE)
    private var revision by mutableIntStateOf(0)
    var request by mutableStateOf<SongCreditRoleEditRequest?>(null)
        private set
    var visible by mutableStateOf(false)
        private set

    private fun savedOverride(name: String, group: SongCreditGroup): SongCreditRoleOverride? {
        @Suppress("UNUSED_VARIABLE")
        val observedRevision = revision
        return preferences.getString(songCreditRoleOverrideKey(songId, name, group), null)
            ?.let { SongCreditRoleOverride.decode(it, group) }
            ?.takeIf { it.common.isNotEmpty() || it.custom.isNotEmpty() }
    }

    fun labels(name: String, group: SongCreditGroup, originals: List<String>): List<String> =
        savedOverride(name, group)?.let { saved ->
            (saved.common.map { context.getString(it.editorStringId()) } + saved.custom).distinct()
        } ?: originals

    fun open(name: String, group: SongCreditGroup, originals: List<String>) {
        if (group == SongCreditGroup.Production) return
        val choices = songCreditRoleChoices(group)
        val known = originals.mapNotNull { label -> choices.firstOrNull {
            context.getString(it.editorStringId()).equals(label, ignoreCase = true)
        } }.distinct()
        val unknown = originals.filterNot { label ->
            known.any { context.getString(it.editorStringId()).equals(label, ignoreCase = true) }
        }
        val original = SongCreditRoleOverride(known, unknown)
        val existing = savedOverride(name, group)
        val initial = existing?.let { saved ->
            SongCreditRoleOverride(
                saved.common.filter { it in choices },
                (saved.custom + saved.common.filterNot { it in choices }.map { context.getString(it.editorStringId()) }).distinct(),
            )
        } ?: original
        request = SongCreditRoleEditRequest(name, group, initial, original)
        visible = true
    }

    fun dismiss() { visible = false }
    fun hidden() { if (!visible) request = null }

    fun save(override: SongCreditRoleOverride) {
        val current = request ?: return
        if (override.common.isEmpty() && override.custom.isEmpty()) return
        val key = songCreditRoleOverrideKey(songId, current.name, current.group)
        val edit = preferences.edit()
        if (override == current.original) edit.remove(key)
        else edit.putString(key, override.encode())
        edit.apply()
        revision++
        dismiss()
    }

    fun reset() {
        val current = request ?: return
        preferences.edit().remove(songCreditRoleOverrideKey(songId, current.name, current.group)).apply()
        revision++
        dismiss()
    }
}

@Composable
internal fun rememberSongCreditRoleEditor(songId: Long): SongCreditRoleEditor {
    val context = LocalContext.current
    return remember(context, songId) { SongCreditRoleEditor(context, songId) }
}

@Composable
internal fun SongCreditRoleEditorDialog(editor: SongCreditRoleEditor) {
    val request = editor.request ?: return
    var selected by remember(request) { mutableStateOf(request.initial.common) }
    var custom by remember(request) { mutableStateOf(request.initial.custom.joinToString("、")) }
    val colors = GlasmioTheme.colors
    val customLabels = parseCustomCreditRoles(custom)
    val title = stringResource(R.string.song_credit_edit_roles)
    GlasmioAlertDialog(
        visible = editor.visible,
        onDismissRequest = editor::dismiss,
        onHidden = editor::hidden,
        title = title,
        modifier = Modifier.widthIn(max = 300.dp),
        buttonLayout = GlasmioAlertButtonLayout.Stacked,
        buttons = listOf(
            GlasmioAlertButtonSpec(stringResource(R.string.song_credit_save_roles),
                { editor.save(SongCreditRoleOverride(selected, customLabels)) },
                enabled = selected.isNotEmpty() || customLabels.isNotEmpty()),
            GlasmioAlertButtonSpec(stringResource(R.string.song_credit_reset_roles), editor::reset),
            GlasmioAlertButtonSpec(stringResource(android.R.string.cancel), editor::dismiss,
                role = GlasmioAlertButtonRole.Cancel),
        ),
        titleContent = {
            Column {
                Text(title, color = colors.content, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(request.name, color = colors.secondaryContent, fontSize = 14.sp)
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 190.dp).verticalScroll(rememberScrollState())) {
            songCreditRoleChoices(request.group).forEach { role ->
                val checked = role in selected
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 34.dp)
                        .toggleable(checked, role = Role.Checkbox) {
                            selected = if (it) selected + role else selected - role
                        }
                        .padding(horizontal = 5.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(role.editorStringId()), Modifier.weight(1f),
                        color = colors.content, fontSize = 15.sp)
                    if (checked) SfIcon("checkmark", null, size = 14.dp, tint = colors.accent)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.song_credit_custom_roles), color = colors.secondaryContent, fontSize = 12.sp)
        Spacer(Modifier.height(5.dp))
        BasicTextField(
            value = custom,
            onValueChange = { custom = it.take(240) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
            singleLine = true,
            textStyle = TextStyle(color = colors.content, fontSize = 14.sp),
            cursorBrush = SolidColor(colors.accent),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().heightIn(min = 38.dp)
                    .background(colors.content.copy(alpha = .09f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (custom.isEmpty()) Text(stringResource(R.string.song_credit_custom_hint),
                        color = colors.secondaryContent, fontSize = 13.sp)
                    field()
                }
            },
        )
        Spacer(Modifier.height(10.dp))
    }
}