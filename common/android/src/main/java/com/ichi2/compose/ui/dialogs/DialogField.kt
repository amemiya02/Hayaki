// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.dialogs

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import com.ichi2.compose.ui.HayakiTextField

/** A text field for a dialog that combines several inputs or choices, as wide as the dialog */
@Composable
fun DialogField(
    label: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    suffix: String? = null,
    supportingText: String? = null,
    error: String? = null,
) = HayakiTextField(
    value = value,
    onValueChange = onValueChange,
    label = label,
    modifier = modifier.fillMaxWidth(),
    error = error,
    supportingText = supportingText,
    suffix = suffix,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
)
