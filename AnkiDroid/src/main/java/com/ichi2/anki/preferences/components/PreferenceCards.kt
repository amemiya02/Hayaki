// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.preferences.RepeatStepperButton
import com.ichi2.anki.preferences.SegmentedGroup
import com.ichi2.anki.settings.enums.Theme
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.widgetBorder
import com.ichi2.compose.ui.HayakiTextField
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import com.ichi2.compose.ui.preview.AnkiDroidThemeProvider
import com.ichi2.compose.ui.segment
import com.ichi2.anki.common.android.R as CommonR

/**
 * A row of a [SegmentedGroup], or a card of its own, that combines +/- stepper buttons with an inline editable text field.
 */
@Composable
fun PreferenceStepperCard(
    title: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    validRange: IntRange,
    unitSuffix: @Composable (count: Int) -> String,
    modifier: Modifier = Modifier,
    isFirst: Boolean = true,
    isLast: Boolean = true,
) {
    var textValue by rememberSaveable { mutableStateOf(value.toString()) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(value) {
        if (textValue.toIntOrNull() != value) {
            textValue = value.toString()
        }
    }

    val count = textValue.toIntOrNull() ?: value
    val safeCount = if (count in validRange) count else value
    val suffixText = unitSuffix(safeCount)
    val parsed = textValue.toIntOrNull()
    val error =
        when {
            textValue.isEmpty() -> null
            parsed == null -> stringResource(CommonString.invalid_value)
            parsed < validRange.first -> stringResource(CommonString.minimum_value_is, validRange.first)
            parsed > validRange.last -> stringResource(CommonString.maximum_value_is, validRange.last)
            else -> null
        }

    val controlBorder = MaterialTheme.widgetBorder
    val foundation = MaterialTheme.foundation
    Column(
        modifier = modifier.segment(isFirst, isLast).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = title, style = foundation.type.rowTitle, color = foundation.colors.onBackground)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            RepeatStepperButton(
                iconRes = CommonR.drawable.symbol_remove,
                contentDescription = stringResource(CommonString.minus_sign),
                enabled = (textValue.toIntOrNull() ?: value) > validRange.first,
                onStep = {
                    val currentVal = textValue.toIntOrNull() ?: value
                    val prevVal = (currentVal - 1).coerceIn(validRange)
                    textValue = prevVal.toString()
                    onValueChange(prevVal)
                    focusManager.clearFocus()
                },
            )

            StepperInputField(
                textValue = textValue,
                onTextChange = { textValue = it },
                value = value,
                onValueChange = onValueChange,
                validRange = validRange,
                suffixText = suffixText,
                isError = error != null,
                controlBorder = controlBorder,
            )

            RepeatStepperButton(
                iconRes = CommonR.drawable.symbol_add,
                contentDescription = stringResource(CommonString.plus_sign),
                enabled = (textValue.toIntOrNull() ?: value) < validRange.last,
                onStep = {
                    val currentVal = textValue.toIntOrNull() ?: value
                    val nextVal = (currentVal + 1).coerceIn(validRange)
                    textValue = nextVal.toString()
                    onValueChange(nextVal)
                    focusManager.clearFocus()
                },
            )
        }
        Text(
            text = error ?: stringResource(R.string.polish_number_range, validRange.first, validRange.last),
            style = foundation.type.caption,
            color = if (error != null) MaterialTheme.colorScheme.error else foundation.colors.onBackgroundMuted,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(if (error != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
        )
    }
}

@Composable
private fun RowScope.StepperInputField(
    textValue: String,
    onTextChange: (String) -> Unit,
    value: Int,
    onValueChange: (Int) -> Unit,
    validRange: IntRange,
    suffixText: String,
    isError: Boolean,
    controlBorder: BorderStroke?,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    fun commitOrRevert() {
        val p = textValue.toIntOrNull()
        if (p != null && p in validRange) {
            onValueChange(p)
        } else {
            onTextChange(value.toString())
        }
    }

    val inputBorder =
        controlBorder?.let {
            if (isError) BorderStroke(it.width, MaterialTheme.colorScheme.error) else it
        }

    val foundation = MaterialTheme.foundation
    HayakiTextField(
        value = textValue,
        label = null,
        onValueChange = { input ->
            val digits = input.filter { it.isDigit() }
            val noLeadingZeros =
                if (digits.length > 1 && digits.startsWith("0")) {
                    digits.trimStart('0').ifEmpty { "0" }
                } else {
                    digits
                }
            val maxDigits = validRange.last.toString().length
            val filtered = noLeadingZeros.take(maxDigits)
            onTextChange(filtered)
            val p = filtered.toIntOrNull()
            if (p != null && p in validRange) {
                onValueChange(p)
            }
        },
        modifier =
            modifier
                .weight(1f, fill = false)
                .widthIn(min = 120.dp, max = 160.dp)
                .then(
                    if (inputBorder != null) {
                        Modifier.border(inputBorder, foundation.shapes.medium)
                    } else {
                        Modifier
                    },
                ).onFocusChanged { focusState ->
                    val lostFocus = isFocused && !focusState.isFocused
                    isFocused = focusState.isFocused
                    if (lostFocus) {
                        commitOrRevert()
                    }
                },
        suffix = suffixText.ifEmpty { null },
        textStyle = foundation.type.summary.copy(textAlign = TextAlign.Center, fontFeatureSettings = "tnum"),
        isError = isError,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
            ),
        keyboardActions =
            KeyboardActions(
                onDone = {
                    commitOrRevert()
                    focusManager.clearFocus()
                },
            ),
    )
}

@Preview
@Composable
private fun PreferenceStepperCardPreview(
    @PreviewParameter(AnkiDroidThemeProvider::class) theme: Theme,
) {
    AnkiDroidPreview(theme = theme) {
        Surface {
            PreferenceStepperCard(
                title = "Time limit",
                value = 20,
                onValueChange = {},
                validRange = 1..999,
                unitSuffix = { "mins" },
            )
        }
    }
}
