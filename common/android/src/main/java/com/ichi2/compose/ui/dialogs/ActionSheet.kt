// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.dialogs

import android.content.Context
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.DISABLED_CONTENT_ALPHA
import com.ichi2.compose.theme.enabledText
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.segment
import com.ichi2.compose.ui.sheets.FoundationSheet
import com.ichi2.compose.ui.sheets.SHEET_GROUP_GAP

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
 * The commands for the thing [title] names, related ones together in one of the [groups], which are null while they are
 * being read. Choosing one closes the sheet first, unless [closesOnChoice] is false because the caller closes it.
 *
 * The sheet is a window of its own, so it is never shown inside [createPaperDialog]: a dialog fragment shows it with
 * [createSheetDialog].
 */
@Composable
fun ActionSheet(
    title: String,
    groups: List<List<SheetAction>>?,
    closesOnChoice: Boolean = true,
    onDismissRequest: () -> Unit,
) {
    FoundationSheet(title, onDismissRequest) {
        if (groups == null) {
            item {
                Box(Modifier.fillMaxWidth().height(LOADING_HEIGHT), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
        groups.orEmpty().forEachIndexed { index, group ->
            if (index > 0) item { Spacer(Modifier.height(SHEET_GROUP_GAP)) }
            itemsIndexed(group) { row, action ->
                SheetActionRow(action, isFirst = row == 0, isLast = row == group.lastIndex) {
                    if (closesOnChoice) onDismissRequest()
                    action.onClick()
                }
            }
        }
    }
}

/**
 * Hosts an [ActionSheet] for a dialog fragment, as [createPaperDialog] hosts a dialog: the fragment still owns
 * cancellation, restoration and dismissal. This window shows nothing itself, as the sheet brings its own with the scrim.
 */
fun createSheetDialog(
    context: Context,
    content: @Composable (ComponentDialog) -> Unit,
): ComponentDialog =
    ComponentDialog(context, R.style.ThemeOverlay_App_BottomSheetDialog).apply {
        val dialog = this
        window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        setContentView(ComposeView(context).apply { setContent { AnkiDroidTheme { content(dialog) } } })
    }

@Composable
private fun SheetActionRow(
    action: SheetAction,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    // of the icon, the label and the detail: one colour when the command is disabled
    val disabled = colors.onBackground.copy(alpha = DISABLED_CONTENT_ALPHA).takeIf { !action.enabled }
    val command = disabled ?: MaterialTheme.colorScheme.error.takeIf { action.destructive }
    val interactions = remember { MutableInteractionSource() }
    Row(
        Modifier
            .segment(isFirst, isLast, interactions = interactions)
            .clickable(enabled = action.enabled, role = Role.Button, interactionSource = interactions, onClick = onClick)
            .heightIn(min = foundation.spacing.settingsRow)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(action.icon), contentDescription = null, Modifier.size(24.dp), tint = command ?: colors.onBackgroundMuted)
        Column(Modifier.weight(1f)) {
            Text(
                action.label,
                Modifier.enabledText(action.enabled),
                style = foundation.type.rowTitle,
                color = command ?: colors.onBackground,
            )
            if (action.detail != null) {
                Text(
                    action.detail,
                    Modifier.enabledText(action.enabled),
                    style = foundation.type.caption,
                    color = disabled ?: colors.onBackgroundMuted,
                )
            }
        }
    }
}

/** The room of the progress indicator while the commands are being read */
private val LOADING_HEIGHT = 96.dp
