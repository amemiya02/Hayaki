// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser.search

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.browser.BrowserColumnKey
import com.ichi2.anki.getBrowserWithNotes
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.anki.model.SortType
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class SortOrderBottomSheetFragmentTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun sortSheetShowsTheCurrentColumnAndDirection() {
        val browser = getBrowserWithNotes(noteCount = 1)
        browser.viewModel.setSortType(SortType.CollectionOrdering(BrowserColumnKey("noteFld"), reverse = true))
        advanceRobolectricLooper()
        compose.onNodeWithText("sorted by Sort Field").performClick()
        val noSorting = getResourceString(CommonString.card_browser_order_no_sorting_title)
        val option = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        val descending = getResourceString(CommonString.sort_pill_a11y_descending)
        val switchToAscending = getResourceString(R.string.browse_sort_change_to_ascending)
        compose
            .onNode(hasText("Sort Field") and hasText(descending) and option)
            .assertIsSelected()
            .assert(
                SemanticsMatcher("announces '$switchToAscending'") { node ->
                    node.config.getOrNull(SemanticsProperties.StateDescription) == switchToAscending
                },
            )
        compose
            .onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Sort Field") and option))
            .performScrollToNode(hasText(noSorting))
        compose.onNodeWithText(noSorting).assertIsDisplayed()
    }

    @Test
    fun oneTapOnAnotherColumnSortsAndClosesAndTappingCurrentFlipsDirection() {
        val browser = getBrowserWithNotes(noteCount = 1)
        browser.viewModel.setSortType(SortType.CollectionOrdering(BrowserColumnKey("noteFld"), reverse = true))
        advanceRobolectricLooper()

        compose.onNodeWithText("sorted by Sort Field").performClick()
        val option = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        val descending = getResourceString(CommonString.sort_pill_a11y_descending)
        val ascending = getResourceString(CommonString.sort_pill_a11y_ascending)

        // Tapping the current row flips its direction and keeps the sheet open.
        compose.onNode(hasText("Sort Field") and hasText(descending) and option).performClick()
        advanceRobolectricLooper()
        compose.onNode(hasText("Sort Field") and hasText(ascending) and option).assertIsDisplayed().assertIsSelected()
        assertEquals(
            SortType.CollectionOrdering(BrowserColumnKey("noteFld"), reverse = false),
            runBlocking { SortType.build(CardsOrNotes.CARDS) },
        )

        // Tapping another column sorts by it and closes the sheet in one tap.
        compose.onNode(hasText("Due") and option).performClick()
        advanceRobolectricLooper()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(getResourceString(CommonString.card_browser_order_no_sorting_title)).fetchSemanticsNodes().isEmpty()
        }
        val stored = runBlocking { SortType.build(CardsOrNotes.CARDS) } as SortType.CollectionOrdering
        assertEquals(false, stored.reverse)
        assertEquals("cardDue", stored.key.value)
    }

    @Test
    fun sortSheetSurvivesActivityRecreationWithUpdatedDirection() {
        val browser = getBrowserWithNotes(noteCount = 1)
        browser.viewModel.setSortType(SortType.CollectionOrdering(BrowserColumnKey("noteFld"), reverse = true))
        advanceRobolectricLooper()

        compose.onNodeWithText("sorted by Sort Field").performClick()
        val option = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        val descending = getResourceString(CommonString.sort_pill_a11y_descending)
        val ascending = getResourceString(CommonString.sort_pill_a11y_ascending)

        compose.onNode(hasText("Sort Field") and hasText(descending) and option).performClick()
        advanceRobolectricLooper()
        compose.onNode(hasText("Sort Field") and hasText(ascending) and option).assertIsSelected()

        browser.recreate()
        advanceRobolectricLooper()
        compose.onNode(hasText("Sort Field") and hasText(ascending) and option).assertIsDisplayed().assertIsSelected()
    }
}
