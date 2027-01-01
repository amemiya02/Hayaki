// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2024 Anoop <xenonnn4w@gmail.com>

package com.ichi2.anki.widget.deckpicker

import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CommonString
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.dialogs.DeckSelectionDialog
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.widgets.R
import com.ichi2.widget.AppWidgetId
import com.ichi2.widget.AppWidgetId.Companion.updateWidget
import com.ichi2.widget.deckpicker.DeckPickerWidgetConfig
import com.ichi2.widget.deckpicker.DeckPickerWidgetPreferences
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class DeckPickerWidgetConfigTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun `setup saves selected Decks in the displayed order`() =
        runTest {
            val first = addDeck("Japanese")
            val second = addDeck("Chinese")
            val preferences = DeckPickerWidgetPreferences(targetContext)
            val activity = openSetup()
            advanceUntilIdle()

            compose.onNodeWithText(activity.getString(CommonString.save)).assertIsNotEnabled()
            for (deck in listOf(SelectableDeck.Deck(first, "Japanese"), SelectableDeck.Deck(second, "Chinese"))) {
                activity.supportFragmentManager.setFragmentResult(
                    DeckSelectionDialog.REQUEST_SELECT_DECK,
                    Bundle().apply { putParcelable(DeckSelectionDialog.RESULT_SELECTED_DECK, deck) },
                )
            }

            compose.onNodeWithText(activity.getString(R.string.widget_config_chosen, 2, 5)).assertIsDisplayed()
            compose.onNodeWithContentDescription(activity.getString(R.string.widget_config_reorder, "Japanese")).performClick()
            compose.onNodeWithText(activity.getString(R.string.widget_config_move_down)).performClick()
            compose.onNodeWithText(activity.getString(CommonString.save)).performClick()

            assertEquals(listOf(second, first), preferences.getSelectedDeckIdsFromPreferences(widgetId).toList())
            assertTrue(activity.isFinishing)
        }

    @Test
    fun `reconfiguration restores existing choices and allows a Deck to be removed`() =
        runTest {
            val first = addDeck("Japanese")
            val second = addDeck("Chinese")
            val preferences = DeckPickerWidgetPreferences(targetContext)
            preferences.saveSelectedDecks(widgetId, listOf(first.toString(), second.toString()))
            val activity = openSetup()
            advanceUntilIdle()

            compose.onNodeWithText("Japanese").assertIsDisplayed()
            compose.onNodeWithText("Chinese").assertIsDisplayed()
            compose.onNodeWithContentDescription(activity.getString(R.string.widget_config_remove, "Japanese")).performClick()
            compose.onNodeWithText(activity.getString(CommonString.save)).performClick()

            assertEquals(listOf(second), preferences.getSelectedDeckIdsFromPreferences(widgetId).toList())
        }

    @Test
    fun `dragging a Deck by its handle changes the saved order`() =
        runTest {
            val first = addDeck("Japanese")
            val second = addDeck("Chinese")
            val preferences = DeckPickerWidgetPreferences(targetContext)
            preferences.saveSelectedDecks(widgetId, listOf(first.toString(), second.toString()))
            val activity = openSetup()
            advanceUntilIdle()

            compose.onNodeWithContentDescription(activity.getString(R.string.widget_config_reorder, "Japanese")).performTouchInput {
                swipe(center, center + Offset(0f, height.toFloat() * 1.8f), durationMillis = 600)
            }
            compose.onNodeWithText(activity.getString(CommonString.save)).performClick()

            assertEquals(listOf(second, first), preferences.getSelectedDeckIdsFromPreferences(widgetId).toList())
        }

    @Test
    fun `picker sheet explains why remaining decks are disabled at max limit`() =
        runTest {
            val deckIds = (1..6).map { addDeck("Deck $it") }
            val preferences = DeckPickerWidgetPreferences(targetContext)
            preferences.saveSelectedDecks(widgetId, deckIds.take(4).map { it.toString() })
            val activity = openSetup()
            advanceUntilIdle()

            val addLabel = activity.getString(R.string.widget_config_add)
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(addLabel))
            compose.onNodeWithText(addLabel).performClick()
            compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Deck 5"))
            compose.onNodeWithText("Deck 5").performClick()

            compose
                .onAllNodesWithText(activity.getString(R.string.widget_config_limit_reached, 5))
                .onLast()
                .assertIsDisplayed()
            compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Deck 6"))
            compose.onNodeWithText("Deck 6").assertIsNotEnabled()
        }

    @Test
    fun `picker sheet expands ancestor of selected subdeck`() =
        runTest {
            addDeck("Parent")
            val subdeck = addDeck("Parent::Subdeck")
            val preferences = DeckPickerWidgetPreferences(targetContext)
            preferences.saveSelectedDecks(widgetId, listOf(subdeck.toString()))
            val activity = openSetup()
            advanceUntilIdle()

            compose.onNodeWithText(activity.getString(R.string.widget_config_add)).performClick()
            compose.onNodeWithText("Subdeck").assertIsDisplayed()
        }

    private fun openSetup() =
        startActivityNormallyOpenCollectionWithIntent(
            DeckPickerWidgetConfig::class.java,
            Intent(targetContext, DeckPickerWidgetConfig::class.java).updateWidget(widgetId),
        )

    companion object {
        private val widgetId = AppWidgetId(1)
    }
}
