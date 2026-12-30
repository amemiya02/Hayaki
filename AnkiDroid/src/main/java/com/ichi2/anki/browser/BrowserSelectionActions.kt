// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ichi2.compose.theme.foundation

@Composable
internal fun BrowserSelectionBar(
    enabled: Boolean,
    actions: List<BrowserSelectionShortcut>,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    Column(Modifier.fillMaxWidth().background(colors.background)) {
        HorizontalDivider(thickness = foundation.shapes.hairline, color = colors.outline)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.5f) 3 else 5,
        ) {
            for (item in actions) {
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = foundation.spacing.touchTarget)
                            .clickable(enabled = enabled, role = Role.Button, onClick = item.action)
                            .semantics { contentDescription = item.description }
                            .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    val color = if (enabled) colors.onBackground else colors.onBackgroundMuted
                    Icon(painterResource(item.icon), null, Modifier.size(22.dp), tint = color)
                    Text(item.label, style = foundation.type.caption, color = color, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

internal data class BrowserSelectionShortcut(
    val label: String,
    val description: String,
    val icon: Int,
    val action: () -> Unit,
)
