// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.account

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ichi2.anki.preferences.SettingsPage
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.PrimaryButton

@Composable
internal fun SyncStepPage(
    title: String,
    button: String,
    canContinue: Boolean,
    bottomCornerClearancePx: Int,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    busy: Boolean = false,
    footerLinks: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsPage(
        title = title,
        onBack = onBack,
        modifier = Modifier.windowInsetsPadding(WindowInsets(bottom = bottomCornerClearancePx)),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            content()
        }
        Column(
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SyncPrimaryButton(
                label = button,
                onClick = onContinue,
                enabled = canContinue,
                busy = busy,
            )
            footerLinks?.invoke()
        }
    }
}

@Composable
internal fun SyncPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    @DrawableRes icon: Int? = null,
) {
    PrimaryButton(
        label = label,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        icon = icon,
        size = ButtonSize.Large,
        enabled = enabled,
        busy = busy,
    )
}
