// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.LayoutDirection.Ltr
import androidx.compose.ui.unit.LayoutDirection.Rtl
import org.junit.Test
import kotlin.test.assertEquals

/** Where a menu of 240 by 300 opens in a window of 411 by 914, and the corner it grows out of */
class MenuPositionTest {
    private var corner = TransformOrigin.Center
    private val position = MenuPosition(Density(1f)) { corner = it }

    private fun place(
        button: IntRect,
        direction: LayoutDirection = Ltr,
        menu: IntSize = IntSize(240, 300),
    ) = position.calculatePosition(button, IntSize(411, 914), direction, menu) to corner

    @Test
    fun `below its button, with the end edges on one line`() {
        val button = IntRect(355, 40, 403, 88)
        assertEquals(IntOffset(163, 92) to TransformOrigin(1f, 0f), place(button))
    }

    @Test
    fun `mirrored in a right-to-left language`() {
        val button = IntRect(8, 40, 56, 88)
        assertEquals(IntOffset(8, 92) to TransformOrigin(0f, 0f), place(button, Rtl))
    }

    @Test
    fun `above a button at the bottom`() {
        val button = IntRect(355, 800, 403, 848)
        assertEquals(IntOffset(163, 496) to TransformOrigin(1f, 1f), place(button))
    }

    @Test
    fun `to the other side of a button at the start`() {
        val button = IntRect(16, 40, 64, 88)
        assertEquals(IntOffset(16, 92) to TransformOrigin(0f, 0f), place(button))
    }

    @Test
    fun `never nearer than 8 to the edges of the window`() {
        val atTheEdge = IntRect(363, 0, 411, 48)
        assertEquals(IntOffset(163, 52), place(atTheEdge).first)
        // as high as the window allows: it covers its button
        assertEquals(IntOffset(163, 8), place(IntRect(355, 400, 403, 448), menu = IntSize(240, 898)).first)
    }
}
