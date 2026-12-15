// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.time.MockTime
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.anki.study.NextCards
import com.ichi2.anki.study.nextCards
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What the Today strip says, and when it shows (docs/redesign/ink-and-signal.md 5.1) */
@RunWith(AndroidJUnit4::class)
class TodayStripTest : RobolectricTest() {
    private val zone = ZoneId.systemDefault()

    private fun state(
        queues: Counts = Counts(),
        studied: Int = 0,
        minutes: Int? = null,
    ) = DeckListScreenState(
        decks = emptyList(),
        isEmptyCollection = false,
        queuesToday = queues,
        studiedToday = studied,
        minutesLeft = minutes,
    )

    private fun millis(
        hour: Int,
        day: Int = 15,
    ) = LocalDateTime
        .of(2026, 12, day, hour, 0)
        .atZone(zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun `the strip hides only when nothing was studied and nothing is due`() {
        assertFalse(state().showsToday)
        assertTrue(state(queues = Counts(rev = 1)).showsToday)
        assertTrue(state(studied = 1).showsToday)
    }

    @Test
    fun `Cards left are read with their time, their queues and what is done`() {
        assertEquals(
            "36 cards left, about 14 minutes. 12 new, 4 learning, 20 due. 9 studied.",
            state(Counts(new = 12, lrn = 4, rev = 20), studied = 9, minutes = 14).todayDescription(resources, nextCards = null),
        )
    }

    @Test
    fun `without an estimate the count stands alone, and nothing studied is not said`() {
        assertEquals(
            "1 card left. 1 new, 0 learning, 0 due.",
            state(Counts(new = 1)).todayDescription(resources, nextCards = null),
        )
    }

    @Test
    fun `once caught up it says when there is more`() {
        assertEquals(
            "All caught up. Next card in 8 min. 9 studied.",
            state(studied = 9).todayDescription(resources, nextCards = "Next card in 8 min"),
        )
    }

    @Test
    fun `the time left is in minutes, then in hours, and never below a minute`() {
        assertEquals("about 1 min", resources.aboutMinutesText(0))
        assertEquals("about 14 min", resources.aboutMinutesText(14))
        assertEquals("about 2 hr, 5 min", resources.aboutMinutesText(125))
        assertEquals("about 2 hr", resources.aboutMinutesText(120))
    }

    @Test
    fun `the next Cards come in minutes, or tomorrow when the Engine's day starts`() {
        val now = millis(hour = 22)
        val inEightMinutes = NextCards.LaterToday(now + 7 * 60_000 + 1)
        assertEquals("Next card in 8 min", targetContext.nextCardsText(inEightMinutes, now, zone))

        val rollover = NextCards.NextDay(millis(hour = 4, day = 16))
        assertEquals("Next cards tomorrow at 4:00 AM", targetContext.nextCardsText(rollover, now, zone))
        // between midnight and the rollover hour, the next day starts on the same date
        assertEquals("New day starts at 4:00 AM", targetContext.nextCardsText(rollover, millis(hour = 1, day = 16), zone))
    }

    @Test
    @Config(qualifiers = "zh-rCN")
    fun `Chinese puts the count after the queue's name`() {
        val description = state(Counts(new = 12, rev = 20), studied = 9).todayDescription(resources, nextCards = null)
        assertTrue("12" in description && "20" in description, description)
        assertFalse("new" in description, description)
    }

    @Test
    fun `a learning Card at the learn-ahead cutoff is scheduled one second later so the Engine counts it`() {
        col.config.set("collapseTime", 60)
        val now = System.currentTimeMillis() / 1000
        TimeManager.resetWith(MockTime(now * 1000, step = 0))
        val learnAhead = col.sched.learnAheadSeconds()
        val dueAt = now + learnAhead
        val card =
            addBasicNote().firstCard().apply {
                type = CardType.Lrn
                queue = QueueType.Lrn
                due = dueAt.toInt()
                left = 1
            }
        col.updateCard(card)

        // Engine counts learning Cards with due < cutoff, so at due == now + learnAhead it is not yet counted.
        assertEquals(0, col.sched.deckDueTree().totalCardsDue())
        val next = assertIs<NextCards.LaterToday>(col.nextCards())
        assertEquals((dueAt - learnAhead + 1) * 1000, next.atMillis)

        // One second earlier (equivalent to now + 1s): due < cutoff, so the Engine counts the Card.
        card.due = (dueAt - 1).toInt()
        col.updateCard(card)
        assertEquals(1, col.sched.deckDueTree().totalCardsDue())
    }

    @Test
    fun `today details still schedule the next learning Card or day rollover while Cards are due`() {
        addBasicNote()
        val details = col.todayDetails(Counts(new = 1))
        assertIs<NextCards.NextDay>(assertNotNull(details.nextCards))

        col.config.set("collapseTime", 0)
        val dueAt = TimeManager.time.intTime() + 300
        val learning =
            addBasicNote("learning").firstCard().apply {
                type = CardType.Lrn
                queue = QueueType.Lrn
                due = dueAt.toInt()
                left = 1
            }
        col.updateCard(learning)
        val withLearning = col.todayDetails(Counts(new = 1))
        val later = assertIs<NextCards.LaterToday>(withLearning.nextCards)
        assertEquals((dueAt + 1) * 1000, later.atMillis)
    }
}
