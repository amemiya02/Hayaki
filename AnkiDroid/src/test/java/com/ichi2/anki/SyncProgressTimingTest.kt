// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

/** Verifies S-11 sync progress dialog timing: 1.5s delay before showing, 500ms minimum duration once shown. */
class SyncProgressTimingTest {
    @Test
    fun `fast sync under 1_5s never shows the progress dialog`() =
        runTest {
            val events = mutableListOf<String>()
            val result =
                runWithDelayedProgress(
                    nowMs = { testScheduler.currentTime },
                    show = { events += "show@${testScheduler.currentTime}" },
                    hide = { events += "hide@${testScheduler.currentTime}" },
                ) {
                    delay(1_400)
                    "done"
                }

            assertEquals("done", result)
            assertEquals(emptyList(), events)
            assertEquals(1_400L, testScheduler.currentTime)
        }

    @Test
    fun `sync finishing right after 1_5s holds the shown dialog for at least 500ms`() =
        runTest {
            val events = mutableListOf<String>()
            val result =
                runWithDelayedProgress(
                    nowMs = { testScheduler.currentTime },
                    show = { events += "show@${testScheduler.currentTime}" },
                    hide = { events += "hide@${testScheduler.currentTime}" },
                ) {
                    delay(1_600)
                    "done"
                }

            assertEquals("done", result)
            assertEquals(listOf("show@1500", "hide@2000"), events)
            assertEquals(2_000L, testScheduler.currentTime)
        }

    @Test
    fun `long sync over 2s dismisses the dialog immediately upon completion`() =
        runTest {
            val events = mutableListOf<String>()
            val result =
                runWithDelayedProgress(
                    nowMs = { testScheduler.currentTime },
                    show = { events += "show@${testScheduler.currentTime}" },
                    hide = { events += "hide@${testScheduler.currentTime}" },
                ) {
                    delay(2_500)
                    "done"
                }

            assertEquals("done", result)
            assertEquals(listOf("show@1500", "hide@2500"), events)
            assertEquals(2_500L, testScheduler.currentTime)
        }
}
