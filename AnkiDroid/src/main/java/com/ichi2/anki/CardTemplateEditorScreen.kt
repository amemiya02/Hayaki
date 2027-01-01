// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.InputType
import android.text.Spannable
import android.text.style.ForegroundColorSpan
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentContainerView
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.notetype.templateFieldPlaceholder
import com.ichi2.anki.preferences.PrimaryAction
import com.ichi2.anki.preferences.ScreenTitleAction
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.anki.previewer.PreviewerTabs
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.Segments
import com.ichi2.compose.ui.SegmentsSize
import com.ichi2.compose.ui.dialogs.ActionSheet
import com.ichi2.compose.ui.dialogs.SheetAction
import com.ichi2.compose.ui.focusRing
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

internal enum class TemplateEditorAction {
    PREVIEW,
    SAVE,
    ADD,
    RENAME,
    REPOSITION,
    DECK_OVERRIDE,
    BROWSER_APPEARANCE,
    INSERT_FIELD,
    COPY,
    RESTORE,
    DELETE,
}

@Composable
internal fun CardTemplateEditorScreen(
    noteTypeName: String,
    templateNames: List<String>,
    selectedTemplate: Int,
    section: EditorViewType,
    availableFields: List<String>,
    deckOverrideEnabled: Boolean,
    dynamicTemplates: Boolean,
    saving: Boolean,
    splitPane: Boolean,
    panePreferences: SharedPreferences,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onSelectTemplate: (Int) -> Unit,
    onSelectSection: (EditorViewType) -> Unit,
    onInsertField: (String) -> Unit,
    onAction: (TemplateEditorAction) -> Unit,
    onEditorReady: (EditText) -> Unit,
    onTextChanged: (String) -> Unit,
    onInsertFieldRequest: () -> Unit,
    onPreviewReady: (FragmentContainerView) -> Unit,
) {
    val paper = MaterialTheme.foundation
    val context = LocalContext.current
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var codeText by remember { mutableStateOf("") }
    val problem =
        remember(codeText, section, availableFields) {
            if (section == EditorViewType.STYLING) null else findTemplateProblem(context, codeText, availableFields)
        }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(paper.colors.background).windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val compactHeight = maxHeight < 240.dp
        val combineTabRows = compactHeight && !splitPane && maxWidth >= 560.dp
        Column(Modifier.fillMaxSize()) {
            ScreenTitleBar(
                title = stringResource(R.string.note_type_templates),
                subtitle = noteTypeName.takeIf { !compactHeight },
                onBack = onBack,
                primaryAction =
                    PrimaryAction(
                        label = stringResource(CommonString.save),
                        enabled = !saving,
                        busy = saving,
                        onClick = { onAction(TemplateEditorAction.SAVE) },
                    ),
                actions = {
                    if (!splitPane) {
                        ScreenTitleAction(
                            icon = R.drawable.symbol_visibility,
                            label = stringResource(CommonString.card_editor_preview_card),
                            onClick = { if (!saving) onAction(TemplateEditorAction.PREVIEW) },
                        )
                    }
                    ScreenTitleAction(
                        icon = CommonR.drawable.symbol_more_vert,
                        label = stringResource(AppCompatR.string.abc_action_menu_overflow_description),
                        onClick = { if (!saving) menuOpen = true },
                    )
                },
            )
            if (combineTabRows) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        PreviewerTabs(templateNames, selectedTemplate, onSelectTemplate)
                    }
                    Box(Modifier.weight(2f)) {
                        TemplateSections(section, onSelectSection, compactHeight = true)
                    }
                }
            } else {
                PreviewerTabs(templateNames, selectedTemplate, onSelectTemplate)
            }
            val editor: @Composable () -> Unit = {
                Column(Modifier.fillMaxSize()) {
                    if (!combineTabRows) TemplateSections(section, onSelectSection, compactHeight)
                    TemplateCode(
                        section = section,
                        enabled = !saving,
                        hasProblem = problem != null,
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = paper.spacing.screenMargin)
                                .padding(bottom = if (problem == null && section == EditorViewType.STYLING) 12.dp else 8.dp),
                        onReady = {
                            codeText = it.text?.toString().orEmpty()
                            onEditorReady(it)
                        },
                        onTextChanged = {
                            codeText = it
                            onTextChanged(it)
                        },
                        onInsertFieldRequest = onInsertFieldRequest,
                    )
                    if (problem != null) {
                        Text(
                            text = problem,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = paper.spacing.screenMargin + 4.dp)
                                    .padding(bottom = 8.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                            style = paper.type.caption,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (section != EditorViewType.STYLING && !compactHeight) {
                        FieldInsertRow(availableFields, onInsertField, onInsertFieldRequest)
                    }
                }
            }
            if (splitPane) {
                TemplateEditorPanes(
                    Modifier.weight(1f).fillMaxWidth(),
                    panePreferences,
                    editor,
                    onPreviewReady,
                )
            } else {
                Box(Modifier.weight(1f).fillMaxWidth()) { editor() }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    if (menuOpen) {
        ActionSheet(
            title = templateNames[selectedTemplate],
            groups =
                templateActionGroups(
                    context = context,
                    canReorder = !dynamicTemplates && templateNames.size > 1,
                    canDelete = templateNames.size > 1,
                    canAdd = !dynamicTemplates,
                    canInsert = section != EditorViewType.STYLING,
                    deckOverrideEnabled = deckOverrideEnabled,
                    onAction = onAction,
                ),
            onDismissRequest = { menuOpen = false },
        )
    }
}

internal fun templateSectionLabel(
    context: Context,
    section: EditorViewType,
): String =
    with(context) {
        when (section) {
            EditorViewType.FRONT -> TR.sentenceCase.frontTemplate
            EditorViewType.BACK -> TR.sentenceCase.backTemplate
            EditorViewType.STYLING -> TR.cardTemplatesTemplateStyling()
        }
    }

@Composable
private fun TemplateSections(
    section: EditorViewType,
    onSelect: (EditorViewType) -> Unit,
    compactHeight: Boolean,
) {
    val paper = MaterialTheme.foundation
    val context = LocalContext.current
    Segments(
        title = stringResource(R.string.note_type_templates),
        options = EditorViewType.entries.map { templateSectionLabel(context, it) },
        selected = EditorViewType.entries.indexOf(section),
        onSelect = { onSelect(EditorViewType.entries[it]) },
        size = if (compactHeight) SegmentsSize.Compact else SegmentsSize.Regular,
        role = Role.Tab,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = paper.spacing.screenMargin, vertical = if (compactHeight) 2.dp else 8.dp),
    )
}

@Composable
private fun FieldInsertRow(
    fields: List<String>,
    onInsertField: (String) -> Unit,
    onOpenPicker: () -> Unit,
) {
    val paper = MaterialTheme.foundation
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .heightIn(min = 56.dp)
            .horizontalScroll(rememberScrollState())
            .padding(start = 4.dp, top = 4.dp, end = paper.spacing.screenMargin, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onOpenPicker, modifier = Modifier.size(paper.spacing.touchTarget)) {
            Icon(
                painterResource(R.drawable.symbol_code),
                contentDescription = stringResource(CommonString.card_template_editor_insert_field),
                tint = paper.colors.onBackgroundMuted,
            )
        }
        fields.forEach { field ->
            FieldInsertChip(onClick = { onInsertField(field) }) {
                Text(field, style = paper.type.button, color = paper.colors.onBackground, maxLines = 1)
            }
        }
    }
}

@Composable
private fun FieldInsertChip(
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val paper = MaterialTheme.foundation
    val touchTarget = paper.spacing.touchTarget
    val minWidthPx = with(LocalDensity.current) { touchTarget.toPx() }
    var isTouchable by remember { mutableStateOf(true) }
    Box(
        Modifier
            .widthIn(min = touchTarget)
            .heightIn(min = touchTarget)
            .onGloballyPositioned { isTouchable = it.boundsInRoot().width >= minWidthPx - 0.5f }
            // At the edge of the row, a clipped chip hints that the row scrolls.
            .then(
                if (isTouchable) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier.clearAndSetSemantics { hideFromAccessibility() }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .heightIn(min = 32.dp)
                .clip(paper.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(paper.shapes.hairline, paper.colors.outline, paper.shapes.small)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

private fun templateActionGroups(
    context: Context,
    canReorder: Boolean,
    canDelete: Boolean,
    canAdd: Boolean,
    canInsert: Boolean,
    deckOverrideEnabled: Boolean,
    onAction: (TemplateEditorAction) -> Unit,
): List<List<SheetAction>> {
    val cardTypeGroup =
        buildList {
            if (canAdd) {
                add(
                    SheetAction(
                        context.getString(CommonString.add_card_type),
                        CommonR.drawable.symbol_add,
                    ) { onAction(TemplateEditorAction.ADD) },
                )
                add(
                    SheetAction(
                        context.getString(CommonString.rename_card_type),
                        R.drawable.symbol_edit,
                    ) { onAction(TemplateEditorAction.RENAME) },
                )
            }
            if (canReorder) {
                add(
                    SheetAction(
                        context.getString(CommonString.card_template_reposition_template),
                        R.drawable.symbol_swap_horiz,
                    ) { onAction(TemplateEditorAction.REPOSITION) },
                )
            }
            if (canAdd) {
                val status =
                    if (deckOverrideEnabled) {
                        CommonString.card_template_editor_deck_override_on
                    } else {
                        CommonString.card_template_editor_deck_override_off
                    }
                add(
                    SheetAction(
                        context.getString(status),
                        R.drawable.symbol_move_selection_right,
                    ) { onAction(TemplateEditorAction.DECK_OVERRIDE) },
                )
            }
        }
    val toolsGroup =
        buildList {
            add(
                SheetAction(
                    with(context) { TR.sentenceCase.browserAppearance },
                    R.drawable.symbol_view_list,
                ) { onAction(TemplateEditorAction.BROWSER_APPEARANCE) },
            )
            if (canInsert) {
                add(
                    SheetAction(
                        context.getString(CommonString.card_template_editor_insert_field),
                        R.drawable.symbol_code,
                    ) { onAction(TemplateEditorAction.INSERT_FIELD) },
                )
            }
            add(
                SheetAction(
                    context.getString(CommonString.copy_as_markdown),
                    R.drawable.symbol_content_copy,
                ) { onAction(TemplateEditorAction.COPY) },
            )
            add(
                SheetAction(
                    with(context) { TR.sentenceCase.restoreToDefault },
                    R.drawable.symbol_restart_alt,
                ) { onAction(TemplateEditorAction.RESTORE) },
            )
        }
    val deleteGroup =
        if (canDelete) {
            listOf(
                SheetAction(
                    context.getString(CommonString.delete_card_type),
                    CommonR.drawable.symbol_delete,
                    destructive = true,
                ) { onAction(TemplateEditorAction.DELETE) },
            )
        } else {
            emptyList()
        }
    return listOf(cardTypeGroup, toolsGroup, deleteGroup).filter { it.isNotEmpty() }
}

/**
 * Checks template markup for common syntax or field errors and returns a localized message with the
 * 1-based line number, or null when no problem is detected.
 */
internal fun findTemplateProblem(
    context: Context,
    code: String,
    availableFields: List<String>,
): String? {
    if (code.isBlank()) return null
    val knownFields = availableFields.map { it.lowercase() }.toSet()
    val sectionStack = ArrayDeque<Pair<String, Int>>()
    var line = 1
    var i = 0
    while (i < code.length) {
        if (code[i] == '\n') {
            line++
            i++
            continue
        }
        if (i + 1 < code.length && code[i] == '{' && code[i + 1] == '{') {
            val close = code.indexOf("}}", startIndex = i + 2)
            if (close < 0) {
                return context.getString(R.string.template_problem_unclosed, line)
            }
            val raw = code.substring(i + 2, close).trim()
            if (raw.isNotEmpty()) {
                when (raw.first()) {
                    '#', '^' -> {
                        val name = raw.drop(1).trim()
                        if (name.isNotEmpty()) sectionStack.addLast(name to line)
                    }
                    '/' -> {
                        val name = raw.drop(1).trim()
                        val open = sectionStack.lastOrNull()
                        if (open == null || !open.first.equals(name, ignoreCase = true)) {
                            return context.getString(R.string.template_problem_mismatched_section, line, name)
                        }
                        sectionStack.removeLast()
                    }
                    else -> {
                        // Filter chains like `cloze:Text` or `hint:Back` refer to the field after the last colon.
                        val fieldName = raw.substringAfterLast(':').trim()
                        if (
                            fieldName.isNotEmpty() &&
                            fieldName.lowercase() !in knownFields &&
                            fieldName.lowercase() !in SPECIAL_TEMPLATE_FIELDS
                        ) {
                            return context.getString(R.string.template_problem_unknown_field, line, fieldName)
                        }
                    }
                }
            }
            line += code.substring(i, close + 2).count { it == '\n' }
            i = close + 2
        } else {
            i++
        }
    }
    sectionStack.lastOrNull()?.let { (_, openLine) ->
        return context.getString(R.string.template_problem_unclosed, openLine)
    }
    return null
}

private val SPECIAL_TEMPLATE_FIELDS =
    setOf("frontside", "tags", "type", "deck", "subdeck", "cardflag", "card", "cardid")

@Composable
private fun TemplateEditorPanes(
    modifier: Modifier,
    panePreferences: SharedPreferences,
    editor: @Composable () -> Unit,
    onPreviewReady: (FragmentContainerView) -> Unit,
) {
    val paper = MaterialTheme.foundation
    BoxWithConstraints(modifier) {
        val legacyStart = panePreferences.getFloat("cardTemplateEditorPaneWeight", 3f)
        val legacyEnd = panePreferences.getFloat("cardTemplatePreviewerPaneWeight", 2f)
        var fraction by remember { mutableFloatStateOf(legacyStart / (legacyStart + legacyEnd)) }
        var dragging by remember { mutableStateOf(false) }
        val paneWidth = (maxWidth - 24.dp).coerceAtLeast(1.dp)
        val density = LocalDensity.current
        val minimum = (240.dp * density.fontScale / paneWidth).coerceIn(0.1f, 0.5f)
        val widthPx = with(density) { paneWidth.toPx() }
        val stepPx = with(density) { 16.dp.toPx() }
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val dividerDescription = stringResource(CommonR.string.pane_divider)
        val saveSplit = {
            panePreferences.edit {
                putFloat("cardTemplateEditorPaneWeight", fraction * 5)
                putFloat("cardTemplatePreviewerPaneWeight", (1 - fraction) * 5)
            }
        }
        val moveBy = { deltaPx: Float ->
            fraction = (fraction.coerceIn(minimum, 1f - minimum) + deltaPx / widthPx).coerceIn(minimum, 1f - minimum)
        }
        val interactions = remember { MutableInteractionSource() }
        val hovered by interactions.collectIsHoveredAsState()
        Row(Modifier.fillMaxSize()) {
            val editorWeight = fraction.coerceIn(minimum, 1f - minimum)
            Box(Modifier.weight(editorWeight).fillMaxHeight()) { editor() }
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(24.dp)
                    .hoverable(interactions)
                    .focusable(interactionSource = interactions)
                    .semantics { contentDescription = dividerDescription }
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        val dir = if (isRtl) -1f else 1f
                        when (event.key) {
                            Key.DirectionLeft -> {
                                moveBy(-stepPx * dir)
                                saveSplit()
                                true
                            }
                            Key.DirectionRight -> {
                                moveBy(stepPx * dir)
                                saveSplit()
                                true
                            }
                            else -> false
                        }
                    }.draggable(
                        orientation = Orientation.Horizontal,
                        reverseDirection = isRtl,
                        state = rememberDraggableState { delta -> moveBy(delta) },
                        onDragStarted = { dragging = true },
                        onDragStopped = {
                            dragging = false
                            saveSplit()
                        },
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
            AndroidView(
                factory = { FragmentContainerView(it).apply { id = R.id.fragment_container }.also(onPreviewReady) },
                modifier = Modifier.weight(1f - editorWeight).fillMaxHeight(),
            )
        }
    }
}

@SuppressLint("RtlHardcoded") // Template source and its line numbers are left-to-right.
@Composable
private fun TemplateCode(
    section: EditorViewType,
    enabled: Boolean,
    hasProblem: Boolean,
    modifier: Modifier,
    onReady: (EditText) -> Unit,
    onTextChanged: (String) -> Unit,
    onInsertFieldRequest: () -> Unit,
) {
    val paper = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val currentSection by rememberUpdatedState(section)
    val currentInsertRequest by rememberUpdatedState(onInsertFieldRequest)
    val currentTextChanged by rememberUpdatedState(onTextChanged)
    var focused by remember { mutableStateOf(false) }
    val shape = paper.shapes.group
    val outlineColor =
        when {
            hasProblem -> scheme.error
            focused -> paper.colors.emphasis
            else -> paper.colors.outline
        }
    val outlineWidth = if (focused || hasProblem) 2.dp else paper.shapes.hairline
    Box(
        modifier
            .clip(shape)
            .background(scheme.surfaceContainerLow)
            .border(outlineWidth, outlineColor, shape),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                TemplateCodeInput(context).apply {
                    id = R.id.edit_text
                    isSaveEnabled = false // The Activity persists the code and the selection by template and section.
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                    typeface = Typeface.MONOSPACE
                    gravity = Gravity.TOP or Gravity.LEFT
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    textDirection = View.TEXT_DIRECTION_LTR
                    setHorizontallyScrolling(false)
                    background = null
                    setPadding(dp(44), dp(16), dp(16), dp(16))
                    isVerticalScrollBarEnabled = true
                    setOnFocusChangeListener { _, hasFocus -> focused = hasFocus }
                    val actions =
                        object : ActionMode.Callback {
                            override fun onCreateActionMode(
                                mode: ActionMode,
                                menu: Menu,
                            ) = true

                            override fun onPrepareActionMode(
                                mode: ActionMode,
                                menu: Menu,
                            ): Boolean {
                                if (currentSection == EditorViewType.STYLING || menu.findItem(INSERT_FIELD) != null) return false
                                menu.add(Menu.FIRST, INSERT_FIELD, 0, context.getString(CommonString.card_template_editor_insert_field))
                                return true
                            }

                            override fun onActionItemClicked(
                                mode: ActionMode,
                                item: MenuItem,
                            ): Boolean {
                                if (item.itemId != INSERT_FIELD) return false
                                mode.finish()
                                currentInsertRequest()
                                return true
                            }

                            override fun onDestroyActionMode(mode: ActionMode) = Unit
                        }
                    customInsertionActionModeCallback = actions
                    customSelectionActionModeCallback = actions
                    doAfterTextChanged {
                        highlightFields()
                        currentTextChanged(text.toString())
                    }
                    onReady(this)
                }
            },
            update = {
                it.isEnabled = enabled
                it.contentDescription = templateSectionLabel(it.context, section)
                it.textSize = paper.type.body.fontSize.value
                it.setTextColor(paper.colors.onBackground.toArgb())
                it.fieldColor = paper.colors.emphasis.toArgb()
                it.lineColor = paper.colors.onBackgroundMuted.toArgb()
                it.highlightFields()
            },
        )
    }
}

private const val INSERT_FIELD = 1

/** Retains the platform's multiline editor and its IME, selection toolbar and editing shortcuts. */
private class TemplateCodeInput(
    context: Context,
) : EditText(context) {
    private val linePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
    var fieldColor = 0
    var lineColor = 0
    private var gutterSize = 0

    fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    fun highlightFields() {
        val code = text ?: return
        code.getSpans(0, code.length, FieldSpan::class.java).forEach(code::removeSpan)
        templateFieldPlaceholder.findAll(code).forEach { match ->
            code.setSpan(FieldSpan(fieldColor), match.range.first, match.range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        linePaint.textSize = textSize * 0.76f
        val digits = (code.count { it == '\n' } + 1).toString().length
        val newWidth = dp(28) + linePaint.measureText("0".repeat(digits.coerceAtLeast(2))).toInt()
        if (gutterSize != newWidth) {
            gutterSize = newWidth
            setPadding(gutterSize, paddingTop, paddingRight, paddingBottom)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val codeLayout = layout ?: return
        val code = text ?: return
        linePaint.color = lineColor
        val firstVisibleLine = codeLayout.getLineForVertical(scrollY)
        val lastVisibleLine = codeLayout.getLineForVertical(scrollY + height)
        val firstOffset = codeLayout.getLineStart(firstVisibleLine)
        val startsInWrappedLine = firstOffset != 0 && code[firstOffset - 1] != '\n'
        var sourceLine = code.subSequence(0, firstOffset).count { it == '\n' } + if (startsInWrappedLine) 2 else 1
        for (line in firstVisibleLine..lastVisibleLine) {
            val start = codeLayout.getLineStart(line)
            if (start == 0 || code[start - 1] == '\n') {
                canvas.drawText(
                    sourceLine.toString(),
                    (gutterSize - dp(12) + scrollX).toFloat(),
                    (extendedPaddingTop + codeLayout.getLineBaseline(line)).toFloat(),
                    linePaint,
                )
                sourceLine++
            }
        }
    }

    private class FieldSpan(
        color: Int,
    ) : ForegroundColorSpan(color)
}
