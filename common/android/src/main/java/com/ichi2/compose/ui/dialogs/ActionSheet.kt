// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.dialogs

import android.content.Context
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.segmentShape
import com.ichi2.compose.ui.focusRing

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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(
    title: String,
    groups: List<List<SheetAction>>?,
    closesOnChoice: Boolean = true,
    onDismissRequest: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = foundation.shapes.dialog.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = foundation.spacing.screenMargin, end = foundation.spacing.screenMargin, bottom = 16.dp),
        ) {
            // scrolls with the commands, so that a long name at a large text size leaves them room
            item {
                Text(
                    title,
                    Modifier.padding(bottom = 16.dp).semantics { heading() },
                    style = foundation.type.summary,
                    color = foundation.colors.onBackground,
                )
            }
            if (groups == null) {
                item {
                    Box(Modifier.fillMaxWidth().height(LOADING_HEIGHT), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
            groups.orEmpty().forEachIndexed { index, group ->
                if (index > 0) item { Spacer(Modifier.height(GROUP_GAP)) }
                itemsIndexed(group) { row, action ->
                    if (row > 0) Spacer(Modifier.height(SEGMENT_GAP))
                    SheetActionRow(action, segmentShape(isFirst = row == 0, isLast = row == group.lastIndex)) {
                        if (closesOnChoice) onDismissRequest()
                        action.onClick()
                    }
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
    shape: Shape,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    // of the icon, the label and the detail: one colour when the command is disabled
    val disabled = colors.onBackground.copy(alpha = DISABLED_ALPHA).takeIf { !action.enabled }
    val command = disabled ?: MaterialTheme.colorScheme.error.takeIf { action.destructive }
    val interactions = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .focusRing(interactions, shape)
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
                style = foundation.type.rowTitle,
                color = command ?: colors.onBackground,
            )
            if (action.detail != null) {
                Text(
                    action.detail,
                    style = foundation.type.caption,
                    color = disabled ?: colors.onBackgroundMuted,
                )
            }
        }
    }
}

/** The space between the rows of a group, and between two groups */
private val SEGMENT_GAP = 2.dp
private val GROUP_GAP = 8.dp

/** The room of the progress indicator while the commands are being read */
private val LOADING_HEIGHT = 96.dp

/** Material 3's opacity for the content of a disabled control */
private const val DISABLED_ALPHA = 0.38f
