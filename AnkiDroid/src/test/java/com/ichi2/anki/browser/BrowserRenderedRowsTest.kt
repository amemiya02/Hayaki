// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.getBrowserWithNotes
import com.ichi2.anki.model.CardsOrNotes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class BrowserRenderedRowsTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `row cache stays bounded at 256 KB and keeps stale rows visible until refreshed`() {
        val cache = BrowserRowCache()
        val id = CardOrNoteId(1L)
        val first = BrowserResultRow("Original", listOf("Back"))
        cache.put(id, first)
        assertEquals(first, cache.getFresh(id))

        // Invalidating for a revision keeps the old row peekable while requiring a fresh load.
        cache.markStale()
        assertEquals(first, cache.peek(id))
        assertNull(cache.getFresh(id))

        val refreshed = BrowserResultRow("Updated", listOf("Back"))
        cache.put(id, refreshed)
        assertEquals(refreshed, cache.getFresh(id))

        // Changing columns or mode clears cached rows immediately.
        val results = CardBrowserViewModel.RenderedResults(CardsOrNotes.CARDS, listOf(id), search = null)
        val defaultColumns = BrowserColumnCollection(listOf(CardBrowserColumn.QUESTION, CardBrowserColumn.ANSWER))
        val otherColumns = BrowserColumnCollection(listOf(CardBrowserColumn.TAGS))
        cache.updateScope(results, defaultColumns, CardsOrNotes.CARDS)
        assertEquals(refreshed, cache.peek(id))
        cache.updateScope(results, otherColumns, CardsOrNotes.CARDS)
        assertNull(cache.peek(id))

        // Filling past 256 KB evicts older rows and never exceeds the cap.
        val bigText = "x".repeat(400)
        for (i in 1L..500L) {
            cache.put(CardOrNoteId(i), BrowserResultRow(bigText))
        }
        assertTrue(cache.sizeBytes <= BrowserRowCache.MAX_BYTES, "Cache exceeded 256 KB: ${cache.sizeBytes}")
        assertNull(cache.peek(CardOrNoteId(1L)))
    }

    @Test
    fun `scrolling the last rendered search remains safe while a new search clears working cards - Issue 17759`() {
        val browser = getBrowserWithNotes(noteCount = 20)
        val original =
            browser.viewModel.renderedResults.value.ids
                .toList()
        assertEquals(20, original.size)

        browser.viewModel.cards.reset()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(15)
        assertEquals(original, browser.viewModel.renderedResults.value.ids)
    }

    @Test
    fun `newly published search results do not change the previously displayed rows - Issue 17759`() =
        runCardBrowserViewModelTest(notes = 2) {
            launchSearchForCards()
            searchJob?.join()
            val displayed = renderedResults.value
            val original = displayed.ids.toList()
            assertEquals(2, original.size)

            cards.reset()
            assertEquals(original, displayed.ids)
            launchSearchForCards("tag:does-not-exist").join()
            searchJob?.join()
            assertEquals(emptyList(), renderedResults.value.ids)
            assertEquals(original, displayed.ids)
        }
}
