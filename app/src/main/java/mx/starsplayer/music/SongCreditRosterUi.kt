package mx.starsplayer.music

import androidx.compose.foundation.background
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonLayout
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import java.util.Locale

internal sealed interface CreditRosterDialog {
    data object Category : CreditRosterDialog
    data class Person(val section: CreditRosterSection, val person: CreditRosterPerson?) : CreditRosterDialog
}

@Composable
internal fun CreditRosterSection.displayTitle(): String = group?.let {
    stringResource(when (it) {
        SongCreditGroup.Performers -> R.string.song_credits_performers
        SongCreditGroup.Composition -> R.string.song_credits_composition
        SongCreditGroup.Production -> R.string.song_credits_production
    })
} ?: title

@Composable
private fun CreditRosterPerson.labelText(locale: Locale): String =
    (roles.common.map { stringResource(it.editorStringId()) } + roles.custom).distinct()
        .joinToString(if (locale.language == "zh") "\u3001" else ", ")

@Composable
internal fun CreditRosterRow(
    section: CreditRosterSection, person: CreditRosterPerson, editing: Boolean,
    editor: SongCreditRosterEditor, songId: Long, locale: Locale, ink: Color, muted: Color,
    editAmount: State<Float>, modifier: Modifier = Modifier, lifted: Boolean = false,
    onEdit: () -> Unit,
) {
    val removeLabel = stringResource(R.string.song_credit_remove_person)
    val reorderLabel = stringResource(R.string.library_entry_reorder)
    val up = stringResource(R.string.library_entry_move_up)
    val down = stringResource(R.string.library_entry_move_down)
    val index = section.people.indexOf(person)
    val route = "hubArtist:" + person.name.lowercase(Locale.ROOT)
    val hasAvatar = LocalArtistCoverSource.current(route) != null
    // Keep one row face through both modes. Move/resize only the text lane,
    // fading the same leading and trailing controls instead of replacing Row children.
    Box(modifier.fillMaxWidth().heightIn(min = 43.dp).padding(horizontal = 15.dp)) {
        Row(Modifier.fillMaxWidth().align(Alignment.CenterStart).layout { measurable, constraints ->
            val progress = editAmount.value.coerceIn(0f, 1f)
            val lead = (36.dp.toPx() * progress).toInt()
            val tail = (38.dp.toPx() * progress).toInt()
            val width = constraints.maxWidth
            val contentWidth = (width - lead - tail).coerceAtLeast(0)
            val placeable = measurable.measure(constraints.copy(minWidth = contentWidth, maxWidth = contentWidth))
            layout(width, placeable.height) { placeable.placeRelative(lead, 0) }
        }.then(if (editing && !lifted) Modifier.starsButtonAction(onClick = onEdit) else Modifier)
            .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (hasAvatar) {
                ArtistListCover(route, Modifier.size(26.dp))
                Spacer(Modifier.width(13.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(person.name, color = ink, fontSize = 14.sp)
                Text(person.labelText(locale), color = muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        // The reserved lane also holds protected metadata identities; the blank
        // control keeps their text aligned while preserving the lock on deletion.
        if (!editor.isProtected(section.id, person.name, songId)) {
            Box(Modifier.align(Alignment.CenterStart).size(30.dp).graphicsLayer { alpha = editAmount.value }
                .then(if (editing && !lifted) Modifier.starsButtonAction(onClick = { editor.remove(section.id, person.name) })
                    .semantics { contentDescription = removeLabel } else Modifier), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.icon_playlist_circle_minus), null, Modifier.size(20.dp),
                    tint = Color(0xFFE84249))
            }
        }
        Box(Modifier.align(Alignment.CenterEnd).width(38.dp).height(43.dp)
            .then(if (editing && !lifted && section.people.size > 1) Modifier.semantics {
                contentDescription = reorderLabel
                customActions = buildList {
                    if (index > 0) add(CustomAccessibilityAction(up) { editor.move(section.id, person.name, -1) })
                    if (index in 0 until section.people.lastIndex) add(CustomAccessibilityAction(down) { editor.move(section.id, person.name, 1) })
                }
            } else Modifier), contentAlignment = Alignment.CenterEnd) {
            if (section.people.size > 1) Icon(painterResource(R.drawable.icon_ref_reorder), null,
                Modifier.size(19.dp).graphicsLayer { alpha = editAmount.value }, tint = ink.copy(alpha = .27f))
        }
    }
}
@Composable
internal fun CreditRosterAddRow(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val accent = GlasmioTheme.colors.accent
    Row(Modifier.fillMaxWidth().starsButtonAction(enabled = enabled, onClick = onClick)
        .heightIn(min = 44.dp).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.icon_playlist_circle_plus), null, Modifier.size(20.dp), tint = accent)
        }
        Spacer(Modifier.width(6.dp))
        Text(label, color = accent, fontSize = 14.sp)
    }
}

@Composable
private fun CreditRosterField(value: String, hint: String, onChange: (String) -> Unit) {
    val colors = GlasmioTheme.colors
    BasicTextField(
        value = value, onValueChange = { onChange(it.take(240)) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
        singleLine = true, textStyle = TextStyle(color = colors.content, fontSize = 14.sp),
        cursorBrush = SolidColor(colors.accent),
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth().heightIn(min = 38.dp)
                .background(colors.content.copy(alpha = .09f), RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, color = colors.secondaryContent, fontSize = 13.sp)
                field()
            }
        },
    )
}

@Composable
internal fun CreditRosterEditorDialog(
    request: CreditRosterDialog, editor: SongCreditRosterEditor, onDismiss: () -> Unit,
) {
    var visible by remember(request) { mutableStateOf(true) }
    val close = { visible = false }
    val colors = GlasmioTheme.colors
    val landscape = isPhoneLandscapeLayout()
    val buttonLayout = if (landscape) GlasmioAlertButtonLayout.SideBySide else GlasmioAlertButtonLayout.Stacked
    val titlePadding = if (landscape) PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)
        else PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 24.dp)
    val saveLabel = stringResource(R.string.song_credit_save_roles)
    val cancelLabel = stringResource(android.R.string.cancel)
    if (request == CreditRosterDialog.Category) {
        var name by remember(request) { mutableStateOf("") }
        val builtin = SongCreditGroup.entries.associateWith { group ->
            CreditRosterSection(group.name, group, "", emptyList()).displayTitle()
        }
        val group = builtin.entries.firstOrNull { it.value.equals(name.trim(), true) }?.key
        val isDuplicate = editor.draft.any { section ->
            val display = section.displayTitle()
            display.equals(name.trim(), true)
        }
        GlasmioAlertDialog(
            visible = visible, onDismissRequest = close, onHidden = onDismiss,
            title = stringResource(R.string.song_credit_add_category),
            modifier = Modifier.widthIn(max = 300.dp),
            buttonLayout = buttonLayout, titlePadding = titlePadding,
            buttons = listOf(
                GlasmioAlertButtonSpec(saveLabel, { editor.addSection(name, group); close() },
                    enabled = name.isNotBlank() && !isDuplicate),
                GlasmioAlertButtonSpec(cancelLabel, close, role = GlasmioAlertButtonRole.Cancel),
            ),
        ) { CreditRosterField(name, stringResource(R.string.song_credit_category_name)) { name = it } }
    } else if (request is CreditRosterDialog.Person) {
        val person = request.person
        val section = request.section
        val nameLocked = person != null && editor.isProtected(section.id, person.name)
        var name by remember(request) { mutableStateOf(person?.name.orEmpty()) }
        var selected by remember(request) { mutableStateOf(person?.roles?.common.orEmpty()) }
        var custom by remember(request) { mutableStateOf(person?.roles?.custom?.joinToString("\u3001").orEmpty()) }
        val otherRoles = parseCustomCreditRoles(custom)
        val choices = creditRosterRoleChoices(section.group, person?.roles?.common.orEmpty())
        val duplicate = editor.draft.firstOrNull { it.id == section.id }?.people.orEmpty().any {
            creditPersonIdentity(it.name) == creditPersonIdentity(name) &&
                creditPersonIdentity(it.name) != person?.name?.let(::creditPersonIdentity)
        }
        GlasmioAlertDialog(
            visible = visible, onDismissRequest = close, onHidden = onDismiss,
            title = stringResource(if (person == null) R.string.song_credit_add_person else R.string.song_credit_edit_roles),
            modifier = Modifier.widthIn(max = 300.dp),
            buttonLayout = buttonLayout, titlePadding = titlePadding,
            buttons = listOf(
                GlasmioAlertButtonSpec(saveLabel, {
                    editor.put(section.id, person?.name, CreditRosterPerson(name.trim(), SongCreditRoleOverride(selected, otherRoles)))
                    close()
                }, enabled = name.isNotBlank() && !duplicate && (selected.isNotEmpty() || otherRoles.isNotEmpty())),
                GlasmioAlertButtonSpec(cancelLabel, close, role = GlasmioAlertButtonRole.Cancel),
            ),
        ) {
            Column(Modifier.fillMaxWidth().then(if (landscape) Modifier.weight(1f, fill = false)
                .verticalScroll(rememberScrollState()) else Modifier)) {
            if (nameLocked) {
                Text(name, color = colors.content, fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp))
            } else CreditRosterField(name, stringResource(R.string.song_credit_person_name)) { name = it }
            if (choices.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Column(Modifier.fillMaxWidth().then(if (landscape) Modifier else Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()))) {
                    choices.forEach { role ->
                        val checked = role in selected
                        Row(Modifier.fillMaxWidth().heightIn(min = 34.dp)
                            .toggleable(checked, role = Role.Checkbox) {
                                selected = if (it) selected + role else selected - role
                            }.padding(horizontal = 5.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(role.editorStringId()), Modifier.weight(1f), color = colors.content, fontSize = 14.sp)
                            if (checked) SfIcon("checkmark", null, size = 14.dp, tint = colors.accent)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.song_credit_custom_roles), color = colors.secondaryContent, fontSize = 12.sp)
            Spacer(Modifier.height(5.dp))
            CreditRosterField(custom, stringResource(R.string.song_credit_custom_hint)) { custom = it }
            Spacer(Modifier.height(10.dp))
            }
        }
    }
}