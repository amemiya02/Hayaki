// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.ichi2.compose.theme.foundation

/** A Hairline at each edge of a scrolling part that hides something behind it */
@Composable
fun Modifier.scrollEdges(
    state: ScrollableState,
    top: Boolean = true,
    bottom: Boolean = true,
): Modifier {
    val color = MaterialTheme.foundation.colors.outline
    return drawWithContent {
        drawContent()
        val line = Size(size.width, 1.dp.toPx())
        if (top && state.canScrollBackward) drawRect(color, size = line)
        if (bottom && state.canScrollForward) drawRect(color, Offset(0f, size.height - line.height), line)
    }
}
