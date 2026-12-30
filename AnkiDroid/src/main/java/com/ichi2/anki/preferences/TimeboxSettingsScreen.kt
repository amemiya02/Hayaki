// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonPlurals
import com.ichi2.anki.CommonString
import com.ichi2.anki.preferences.components.PreferenceStepperCard
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.ui.preview.ThemePreviews

/**
 * Screen allowing users to enable/disable and configure the review timebox time limit.
 */
@Composable
fun TimeboxSettingsScreen(
    isLoading: Boolean,
    isEnabled: Boolean,
    minutes: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onSetMinutes: (Int) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val stopTyping = {
        keyboardController?.hide()
        focusManager.clearFocus()
    }
    val scrollState = rememberScrollState()

    val isDragged by scrollState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragged) {
        if (isDragged) {
            focusManager.clearFocus()
        }
    }

    SettingsPage(
        title = stringResource(CommonString.timeboxing),
        onBack = onNavigateUp,
        modifier = modifier.pointerInput(Unit) { detectTapGestures(onTap = { stopTyping() }) },
    ) {
        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(scrollState).padding(top = 8.dp, bottom = 24.dp)) {
                SettingsSection(caption = AnnotatedString(stringResource(CommonString.pref_timebox_help_summary))) {
                    row { isFirst, isLast ->
                        SegmentedSwitchRow(
                            title = stringResource(CommonString.use_timebox),
                            checked = isEnabled,
                            onChange = {
                                stopTyping()
                                onToggleEnabled(it)
                            },
                            isFirst = isFirst,
                            isLast = isLast,
                        )
                    }
                    if (isEnabled) {
                        row { isFirst, isLast ->
                            PreferenceStepperCard(
                                title = stringResource(CommonString.time_limit_label),
                                value = minutes,
                                onValueChange = onSetMinutes,
                                validRange = TimeboxTimeLimit.INPUT_RANGE,
                                unitSuffix = { count -> pluralStringResource(CommonPlurals.timebox_minutes_suffix, count) },
                                isFirst = isFirst,
                                isLast = isLast,
                            )
                        }
                    }
                }
            }
        }
    }
}

@ThemePreviews
@Composable
private fun TimeboxSettingsScreenEnabledPreview() {
    AnkiDroidTheme {
        TimeboxSettingsScreen(
            isLoading = false,
            isEnabled = true,
            minutes = 20,
            onToggleEnabled = {},
            onIncrement = {},
            onDecrement = {},
            onSetMinutes = {},
            onNavigateUp = {},
        )
    }
}

@ThemePreviews
@Composable
private fun TimeboxSettingsScreenDisabledPreview() {
    AnkiDroidTheme {
        TimeboxSettingsScreen(
            isLoading = false,
            isEnabled = false,
            minutes = 20,
            onToggleEnabled = {},
            onIncrement = {},
            onDecrement = {},
            onSetMinutes = {},
            onNavigateUp = {},
        )
    }
}
