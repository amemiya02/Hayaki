// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** The corners of a row in a segmented list: the list's own at its ends, small ones between rows */
fun segmentShape(
    isFirst: Boolean,
    isLast: Boolean,
): RoundedCornerShape {
    val top = if (isFirst) OUTER_CORNER else INNER_CORNER
    val bottom = if (isLast) OUTER_CORNER else INNER_CORNER
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

private val OUTER_CORNER = 20.dp
private val INNER_CORNER = 4.dp
