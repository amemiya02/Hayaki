// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser.search

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.browser.SearchHistory
import com.ichi2.anki.browser.SearchHistory.SearchHistoryEntry
import com.ichi2.anki.getBrowserWithNotes
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class StandardSearchFragmentTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    override fun setUp() {
        super.setUp()
        SearchHistory().clear()
    }

    @Test
    fun `recent searches are shown`() {
        seedHistory(3)
        openSearch()

        composeRule.onNodeWithText("query-2").assertIsDisplayed()
        composeRule.onNodeWithText("See more").assertDoesNotExist()
    }

    @Test
    fun `at most five recent searches are shown and entries can be removed`() {
        seedHistory(6)
        openSearch()

        composeRule.onNodeWithText("query-5").assertIsDisplayed()
        composeRule.onNodeWithText("query-0").assertDoesNotExist()
        composeRule
            .onAllNodesWithContentDescription(targetContext.getString(R.string.browse_history_remove))
            .onFirst()
            .performClick()
        composeRule.waitUntilDoesNotExist(hasText("query-5"), 10_000)
        composeRule.onNodeWithText("query-4").assertIsDisplayed()
    }

    private fun seedHistory(count: Int) {
        val history = SearchHistory()
        repeat(count) { history.addRecent(SearchHistoryEntry("query-$it")) }
    }

    private fun openSearch() {
        getBrowserWithNotes(noteCount = 0)
        composeRule.onNodeWithContentDescription("Search cards").performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("Recent"), 10_000)
    }
}
