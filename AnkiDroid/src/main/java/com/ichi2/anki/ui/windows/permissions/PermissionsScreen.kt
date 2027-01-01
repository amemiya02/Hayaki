// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.permissions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.preferences.SettingsPage
import com.ichi2.anki.preferences.SettingsSwitchRow
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.GroupHeading
import com.ichi2.compose.ui.PrimaryButton

@Composable
internal fun PermissionsScreen(
    title: String,
    rows: List<PermissionRowState>,
    showGroupLabels: Boolean,
    onBack: (() -> Unit)?,
    onContinue: (() -> Unit)?,
) {
    val scroll = rememberScrollState()
    SettingsPage(title, onBack, scroll = if (onContinue == null) scroll else null) { edges ->
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(bottom = if (onContinue == null) edges.calculateBottomPadding() else 12.dp),
        ) {
            rows.groupBy { it.request.optional }.entries.forEachIndexed { index, (optional, group) ->
                if (showGroupLabels) {
                    val label = if (optional) CommonString.heading_optional_permissions else CommonString.heading_required_permissions
                    GroupHeading(stringResource(label), above = if (index == 0) 8.dp else 24.dp, inset = 0.dp)
                }
                group.forEach { row ->
                    val request = row.request
                    SettingsSwitchRow(
                        title = stringResource(request.title),
                        summary = stringResource(request.summary),
                        icon = request.icon,
                        checked = row.granted,
                        onChange = { request.onClick(row.granted) },
                    )
                }
            }
        }
        if (onContinue != null) {
            PrimaryButton(
                label = stringResource(CommonString.dialog_continue),
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                size = ButtonSize.Large,
                enabled = rows.isNotEmpty() && rows.all { it.granted },
            )
        }
    }
}
