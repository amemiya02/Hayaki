// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.dialogs.tags

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.DisclosureChevron
import com.ichi2.compose.ui.Placeholder
import com.ichi2.compose.ui.dialogs.DialogAction
import com.ichi2.compose.ui.dialogs.DialogActionStyle
import com.ichi2.compose.ui.dialogs.DialogActions
import com.ichi2.compose.ui.rememberPlaceholderVisible
import com.ichi2.compose.ui.segment
import com.ichi2.compose.ui.sheets.FoundationSheet
import com.ichi2.utils.TagsUtil
import com.ichi2.anki.common.android.R as CommonR

/** Keep the Engine's tri-state selection separate from expansion and filtering. */
internal class TagPickerState(
    val tags: TagsList,
) {
    private val tree = TagTree(tags)
    var revision by mutableIntStateOf(0)
        private set

    val size get() = tree.size
    val hasNested get() = tree.hasVisibleNestedTag

    operator fun get(index: Int) = requireNotNull(tree[index])

    fun state(node: TagTree.Node) = tree.state(node)

    fun deepestLevel(): Int {
        var max = 0
        for (i in 0 until size) {
            val level = get(i).level
            if (level > max) max = level
        }
        return max
    }

    fun filter(
        query: String,
        expandTarget: String = "",
    ) {
        val sorted = tags.toList()
        tree.publishResults(if (query.isEmpty()) sorted else tree.filterResults(query, sorted), expandTarget)
        revision++
    }

    fun toggle(node: TagTree.Node) {
        tree.toggleChecked(node)
        revision++
    }

    fun expand(node: TagTree.Node) {
        tree.toggleExpanded(node)
        revision++
    }

    fun toggleAll() {
        if (tags.toggleAllCheckedStatuses()) {
            tree.refreshSelection()
            revision++
        }
    }
}

/**
 * The shared tag picker sheet used by the note editor, selected notes, Custom Study, and Browse's
 * tag filter. Matches [com.ichi2.compose.ui.sheets.PickerSheet]'s layout while preserving tri-state
 * tag semantics, inline "+ Add" creation, and an IME composing guard so a half-composed CJK tag is
 * never added.
 */
@Composable
internal fun TagPickerSheet(
    title: String,
    onDismiss: () -> Unit,
    state: TagPickerState?,
    query: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    prompt: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    allowAddTag: Boolean = false,
    onAddTag: ((String) -> Unit)? = null,
    onChecked: () -> Unit = {},
    onAddChild: ((String) -> Unit)? = null,
    headingEnd: (@Composable () -> Unit)? = null,
    headerContent: (@Composable () -> Unit)? = null,
    loadingContent: (@Composable () -> Unit)? = null,
    feedback: String? = null,
    hideSearchSemantics: Boolean = false,
) {
    val list = rememberLazyListState()
    val revision = state?.revision ?: 0
    val isComposing = query.composition != null
    val queryText = query.text
    val candidate =
        if (!isComposing && allowAddTag && onAddTag != null && queryText.isNotBlank()) {
            TagsUtil.getUniformedTag(queryText).trim()
        } else {
            ""
        }
    val showAddRow =
        remember(candidate, state, revision) {
            candidate.isNotEmpty() && state != null && !state.tags.contains(candidate)
        }
    val motion = MaterialTheme.foundation.motion
    val waiting = rememberPlaceholderVisible(loading = state == null)
    val deepest = remember(state, revision) { state?.deepestLevel() ?: 0 }
    val indent = if (deepest == 0) 0.dp else (DEEPEST_INDENT / deepest).coerceIn(LEAST_INDENT, INDENT)
    val withChevrons = remember(state, revision) { state != null && (0 until state.size).any { state[it].isNotLeaf() } }

    val compactHeight = LocalWindowInfo.current.containerDpSize.height < 500.dp

    KeepTagSearchAtTop(list, queryText)

    FoundationSheet(
        title = title,
        onDismiss = onDismiss,
        headingEnd = headingEnd,
        head = {
            Column {
                TagSearchField(
                    value = query,
                    onValueChange = onQueryChange,
                    prompt = prompt,
                    compact = compactHeight,
                    hideSemantics = hideSearchSemantics,
                    onSearch = {
                        if (showAddRow) onAddTag?.invoke(candidate)
                    },
                    modifier =
                        Modifier.padding(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = if (compactHeight) 8.dp else 12.dp,
                        ),
                )
                if (feedback != null) {
                    Text(
                        feedback,
                        modifier =
                            Modifier
                                .padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.foundation.type.caption,
                        color = MaterialTheme.foundation.colors.onBackgroundMuted,
                    )
                }
            }
        },
        footer = {
            DialogActions(
                listOf(
                    DialogAction(stringResource(CommonString.dialog_cancel), onDismiss),
                    DialogAction(confirmLabel, onConfirm, DialogActionStyle.Filled, enabled = state != null),
                ),
            )
        },
        list = list,
    ) {
        if (state == null) {
            if (loadingContent != null) {
                item { loadingContent() }
            } else {
                items(3) { row ->
                    TagRowFrame(Modifier.segment(isFirst = row == 0, isLast = row == 2).padding(start = 16.dp)) {
                        if (waiting) Placeholder(if (row % 2 == 0) 144.dp else 104.dp, 12.dp)
                    }
                }
            }
            return@FoundationSheet
        }
        if (headerContent != null && queryText.isEmpty()) {
            item(key = HEADER_KEY) {
                Column(Modifier.padding(bottom = GROUP_GAP)) { headerContent() }
            }
        }
        if (showAddRow) {
            item(key = ADD_TAG_KEY) {
                TagAddRow(
                    label = stringResource(R.string.browse_tags_add_new, candidate),
                    onClick = { onAddTag?.invoke(candidate) },
                    modifier = Modifier.padding(bottom = if (state.size > 0) GROUP_GAP else 0.dp),
                )
            }
        }
        if (state.size == 0) {
            if (!showAddRow) {
                item(key = EMPTY_KEY) {
                    TagRowFrame(Modifier.segment(isFirst = true, isLast = true).padding(horizontal = 16.dp)) {
                        Text(
                            stringResource(if (queryText.isNotEmpty()) R.string.browse_tags_no_match else CommonString.no_tags),
                            style = MaterialTheme.foundation.type.lead,
                            color = MaterialTheme.foundation.colors.onBackgroundMuted,
                        )
                    }
                }
            }
        } else {
            val count = state.size
            items(count, key = { state[it].tag }) { index ->
                val node = remember(state, revision, index) { state[index] }
                val checkState =
                    when (state.state(node)) {
                        TagTree.State.CHECKED -> ToggleableState.On
                        TagTree.State.INDETERMINATE -> ToggleableState.Indeterminate
                        TagTree.State.UNCHECKED -> ToggleableState.Off
                    }
                val moves =
                    if (queryText.isEmpty()) {
                        Modifier.animateItem(motion.expand(Motion.Decelerate), motion.expand(), motion.quick(Motion.Accelerate))
                    } else {
                        Modifier
                    }
                TagPickerRow(
                    node = node,
                    checkState = checkState,
                    showPath = queryText.isNotEmpty(),
                    indent = indent * node.level,
                    withChevrons = withChevrons,
                    isFirst = index == 0,
                    isLast = index == count - 1,
                    onToggle = {
                        state.toggle(node)
                        onChecked()
                    },
                    onExpand = { state.expand(node) },
                    onAddChild = onAddChild,
                    modifier = moves,
                )
            }
        }
    }
}

@Composable
private fun KeepTagSearchAtTop(
    list: LazyListState,
    query: String,
) {
    var searched by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (query != searched) {
            searched = query
            list.scrollToItem(0)
        }
    }
}

@Composable
private fun TagSearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    prompt: String,
    compact: Boolean,
    hideSemantics: Boolean,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val ring by animateFloatAsState(if (focused) 1f else 0f, foundation.motion.state(), label = "tag search field")
    val fieldModifier =
        modifier
            .fillMaxWidth()
            .onPreviewKeyEvent {
                val confirms = it.key == Key.Enter || it.key == Key.NumPadEnter
                if (!confirms || value.composition == null) return@onPreviewKeyEvent false
                if (it.type == KeyEventType.KeyDown) onValueChange(value.copy(composition = null))
                true
            }.then(
                if (hideSemantics) {
                    Modifier.clearAndSetSemantics {}
                } else {
                    Modifier.semantics { contentDescription = prompt }
                },
            )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = fieldModifier,
        singleLine = true,
        textStyle = foundation.type.lead.copy(color = colors.onBackground),
        cursorBrush = SolidColor(colors.emphasis),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions =
            KeyboardActions(
                onSearch = {
                    if (value.composition == null) {
                        onSearch()
                    }
                },
            ),
        interactionSource = interactions,
        decorationBox = { editableText ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (compact) 48.dp else 56.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                    .border(2.dp, colors.emphasis.copy(alpha = ring), CircleShape)
                    .padding(start = 16.dp, end = if (value.text.isEmpty()) 16.dp else 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(CommonR.drawable.symbol_search), null, Modifier.size(24.dp), colors.onBackgroundMuted)
                Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    if (value.text.isEmpty()) {
                        Text(
                            prompt,
                            style = foundation.type.lead,
                            color = colors.onBackgroundMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    editableText()
                }
                if (value.text.isNotEmpty()) {
                    IconButton(onClick = { onValueChange(TextFieldValue()) }) {
                        Icon(
                            painterResource(CommonR.drawable.symbol_close),
                            stringResource(CommonR.string.search_field_clear),
                            Modifier.size(20.dp),
                            colors.onBackgroundMuted,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun TagAddRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val interactions = remember { MutableInteractionSource() }
    TagRowFrame(
        modifier
            .segment(isFirst = true, isLast = true, interactions = interactions)
            .clickable(interactionSource = interactions, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        Icon(
            painterResource(CommonR.drawable.symbol_add),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = foundation.colors.emphasis,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = foundation.type.lead,
            color = foundation.colors.emphasis,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TagPickerRow(
    node: TagTree.Node,
    checkState: ToggleableState,
    showPath: Boolean,
    indent: Dp,
    withChevrons: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onToggle: () -> Unit,
    onExpand: () -> Unit,
    onAddChild: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val interactions = remember { MutableInteractionSource() }
    val secondaryClick =
        if (onAddChild == null) {
            Modifier
        } else {
            Modifier.pointerInput(node.tag, onAddChild) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                            event.changes.forEach { it.consume() }
                            onAddChild(node.tag)
                        }
                    }
                }
            }
        }
    val rowClick =
        if (onAddChild != null) {
            Modifier.combinedClickable(
                interactionSource = interactions,
                role = Role.Checkbox,
                onLongClick = { onAddChild(node.tag) },
                onLongClickLabel = stringResource(CommonString.add_tag),
                onClick = onToggle,
            )
        } else {
            Modifier.clickable(
                interactionSource = interactions,
                role = Role.Checkbox,
                onClick = onToggle,
            )
        }
    val parts = TagsUtil.getTagParts(node.tag)
    val leafName = parts.last()
    val parentPath = if (showPath && parts.size > 1) parts.dropLast(1).joinToString(" › ") else null
    TagRowFrame(
        modifier
            .segment(isFirst = isFirst, isLast = isLast, interactions = interactions)
            .then(secondaryClick)
            .then(rowClick)
            .semantics {
                contentDescription = node.tag
                toggleableState = checkState
            }.padding(start = indent + if (withChevrons) 4.dp else 16.dp, end = 16.dp),
    ) {
        if (withChevrons) {
            if (!node.isNotLeaf()) {
                Spacer(Modifier.width(CHEVRON_SLOT))
            } else {
                val expandLabel = stringResource(CommonString.expand_tag, node.tag.replace("::", " "))
                Box(
                    Modifier
                        .size(CHEVRON_SLOT, ROW_HEIGHT)
                        .clickable(role = Role.Button, onClick = onExpand)
                        .semantics { contentDescription = expandLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    DisclosureChevron(node.isExpanded)
                }
            }
            Spacer(Modifier.width(4.dp))
        }
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TriStateCheckbox(checkState, onClick = null)
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(leafName, style = foundation.type.lead, color = foundation.colors.onBackground)
                if (parentPath != null) {
                    Text(parentPath, style = foundation.type.caption, color = foundation.colors.onBackgroundMuted)
                }
            }
        }
    }
}

@Composable
private fun TagRowFrame(
    modifier: Modifier,
    content: @Composable RowScope.() -> Unit,
) = Row(modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically, content = content)

private val ROW_HEIGHT = 48.dp
private val CHEVRON_SLOT = 40.dp
private val INDENT = 16.dp
private val LEAST_INDENT = 8.dp
private val DEEPEST_INDENT = 64.dp
private val GROUP_GAP = 8.dp
private const val HEADER_KEY = "__tags_header__"
private const val ADD_TAG_KEY = "__tags_add__"
private const val EMPTY_KEY = "__tags_empty__"
