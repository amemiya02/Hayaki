// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.navigation

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.assertEquals

class ScreenTransitionsTest {
    @Test
    fun `a screen that takes long to build does not use up its movement`() {
        // the first frame after the start is half a second late
        assertEquals(listOf(34f, 50f, 66f, 82f, 98f, 100f), timesAt(0, 500, 516, 532, 548, 564, 580))
    }

    @Test
    fun `a movement takes as long as it should on a slow screen`() {
        assertEquals(listOf(33f, 66f, 99f, 100f), timesAt(0, 33, 66, 99, 132))
    }

    @Test
    fun `a movement is as slow as the system asks for`() {
        assertEquals(listOf(8f, 16f), timesAt(0, 16, 32, context = Scale(2f)).take(2))
        assertEquals(listOf(100f), timesAt(0, context = Scale(0f)))
    }

    /** What a movement of 100ms is told when the frames come at [frames] */
    private fun timesAt(
        vararg frames: Long,
        context: CoroutineContext = EmptyCoroutineContext,
    ): List<Float> {
        val times = mutableListOf<Float>()
        runTest {
            val clock = BroadcastFrameClock()
            val movement = launch(UnconfinedTestDispatcher(testScheduler) + clock + context) { steadily(100) { times += it } }
            frames.forEach { clock.sendFrame(it * 1_000_000) }
            movement.cancel()
        }
        // the end is always told once more
        return times.distinct()
    }

    private class Scale(
        override val scaleFactor: Float,
    ) : MotionDurationScale
}
