// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.browser.BrowserDue.InDays
import com.ichi2.anki.browser.BrowserDue.InSeconds
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.compose.theme.LightSignals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** When a Browse row says its Card is due, and in which colour. */
@RunWith(AndroidJUnit4::class)
class BrowserDueTest : RobolectricTest() {
    @Test
    fun `labels are relative to today`() {
        assertEquals("Today", labelOf(QueueType.Rev, CardType.Rev, due = TODAY).text)
        assertEquals("in 3d", labelOf(QueueType.Rev, CardType.Rev, due = TODAY + 3).text)
        assertEquals("3d ago", labelOf(QueueType.Rev, CardType.Rev, due = TODAY - 3).text)
        assertEquals("in 1.5mo", labelOf(QueueType.Rev, CardType.Rev, due = TODAY + 45).text)
        assertEquals("in 10m", labelOf(QueueType.Lrn, CardType.Lrn, due = (NOW + 600).toInt()).text)
        assertEquals("in 1m", labelOf(QueueType.Lrn, CardType.Lrn, due = (NOW + 5).toInt()).text)
        assertEquals("Today", labelOf(QueueType.Lrn, CardType.Lrn, due = (NOW - 600).toInt()).text)
        assertEquals("New", labelOf(QueueType.New, CardType.New, due = 1).text)
        assertEquals("Suspended", labelOf(QueueType.Suspended, CardType.Rev, due = TODAY).text)
    }

    @Test
    fun `screen readers hear whole words`() {
        assertEquals("in 3 days", labelOf(QueueType.Rev, CardType.Rev, due = TODAY + 3).spoken)
        assertEquals("1 day ago", labelOf(QueueType.Rev, CardType.Rev, due = TODAY - 1).spoken)
        assertEquals("New", labelOf(QueueType.New, CardType.New, due = 1).spoken)
    }

    @Test
    fun `colours are the queue's signal, and green is only for Cards which are due`() {
        fun color(
            queue: QueueType,
            type: CardType,
            due: Int,
        ) = labelOf(queue, type, due).tone.color(LightSignals, muted = MUTED)

        assertEquals(LightSignals.new, color(QueueType.New, CardType.New, due = 1))
        assertEquals(LightSignals.learning, color(QueueType.Lrn, CardType.Lrn, due = (NOW + 600).toInt()))
        assertEquals(LightSignals.learning, color(QueueType.DayLearnRelearn, CardType.Relearning, due = TODAY + 1))
        assertEquals(LightSignals.due, color(QueueType.Rev, CardType.Rev, due = TODAY))
        assertEquals(LightSignals.due, color(QueueType.Rev, CardType.Rev, due = TODAY - 3))
        assertEquals(MUTED, color(QueueType.Rev, CardType.Rev, due = TODAY + 3))
        assertEquals(MUTED, color(QueueType.Suspended, CardType.New, due = 1))
        assertEquals(MUTED, color(QueueType.SiblingBuried, CardType.Rev, due = TODAY))
    }

    @Test
    fun `a Card in a Filtered Deck shows its own due date`() {
        val borrowed =
            card(QueueType.Rev, CardType.Rev, due = -100_000).apply {
                oDid = 1
                oDue = TODAY + 4
            }
        assertEquals(InDays(4, learning = false), BrowserDue.of(borrowed, TODAY, NOW))

        val borrowedNew =
            card(QueueType.Rev, CardType.New, due = -100_000).apply {
                oDid = 1
                oDue = 7
            }
        assertEquals(BrowserDue.New, BrowserDue.of(borrowedNew, TODAY, NOW))
    }

    @Test
    fun `a learning Card in a Filtered Deck keeps its own time, with rescheduling on and off`() {
        for (reschedule in listOf(true, false)) {
            val now = System.currentTimeMillis() / 1000
            val borrowed = learningCardInFilteredDeck(dueAt = now + 600, reschedule = reschedule)
            assertEquals(if (reschedule) QueueType.Lrn else QueueType.Rev, borrowed.queue)
            assertTrue(borrowed.due < 0, "the Filtered Deck puts its own order in due")

            val due = BrowserDue.of(borrowed, col.sched.today, now)
            assertEquals(InSeconds(600), due, "reschedule: $reschedule")
            assertEquals(DueLabel.Tone.Learning, col.dueLabel(due).tone)

            // in Notes mode, it must not pass for a Card which is long overdue
            val overdue = InDays(-1, learning = false)
            assertEquals(overdue, BrowserDue.ofNote(listOf(due, overdue)))
            assertEquals(due, BrowserDue.ofNote(listOf(InDays(1, learning = false), due)))
        }
    }

    @Test
    fun `a learning step taken inside a Filtered Deck counts only when the deck reschedules`() {
        for (reschedule in listOf(true, false)) {
            val start = System.currentTimeMillis() / 1000
            val borrowed = learningCardInFilteredDeck(dueAt = start + 3000, reschedule = reschedule)
            borrowed.startTimer()
            col.sched.answerCard(borrowed, Rating.AGAIN)
            val answered = col.getCard(borrowed.id)
            assertTrue(answered.oDid != 0L, "still in the Filtered Deck")

            val due = assertIs<InSeconds>(BrowserDue.of(answered, col.sched.today, start))
            // the first step is a minute, and the Engine adds up to a quarter
            if (reschedule) assertTrue(due.seconds in 60..120, "$due") else assertEquals(InSeconds(3000), due)
        }
    }

    @Test
    fun `a Note is due with its first Card`() {
        assertEquals(
            InSeconds(60),
            BrowserDue.ofNote(listOf(BrowserDue.New, InDays(3, learning = false), InSeconds(60), BrowserDue.Suspended)),
        )
        assertEquals(BrowserDue.New, BrowserDue.ofNote(listOf(BrowserDue.Suspended, BrowserDue.New)))
        assertEquals(BrowserDue.Suspended, BrowserDue.ofNote(listOf(BrowserDue.Suspended)))
        assertNull(BrowserDue.ofNote(emptyList()))
    }

    private fun learningCardInFilteredDeck(
        dueAt: Long,
        reschedule: Boolean,
    ): Card {
        val note = addBasicNote("reschedule: $reschedule")
        val card =
            note.firstCard().apply {
                type = CardType.Lrn
                queue = QueueType.Lrn
                due = dueAt.toInt()
                left = 2
            }
        col.updateCard(card)
        val filtered = col.decks.newFiltered("Filtered $reschedule")
        val deck = col.decks.getLegacy(filtered)!!
        deck.firstFilter.search = "cid:${card.id}"
        deck.resched = reschedule
        col.decks.save(deck)
        col.sched.rebuildFilteredDeck(filtered)
        return col.getCard(card.id).also { assertEquals(filtered, it.did) }
    }

    private fun labelOf(
        queue: QueueType,
        type: CardType,
        due: Int,
    ): DueLabel =
        col.dueLabel(BrowserDue.of(card(queue, type, due), TODAY, NOW)).run {
            copy(text = text.withoutIsolates(), spoken = spoken.withoutIsolates())
        }

    /** The Engine wraps numbers in invisible direction marks */
    private fun String.withoutIsolates() = replace(Regex("[\u2068\u2069]"), "")

    private fun card(
        queue: QueueType,
        type: CardType,
        due: Int,
    ): Card =
        addBasicNote().firstCard().apply {
            this.queue = queue
            this.type = type
            this.due = due
        }

    companion object {
        private const val TODAY = 100
        private const val NOW = 1_700_000_000L
        private val MUTED = Color.Gray
    }
}
