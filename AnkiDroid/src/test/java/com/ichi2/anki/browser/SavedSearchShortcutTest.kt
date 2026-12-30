// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import android.view.KeyEvent.KEYCODE_S
import androidx.annotation.StringRes
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CommonString
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.browser.search.SavedSearch
import com.ichi2.anki.browser.search.SearchRequest
import com.ichi2.anki.common.utils.ext.savedFilters
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.testutils.ext.snackbarText
import com.ichi2.testutils.pressKey
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class SavedSearchShortcutTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `selecting a saved search opened by shortcut submits it`() {
        val cat = addBasicNote("cat", "meows").firstCard()
        addBasicNote("dog", "barks")
        col.config.savedFilters = listOf(SavedSearch("Cats", "cat"))

        withCardBrowserFragment {
            activityViewModel.setSelectedDeck(SelectableDeck.AllDecks)
            activityViewModel.searchJob?.join()
            advanceRobolectricLooper()

            onView(isRoot()).pressKey(KEYCODE_S, ctrl = true, alt = true)
            advanceRobolectricLooper()
            composeRule.onNodeWithText("Cats").performClick()
            composeRule.waitUntil(10_000) {
                ShadowLooper.idleMainLooper()
                activityViewModel.rowCount == 1
            }

            assertEquals(SearchRequest("cat"), activityViewModel.searchRequestFlow.value)
            assertEquals(listOf(cat.id), activityViewModel.queryAllCardIds())
        }
    }

    @Test
    fun `a search is saved and deleted through the dialogs opened by shortcut`() {
        addBasicNote("cat", "meows")
        withCardBrowserFragment {
            activityViewModel.setSelectedDeck(SelectableDeck.AllDecks)
            activityViewModel.setQuery("cat").join()
            activityViewModel.searchJob?.join()
            advanceRobolectricLooper()

            onView(isRoot()).pressKey(KEYCODE_S, ctrl = true)
            advanceRobolectricLooper()
            composeRule.onNode(hasSetTextAction()).performTextInput("Cats")
            composeRule.onNodeWithText(getString(CommonString.save)).performClick()
            awaitMessage(CommonString.card_browser_list_my_searches_successful_save)
            assertEquals(listOf(SavedSearch("Cats", "cat")), col.config.savedFilters)

            onView(isRoot()).pressKey(KEYCODE_S, ctrl = true, alt = true)
            advanceRobolectricLooper()
            composeRule.onNodeWithContentDescription(getString(CommonString.dialog_positive_delete)).performClick()
            advanceRobolectricLooper()
            composeRule.onNodeWithText(getString(CommonString.dialog_positive_delete)).performClick()
            awaitMessage(CommonString.card_browser_list_my_searches_successful_deleted)
            assertEquals(emptyList(), col.config.savedFilters)
        }
    }

    @Test
    fun `the shortcut offers no name for an empty search`() {
        addBasicNote("cat", "meows")
        withCardBrowserFragment {
            activityViewModel.setSelectedDeck(SelectableDeck.AllDecks)
            activityViewModel.searchJob?.join()
            advanceRobolectricLooper()

            onView(isRoot()).pressKey(KEYCODE_S, ctrl = true)
            advanceRobolectricLooper()
            composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
        }
    }

    private fun CardBrowserFragment.awaitMessage(
        @StringRes message: Int,
    ) = composeRule.waitUntil(10_000) {
        ShadowLooper.idleMainLooper()
        snackbarText == getString(message)
    }
}
