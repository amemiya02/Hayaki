// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The deck list in the running app: tapping a Deck, its sub-Decks, and the empty state */
@RunWith(AndroidJUnit4::class)
class DeckListTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `tapping a Deck with Cards starts a study session`() {
        val spanish = addDeck("Spanish")
        col.setDeck(listOf(addBasicNote("hola", "hello").firstCard().id), spanish)

        deckPicker {
            tapDeck("Spanish", getString(CommonString.show_answer))
            assertEquals(spanish, col.decks.selected())
        }
    }

    @Test
    fun `tapping a finished Deck opens the finished screen`() {
        val spanish = addDeck("Spanish")
        col.setDeck(listOf(addBasicNote("hola", "hello").firstCard().id), spanish)
        col.decks.select(spanish)
        col.sched.answerCard(assertNotNull(col.sched.card), anki.scheduler.CardAnswer.Rating.EASY)

        deckPicker {
            composeRule.onNodeWithText("Done", useUnmergedTree = true).assertIsDisplayed()
            tapDeck("Spanish", getString(CommonString.finished_back))
        }
    }

    @Test
    fun `an expanded Deck stays expanded when the deck list opens again`() {
        addDeck("Japanese::N3")

        deckPicker {
            composeRule.onNodeWithContentDescription("Expand").performClick()
            advanceRobolectricLooperUntil { composeRule.onAllNodesWithText("N3").fetchSemanticsNodes().isNotEmpty() }
        }
        deckPicker {
            // the first deck list is still open behind this one: ask this one what it shows
            assertTrue(displayedDecks.any { it.lastDeckNameComponent == "N3" }, "the sub-Deck is shown again")
        }
    }

    @Test
    fun `the deck list says how much is due today`() {
        val spanish = addDeck("Spanish")
        repeat(2) { col.setDeck(listOf(addBasicNote("front $it").firstCard().id), spanish) }

        deckPicker {
            composeRule.onNodeWithContentDescription("2 cards left, about 1 minute. 2 new, 0 learning, 0 due.").assertIsDisplayed()
            composeRule.onNodeWithText("Study 2", useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun `a Newcomer without Decks is told what to do first`() {
        deckPicker {
            composeRule.onNodeWithText("Welcome to Hayaki").assertIsDisplayed()
            composeRule.onNodeWithText("Sync with AnkiWeb").assertIsDisplayed()
            composeRule.onNodeWithText("Create a Deck").performScrollTo().performClick()
            advanceRobolectricLooper()

            assertNotNull(ShadowDialog.getLatestDialog(), "Create a Deck opens the dialog that names the new Deck")
        }
    }

    @Test
    fun `the phone's deck list is titled Decks`() {
        deckPicker {
            composeRule.onNode(hasText("Decks") and !hasTestTag("tab-home")).assertIsDisplayed()
        }
    }

    private fun tapDeck(
        name: String,
        destinationLabel: String,
    ) {
        composeRule.onNodeWithText(name).performClick()
        composeRule.waitUntil(10_000) { composeRule.onAllNodesWithText(destinationLabel).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText(destinationLabel).assertIsDisplayed()
    }
}
