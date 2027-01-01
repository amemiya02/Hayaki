// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.enabledText
import com.ichi2.compose.theme.foundation

/**
 * The one text field: outlined, 56dp high, with its name inside until there is text. For a search there is [SearchField].
 *
 * A field of one line can be emptied at its end while it is in use. A field of several lines grows with its text, up to
 * [TALLEST_FIELD] of the window, and then scrolls.
 *
 * @param error what is wrong, shown below the field in place of [supportingText] and read out
 * @param isError marks the field where its message stands somewhere else
 * @param supportingText below the field. An empty one only keeps the room, so that nothing moves when an [error] comes.
 * @param counter at the end of the line below the field
 * @param trailingIcon another command at the end, which then has the place of the button that empties the field
 */
@Composable
fun HayakiTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    error: String? = null,
    isError: Boolean = error != null,
    supportingText: String? = null,
    counter: String? = null,
    placeholder: String? = null,
    suffix: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = MaterialTheme.foundation.type.lead,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val colors = fieldColors()
    val interactions = remember { MutableInteractionSource() }
    // also while the button that empties the field has the focus
    var inUse by remember { mutableStateOf(false) }
    val clear: (@Composable () -> Unit)? =
        if (singleLine && enabled && inUse && suffix == null && value.text.isNotEmpty()) {
            { ClearButton { onValueChange(TextFieldValue()) } }
        } else {
            null
        }
    // half of the name stands above the outline once it has moved there
    val labelHeight = foundation.type.caption.lineHeight
    val labelAbove = with(LocalDensity.current) { labelHeight.toDp() / 2 }
    val message = error ?: supportingText
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier =
            modifier
                .onFocusChanged { inUse = it.hasFocus }
                .onPreviewKeyEvent {
                    // the key belongs to the input method while it is composing a word
                    val confirms = singleLine && (it.key == Key.Enter || it.key == Key.NumPadEnter)
                    if (!confirms || value.composition == null) return@onPreviewKeyEvent false
                    if (it.type == KeyEventType.KeyDown) onValueChange(value.copy(composition = null))
                    true
                }.then(if (error != null) Modifier.semantics { error(error) } else Modifier)
                // the name and the message belong to the field
                .semantics(mergeDescendants = true) {}
                .padding(top = if (label == null) 0.dp else labelAbove)
                .defaultMinSize(OutlinedTextFieldDefaults.MinWidth, OutlinedTextFieldDefaults.MinHeight)
                .then(
                    if (singleLine) Modifier else Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * TALLEST_FIELD).dp),
                ),
        enabled = enabled,
        textStyle = textStyle.copy(color = if (enabled) colors.focusedTextColor else colors.disabledTextColor),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        minLines = minLines,
        visualTransformation = visualTransformation,
        interactionSource = interactions,
        cursorBrush = SolidColor(if (isError) scheme.error else scheme.primary),
    ) { editableText ->
        OutlinedTextFieldDefaults.DecorationBox(
            value = value.text,
            innerTextField = editableText,
            enabled = enabled,
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            interactionSource = interactions,
            isError = isError,
            label = label?.let { { Text(it, Modifier.enabledText(enabled)) } },
            placeholder = placeholder?.let { { Text(it, Modifier.enabledText(enabled), style = textStyle) } },
            leadingIcon = leadingIcon,
            // Material would show the unit only once the field is in use
            trailingIcon = trailingIcon ?: clear ?: suffix?.let { { UnitOfField(it, enabled) } },
            supportingText =
                if (message == null && counter == null) {
                    null
                } else {
                    { BelowTheField(message, isSpoken = error != null, counter, enabled) }
                },
            colors = colors,
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = enabled,
                    isError = isError,
                    interactionSource = interactions,
                    colors = colors,
                    shape = foundation.shapes.medium,
                    focusedBorderThickness = FOCUS_RING,
                    unfocusedBorderThickness = if (isError) FOCUS_RING else foundation.shapes.hairline,
                )
            },
        )
    }
}

/** A field that only cares about its text, and not about the selection in it */
@Composable
fun HayakiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    error: String? = null,
    isError: Boolean = error != null,
    supportingText: String? = null,
    counter: String? = null,
    placeholder: String? = null,
    suffix: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = MaterialTheme.foundation.type.lead,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    // as in BasicTextField: the caller's text wins, the selection is kept here
    var kept by remember { mutableStateOf(TextFieldValue(value)) }
    val shown = kept.copy(text = value)
    SideEffect { if (shown.selection != kept.selection || shown.composition != kept.composition) kept = shown }
    var last by remember(value) { mutableStateOf(value) }
    HayakiTextField(
        value = shown,
        onValueChange = {
            kept = it
            val isOther = last != it.text
            last = it.text
            if (isOther) onValueChange(it.text)
        },
        label = label,
        modifier = modifier,
        enabled = enabled,
        error = error,
        isError = isError,
        supportingText = supportingText,
        counter = counter,
        placeholder = placeholder,
        suffix = suffix,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        textStyle = textStyle,
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
    )
}

@Composable
private fun BelowTheField(
    message: String?,
    isSpoken: Boolean,
    counter: String?,
    enabled: Boolean,
) = Row(Modifier.fillMaxWidth()) {
    val spoken = if (isSpoken) Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite } else Modifier
    Text(message.orEmpty(), Modifier.weight(1f).enabledText(enabled).then(spoken))
    if (counter != null) Text(counter, Modifier.padding(start = 16.dp).enabledText(enabled))
}

@Composable
private fun ClearButton(onClick: () -> Unit) =
    IconButton(onClick) {
        Icon(painterResource(R.drawable.symbol_close), stringResource(R.string.text_field_clear), Modifier.size(20.dp))
    }

@Composable
private fun UnitOfField(
    name: String,
    enabled: Boolean,
) = Box(Modifier.widthIn(min = 48.dp).padding(start = 8.dp, end = 16.dp), Alignment.CenterEnd) {
    Text(name, Modifier.enabledText(enabled), style = MaterialTheme.foundation.type.caption)
}

@Composable
private fun fieldColors(): TextFieldColors {
    val colors = MaterialTheme.foundation.colors
    val scheme = MaterialTheme.colorScheme
    val disabled = colors.onBackground.copy(alpha = DISABLED_CONTENT_ALPHA)
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.onBackground,
        unfocusedTextColor = colors.onBackground,
        disabledTextColor = disabled,
        errorTextColor = colors.onBackground,
        focusedBorderColor = scheme.primary,
        unfocusedBorderColor = scheme.outline,
        // a field that cannot be used now keeps its outline
        disabledBorderColor = scheme.outline,
        errorBorderColor = scheme.error,
        focusedLabelColor = scheme.primary,
        unfocusedLabelColor = colors.onBackgroundMuted,
        disabledLabelColor = disabled,
        focusedPlaceholderColor = colors.onBackgroundMuted,
        unfocusedPlaceholderColor = colors.onBackgroundMuted,
        disabledPlaceholderColor = disabled,
        focusedLeadingIconColor = colors.onBackgroundMuted,
        unfocusedLeadingIconColor = colors.onBackgroundMuted,
        disabledLeadingIconColor = disabled,
        focusedTrailingIconColor = colors.onBackgroundMuted,
        unfocusedTrailingIconColor = colors.onBackgroundMuted,
        disabledTrailingIconColor = disabled,
        focusedSuffixColor = colors.onBackgroundMuted,
        unfocusedSuffixColor = colors.onBackgroundMuted,
        disabledSuffixColor = disabled,
        focusedSupportingTextColor = colors.onBackgroundMuted,
        unfocusedSupportingTextColor = colors.onBackgroundMuted,
        disabledSupportingTextColor = disabled,
    )
}

/** Of the height of the window */
private const val TALLEST_FIELD = 0.4f
