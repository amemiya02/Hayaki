// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.theme

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MotionTest {
    @Test
    fun `every movement is a cut once animations are removed, also while a screen is open`() {
        var enabled = true
        val motion = Motion { enabled }
        val specs = {
            listOf(motion.quick<Float>(), motion.state(), motion.expand(), motion.press(), motion.settle(), motion.timed(500))
        }
        assertEquals(0, specs().count { it is SnapSpec<Float> })

        enabled = false
        specs().forEach { assertIs<SnapSpec<Float>>(it) }
    }

    @Test
    fun `the named times are those of ink-and-signal`() {
        val motion = Motion { true }
        val timed = listOf(motion.quick<Float>(), motion.state(), motion.expand())
        assertEquals(listOf(90, 150, 200), timed.map { assertIs<TweenSpec<Float>>(it).durationMillis })
        val press = assertIs<SpringSpec<Float>>(motion.press<Float>())
        assertEquals(0.72f to 900f, press.dampingRatio to press.stiffness)
    }
}
