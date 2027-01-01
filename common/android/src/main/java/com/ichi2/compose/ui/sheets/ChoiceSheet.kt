// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.segment

/**
 * One row of a [ChoiceSheet].
 *
 * @param mark before the name: a Flag, a dot in a colour
 * @param end after the name: a count, a direction
 * @param closes false for a choice that can be changed again in the open sheet
 */
class Choice(
    val label: String,
    val selected: Boolean,
    val detail: String? = null,
    val mark: (@Composable () -> Unit)? = null,
    val end: (@Composable () -> Unit)? = null,
    val closes: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * A choice from a short list. Of one thing: the current row is Soft Slate with a check, and a tap chooses and closes. Of
 * [several]: a checkbox starts each row and every tap counts at once, so there is nothing to confirm.
 */
@Composable
fun ChoiceSheet(
    title: String,
    groups: List<List<Choice>>,
    onDismiss: () -> Unit,
    several: Boolean = false,
    subtitle: String? = null,
    headingEnd: (@Composable () -> Unit)? = null,
) {
    FoundationSheet(title, onDismiss, subtitle, headingEnd) {
        groups.filter { it.isNotEmpty() }.forEachIndexed { index, group ->
            if (index > 0) item { Spacer(Modifier.height(SHEET_GROUP_GAP)) }
            itemsIndexed(group) { row, choice ->
                ChoiceRow(choice, several, isFirst = row == 0, isLast = row == group.lastIndex) {
                    if (!several && choice.closes) onDismiss()
                    choice.onClick()
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    choice: Choice,
    several: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val current = choice.selected && !several
    val ink = if (current) MaterialTheme.colorScheme.onSecondaryContainer else foundation.colors.onBackground
    val muted = if (current) ink else foundation.colors.onBackgroundMuted
    val interactions = remember { MutableInteractionSource() }
    Row(
        Modifier
            .segment(isFirst, isLast, selected = current, interactions = interactions)
            .clickable(interactionSource = interactions, role = if (several) Role.Checkbox else Role.RadioButton, onClick = onClick)
            .semantics { if (several) toggleableState = ToggleableState(choice.selected) else selected = choice.selected }
            .heightIn(min = foundation.spacing.settingsRow)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (several) Checkbox(choice.selected, onCheckedChange = null)
        choice.mark?.invoke()
        Column(Modifier.weight(1f)) {
            Text(choice.label, style = foundation.type.rowTitle, color = ink)
            if (choice.detail != null) Text(choice.detail, style = foundation.type.caption, color = muted)
        }
        choice.end?.let { end ->
            ProvideTextStyle(foundation.type.caption.copy(color = muted, fontFeatureSettings = "tnum")) { end() }
        }
        if (current) CurrentMark()
    }
}

/** The check at the end of the row that is chosen */
@Composable
internal fun CurrentMark() =
    Icon(
        painterResource(R.drawable.symbol_check),
        contentDescription = null,
        Modifier.size(24.dp),
        MaterialTheme.colorScheme.onSecondaryContainer,
    )

/** Between two groups of rows in a sheet */
internal val SHEET_GROUP_GAP = 8.dp
