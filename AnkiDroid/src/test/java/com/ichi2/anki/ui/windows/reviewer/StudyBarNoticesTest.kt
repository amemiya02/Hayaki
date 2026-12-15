// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import anki.scheduler.CardAnswer.Rating
import anki.scheduler.SchedulingState
import com.ichi2.anki.ui.windows.reviewer.StudyBarNotices.Companion.CHIP_VISIBLE
import com.ichi2.anki.ui.windows.reviewer.StudyBarNotices.Companion.MESSAGE_VISIBLE
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

class StudyBarNoticesTest {
    private val good = StudyBarNotice.Rated(Rating.GOOD, interval = "3d", spokenInterval = "3 days")

    private fun TestScope.notices(showRatings: Boolean = true) = StudyBarNotices(backgroundScope, showRatings = { showRatings })

    /** Moves the clock to just before, then to just after [duration] from now */
    private fun TestScope.passJustBefore(duration: Duration) {
        advanceTimeBy(duration - 1.milliseconds)
        runCurrent()
    }

    private fun TestScope.passJustAfter() {
        advanceTimeBy(2.milliseconds)
        runCurrent()
    }

    @Test
    fun `the Undo chip shows after a Rating and goes after its way in and hold`() =
        runTest {
            val notices = notices()

            notices.onRated { good }
            assertSame(good, notices.current.value)

            passJustBefore(CHIP_VISIBLE)
            assertSame(good, notices.current.value)
            passJustAfter()
            assertNull(notices.current.value)
            assertEquals(1780.milliseconds, CHIP_VISIBLE)
        }

    @Test
    fun `with answer feedback off a Rating shows nothing and its interval is not worked out`() =
        runTest {
            val notices = notices(showRatings = false)
            var workedOut = false

            notices.onRated {
                workedOut = true
                good
            }

            assertFalse(workedOut)
            assertNull(notices.current.value)
        }

    @Test
    fun `tapping the chip hands back its Rating once and hides it`() =
        runTest {
            val notices = notices()
            notices.onRated { good }

            assertSame(good, notices.takeUndo())
            assertNull(notices.current.value)
            assertNull(notices.takeUndo(), "a second tap must not undo again")
        }

    @Test
    fun `there is nothing to undo once the chip has gone`() =
        runTest {
            val notices = notices()
            notices.onRated { good }

            advanceTimeBy(CHIP_VISIBLE + 1.milliseconds)
            runCurrent()

            assertNull(notices.takeUndo())
        }

    @Test
    fun `a message is not undone and stays when tapped`() =
        runTest {
            val notices = notices()
            notices.showMessage("Card buried")

            assertNull(notices.takeUndo())
            assertEquals("Card buried", assertIs<StudyBarNotice.Message>(notices.current.value).text)
        }

    @Test
    fun `a message holds for two and a half seconds`() =
        runTest {
            val notices = notices()

            notices.showMessage("Card buried")

            passJustBefore(MESSAGE_VISIBLE)
            assertIs<StudyBarNotice.Message>(notices.current.value)
            passJustAfter()
            assertNull(notices.current.value)
            assertEquals(2680.milliseconds, MESSAGE_VISIBLE)
        }

    @Test
    fun `a leech message holds until the next answer, which shows its chip`() =
        runTest {
            val notices = notices()
            notices.showMessage("This card was a leech.", isLeech = true)

            advanceTimeBy(10.minutes)
            runCurrent()
            assertIs<StudyBarNotice.Message>(notices.current.value)

            notices.onRated { good }
            assertSame(good, notices.current.value)
        }

    @Test
    fun `a leech message goes at the next answer with answer feedback off`() =
        runTest {
            val notices = notices(showRatings = false)
            notices.showMessage("This card was a leech.", isLeech = true)

            notices.onRated { good }

            assertNull(notices.current.value)
        }

    @Test
    fun `with answer feedback off, an answer leaves other messages alone`() =
        runTest {
            val notices = notices(showRatings = false)
            notices.showMessage("Card buried")

            notices.onRated { good }

            assertIs<StudyBarNotice.Message>(notices.current.value)
        }

    @Test
    fun `a new notice replaces the one showing and gets its own time`() =
        runTest {
            val notices = notices()
            notices.onRated { good }
            advanceTimeBy(1000.milliseconds)

            notices.showMessage("Card buried")

            // the chip's own timer must not take the message down with it
            passJustBefore(MESSAGE_VISIBLE)
            assertIs<StudyBarNotice.Message>(notices.current.value)
            passJustAfter()
            assertNull(notices.current.value)
        }

    @Test
    fun `the time until due is read from each kind of scheduling state`() {
        fun learning(secs: Int) = SchedulingState.Learning.newBuilder().setScheduledSecs(secs)

        fun normal(build: SchedulingState.Normal.Builder.() -> Unit) =
            SchedulingState.Normal
                .newBuilder()
                .apply(build)
                .build()

        fun state(normal: SchedulingState.Normal) = SchedulingState.newBuilder().setNormal(normal).build()
        val review = normal { setReview(SchedulingState.Review.newBuilder().setScheduledDays(3)) }

        assertEquals(0L, state(normal { setNew(SchedulingState.New.getDefaultInstance()) }).secondsUntilDue())
        assertEquals(600L, state(normal { setLearning(learning(600)) }).secondsUntilDue())
        assertEquals(3 * 86_400L, state(review).secondsUntilDue())
        assertEquals(
            60L,
            state(normal { setRelearning(SchedulingState.Relearning.newBuilder().setLearning(learning(60))) }).secondsUntilDue(),
        )

        fun filtered(build: SchedulingState.Filtered.Builder.() -> Unit) =
            SchedulingState
                .newBuilder()
                .setFiltered(SchedulingState.Filtered.newBuilder().apply(build))
                .build()
        assertEquals(300L, filtered { setPreview(SchedulingState.Preview.newBuilder().setScheduledSecs(300)) }.secondsUntilDue())
        assertEquals(
            3 * 86_400L,
            filtered { setRescheduling(SchedulingState.ReschedulingFilter.newBuilder().setOriginalState(review)) }.secondsUntilDue(),
        )
    }
}
