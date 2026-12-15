// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import org.junit.Test
import kotlin.test.assertEquals

/** The figures of the finished screen's session summary */
class ReviewSessionSummaryTest {
    @Test
    fun `every Rating is a Card studied, and Good and Easy make the share`() {
        val summary = ReviewSessionSummary(again = 1, hard = 1, good = 4, easy = 2, elapsedMillis = 60_000)

        assertEquals(8, summary.reviewCount)
        assertEquals(0.75f, summary.goodOrEasyShare)
    }

    @Test
    fun `a session without answers has no share`() {
        val summary = ReviewSessionSummary(again = 0, hard = 0, good = 0, easy = 0, elapsedMillis = 0)

        assertEquals(0, summary.reviewCount)
        assertEquals(0f, summary.goodOrEasyShare)
    }
}
