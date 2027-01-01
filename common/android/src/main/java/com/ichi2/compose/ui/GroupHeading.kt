// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ichi2.compose.theme.foundation

/**
 * The name of a group of rows, on the same line as their text. The space above it parts the group from the one before.
 *
 * @param above the space above: 24dp between groups, 8dp for the first one of a page, none where the page spaces its groups
 * @param inset from the edge of the group to the text of its rows
 * @param trailing one text button or a count at the end, with the 12dp of inset that a text button has. It may be taller than
 * the heading, and moves nothing.
 */
@Composable
fun GroupHeading(
    text: String,
    modifier: Modifier = Modifier,
    above: Dp = 24.dp,
    inset: Dp = 16.dp,
    trailing: (@Composable () -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = inset, top = above, end = if (trailing == null) inset else (inset - 12.dp).coerceAtLeast(0.dp), bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f).semantics { heading() },
            style = foundation.type.groupHeading,
            color = foundation.colors.onBackgroundMuted,
        )
        if (trailing != null) {
            Box(
                Modifier.layout { measurable, constraints ->
                    val content = measurable.measure(constraints.copy(minHeight = 0))
                    layout(content.width, 0) { content.placeRelative(0, -content.height / 2) }
                },
            ) {
                trailing()
            }
        }
    }
}
