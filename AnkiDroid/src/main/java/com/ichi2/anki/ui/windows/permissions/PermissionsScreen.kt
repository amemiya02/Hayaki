// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.permissions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.preferences.SettingsPage
import com.ichi2.anki.preferences.SettingsSwitchRow
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.GroupHeading

@Composable
internal fun PermissionsScreen(
    title: String,
    rows: List<PermissionRowState>,
    showGroupLabels: Boolean,
    onBack: (() -> Unit)?,
    onContinue: (() -> Unit)?,
) {
    val foundation = MaterialTheme.foundation
    SettingsPage(title, onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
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
            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = foundation.spacing.touchTarget),
                enabled = rows.isNotEmpty() && rows.all { it.granted },
                colors =
                    ButtonDefaults.buttonColors(
                        disabledContainerColor = foundation.colors.progressTrack,
                        disabledContentColor = foundation.colors.onBackground,
                    ),
            ) {
                Text(stringResource(CommonString.dialog_continue))
            }
        }
    }
}
