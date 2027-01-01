// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.noteeditor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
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
import com.ichi2.anki.ui.internationalization.tr
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.GroupHeading
import com.ichi2.compose.ui.HayakiMenu
import com.ichi2.compose.ui.MenuEntry
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.compose.ui.TextAction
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
    onBack: (() -> Unit)?,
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
                .padding(start = if (onBack == null) foundation.spacing.screenMargin else 4.dp, end = 4.dp)
                .heightIn(min = minHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onBack != null) {
            EditorIconButton(
                icon = if (adding) CommonR.drawable.symbol_close else CommonR.drawable.symbol_arrow_back,
                label = stringResource(if (adding) CommonString.close else AppCompatR.string.abc_action_bar_up_description),
                onClick = onBack,
                tint = foundation.colors.onBackground,
            )
        }
        Text(
            text = stringResource(if (adding) CommonString.menu_add_note else CommonString.cardeditor_title_edit_card),
            modifier = Modifier.weight(1f).semantics { heading() },
            color = foundation.colors.onBackground,
            style = foundation.type.summary,
            maxLines = if (showSave) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (showPreview) {
            EditorIconButton(
                icon = R.drawable.symbol_visibility,
                label = stringResource(CommonString.card_editor_preview_card),
                onClick = onPreview,
            )
        }
        if (showSave) {
            PrimaryButton(
                label = stringResource(if (adding) CommonString.menu_add else CommonString.save),
                onClick = onSave,
                size = ButtonSize.Small,
                enabled = canSave,
            )
        }
        Box {
            EditorIconButton(
                icon = CommonR.drawable.symbol_more_vert,
                label = stringResource(AppCompatR.string.abc_action_menu_overflow_description),
                onClick = { menuOpen = true },
            )
            HayakiMenu(
                expanded = menuOpen,
                onDismiss = { menuOpen = false },
                groups =
                    listOf(
                        menuActions.map { MenuEntry(it.label, checked = it.checked, enabled = it.enabled, onClick = it.onClick) },
                    ),
            )
        }
    }
}

/**
 * Note Type and Deck chips: kept on one line with Note Type capped at 40% of the width, and stacked
 * below each other only from 175% text (unless [inOneRow] forces one row for a compact window).
 */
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
            leadingIcon = R.drawable.symbol_description,
            trailingIcon = if (adding) R.drawable.symbol_arrow_drop_down else R.drawable.symbol_swap_horiz,
            onClick = onNoteTypeClick,
            modifier = modifier,
        )
    }
    val deckChip: @Composable (Modifier) -> Unit = { modifier ->
        EditorChip(
            // a Note with several Cards can have them in several Decks, and only this Card moves: its value names itself
            label = if (isCardDeck) null else tr().decksDeck(),
            value = if (isCardDeck) "${stringResource(CommonString.CardEditorCardDeck)} $deckPath" else deckPath,
            leadingIcon = R.drawable.symbol_stacks,
            trailingIcon = R.drawable.symbol_arrow_drop_down,
            onClick = onDeckClick,
            modifier = modifier,
        )
    }
    val stack = LocalDensity.current.fontScale >= 1.75f && !inOneRow
    if (stack) {
        Column(Modifier.fillMaxWidth()) {
            noteTypeChip(Modifier)
            deckChip(Modifier)
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val noteTypeCap = maxWidth * 0.4f
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                noteTypeChip(Modifier.widthIn(max = noteTypeCap))
                deckChip(Modifier.weight(1f, fill = false))
            }
        }
    }
}

/** Shows [value] alone; a screen reader hears what it is the value of, its [label] */
@Composable
private fun EditorChip(
    label: String?,
    value: String,
    @DrawableRes leadingIcon: Int,
    @DrawableRes trailingIcon: Int,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val foundation = MaterialTheme.foundation
    val description = listOfNotNull(label, value).joinToString(stringResource(CommonR.string.spoken_separator))
    AssistChip(
        onClick = onClick,
        leadingIcon = { Icon(painterResource(leadingIcon), contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) },
        // both ends tell long names apart: a Deck's own name is last, as is "(and reversed card)"
        label = { Text(value, style = foundation.type.button, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        trailingIcon = { Icon(painterResource(trailingIcon), contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) },
        colors =
            AssistChipDefaults.assistChipColors(
                labelColor = foundation.colors.onBackground,
                leadingIconContentColor = foundation.colors.onBackgroundMuted,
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
    // 48dp header; name and text below share the 16dp start line
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 8.dp, end = 4.dp),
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
                    style = foundation.type.groupHeading,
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
            // 32dp Soft Slate disc inside a 48dp touch target when pinned
            Box(
                modifier =
                    Modifier
                        .size(foundation.spacing.touchTarget)
                        .clip(CircleShape)
                        .toggleable(
                            value = sticky,
                            role = Role.Switch,
                            onValueChange = { onStickyToggle() },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (sticky) scheme.secondaryContainer else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.symbol_keep),
                        contentDescription = stringResource(CommonString.note_editor_toggle_sticky, label),
                        modifier = Modifier.size(20.dp),
                        tint = if (sticky) scheme.onSecondaryContainer else foundation.colors.onBackgroundMuted,
                    )
                }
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
@Composable
internal fun NoteEditorDuplicateNotice(onShowDuplicates: () -> Unit) {
    val foundation = MaterialTheme.foundation
    Row(
        // text aligns with the card's 16dp start line; action stays on the same line
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(R.drawable.symbol_warning),
            contentDescription = null,
            tint = foundation.colors.onBackgroundMuted,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = stringResource(R.string.note_editor_duplicate_first_field),
            color = foundation.colors.onBackground,
            style = foundation.type.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        TextAction(label = tr().editingShowDuplicates(), onClick = onShowDuplicates)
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
        GroupHeading(tr().notetypesImage())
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
