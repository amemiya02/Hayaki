// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import com.ichi2.compose.theme.foundation
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** A still bar where a text of this size will stand. It says nothing to a screen reader. */
@Composable
fun Placeholder(
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    Box(modifier.size(width, height).background(foundation.colors.outline, foundation.shapes.extraSmall))
}

/** Whether to show [Placeholder]s: only while [loading], and only once that took longer than [after], so that a fast load does not flash */
@Composable
fun rememberPlaceholderVisible(
    loading: Boolean,
    after: Duration = 150.milliseconds,
): Boolean {
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        waited = false
        if (loading) {
            delay(after)
            waited = true
        }
    }
    return loading && waited
}

/**
 * Shows [value] in place as soon as it is there. Until then the same room holds the [placeholder], if the wait is long enough
 * to notice. What had to be waited for fades in, and nothing moves.
 */
@Composable
fun <T : Any> Loaded(
    value: T?,
    placeholder: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val motion = MaterialTheme.foundation.motion
    val shown = remember { Animatable(if (value == null) 0f else 1f) }
    val arrived = value != null
    LaunchedEffect(arrived) { if (arrived) shown.animateTo(1f, motion.state()) else shown.snapTo(0f) }
    val showPlaceholder = rememberPlaceholderVisible(loading = !arrived)
    Box(modifier) {
        if (value == null) {
            if (showPlaceholder) placeholder()
        } else {
            Box(Modifier.graphicsLayer { alpha = if (motion.enabled) shown.value else 1f }) { content(value) }
        }
    }
}
