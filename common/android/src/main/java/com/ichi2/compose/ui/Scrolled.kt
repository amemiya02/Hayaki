// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.ichi2.compose.theme.foundation

/** Whether content has gone under the bar above it: for [barOverContent] */
@Composable
fun rememberScrolled(content: ScrollableState): State<Boolean> = remember(content) { derivedStateOf { content.canScrollBackward } }

/**
 * A top bar over scrolling content. At the top of its page it is a part of it. While something is under it, it takes the
 * Bar colour, like the navigation bar, and so does the status bar above it.
 */
@Composable
fun Modifier.barOverContent(scrolled: Boolean): Modifier {
    val shown by animateFloatAsState(if (scrolled) 1f else 0f, MaterialTheme.foundation.motion.state(), label = "bar")
    val color = MaterialTheme.colorScheme.surfaceContainer
    val insets = WindowInsets.safeDrawing
    return drawBehind {
        if (shown == 0f) return@drawBehind
        val start = insets.getLeft(this, layoutDirection).toFloat()
        val end = insets.getRight(this, layoutDirection).toFloat()
        val top = insets.getTop(this).toFloat()
        drawRect(color, Offset(-start, -top), Size(size.width + start + end, size.height + top), alpha = shown)
    }
}
