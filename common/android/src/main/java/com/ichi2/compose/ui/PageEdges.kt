// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.ichi2.compose.theme.foundation

/**
 * The edges of a page that scrolls behind the navigation bar: it keeps clear of the status bar, a cutout and the keyboard.
 * Its scrolling content leaves [pageBottomInset] free at its own end.
 */
@Composable
fun Modifier.scrollingPageEdges(): Modifier =
    navigationBarScrim()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        .imePadding()

/** How far the navigation bar covers a page. Nothing while the keyboard is open, which the page itself keeps clear of. */
@Composable
fun pageBottomInset(): Dp =
    WindowInsets.safeDrawing
        .exclude(WindowInsets.ime)
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()

/** What gets the focus of a keyboard comes clear of the navigation bar too, and not only into the window */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeepFocusClear(content: @Composable () -> Unit) {
    val covered = with(LocalDensity.current) { pageBottomInset().toPx() }
    val spec =
        remember(covered) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ) = super.calculateScrollDistance(offset, size, containerSize - covered)
            }
        }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** What scrolls behind three buttons must not be taken for them. With gestures there is only a thin line, and no scrim. */
@Composable
private fun Modifier.navigationBarScrim(): Modifier {
    val color = MaterialTheme.foundation.colors.background
    val buttons = WindowInsets.tappableElement
    return drawWithContent {
        drawContent()
        val height = buttons.getBottom(this).toFloat()
        if (height > 0f) drawRect(color, Offset(0f, size.height - height), Size(size.width, height), SCRIM_ALPHA)
    }
}

private const val SCRIM_ALPHA = 0.8f
