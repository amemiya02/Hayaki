// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.dialogs

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ichi2.compose.theme.foundation

/** A command of an [ActionSheet]. [destructive] commands are in the error colour. */
data class SheetAction(
    val label: String,
    @DrawableRes val icon: Int,
    val detail: String? = null,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * The commands for the thing [title] names, related ones together in one of the [groups]. Choosing one closes the
 * sheet first.
 *
 * The sheet brings its own window, scrim and Back, so it is shown from a screen and never inside [createPaperDialog].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(
    title: String,
    groups: List<List<SheetAction>>,
    onDismissRequest: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = foundation.shapes.button.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize),
        containerColor = colors.background,
        contentColor = colors.onBackground,
        tonalElevation = 0.dp,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.onBackgroundMuted) },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = foundation.spacing.screenMargin)) {
            Text(
                title,
                Modifier.padding(bottom = 12.dp).semantics { heading() },
                style = foundation.type.pageTitle,
                color = colors.onBackground,
            )
            GroupDivider()
            LazyColumn {
                groups.forEachIndexed { index, group ->
                    if (index > 0) item { GroupDivider() }
                    items(group) { action ->
                        SheetActionRow(action) {
                            onDismissRequest()
                            action.onClick()
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun GroupDivider() {
    val foundation = MaterialTheme.foundation
    HorizontalDivider(thickness = foundation.shapes.hairline, color = foundation.colors.outline)
}

@Composable
private fun SheetActionRow(
    action: SheetAction,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val error = MaterialTheme.colorScheme.error
    val destructive = action.destructive && action.enabled
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = foundation.spacing.touchTarget)
            .clickable(enabled = action.enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(action.icon),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = if (destructive) error else colors.onBackgroundMuted,
        )
        Column(Modifier.weight(1f)) {
            val ink =
                when {
                    destructive -> error
                    action.enabled -> colors.onBackground
                    else -> colors.onBackgroundMuted
                }
            Text(action.label, style = foundation.type.rowTitle, color = ink)
            if (action.detail != null) DialogDetail(action.detail)
        }
    }
}
