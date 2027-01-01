// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.notetype

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonPlurals
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.browser.BrowserSelectionBar
import com.ichi2.anki.browser.BrowserSelectionShortcut
import com.ichi2.anki.libanki.NoteTypeId
import com.ichi2.anki.preferences.ScreenTitleAction
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.anki.preferences.SettingsChevron
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.segmentShape
import com.ichi2.compose.ui.GroupHeading
import com.ichi2.compose.ui.PageHead
import com.ichi2.compose.ui.SearchField
import com.ichi2.compose.ui.TextAction
import com.ichi2.compose.ui.barOverContent
import com.ichi2.compose.ui.dialogs.ActionSheet
import com.ichi2.compose.ui.dialogs.SheetAction
import com.ichi2.compose.ui.focusRing
import com.ichi2.compose.ui.pageBottomInset
import com.ichi2.compose.ui.rememberScrolled
import com.ichi2.compose.ui.scrollingPageEdges
import com.ichi2.compose.ui.segment
import java.text.NumberFormat
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

@Composable
internal fun NoteTypesScreen(
    state: ManageNoteTypesState,
    searching: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onQuery: (String) -> Unit,
    onAdd: () -> Unit,
    onNoteType: (NoteTypeItemState) -> Unit,
    onSelect: (NoteTypeItemState) -> Unit,
    onSelectAll: () -> Unit = {},
    onDeselectAll: () -> Unit = {},
    onDeleteSelected: () -> Unit,
    openedId: NoteTypeId? = null,
    constrainWidth: Boolean = true,
) {
    val paper = MaterialTheme.foundation
    val motion = paper.motion
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val scrolled by rememberScrolled(listState)
    val selectedCount = state.noteTypes.count { it.isSelected }
    NoteTypePage(constrainWidth = constrainWidth) {
        AnimatedContent(
            targetState = state.isInMultiSelectMode,
            transitionSpec = { fadeIn(motion.state()) togetherWith fadeOut(motion.state()) },
            label = "note types top bar",
        ) { selecting ->
            when {
                selecting -> {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .barOverContent(scrolled)
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(paper.spacing.touchTarget)) {
                            Icon(
                                painterResource(CommonR.drawable.symbol_close),
                                contentDescription = stringResource(CommonString.dialog_cancel),
                                tint = paper.colors.onBackground,
                            )
                        }
                        Text(
                            pluralStringResource(CommonPlurals.note_types_selected, selectedCount, selectedCount),
                            modifier =
                                Modifier.weight(1f).padding(horizontal = 4.dp).semantics {
                                    heading()
                                    liveRegion = LiveRegionMode.Polite
                                },
                            style = paper.type.summary,
                            color = paper.colors.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ScreenTitleAction(
                            R.drawable.symbol_select_all,
                            stringResource(CommonString.card_browser_select_all),
                            onSelectAll,
                        )
                        if (selectedCount > 0) {
                            ScreenTitleAction(
                                R.drawable.symbol_check_box_outline_blank,
                                stringResource(CommonString.card_browser_select_none),
                                onDeselectAll,
                            )
                        }
                    }
                }
                searching -> SearchBar(state.searchQuery, onQuery, onBack)
                else ->
                    ScreenTitleBar(stringResource(R.string.note_types_title), onBack, scrolled = scrolled) {
                        ScreenTitleAction(CommonR.drawable.symbol_search, stringResource(AppCompatR.string.abc_search_hint), onSearch)
                        ScreenTitleAction(CommonR.drawable.symbol_add, stringResource(R.string.note_type_add_title), onAdd)
                    }
            }
        }
        val noteTypes = state.noteTypes.filter { it.shouldBeDisplayed }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding =
                PaddingValues(
                    start = paper.spacing.screenMargin,
                    top = 4.dp,
                    end = paper.spacing.screenMargin,
                    bottom = if (state.isInMultiSelectMode) 16.dp else pageBottomInset() + 24.dp,
                ),
        ) {
            if (!searching && !state.isInMultiSelectMode) {
                item {
                    Text(
                        stringResource(R.string.note_types_lead),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        style = paper.type.body,
                        color = paper.colors.onBackgroundMuted,
                    )
                }
            }
            itemsIndexed(noteTypes, key = { _, item -> item.id }) { index, item ->
                val interactions = remember { MutableInteractionSource() }
                val isFirst = index == 0
                val isLast = index == noteTypes.lastIndex
                val isSelected = state.isInMultiSelectMode && item.isSelected
                val isOpened = openedId == item.id
                val highlighted = isSelected || (!state.isInMultiSelectMode && isOpened)
                val openedDuringSelection = state.isInMultiSelectMode && isOpened
                val subtitleColor = if (highlighted) scheme.onSecondaryContainer else paper.colors.onBackgroundMuted
                NoteTypeRow(
                    title = item.name,
                    titleColor = if (highlighted) scheme.onSecondaryContainer else paper.colors.onBackground,
                    leading = {
                        AnimatedVisibility(
                            visible = state.isInMultiSelectMode,
                            enter = expandHorizontally(motion.expand(), expandFrom = Alignment.Start) + fadeIn(motion.state()),
                            exit =
                                shrinkHorizontally(motion.quick(Motion.Accelerate), shrinkTowards = Alignment.Start) +
                                    fadeOut(motion.quick()),
                        ) {
                            Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterStart) {
                                Checkbox(
                                    checked = item.isSelected,
                                    onCheckedChange = null,
                                    colors =
                                        CheckboxDefaults.colors(
                                            checkedColor = paper.colors.emphasis,
                                            checkmarkColor = paper.colors.background,
                                            uncheckedColor = subtitleColor,
                                        ),
                                )
                            }
                        }
                    },
                    subtitle = { NoteTypeCaption(noteTypeCounts(item.useCount, item.templateCount), color = subtitleColor) },
                    modifier =
                        Modifier
                            .segment(
                                isFirst = isFirst,
                                isLast = isLast,
                                selected = highlighted,
                                interactions = interactions,
                            ).then(
                                if (openedDuringSelection) {
                                    Modifier.border(2.dp, paper.colors.emphasis, segmentShape(isFirst, isLast))
                                } else {
                                    Modifier
                                },
                            ).combinedClickable(
                                role = if (state.isInMultiSelectMode) Role.Checkbox else Role.Button,
                                interactionSource = interactions,
                                onClick = { onNoteType(item) },
                                onLongClick = { onSelect(item) },
                            ).semantics {
                                if (state.isInMultiSelectMode) {
                                    selected = item.isSelected
                                } else if (openedId != null) {
                                    selected = isOpened
                                }
                            }.padding(horizontal = 16.dp),
                ) {
                    if (!state.isInMultiSelectMode && openedId == null) {
                        SettingsChevron()
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = state.isInMultiSelectMode,
            enter = fadeIn(motion.state()),
            exit = fadeOut(motion.state()),
        ) {
            val deleteLabel = stringResource(CommonString.dialog_positive_delete)
            BrowserSelectionBar(
                enabled = selectedCount > 0,
                actions =
                    listOf(
                        BrowserSelectionShortcut(
                            label = deleteLabel,
                            description = deleteLabel,
                            icon = CommonR.drawable.symbol_delete,
                            action = onDeleteSelected,
                        ),
                    ),
            )
        }
    }
}

@Composable
internal fun NoteTypeDetailPage(
    item: NoteTypeItemState,
    detail: NoteTypeDetails?,
    onBack: (() -> Unit)?,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onAddField: () -> Unit,
    onField: (NoteFieldRef) -> Unit,
    onMove: (NoteFieldRef, Int) -> Unit,
    onTemplate: (NoteTemplateRow) -> Unit,
    constrainWidth: Boolean = true,
) {
    val paper = MaterialTheme.foundation
    val addField = with(LocalContext.current) { TR.sentenceCase.addField }
    val scroll = rememberScrollState()
    val scrolled by rememberScrolled(scroll)
    var actionsOpen by remember { mutableStateOf(false) }
    val fields = detail?.fields.orEmpty()
    val drag = remember(item.id) { FieldDrag() }
    val target by remember(fields, drag, scroll) { derivedStateOf { drag.destination(fields, scroll.value) } }
    NoteTypePage(constrainWidth = constrainWidth) {
        ScreenTitleBar(item.name, onBack, scrolled = scrolled) {
            ScreenTitleAction(
                CommonR.drawable.symbol_more_vert,
                stringResource(AppCompatR.string.abc_action_menu_overflow_description),
            ) { actionsOpen = true }
        }
        Column(
            Modifier
                .onGloballyPositioned {
                    drag.viewportTop = it.positionInWindow().y
                    drag.viewportHeight = it.size.height
                }.fillMaxWidth()
                .verticalScroll(scroll)
                .padding(
                    start = paper.spacing.screenMargin,
                    end = paper.spacing.screenMargin,
                    bottom = pageBottomInset() + 24.dp,
                ),
        ) {
            val counts = noteTypeCounts(item.useCount, detail?.templates?.size ?: item.templateCount)
            Box(Modifier.padding(horizontal = 16.dp)) {
                NoteTypeCaption(stringResource(R.string.note_type_label) + " · " + counts)
            }
            if (detail != null) {
                GroupHeading(stringResource(R.string.note_type_fields), above = 16.dp) {
                    TextAction(
                        addField,
                        onClick = onAddField,
                        modifier = Modifier.heightIn(min = paper.spacing.touchTarget),
                        icon = CommonR.drawable.symbol_add,
                    )
                }
                Spacer(Modifier.height(6.dp))
                fields.forEachIndexed { index, field ->
                    key(field.field) {
                        NoteTypeFieldRow(field, index, fields, target, drag, scroll, onField, onMove)
                    }
                }
                GroupHeading(stringResource(R.string.note_type_templates))
                detail.templates.forEachIndexed { index, template ->
                    val interactions = remember { MutableInteractionSource() }
                    NoteTypeRow(
                        title = template.name,
                        leading = {
                            Icon(
                                painterResource(R.drawable.symbol_stacks),
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp),
                                tint = paper.colors.onBackgroundMuted,
                            )
                        },
                        subtitle = {
                            if (template.frontFields.isNotEmpty() && template.backFields.isNotEmpty()) {
                                val separator = if (LocalLayoutDirection.current == LayoutDirection.Rtl) " ‹ " else " › "
                                NoteTypeCaption(template.frontFields.joinToString() + separator + template.backFields.joinToString())
                            }
                        },
                        modifier =
                            Modifier
                                .segment(isFirst = index == 0, isLast = index == detail.templates.lastIndex, interactions = interactions)
                                .clickable(role = Role.Button, interactionSource = interactions, onClick = { onTemplate(template) })
                                .padding(horizontal = 16.dp),
                    ) { SettingsChevron() }
                }
            }
        }
    }
    if (actionsOpen) {
        ActionSheet(
            title = item.name,
            groups =
                listOf(
                    listOf(
                        SheetAction(
                            label = stringResource(CommonString.rename),
                            icon = R.drawable.symbol_edit,
                            onClick = onRename,
                        ),
                    ),
                    listOf(
                        SheetAction(
                            label = stringResource(CommonString.dialog_positive_delete),
                            icon = CommonR.drawable.symbol_delete,
                            destructive = true,
                            onClick = onDelete,
                        ),
                    ),
                ),
            onDismissRequest = { actionsOpen = false },
        )
    }
    AutoScrollFields(drag, scroll)
}

@Composable
internal fun NoteTypeEmptyDetailPane() {
    val paper = MaterialTheme.foundation
    NoteTypePage(constrainWidth = false) {
        PageHead(
            icon = R.drawable.symbol_description,
            title = stringResource(R.string.note_type_pane_empty_title),
            modifier = Modifier.padding(horizontal = paper.spacing.screenMargin),
        )
    }
}

@Composable
internal fun NoteTypesPaneGutter(
    onDragDeltaPx: (Float) -> Unit,
    onStepDeltaPx: (Float) -> Unit,
) {
    val paper = MaterialTheme.foundation
    val density = LocalDensity.current
    val stepPx = with(density) { 16.dp.toPx() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val description = stringResource(CommonR.string.pane_divider)
    var dragging by remember { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    Box(
        Modifier
            .fillMaxHeight()
            .width(24.dp)
            .background(paper.colors.background)
            .hoverable(interactions)
            .focusable(interactionSource = interactions)
            .semantics { contentDescription = description }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val dir = if (isRtl) -1f else 1f
                when (event.key) {
                    Key.DirectionLeft -> {
                        onStepDeltaPx(-stepPx * dir)
                        true
                    }
                    Key.DirectionRight -> {
                        onStepDeltaPx(stepPx * dir)
                        true
                    }
                    else -> false
                }
            }.draggable(
                orientation = Orientation.Horizontal,
                reverseDirection = isRtl,
                state = rememberDraggableState(onDragDeltaPx),
                onDragStarted = { dragging = true },
                onDragStopped = { dragging = false },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .focusRing(interactions, CircleShape)
                .size(width = if (dragging) 6.dp else 4.dp, height = if (dragging) 56.dp else 48.dp)
                .clip(CircleShape)
                .background(
                    when {
                        dragging -> paper.colors.emphasis
                        hovered -> paper.colors.onBackgroundMuted
                        else -> MaterialTheme.colorScheme.outline
                    },
                ),
        )
    }
}

@Composable
private fun NoteTypeFieldRow(
    row: NoteFieldRow,
    index: Int,
    fields: List<NoteFieldRow>,
    destination: Int,
    drag: FieldDrag,
    scroll: ScrollState,
    onField: (NoteFieldRef) -> Unit,
    onMove: (NoteFieldRef, Int) -> Unit,
) {
    val paper = MaterialTheme.foundation
    val currentMove by rememberUpdatedState(onMove)
    val currentIndex by rememberUpdatedState(index)
    val currentFields by rememberUpdatedState(fields)
    val label = stringResource(R.string.note_type_field_actions, row.field.name)
    var handleY by remember { mutableFloatStateOf(0f) }
    val dragging = drag.active == index
    val target = !dragging && destination == index
    val interactions = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { drag.rowHeights[row.field] = it.height }
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = if (dragging) drag.translation(scroll.value) else 0f },
    ) {
        NoteTypeRow(
            title = row.field.name,
            subtitle = {
                val sort = if (row.sortsBrowser) stringResource(R.string.note_type_field_sort_label) else null
                val keyboard = row.keyboard?.let { stringResource(R.string.note_type_field_keyboard_label, it.getDisplayName(it)) }
                val subtitle = listOfNotNull(sort, keyboard).joinToString(" · ")
                if (subtitle.isNotEmpty()) NoteTypeCaption(subtitle)
            },
            leading = {
                Box(
                    Modifier
                        .size(paper.spacing.touchTarget)
                        .onGloballyPositioned { handleY = it.positionInWindow().y }
                        .pointerInput(row.field, drag, scroll) {
                            detectDragGestures(
                                onDragStart = { drag.start(currentIndex, scroll.value, handleY + it.y) },
                                onDragCancel = { drag.stop() },
                                onDragEnd = {
                                    val from = drag.active
                                    val to = drag.destination(currentFields, scroll.value)
                                    drag.stop()
                                    if (from >= 0 && from != to) currentMove(row.field, to)
                                },
                            ) { change, amount ->
                                change.consume()
                                drag.windowY += amount.y
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.symbol_drag_indicator),
                        contentDescription = null,
                        // where the icons of other rows stand
                        modifier = Modifier.offset(x = 4.dp),
                        tint = if (dragging || target) paper.colors.emphasis else paper.colors.onBackgroundMuted,
                    )
                }
            },
            modifier =
                Modifier
                    // where the dragged field would land
                    .segment(isFirst = index == 0, isLast = index == fields.lastIndex, selected = target, interactions = interactions)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = label,
                        interactionSource = interactions,
                        onClick = { onField(row.field) },
                    ).padding(end = 16.dp),
        ) {
            Icon(painterResource(CommonR.drawable.symbol_more_vert), contentDescription = null, tint = paper.colors.onBackgroundMuted)
        }
    }
}

private class FieldDrag {
    val rowHeights = mutableStateMapOf<NoteFieldRef, Int>()
    var active by mutableIntStateOf(-1)
        private set
    var windowY by mutableFloatStateOf(0f)
    var viewportTop = 0f
    var viewportHeight = 0
    private var anchorY = 0f
    private var anchorScroll = 0

    fun start(
        index: Int,
        scroll: Int,
        pointerY: Float,
    ) {
        anchorY = pointerY
        anchorScroll = scroll
        windowY = pointerY
        active = index
    }

    fun stop() {
        active = -1
    }

    fun translation(scroll: Int) = windowY - anchorY + scroll - anchorScroll

    fun destination(
        fields: List<NoteFieldRow>,
        scroll: Int,
    ): Int {
        if (active !in fields.indices) return -1
        val anchor = (0 until active).sumOf { rowHeights[fields[it].field] ?: 0 } + (rowHeights[fields[active].field] ?: 0) / 2
        val center = anchor + translation(scroll)
        var end = 0
        for (index in fields.indices) {
            end += rowHeights[fields[index].field] ?: 0
            if (center < end) return index
        }
        return fields.lastIndex
    }
}

@Composable
private fun AutoScrollFields(
    drag: FieldDrag,
    scroll: ScrollState,
) {
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    LaunchedEffect(drag.active) {
        if (drag.active < 0) return@LaunchedEffect
        while (true) {
            withFrameNanos {
                val y = drag.windowY - drag.viewportTop
                val delta =
                    when {
                        y < edge -> (y - edge).coerceAtLeast(-edge)
                        y > drag.viewportHeight - edge -> (y - drag.viewportHeight + edge).coerceAtMost(edge)
                        else -> 0f
                    }
                if (delta != 0f) scroll.dispatchRawDelta(delta / 4)
            }
        }
    }
}

@Composable
internal fun NoteTypeRow(
    title: String,
    modifier: Modifier = Modifier,
    titleColor: Color? = null,
    subtitle: @Composable () -> Unit = {},
    leading: (@Composable () -> Unit)? = null,
    emphasized: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val paper = MaterialTheme.foundation
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = paper.type.rowTitle,
                color = titleColor ?: if (emphasized) paper.colors.emphasis else paper.colors.onBackground,
            )
            subtitle()
        }
        trailing()
    }
}

@Composable
internal fun NoteTypeCaption(
    text: String,
    color: Color = MaterialTheme.foundation.colors.onBackgroundMuted,
) {
    val paper = MaterialTheme.foundation
    Text(text, style = paper.type.caption, color = color)
}

@Composable
private fun NoteTypePage(
    constrainWidth: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.foundation.colors.background)
            .scrollingPageEdges(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = if (constrainWidth) Modifier.widthIn(max = 640.dp).fillMaxSize() else Modifier.fillMaxSize(),
            content = content,
        )
    }
}

/** Takes the place of the [ScreenTitleBar] */
@Composable
private fun SearchBar(
    query: String,
    onQuery: (String) -> Unit,
    onBack: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    SearchField(
        query,
        onQuery,
        prompt = stringResource(AppCompatR.string.abc_search_hint),
        Modifier.padding(horizontal = MaterialTheme.foundation.spacing.screenMargin, vertical = 4.dp).focusRequester(focus),
        onBack = onBack,
    )
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
}

@Composable
private fun noteTypeCounts(
    notes: Int,
    templates: Int,
): String {
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val noteCount = pluralStringResource(R.plurals.note_type_note_count, notes, number.format(notes))
    val templateCount = pluralStringResource(R.plurals.note_type_template_count, templates, number.format(templates))
    return "$noteCount · $templateCount"
}
