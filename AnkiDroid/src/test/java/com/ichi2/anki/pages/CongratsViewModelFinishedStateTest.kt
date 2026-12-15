// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki.pages

import anki.scheduler.CardAnswer.Rating
import app.cash.turbine.test
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.libanki.Consts.DEFAULT_DECK_ID
import com.ichi2.anki.study.FinishedReason
import com.ichi2.anki.study.FinishedState
import com.ichi2.anki.study.NextCards
import com.ichi2.anki.study.NextDeck
import com.ichi2.anki.study.ReachedLimit
import com.ichi2.anki.study.minutesUntil
import com.ichi2.testutils.JvmTest
import kotlinx.coroutines.flow.filterNotNull
import org.json.JSONArray
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the finished screen says about the selected Deck, read from the Engine. */
class CongratsViewModelFinishedStateTest : JvmTest() {
    private val viewModel = CongratsViewModel()

    private suspend fun finishedState(): FinishedState {
        viewModel.loadFinishedState()
        return assertNotNull(viewModel.finishedState.value)
    }

    @Test
    fun `a daily limit is why the session ended`() =
        runTest {
            updateDeckConfig(DEFAULT_DECK_ID) { new.perDay = 0 }
            addBasicNote()

            val state = finishedState()

            assertEquals(FinishedReason.DailyLimit, state.reason)
            assertEquals(ReachedLimit(studied = 0, limit = 0), state.newLimit)
            assertNull(state.reviewLimit)
        }

    @Test
    fun `a daily limit says how many Cards were studied of those it allows`() =
        runTest {
            updateDeckConfig(DEFAULT_DECK_ID) { new.perDay = 2 }
            repeat(3) { addBasicNote("front $it") }
            repeat(2) { col.sched.answerCard(assertNotNull(col.sched.card), Rating.EASY) }

            assertEquals(ReachedLimit(studied = 2, limit = 2), finishedState().newLimit)
        }

    @Test
    fun `a Deck that was refilled has Cards ready, not a reached limit`() =
        runTest {
            addBasicNote()

            val state = finishedState()

            assertEquals(1, state.cardsReady)
            assertNull(state.newLimit)
        }

    @Test
    fun `learning Cards later today say when the next one is ready`() =
        runTest {
            col.config.set("collapseTime", 0)
            val config = col.decks.configDictForDeckId(DEFAULT_DECK_ID)
            config.new.delays = JSONArray(listOf(10))
            col.decks.save(config)
            addBasicNote()
            col.sched.answerCard(assertNotNull(col.sched.card), Rating.AGAIN)

            val state = finishedState()

            assertEquals(FinishedReason.LearningLater, state.reason)
            val later = assertIs<NextCards.LaterToday>(state.nextCards)
            val nextIn = minutesUntil(later.atMillis, TimeManager.time.intTimeMS())
            assertTrue(nextIn in 9..10, "next in $nextIn min")
        }

    @Test
    fun `buried Cards are offered for unburying`() =
        runTest {
            val note = addBasicNote()
            val child = addDeck("Default::Child")
            val inChild = addBasicNote("child").firstCard().id
            col.setDeck(listOf(inChild), child)
            col.decks.select(DEFAULT_DECK_ID)
            // the Engine unburies once a day, when it first builds the Deck tree
            col.sched.deckDueTree()
            col.sched.buryCards(listOf(note.firstCard().id, inChild))

            val state = finishedState()

            assertEquals(FinishedReason.Buried, state.reason)
            assertEquals(2, state.buriedCards, "with the children's")
        }

    @Test
    fun `nothing left today says when the next day starts`() =
        runTest {
            addBasicNote()
            col.sched.answerCard(assertNotNull(col.sched.card), Rating.EASY)

            val state = finishedState()

            assertEquals(FinishedReason.Done, state.reason)
            assertEquals(NextCards.NextDay(col.sched.dayCutoff * 1000), state.nextCards)
            assertEquals(0, state.buriedCards)
            assertEquals(0, state.cardsReady)
            assertNull(state.nextDeck)
        }

    @Test
    fun `a filtered Deck goes by its own name and gets no Cards tomorrow`() =
        runTest {
            addBasicNote()
            val filtered = addDynamicDeck("Parent::Filtered", "")
            withCol { sched.emptyFilteredDeck(filtered) }

            val state = finishedState()

            assertEquals("Filtered", state.deckName)
            assertTrue(state.isFiltered)
            assertNull(state.nextCards)
        }

    @Test
    fun `a regular Deck is not filtered`() =
        runTest {
            val state = finishedState()

            assertEquals("Default", state.deckName)
            assertFalse(state.isFiltered)
        }

    @Test
    fun `Continue offers the next Deck with its Cards, and studying it selects it`() =
        runTest {
            val done = addDeck("A")
            val next = addDeck("B")
            repeat(2) { col.setDeck(listOf(addBasicNote("front $it").firstCard().id), next) }
            col.decks.select(done)

            val nextDeck = assertNotNull(finishedState().nextDeck)
            assertEquals(NextDeck(next, "B", cards = 2), nextDeck)

            viewModel.openStudy.test {
                viewModel.onStudy(nextDeck.id)
                awaitItem()
                assertEquals(next, col.decks.selected())
            }
        }

    @Test
    fun `rebuilding a filtered Deck makes its Cards ready, and emptying it takes them away`() =
        runTest {
            addBasicNote()
            val filtered = addDynamicDeck("Filtered", "")
            withCol { sched.emptyFilteredDeck(filtered) }
            assertEquals(0, finishedState().cardsReady)

            viewModel.finishedState.filterNotNull().test {
                assertEquals(0, awaitItem().cardsReady)
                viewModel.onRebuild()
                assertEquals(1, awaitItem().cardsReady)
                viewModel.onEmpty()
                assertEquals(0, awaitItem().cardsReady)
            }
        }

    @Test
    fun `review limit is named when it blocks new Cards and newCardsIgnoreReviewLimit is off`() =
        runTest {
            col.config.set("newCardsIgnoreReviewLimit", false)
            updateDeckConfig(DEFAULT_DECK_ID) {
                new.perDay = 20
                rev.perDay = 2
            }
            repeat(5) { addBasicNote("front $it") }
            repeat(2) { col.sched.answerCard(assertNotNull(col.sched.card), Rating.EASY) }

            val state = finishedState()

            assertEquals(FinishedReason.DailyLimit, state.reason)
            assertNull(state.newLimit, "the new-card limit of 20 was not reached")
            assertEquals(ReachedLimit(studied = 2, limit = 2), state.reviewLimit)
        }

    @Test
    fun `a child Deck's limit does not falsely claim the parent Deck's own limit was reached`() =
        runTest {
            val parent = addDeck("Parent")
            val child = addDeck("Parent::Child")
            updateDeckConfig(parent) {
                new.perDay = 20
                rev.perDay = 200
            }
            val childConfigId = col.decks.addConfigReturningId("ChildPreset")
            col.decks.setConfigIdForDeckDict(col.decks.getLegacy(child)!!, childConfigId)
            updateDeckConfig(child) {
                new.perDay = 1
                rev.perDay = 200
            }
            repeat(2) { col.setDeck(listOf(addBasicNote("child $it").firstCard().id), child) }
            col.decks.select(parent)
            col.sched.answerCard(assertNotNull(col.sched.card), Rating.EASY)

            val state = finishedState()

            assertEquals(0, state.cardsReady)
            assertTrue(col.sched.congratulationsInfo().newRemaining)
            assertNull(state.newLimit, "parent's own new limit (20) was not reached")
            assertNull(state.reviewLimit, "parent's own review limit (200) was not reached")
        }
}
