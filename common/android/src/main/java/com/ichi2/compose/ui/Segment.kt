// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.segmentShape

/**
 * The surface of a row in a segmented list: a gap to the next one, and the list's corners at its ends. Everything in the
 * row is cut to these corners, and so is what a press, a pointer or the keyboard shows on it.
 *
 * @param interactions those of the row's own click, for the ring that shows where the keyboard is
 */
@Composable
fun Modifier.segment(
    isFirst: Boolean,
    isLast: Boolean,
    selected: Boolean = false,
    interactions: InteractionSource? = null,
): Modifier {
    val scheme = MaterialTheme.colorScheme
    val shape = remember(isFirst, isLast) { segmentShape(isFirst, isLast) }
    val fill by animateColorAsState(
        if (selected) scheme.secondaryContainer else scheme.surfaceContainerLow,
        MaterialTheme.foundation.motion.state(),
        label = "row",
    )
    return padding(bottom = if (isLast) 0.dp else SEGMENT_GAP)
        .fillMaxWidth()
        .clip(shape)
        .drawBehind { drawRect(fill) }
        .then(if (interactions == null) Modifier else Modifier.focusRing(interactions, shape))
}

/** Between the rows of a segmented list */
private val SEGMENT_GAP = 2.dp
