// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.noteeditor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.preferences.SegmentedGroup
import com.ichi2.anki.preferences.SegmentedRow
import com.ichi2.anki.preferences.SettingsChevron
import com.ichi2.anki.preferences.SettingsSectionTitle
import com.ichi2.anki.ui.internationalization.tr
import com.ichi2.compose.theme.foundation
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

internal data class NoteEditorMenuAction(
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val checked: Boolean? = null,
)

/** Below it, Material counts the height of a window as compact */
private val COMPACT_HEIGHT = 480.dp

@Composable
internal fun NoteEditorAppBar(
    adding: Boolean,
    showSave: Boolean,
    canSave: Boolean,
    showPreview: Boolean,
    menuActions: List<NoteEditorMenuAction>,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onPreview: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    // as Android's own bar, lower on a phone on its side, where the keyboard leaves little for the fields
    val minHeight = if (LocalWindowInfo.current.containerDpSize.height < COMPACT_HEIGHT) 48.dp else 64.dp
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(foundation.colors.background)
                .padding(horizontal = 4.dp)
                .heightIn(min = minHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        EditorIconButton(
            icon = if (adding) CommonR.drawable.symbol_close else CommonR.drawable.symbol_arrow_back,
            label = stringResource(if (adding) CommonString.close else AppCompatR.string.abc_action_bar_up_description),
            onClick = onBack,
            tint = foundation.colors.onBackground,
        )
        Text(
            text = stringResource(if (adding) CommonString.menu_add else CommonString.cardeditor_title_edit_card),
            modifier = Modifier.weight(1f).semantics { heading() },
            color = foundation.colors.onBackground,
            style = foundation.type.summary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (showPreview) {
            EditorIconButton(
                icon = R.drawable.symbol_visibility,
                label = stringResource(CommonString.card_editor_preview_card),
                onClick = onPreview,
                tint = foundation.colors.onBackground,
            )
        }
        if (showSave) {
            Button(
                onClick = onSave,
                enabled = canSave,
                shape = foundation.shapes.button,
                colors =
                    ButtonDefaults.buttonColors(
                        disabledContainerColor = foundation.colors.progressTrack,
                        disabledContentColor = foundation.colors.onBackgroundMuted,
                    ),
            ) {
                Text(
                    text = stringResource(if (adding) CommonString.menu_add else CommonString.save),
                    style = foundation.type.button,
                    maxLines = 1,
                )
            }
        }
        Box {
            EditorIconButton(
                icon = CommonR.drawable.symbol_more_vert,
                label = stringResource(AppCompatR.string.abc_action_menu_overflow_description),
                onClick = { menuOpen = true },
                tint = foundation.colors.onBackground,
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                menuActions.forEach { action ->
                    DropdownMenuItem(
                        modifier =
                            if (action.checked != null) {
                                Modifier.semantics { selected = action.checked }
                            } else {
                                Modifier
                            },
                        text = {
                            Text(
                                action.label,
                                color = if (action.enabled) foundation.colors.onBackground else foundation.colors.onBackgroundMuted,
                            )
                        },
                        enabled = action.enabled,
                        trailingIcon =
                            if (action.checked == true) {
                                {
                                    Icon(
                                        painterResource(R.drawable.symbol_check),
                                        contentDescription = null,
                                        tint = foundation.colors.emphasis,
                                    )
                                }
                            } else {
                                null
                            },
                        onClick = {
                            menuOpen = false
                            action.onClick()
                        },
                    )
                }
            }
        }
    }
}

/** @param inOneRow shortens long names rather than give the second one a row of its own */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteEditorSelectors(
    noteType: String,
    deck: String,
    adding: Boolean,
    isCardDeck: Boolean,
    inOneRow: Boolean,
    onNoteTypeClick: () -> Unit,
    onDeckClick: () -> Unit,
) {
    val deckPath = deck.replace("::", " › ")
    val noteTypeChip: @Composable (Modifier) -> Unit = { modifier ->
        EditorChip(
            label = tr().notetypesNotetype(),
            value = noteType,
            icon = if (adding) R.drawable.symbol_arrow_drop_down else R.drawable.symbol_swap_horiz,
            onClick = onNoteTypeClick,
            modifier = modifier,
        )
    }
    val deckChip: @Composable (Modifier) -> Unit = { modifier ->
        EditorChip(
            // a Note with several Cards can have them in several Decks, and only this Card moves: its value names itself
            label = if (isCardDeck) null else tr().decksDeck(),
            value = if (isCardDeck) "${stringResource(CommonString.CardEditorCardDeck)} $deckPath" else deckPath,
            icon = R.drawable.symbol_arrow_drop_down,
            onClick = onDeckClick,
            modifier = modifier,
        )
    }
    val spacing = Arrangement.spacedBy(8.dp)
    if (inOneRow) {
        BoxWithConstraints {
            val half = maxWidth / 2
            Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
                noteTypeChip(Modifier.widthIn(max = half))
                deckChip(Modifier.weight(1f, fill = false))
            }
        }
    } else {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
            noteTypeChip(Modifier)
            deckChip(Modifier)
        }
    }
}

/** Shows [value] alone; a screen reader hears what it is the value of, its [label] */
@Composable
private fun EditorChip(
    label: String?,
    value: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val foundation = MaterialTheme.foundation
    val description = listOfNotNull(label, value).joinToString(stringResource(CommonR.string.spoken_separator))
    AssistChip(
        onClick = onClick,
        // both ends tell long names apart: a Deck's own name is last, as is "(and reversed card)"
        label = { Text(value, style = foundation.type.button, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        trailingIcon = { Icon(painterResource(icon), contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) },
        colors =
            AssistChipDefaults.assistChipColors(
                labelColor = foundation.colors.onBackground,
                trailingIconContentColor = foundation.colors.onBackgroundMuted,
            ),
        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = foundation.colors.outline),
        modifier = modifier.semantics { contentDescription = description },
    )
}

@Composable
internal fun NoteEditorFieldHeader(
    label: String,
    expanded: Boolean,
    sticky: Boolean?,
    onExpandToggle: () -> Unit,
    onStickyToggle: () -> Unit,
    onAttach: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    // with their own padding, the name and the icons line up with the text below
    Row(
        modifier = Modifier.padding(start = 8.dp, top = 4.dp, end = 4.dp, bottom = if (expanded) 0.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            Row(
                modifier =
                    Modifier
                        .clip(foundation.shapes.button)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (expanded) tr().editingCollapseField() else tr().editingExpandField(),
                            onClick = onExpandToggle,
                        ).sizeIn(minWidth = foundation.spacing.touchTarget, minHeight = foundation.spacing.touchTarget)
                        .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f, fill = false),
                    style = foundation.type.button,
                    color = foundation.colors.onBackgroundMuted,
                )
                Icon(
                    painterResource(if (expanded) R.drawable.symbol_expand_less else CommonR.drawable.symbol_expand_more),
                    contentDescription = null,
                    tint = foundation.colors.onBackgroundMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (sticky != null) {
            val scheme = MaterialTheme.colorScheme
            IconToggleButton(
                checked = sticky,
                onCheckedChange = { onStickyToggle() },
                // read as on and off, where a checkbox is read as checked
                modifier = Modifier.semantics { role = Role.Switch },
                colors =
                    IconButtonDefaults.iconToggleButtonColors(
                        contentColor = foundation.colors.onBackgroundMuted,
                        checkedContainerColor = scheme.secondaryContainer,
                        checkedContentColor = scheme.onSecondaryContainer,
                    ),
            ) {
                Icon(
                    painterResource(R.drawable.symbol_keep),
                    contentDescription = stringResource(CommonString.note_editor_toggle_sticky, label),
                )
            }
        }
        EditorIconButton(
            icon = R.drawable.symbol_attach_file,
            label = stringResource(CommonString.multimedia_editor_attach_mm_content, label),
            onClick = onAttach,
        )
    }
}

/** A duplicate is a status, not an error: the Note can still be added (docs/redesign/ink-and-signal.md §4.1 rule 2) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteEditorDuplicateNotice(onShowDuplicates: () -> Unit) {
    val foundation = MaterialTheme.foundation
    FlowRow(
        // with the button's own padding, its label lines up with the card's text on either side
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painterResource(R.drawable.symbol_warning),
                contentDescription = null,
                tint = foundation.colors.onBackground,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.note_editor_duplicate_first_field),
                color = foundation.colors.onBackground,
                style = foundation.type.body,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        TextButton(onClick = onShowDuplicates) { Text(tr().editingShowDuplicates(), style = foundation.type.button) }
    }
}

@Composable
internal fun NoteEditorDetails(
    tags: List<String>,
    templates: List<String>,
    activeTemplate: String?,
    onTagsClick: () -> Unit,
    onCardsClick: () -> Unit,
) {
    SegmentedGroup(Modifier.padding(vertical = 16.dp)) {
        row { isFirst, isLast ->
            SegmentedRow(
                title = AnnotatedString(tr().browsingSidebarTags()),
                onClick = onTagsClick,
                isFirst = isFirst,
                isLast = isLast,
                icon = R.drawable.symbol_label,
                summary = if (tags.isEmpty()) null else AnnotatedString(tags.joinToString(", ")),
                trailing = { SettingsChevron() },
            )
        }
        row { isFirst, isLast ->
            SegmentedRow(
                title = AnnotatedString(tr().browsingCards()),
                onClick = onCardsClick,
                isFirst = isFirst,
                isLast = isLast,
                icon = R.drawable.symbol_cards_star,
                summary =
                    buildAnnotatedString {
                        templates.forEachIndexed { index, name ->
                            if (index > 0) append(", ")
                            if (name == activeTemplate) {
                                withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(name) }
                            } else {
                                append(name)
                            }
                        }
                    },
                trailing = { SettingsChevron() },
            )
        }
    }
}

@Composable
private fun EditorIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.foundation.colors.onBackgroundMuted,
) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), contentDescription = label, tint = tint)
    }
}

/** The actions for the picture of an Image Occlusion Note, which has its own editor */
@Composable
internal fun ImageOcclusionActions(
    adding: Boolean,
    canTakePicture: Boolean,
    onGallery: () -> Unit,
    onCamera: () -> Unit,
    onPaste: () -> Unit,
    onEdit: () -> Unit,
) {
    val actions =
        if (adding) {
            listOfNotNull(
                Triple(CommonString.multimedia_editor_image_field_editing_galery, R.drawable.symbol_photo_library, onGallery),
                Triple(CommonString.multimedia_editor_image_field_editing_photo, R.drawable.symbol_photo_camera, onCamera)
                    .takeIf { canTakePicture },
                Triple(CommonString.paste_from_clipboard, R.drawable.symbol_content_copy, onPaste),
            )
        } else {
            listOf(Triple(CommonString.edit_occlusions, R.drawable.symbol_draw, onEdit))
        }
    Column(Modifier.padding(bottom = 16.dp)) {
        SettingsSectionTitle(tr().notetypesImage())
        SegmentedGroup {
            actions.forEach { (label, icon, onClick) ->
                row(key = label) { isFirst, isLast ->
                    SegmentedRow(
                        title = AnnotatedString(stringResource(label)),
                        onClick = onClick,
                        isFirst = isFirst,
                        isLast = isLast,
                        icon = icon,
                    )
                }
            }
        }
    }
}
