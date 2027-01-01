// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.R
import com.ichi2.compose.theme.foundation

/** Points along the reading direction while something is closed, and turns down when it is open. What it opens names itself. */
@Composable
fun DisclosureChevron(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.foundation.colors.onBackgroundMuted,
) {
    // the symbol itself is mirrored in a right-to-left language
    val open = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -90f else 90f
    val turn by animateFloatAsState(if (expanded) open else 0f, MaterialTheme.foundation.motion.expand(), label = "chevron")
    Icon(painterResource(R.drawable.symbol_chevron_right), contentDescription = null, modifier.size(24.dp).rotate(turn), tint)
}
