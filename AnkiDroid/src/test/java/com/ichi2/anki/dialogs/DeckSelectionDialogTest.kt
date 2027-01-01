// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2022 Akshit Sinha <akshitsinha3@gmail.com>

package com.ichi2.anki.dialogs

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.fragment.app.testing.FragmentScenario
import androidx.fragment.app.testing.launchFragment
import anki.decks.SetDeckCollapsedRequest
import anki.decks.deckTreeNode
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CommonString
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.dialogs.DeckSelectionDialog.Companion.REQUEST_SELECT_DECK
import com.ichi2.anki.dialogs.DeckSelectionDialog.Companion.RESULT_SELECTED_DECK
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.sched.DeckNode
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.utils.ext.getParcelableCompat
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertNotNull
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.ichi2.anki.common.android.R as CommonR

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp")
class DeckSelectionDialogTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val search get() = compose.onNode(hasSetTextAction())

    @Test
    fun verifyDeckDisplayName() {
        val input = "deck::sub-deck::sub-deck2::sub-deck3"
        val expected = "sub-deck3"

        val deck = SelectableDeck.Deck(1234, input)
        val actual: String = deck.getDisplayName(targetContext)

        assertThat(actual, Matchers.equalTo(expected))
    }

    @Test
    fun testDialogCreation() {
        val decks: List<SelectableDeck> = listOf(SelectableDeck.Deck(5L, "deck"))
        val dialogTitle = "Select Deck"
        val summaryMessage = "Choose a deck from the list"

        val dialog = DeckSelectionDialog.newInstance(title = dialogTitle, templateEditorMessage = summaryMessage, decks = decks)
        assertNotNull(dialog)
        assertEquals(dialogTitle, dialog.arguments?.getString("arg_title"))
        assertEquals(summaryMessage, dialog.arguments?.getString("arg_template_editor_message"))
    }

    @Test
    fun `selecting child deck does not collect parent or sibling ids`() {
        // Build tree: Parent (id=1) -> Child1 (id=2), Child2 (id=3)
        val child1 = makeNode("Child1", deckId = 2, level = 2)
        val child2 = makeNode("Child2", deckId = 3, level = 2)
        val parent = makeNode("Parent", deckId = 1, level = 1, children = listOf(child1, child2))

        val selectedChild = parent.find(2L)!!
        val idsToRemove = mutableSetOf(selectedChild.did)
        selectedChild.forEach { idsToRemove.add(it.did) }

        assertThat(idsToRemove, containsInAnyOrder(2L))
        assertThat(idsToRemove, not(hasItem(1L)))
        assertThat(idsToRemove, not(hasItem(3L)))
    }

    @Test
    fun `selecting parent deck with nested children collects all descendants`() {
        // Build tree: A (id=1) -> B (id=2) -> C (id=3)
        //                      -> D (id=4)
        val c = makeNode("C", deckId = 3, level = 3)
        val b = makeNode("B", deckId = 2, level = 2, children = listOf(c))
        val d = makeNode("D", deckId = 4, level = 2)
        val a = makeNode("A", deckId = 1, level = 1, children = listOf(b, d))

        val idsToRemove = mutableSetOf(a.did)
        a.forEach { idsToRemove.add(it.did) }

        assertThat(idsToRemove, containsInAnyOrder(1L, 2L, 3L, 4L))
    }

    @Test
    fun `search entered while the deck tree loads remains applied`() {
        addDeck("Chosen")
        addDeck("Unrelated")
        val decks = allDecks()
        holdingCollectionAccess { scheduler ->
            launchDeckSelectionDialog(decks).use {
                search.performTextReplacement("Chosen")
                deck("Chosen").assertDoesNotExist()

                scheduler.advanceUntilIdle()
                advanceRobolectricLooper()

                search.assertTextContains("Chosen")
                deck("Chosen").assertIsDisplayed()
                compose.onNodeWithText("Unrelated").assertDoesNotExist()
            }
        }
    }

    @Test
    fun `search before load displays a matching child under a collapsed parent`() {
        addDeck("Parent::Chosen")
        collapseDeck("Parent")
        val decks = allDecks()
        holdingCollectionAccess { scheduler ->
            launchDeckSelectionDialog(decks).use {
                search.performTextReplacement("Chosen")
                deck("Chosen").assertDoesNotExist()

                scheduler.advanceUntilIdle()
                advanceRobolectricLooper()

                deck("Chosen").assertIsDisplayed().assert(hasText("Parent"))
            }
        }
    }

    @Test
    fun `changing the search during load uses only the latest query`() {
        addDeck("Chosen")
        addDeck("Unrelated")
        val decks = allDecks()
        holdingCollectionAccess { scheduler ->
            launchDeckSelectionDialog(decks).use {
                search.performTextReplacement("Unrelated")
                search.performTextReplacement("Chosen")

                scheduler.advanceUntilIdle()
                advanceRobolectricLooper()

                deck("Chosen").assertIsDisplayed()
                compose.onNodeWithText("Unrelated").assertDoesNotExist()
            }
        }
    }

    @Test
    fun `a search shows where each match is, and leaves the tree as it was`() {
        addDeck("Parent::Middle::Chosen")
        addDeck("Unrelated")
        collapseDeck("Parent")
        launchDeckSelectionDialog(allDecks()).use {
            advanceRobolectricLooper()
            search.performTextReplacement("Chosen")
            deck("Chosen").assertIsDisplayed().assert(hasText("Parent › Middle"))
            deck("Unrelated").assertDoesNotExist()

            search.performTextReplacement("")
            deck("Parent").assertIsDisplayed()
            deck("Middle").assertDoesNotExist()
        }
    }

    @Test
    fun `a search without a match says so`() {
        addDeck("Chosen")
        launchDeckSelectionDialog(allDecks()).use {
            advanceRobolectricLooper()
            search.performTextReplacement("nothing")
            compose.onNodeWithText(getResourceString(CommonString.deck_picker_no_match)).assertIsDisplayed()
        }
    }

    @Test
    fun `the whole collection comes first, and no row is without a name`() {
        addDeck("Parent::Child")
        setCollapsed("Parent", false)
        addDeck("Single")
        launchDeckSelectionDialog(listOf(SelectableDeck.AllDecks) + allDecks()).use {
            advanceRobolectricLooper()
            val names =
                compose
                    .onAllNodes(hasClickAction() and hasRole(Role.RadioButton))
                    .fetchSemanticsNodes()
                    .map { row -> row.config[SemanticsProperties.Text].joinToString() }
            // the Engine leaves out the empty default Deck
            assertEquals(listOf("All decks", "Parent", "Child", "Single"), names)
        }
    }

    @Test
    fun `a sub-Deck is one step further in than a Deck, and every Deck starts on one line`() {
        addDeck("Parent::Child")
        setCollapsed("Parent", false)
        addDeck("Single")
        launchDeckSelectionDialog(listOf(SelectableDeck.AllDecks) + allDecks()).use {
            advanceRobolectricLooper()

            fun start(name: String) = compose.onNodeWithText(name, useUnmergedTree = true).getUnclippedBoundsInRoot().left
            assertEquals(start("All decks"), start("Parent"))
            assertEquals(start("Single"), start("Parent"))
            assertEquals(16.dp, start("Child") - start("Parent"))
        }
    }

    @Test
    fun `there is no empty gutter when no Deck can be opened`() {
        addDeck("Single")
        launchDeckSelectionDialog(allDecks()).use {
            advanceRobolectricLooper()
            val row = deck("Single").getUnclippedBoundsInRoot()
            val name = compose.onNodeWithText("Single", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals(16.dp, name.left - row.left)
        }
    }

    @Test
    fun `a Deck is opened and closed by its own button`() {
        addDeck("Parent::Child")
        setCollapsed("Parent", false)
        launchDeckSelectionDialog(allDecks()).use {
            advanceRobolectricLooper()
            compose.onNodeWithContentDescription(getResourceString(CommonString.collapse)).performClick()
            deck("Child").assertDoesNotExist()
            compose.onNodeWithContentDescription(getResourceString(CommonString.expand)).performClick()
            deck("Child").assertIsDisplayed()
        }
    }

    @Test
    fun `the current Deck is marked, and in view under a closed parent`() {
        addDeck("Parent::Child")
        collapseDeck("Parent")
        launchDeckSelectionDialog(allDecks(), selectedDeckId = col.decks.idForName("Parent::Child")).use {
            advanceRobolectricLooper()
            deck("Child").assertIsDisplayed().assertIsSelected()
            deck("Parent").assertIsNotSelected()
        }
    }

    @Test
    fun `a tap gives the Deck with its whole name and closes`() {
        addDeck("Parent::Child")
        setCollapsed("Parent", false)
        launchDeckSelectionDialog(allDecks()).use { scenario ->
            val results = scenario.results()
            advanceRobolectricLooper()
            deck("Child").performClick()
            advanceRobolectricLooper()
            assertEquals(listOf<SelectableDeck?>(SelectableDeck.Deck(col.decks.idForName("Parent::Child")!!, "Parent::Child")), results)
            search.assertDoesNotExist()
        }
    }

    @Test
    fun `the default can be restored where the caller explains it`() {
        addDeck("Chosen")
        launchDeckSelectionDialog(allDecks(), message = "Cards of this template go to one Deck").use { scenario ->
            val results = scenario.results()
            advanceRobolectricLooper()
            compose.onNodeWithText("Cards of this template go to one Deck").assertIsDisplayed()
            compose.onNodeWithText(getResourceString(CommonString.restore_default)).performClick()
            advanceRobolectricLooper()
            assertEquals(listOf<SelectableDeck?>(null), results)
        }
    }

    @Test
    fun `a long press offers a sub-Deck, but not of the whole collection`() {
        addDeck("Parent")
        launchDeckSelectionDialog(listOf(SelectableDeck.AllDecks) + allDecks()).use {
            advanceRobolectricLooper()
            compose.onNode(hasText("All decks") and hasClickAction()).assert(!hasLongPress())
            deck("Parent").assert(hasLongPress()).performTouchInput { longClick() }
            advanceRobolectricLooper()
            compose.onNodeWithText(getResourceString(CommonString.create_subdeck)).assertIsDisplayed()
        }
    }

    @Test
    fun `several Decks are checked, then given at once`() {
        addDeck("First")
        addDeck("Second")
        addDeck("Third")
        launchDeckSelectionDialog(allDecks(), allowMultipleSelection = true, maxSelection = 2).use { scenario ->
            val results = scenario.results()
            advanceRobolectricLooper()
            val confirm = compose.onNodeWithText(getResourceString(CommonString.dialog_confirm))
            confirm.assertIsNotEnabled()

            deck("Third").performClick().assertIsOn()
            deck("First").performClick()
            // as many as the caller has room for
            deck("Second").assertIsNotEnabled()
            deck("First").performClick().assertIsOff()
            deck("Second").performClick().assertIsOn()
            assertEquals(emptyList<SelectableDeck?>(), results)

            confirm.performClick()
            advanceRobolectricLooper()
            assertEquals(listOf("Third", "Second"), results.map { (it as SelectableDeck.Deck).name })
        }
    }

    @Test
    fun `what is checked stays checked through a search`() {
        addDeck("Chosen")
        addDeck("Unrelated")
        launchDeckSelectionDialog(allDecks(), allowMultipleSelection = true).use {
            advanceRobolectricLooper()
            search.performTextReplacement("Chosen")
            deck("Chosen").performClick()
            search.performTextReplacement("")
            deck("Chosen").assertIsOn()
            deck("Unrelated").assertIsDisplayed().assertIsOff()
        }
    }

    @Test
    fun `creating a sub-Deck under a collapsed parent expands the parent so it is visible and checked`() {
        addDeck("Parent::Existing")
        collapseDeck("Parent")
        launchDeckSelectionDialog(allDecks(), allowMultipleSelection = true).use { scenario ->
            scenario.onFragment {
                it.requireActivity().setContentView(
                    androidx.coordinatorlayout.widget.CoordinatorLayout(it.requireContext()).apply {
                        id = CommonR.id.root_layout
                    },
                )
            }
            advanceRobolectricLooper()
            deck("Parent").performTouchInput { longClick() }
            advanceRobolectricLooper()
            compose
                .onNode(hasSetTextAction() and hasText(getResourceString(CommonString.paper_dialog_deck_name)))
                .performTextReplacement("NewChild")
            advanceRobolectricLooper()
            compose.onNodeWithText(getResourceString(CommonString.dialog_positive_create)).performClick()
            advanceRobolectricLooper()

            deck("NewChild").assertIsDisplayed().assertIsOn()
        }
    }

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    private fun hasLongPress() = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)

    /** What the caller is given, in order */
    private fun FragmentScenario<DeckSelectionDialog>.results(): List<SelectableDeck?> =
        mutableListOf<SelectableDeck?>().also { results ->
            onFragment { dialog ->
                dialog.parentFragmentManager.setFragmentResultListener(REQUEST_SELECT_DECK, dialog.requireActivity()) { _, result ->
                    results += result.getParcelableCompat<SelectableDeck>(RESULT_SELECTED_DECK)
                }
            }
        }

    private fun deck(name: String) = compose.onNode(hasText(name) and hasClickAction() and !hasSetTextAction())

    private fun allDecks() = col.decks.allNamesAndIds().map { SelectableDeck.Deck(it) }

    private fun collapseDeck(name: String) = setCollapsed(name, true)

    /** A new Deck is closed in the list */
    private fun setCollapsed(
        name: String,
        collapsed: Boolean,
    ) {
        val deckId = requireNotNull(col.decks.idForName(name))
        col.decks.setCollapsed(deckId, collapsed, SetDeckCollapsedRequest.Scope.REVIEWER)
        val tree = col.sched.deckDueTree()
        assertEquals(collapsed, tree.find(deckId)!!.collapsed)
    }

    private fun launchDeckSelectionDialog(
        decks: List<SelectableDeck>,
        allowMultipleSelection: Boolean = false,
        maxSelection: Int = Int.MAX_VALUE,
        selectedDeckId: DeckId? = null,
        message: String? = null,
    ) = launchFragment<DeckSelectionDialog>(
        fragmentArgs =
            DeckSelectionDialog
                .newInstance(
                    decks = decks,
                    templateEditorMessage = message,
                    allowMultipleSelection = allowMultipleSelection,
                    maxSelection = maxSelection,
                    selectedDeckId = selectedDeckId,
                ).arguments,
        themeResId = CommonR.style.Theme_Light,
    )

    private fun holdingCollectionAccess(block: (TestCoroutineScheduler) -> Unit) {
        val queue = StandardTestDispatcher()
        val previousQueue = CollectionManager.setTestDispatcher(queue, useReentrantLock = false)
        try {
            block(queue.scheduler)
        } finally {
            CollectionManager.setTestDispatcher(previousQueue)
        }
    }

    private fun makeNode(
        name: String,
        deckId: Long,
        level: Int,
        collapsed: Boolean = false,
        children: List<DeckNode> = emptyList(),
    ): DeckNode {
        val treeNode =
            deckTreeNode {
                this.name = name
                this.deckId = deckId
                this.level = level
                this.collapsed = collapsed
                children.forEach { this.children.add(it.node) }
                this.reviewCount = 0
                this.newCount = 0
                this.learnCount = 0
                this.filtered = false
            }
        return DeckNode(treeNode, name)
    }
}
