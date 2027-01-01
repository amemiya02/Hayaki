// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Where the keyboard is: a ring of 2dp in the accent, the same everywhere. It is drawn inside [shape], so that no list
 * clips it.
 *
 * @param color another one only where the accent is the component's own colour
 */
@Composable
fun Modifier.focusRing(
    interactions: InteractionSource,
    shape: Shape,
    color: Color = MaterialTheme.colorScheme.primary,
): Modifier {
    val focused by interactions.collectIsFocusedAsState()
    return if (focused) border(FOCUS_RING, color, shape) else this
}

internal val FOCUS_RING = 2.dp
