// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** Anki always keeps a Default Deck, so a collection that holds only that one, empty, has no Decks. */
@RunWith(AndroidJUnit4::class)
class NoDecksTest : RobolectricTest() {
    private val viewModels = ViewModelStore()
    private val viewModel by lazy { DeckPickerViewModel().also { viewModels.put("deck-picker", it) } }

    @After
    override fun tearDown() {
        try {
            viewModels.clear()
        } finally {
            super.tearDown()
        }
    }

    @Test
    fun `an empty Default Deck alone counts as no Decks`() = assertHasNoDecks(true)

    @Test
    fun `a Card in the Default Deck counts as a Deck`() {
        addBasicNote("front")
        assertHasNoDecks(false)
    }

    @Test
    fun `an empty Deck of the learner's own counts as a Deck`() {
        addDeck("Spanish")
        assertHasNoDecks(false)
    }

    @Test
    fun `an empty Deck inside Default counts as a Deck`() {
        addDeck("Default::Spanish")
        assertHasNoDecks(false)
    }

    private fun assertHasNoDecks(expected: Boolean) =
        runTest {
            viewModel.reloadDeckCounts().join()
            val state = viewModel.flowOfDeckListScreen.first { it != null }!!
            assertEquals(expected, state.isEmptyCollection)
        }
}
