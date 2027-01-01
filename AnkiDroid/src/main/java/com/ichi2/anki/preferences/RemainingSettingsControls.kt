// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.text.InputType
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.compose.theme.DISABLED_CONTAINER_ALPHA
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.Haptic
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.perform
import com.ichi2.compose.theme.widgetBorder
import com.ichi2.compose.ui.HayakiSlider
import com.ichi2.compose.ui.HayakiTextField
import com.ichi2.compose.ui.dialogs.DialogAction
import com.ichi2.compose.ui.dialogs.DialogActionStyle
import com.ichi2.compose.ui.dialogs.DialogChoice
import com.ichi2.compose.ui.dialogs.DialogChoiceRow
import com.ichi2.compose.ui.dialogs.ErrorDialog
import com.ichi2.compose.ui.dialogs.PaperDialog
import com.ichi2.compose.ui.dialogs.SingleChoiceDialog
import com.ichi2.compose.ui.dialogs.TextInputDialog
import com.ichi2.preferences.DialogPreference
import com.ichi2.preferences.ExternalDirectorySelectionPreference
import com.ichi2.preferences.IncrementerNumberRangePreferenceCompat
import com.ichi2.preferences.IncrementerNumberRangePreferenceCompat.Companion.ValidationResult
import com.ichi2.preferences.ListPreference
import com.ichi2.preferences.NumberRangePreferenceCompat
import com.ichi2.preferences.Preference
import com.ichi2.preferences.SliderPreference
import com.ichi2.preferences.SwitchPreference
import com.ichi2.preferences.VersatileTextPreference
import com.ichi2.preferences.VersatileTextWithASwitchPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.math.roundToInt
import com.ichi2.anki.common.android.R as CommonR

@Composable
internal fun PreferenceRow(
    preference: Preference,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier,
    highlighted: Boolean,
) {
    val title = preference.title.toString()
    val summary = preference.summary?.toString()
    val enabled = preference.isEnabled
    val warningIcon =
        when (preference.key) {
            stringResource(R.string.pref_allow_dangerous_js_api),
            stringResource(R.string.pref_allow_card_external_launch_key),
            -> CommonR.drawable.symbol_warning
            else -> null
        }
    when (preference) {
        is SwitchPreference ->
            SegmentedSwitchRow(
                title = title,
                checked = preference.isChecked,
                onChange = { preference.performClick() },
                isFirst = isFirst,
                isLast = isLast,
                summary = summary,
                enabled = enabled,
                modifier = modifier,
                highlighted = highlighted,
                icon = warningIcon,
            )
        is SliderPreference -> SliderSetting(preference, title, summary, isFirst, isLast, modifier, highlighted)
        else ->
            SegmentedRow(
                title = title,
                summary = summary.takeUnless { preference.summaryIsValue },
                value = summary.takeIf { preference.summaryIsValue },
                enabled = enabled,
                onClick = if (preference.isSelectable) preference::performClick else null,
                isFirst = isFirst,
                isLast = isLast,
                modifier = modifier,
                highlighted = highlighted,
                trailing = {
                    if (preference is VersatileTextWithASwitchPreference) {
                        val canToggle = !preference.text.isNullOrEmpty()
                        SettingsSwitch(
                            checked = preference.switchChecked,
                            enabled = enabled,
                            modifier = Modifier.semantics { contentDescription = title },
                            onChange = if (canToggle) { checked -> preference.switchChecked = checked } else null,
                        )
                    } else if (preference.fragment != null) {
                        SettingsChevron()
                    }
                },
            )
    }
}

@Composable
private fun SliderSetting(
    preference: SliderPreference,
    title: String,
    summary: String?,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier,
    highlighted: Boolean,
) {
    val answerSizeKey = stringResource(R.string.answer_button_size_pref_key)
    val preview: (@Composable (Int) -> Unit)? =
        if (preference.key == answerSizeKey) {
            { percentage -> AnswerButtonsSizePreview(percentage) }
        } else {
            null
        }
    SettingsSlider(
        title = title,
        summary = summary,
        value = preference.value,
        valueRange = preference.valueFrom..preference.valueTo,
        stepSize = preference.stepSize,
        label = preference::valueLabel,
        enabled = preference.isEnabled,
        isFirst = isFirst,
        isLast = isLast,
        modifier = modifier,
        highlighted = highlighted,
        footer = preview,
        onValueChangeFinished = { proposed ->
            if (proposed != preference.value && preference.callChangeListener(proposed)) preference.value = proposed
            preference.value
        },
    )
}

/**
 * A settings row with a slider. [onValueChangeFinished] receives the chosen value when the user
 * lets go and returns the value actually stored, which the slider then shows. Tapping the value
 * opens the number editor for exact entry.
 */
@Composable
internal fun SettingsSlider(
    title: String,
    value: Int,
    valueRange: IntRange,
    onValueChangeFinished: (Int) -> Int,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    summary: String? = null,
    stepSize: Float = 0f,
    label: (Int) -> String? = { null },
    unit: String? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    footer: (@Composable (Int) -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    var current by remember(value) { mutableFloatStateOf(value.toFloat()) }
    var editingNumber by rememberSaveable { mutableStateOf(false) }
    val currentInt = current.roundToInt()
    val valueLabel = label(currentInt)
    Column(
        modifier
            .settingsSegment(isFirst, isLast, highlighted)
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = if (footer != null) 12.dp else 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                title,
                Modifier.weight(1f),
                color = if (enabled) foundation.colors.onBackground else foundation.colors.onBackgroundMuted,
                style = foundation.type.rowTitle,
            )
            if (valueLabel != null) {
                val figures = foundation.type.button.copy(fontFeatureSettings = "tnum")
                Box(
                    modifier =
                        Modifier
                            .heightIn(min = foundation.spacing.touchTarget)
                            .clip(foundation.shapes.small)
                            .clickable(enabled = enabled, role = Role.Button) { editingNumber = true }
                            .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        valueLabel,
                        color = if (enabled) foundation.colors.emphasis else foundation.colors.onBackgroundMuted,
                        style = figures,
                    )
                }
            }
        }
        if (summary != null) {
            Text(summary, color = foundation.colors.onBackgroundMuted, style = foundation.type.body)
        }
        HayakiSlider(
            value = current,
            onValueChange = { current = it },
            label = title,
            valueLabel = valueLabel,
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
            steps = if (stepSize == 0f) 0 else ((valueRange.last - valueRange.first) / stepSize).roundToInt() - 1,
            enabled = enabled,
            onValueChangeFinished = { current = onValueChangeFinished(current.roundToInt()).toFloat() },
        )
        if (footer != null) {
            Box(Modifier.padding(top = 8.dp)) {
                footer(currentInt)
            }
        }
    }
    if (editingNumber) {
        NumberEditorDialog(
            title = title,
            initialValue = currentInt,
            min = valueRange.first,
            max = valueRange.last,
            step = stepSize.roundToInt().coerceAtLeast(1),
            unit = unit ?: inferSliderUnit(label(valueRange.first)),
            onConfirm = { chosen ->
                editingNumber = false
                current = onValueChangeFinished(chosen).toFloat()
            },
            onDismiss = { editingNumber = false },
        )
    }
}

private fun inferSliderUnit(sampleLabel: String?): String? =
    sampleLabel
        ?.replace(Regex("[\\d\\s.,+\u2212-]+"), "")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

/** Live Rating row scaled by the answer buttons' size slider (100%–200%). */
@Composable
private fun AnswerButtonsSizePreview(percentage: Int) {
    val foundation = MaterialTheme.foundation
    val signals = LocalHayakiSignals.current
    val scaledHeight = foundation.spacing.answerButton * (percentage.coerceIn(100, 200) / 100f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val twoRows = LocalDensity.current.fontScale >= PREVIEW_TWO_ROWS_SCALE || maxWidth < 300.dp
        if (twoRows) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewRatingRow(scaledHeight) {
                    PreviewRatingTile(CommonR.string.ease_button_again, signals.learning, signals.learningTint, isAnchor = false)
                    PreviewRatingTile(CommonR.string.ease_button_hard, signals.hard, signals.hardTint, isAnchor = false)
                }
                PreviewRatingRow(scaledHeight) {
                    PreviewRatingTile(CommonR.string.ease_button_good, signals.due, signals.dueTint, isAnchor = true)
                    PreviewRatingTile(CommonR.string.ease_button_easy, signals.new, signals.newTint, isAnchor = false)
                }
            }
        } else {
            PreviewRatingRow(scaledHeight) {
                PreviewRatingTile(CommonR.string.ease_button_again, signals.learning, signals.learningTint, isAnchor = false)
                PreviewRatingTile(CommonR.string.ease_button_hard, signals.hard, signals.hardTint, isAnchor = false)
                PreviewRatingTile(CommonR.string.ease_button_good, signals.due, signals.dueTint, isAnchor = true)
                PreviewRatingTile(CommonR.string.ease_button_easy, signals.new, signals.newTint, isAnchor = false)
            }
        }
    }
}

@Composable
private fun PreviewRatingRow(
    minHeight: Dp,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = minHeight),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun RowScope.PreviewRatingTile(
    @StringRes label: Int,
    signal: Color,
    tint: Color,
    isAnchor: Boolean,
) {
    val foundation = MaterialTheme.foundation
    val shape = foundation.shapes.large
    Box(
        modifier =
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(shape)
                .background(tint)
                .then(if (isAnchor) Modifier.border(width = 1.5.dp, color = signal, shape = shape) else Modifier)
                .padding(horizontal = 4.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(label),
            style = foundation.type.answer,
            color = signal,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun SettingEditor(
    preference: DialogPreference,
    onDismiss: () -> Unit,
    showDialog: (@Composable (() -> Unit) -> Unit) -> Unit,
) {
    val title = (preference.dialogTitle ?: preference.title).toString()
    when (preference) {
        is ExternalDirectorySelectionPreference -> DirectoryEditor(preference, title, onDismiss, showDialog)
        is ListPreference -> {
            val labels = preference.entries.orEmpty()
            val values = preference.entryValues.orEmpty()
            SingleChoiceDialog(
                title = title,
                choices = labels.map { DialogChoice(it.toString()) },
                selectedIndex = preference.findIndexOfValue(preference.value).takeIf { it >= 0 },
                onSelect = { index ->
                    onDismiss()
                    val value = values[index].toString()
                    if (preference.callChangeListener(value)) preference.value = value
                },
                onDismissRequest = onDismiss,
            )
        }
        is NumberRangePreferenceCompat -> NumberEditor(preference, title, onDismiss)
        is VersatileTextPreference -> {
            val invalid = stringResource(CommonString.invalid_value)
            TextInputDialog(
                title = title,
                label = (preference.dialogHint ?: title).toString(),
                confirmText = TR.actionsSave(),
                initialText = preference.text.orEmpty(),
                capitalization = KeyboardCapitalization.None,
                singleLine = preference.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0,
                keyboardType =
                    if (preference.inputType and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_URI) {
                        KeyboardType.Uri
                    } else {
                        KeyboardType.Text
                    },
                errorMessageFor = { value ->
                    try {
                        preference.continuousValidator?.validate(value)
                        null
                    } catch (_: Exception) {
                        invalid
                    }
                },
                onConfirm = { value ->
                    onDismiss()
                    if (preference.callChangeListener(value)) {
                        preference.text = value
                        if (preference is VersatileTextWithASwitchPreference) preference.onDialogClosedAndNewTextSet()
                    }
                },
                onDismissRequest = onDismiss,
            )
        }
    }
}

@Composable
private fun NumberEditor(
    preference: NumberRangePreferenceCompat,
    title: String,
    onDismiss: () -> Unit,
) {
    NumberEditorDialog(
        title = title,
        initialValue = preference.getValue(),
        min = preference.min,
        max = preference.max,
        step = 1,
        unit = null,
        showStepper = preference is IncrementerNumberRangePreferenceCompat,
        onConfirm = { number ->
            onDismiss()
            if (preference.callChangeListener(number)) preference.setValue(number)
        },
        onDismiss = onDismiss,
    )
}

/**
 * Shared number editor: a 120dp centred field in summary numerals flanked by 48dp tonal round
 * stepper buttons (holding repeats after 400ms with a tick per step), unit suffix, and the range
 * or error in one line below.
 */
@Composable
internal fun NumberEditorDialog(
    title: String,
    initialValue: Int,
    min: Int,
    max: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
    step: Int = 1,
    unit: String? = null,
    showStepper: Boolean = true,
) {
    val foundation = MaterialTheme.foundation
    val initial = initialValue.toString()
    val focus = remember { FocusRequester() }
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val parsedLong = input.text.toLongOrNull()
    val number = parsedLong?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
    val validation =
        when {
            input.text.isEmpty() -> ValidationResult.EMPTY
            parsedLong == null -> ValidationResult.INVALID
            parsedLong > max -> ValidationResult.OVERFLOW
            parsedLong < min -> ValidationResult.UNDERFLOW
            else -> IncrementerNumberRangePreferenceCompat.validate(input.text, number, min, max)
        }
    val error =
        when (validation) {
            ValidationResult.INVALID -> stringResource(CommonString.invalid_value)
            ValidationResult.OVERFLOW -> stringResource(CommonString.maximum_value_is, max)
            ValidationResult.UNDERFLOW -> stringResource(CommonString.minimum_value_is, min)
            else -> null
        }
    val maxInputLength = maxOf(max.toString().length + 2, 10)
    val currentForStep = (parsedLong ?: initialValue.toLong()).coerceIn(min.toLong(), max.toLong())

    fun stepBy(amount: Int) {
        val next = (currentForStep + amount).coerceIn(min.toLong(), max.toLong()).toString()
        input = TextFieldValue(next, TextRange(next.length))
    }

    // no local function: a reference to one is equal to the last one, and would save the number that one knew
    val save = {
        if (validation == ValidationResult.VALID && number != null) onConfirm(number)
    }
    PaperDialog(
        title = title,
        onDismissRequest = onDismiss,
        actions =
            listOf(
                DialogAction(stringResource(CommonString.dialog_cancel), onDismiss),
                DialogAction(TR.actionsSave(), save, DialogActionStyle.Filled, enabled = validation == ValidationResult.VALID),
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showStepper) {
                    RepeatStepperButton(
                        iconRes = CommonR.drawable.symbol_remove,
                        contentDescription = stringResource(CommonString.minus_sign),
                        enabled = currentForStep > min,
                        onStep = { stepBy(-step) },
                    )
                }
                HayakiTextField(
                    value = input,
                    onValueChange = { proposed ->
                        if (proposed.text.length <= maxInputLength && proposed.text.all(Char::isDigit)) {
                            input = proposed
                        }
                    },
                    label = null,
                    modifier =
                        Modifier
                            .weight(1f, fill = false)
                            .widthIn(min = 120.dp, max = if (unit != null) 156.dp else 120.dp)
                            .focusRequester(focus)
                            .onPreviewKeyEvent { event ->
                                if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                                    if (event.type == KeyEventType.KeyDown && validation == ValidationResult.VALID) save()
                                    true
                                } else {
                                    false
                                }
                            },
                    suffix = unit,
                    isError = error != null,
                    textStyle = foundation.type.summary.copy(textAlign = TextAlign.Center, fontFeatureSettings = "tnum"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                )
                if (showStepper) {
                    RepeatStepperButton(
                        iconRes = CommonR.drawable.symbol_add,
                        contentDescription = stringResource(CommonString.plus_sign),
                        enabled = currentForStep < max,
                        onStep = { stepBy(step) },
                    )
                }
            }
            Text(
                text = error ?: stringResource(R.string.polish_number_range, min, max),
                style = foundation.type.caption,
                color = if (error != null) MaterialTheme.colorScheme.error else foundation.colors.onBackgroundMuted,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (error != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
            )
        }
        LaunchedEffect(focus) { focus.requestFocus() }
    }
}

/**
 * 48dp round tonal stepper button. Holding for [HOLD_REPEAT_DELAY_MS] repeats [onStep] every
 * [HOLD_REPEAT_INTERVAL_MS] with a tactile tick on each step.
 */
@Composable
internal fun RepeatStepperButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    enabled: Boolean,
    onStep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    val border = MaterialTheme.widgetBorder
    val container =
        when {
            !enabled && border != null -> scheme.surface
            !enabled -> scheme.onSurface.copy(alpha = DISABLED_CONTAINER_ALPHA)
            border != null -> scheme.surface
            else -> scheme.secondaryContainer
        }
    val content =
        when {
            !enabled -> scheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
            border != null -> scheme.onSurface
            else -> scheme.onSecondaryContainer
        }
    val currentStep by rememberUpdatedState(onStep)
    val currentEnabled by rememberUpdatedState(enabled)
    var held by remember { mutableStateOf(false) }
    var repeated by remember { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }

    LaunchedEffect(enabled) {
        if (!enabled) {
            held = false
            repeated = false
        }
    }

    LaunchedEffect(held) {
        if (!held) return@LaunchedEffect
        delay(HOLD_REPEAT_DELAY_MS)
        while (currentEnabled) {
            repeated = true
            view.perform(Haptic.STEP)
            currentStep()
            delay(HOLD_REPEAT_INTERVAL_MS)
        }
    }

    Box(
        modifier =
            modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(container)
                .then(if (border != null) Modifier.border(border, CircleShape) else Modifier)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        repeated = false
                        held = true
                        try {
                            waitForUpOrCancellation(pass = PointerEventPass.Initial)
                        } finally {
                            held = false
                        }
                    }
                }.clickable(
                    interactionSource = interactions,
                    indication = ripple(),
                    enabled = enabled,
                    role = Role.Button,
                ) {
                    if (repeated) {
                        repeated = false
                    } else {
                        view.perform(Haptic.STEP)
                        currentStep()
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = content,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun DirectoryEditor(
    preference: ExternalDirectorySelectionPreference,
    title: String,
    onDismiss: () -> Unit,
    showDialog: (@Composable (() -> Unit) -> Unit) -> Unit,
) {
    var directories by remember { mutableStateOf(emptyList<String>()) }
    var custom by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(preference) {
        directories = withContext(Dispatchers.IO) { preference.loadDirectories() }
    }
    if (custom) {
        val context = preference.context
        val invalid = stringResource(CommonString.invalid_value)
        TextInputDialog(
            title = stringResource(CommonString.pref_enter_custom_path),
            label = stringResource(CommonString.pref_custom_path),
            confirmText = stringResource(CommonString.dialog_ok),
            initialText = preference.value.orEmpty(),
            capitalization = KeyboardCapitalization.None,
            errorMessageFor = { if (it.isBlank()) invalid else null },
            onConfirm = { input ->
                onDismiss()
                try {
                    val path = Paths.get(input.trim()).toAbsolutePath().normalize()
                    Files.createDirectories(path)
                    if (!Files.isWritable(path)) {
                        showDialog { dismiss ->
                            ErrorDialog(title, context.getString(CommonString.pref_directory_not_writable), onDismissRequest = dismiss)
                        }
                    } else if (preference.callChangeListener(path.toString())) {
                        preference.value = path.toString()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showDialog { dismiss ->
                        ErrorDialog(context.getString(CommonString.could_not_create_dir, input), "", e.stackTraceToString(), dismiss)
                    }
                }
            },
            onDismissRequest = onDismiss,
        )
    } else {
        PaperDialog(
            title = title,
            onDismissRequest = onDismiss,
            actions =
                listOf(
                    DialogAction(stringResource(CommonString.dialog_cancel), onDismiss),
                    DialogAction(stringResource(CommonString.pref_custom_path), { custom = true }),
                ),
        ) {
            Column(Modifier.selectableGroup()) {
                directories.forEach { path ->
                    DialogChoiceRow(
                        choice = DialogChoice(path),
                        checked = path == preference.value,
                        onClick = {
                            onDismiss()
                            if (preference.callChangeListener(path)) preference.value = path
                        },
                        multiple = false,
                    )
                }
            }
        }
    }
}

private const val PREVIEW_TWO_ROWS_SCALE = 1.75f
private const val HOLD_REPEAT_DELAY_MS = 400L
private const val HOLD_REPEAT_INTERVAL_MS = 80L
