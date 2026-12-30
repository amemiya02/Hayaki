// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.preferences.SegmentedGroup
import com.ichi2.anki.preferences.segment
import com.ichi2.anki.settings.enums.Theme
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.widgetBorder
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import com.ichi2.compose.ui.preview.AnkiDroidThemeProvider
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

    val controlBorder = MaterialTheme.widgetBorder
    val buttonColors =
        if (controlBorder != null) {
            IconButtonDefaults.outlinedIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                disabledContainerColor = MaterialTheme.colorScheme.surface,
            )
        } else {
            IconButtonDefaults.filledTonalIconButtonColors()
        }

    val foundation = MaterialTheme.foundation
    Column(
        modifier = modifier.segment(isFirst, isLast).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = title, style = foundation.type.rowTitle, color = foundation.colors.onBackground)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StepperButton(
                iconRes = CommonR.drawable.symbol_remove,
                contentDescription = stringResource(CommonString.minus_sign),
                enabled = (textValue.toIntOrNull() ?: value) > validRange.first,
                colors = buttonColors,
                border = controlBorder,
                onClick = {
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
                controlBorder = controlBorder,
            )

            StepperButton(
                iconRes = CommonR.drawable.symbol_add,
                contentDescription = stringResource(CommonString.plus_sign),
                enabled = (textValue.toIntOrNull() ?: value) < validRange.last,
                colors = buttonColors,
                border = controlBorder,
                onClick = {
                    val currentVal = textValue.toIntOrNull() ?: value
                    val nextVal = (currentVal + 1).coerceIn(validRange)
                    textValue = nextVal.toString()
                    onValueChange(nextVal)
                    focusManager.clearFocus()
                },
            )
        }
    }
}

@Composable
private fun StepperButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    enabled: Boolean,
    colors: IconButtonColors,
    border: BorderStroke?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedIconButton(
        onClick = onClick,
        modifier = modifier.size(56.dp),
        shape = MaterialTheme.foundation.shapes.large,
        colors = colors,
        border = border,
        enabled = enabled,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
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

    val parsed = textValue.toIntOrNull()
    val isValid = parsed != null && parsed in validRange
    val isError = textValue.isNotEmpty() && !isValid
    val inputBorder =
        controlBorder?.let {
            if (isError) BorderStroke(it.width, MaterialTheme.colorScheme.error) else it
        }
    val inputContainerColor = if (controlBorder != null) MaterialTheme.colorScheme.surface else Color.Transparent

    val foundation = MaterialTheme.foundation
    OutlinedTextField(
        value = textValue,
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
                .widthIn(max = 130.dp)
                .padding(horizontal = 3.dp)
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
        suffix = {
            Text(
                text = suffixText,
                style = foundation.type.caption,
                color = preferenceCardContentColor(),
            )
        },
        shape = foundation.shapes.medium,
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedContainerColor = inputContainerColor,
                unfocusedContainerColor = inputContainerColor,
                errorContainerColor = inputContainerColor,
            ),
        textStyle = foundation.type.studyTitle,
        singleLine = true,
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

/**
 * Resolves content text/icon color respecting High Contrast / E-ink widget borders.
 */
@Composable
private fun preferenceCardContentColor(): Color =
    if (MaterialTheme.widgetBorder != null) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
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
