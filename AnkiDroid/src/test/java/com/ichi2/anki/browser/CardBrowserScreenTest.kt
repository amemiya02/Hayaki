// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.Flag
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.browser.search.QuickFilter
import com.ichi2.anki.browser.search.SavedSearch
import com.ichi2.anki.common.time.MockTime
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.common.utils.ext.savedFilters
import com.ichi2.anki.getBrowserWithNotes
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.waitForSearchResults
import com.ichi2.anki.withDeckPicker
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class CardBrowserScreenTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `a typed OR group selects both flag choices and returns both cards`() {
        flaggedNote("Dawn", Flag.RED)
        flaggedNote("Midnight", Flag.BLUE)
        addBasicNote("Noon")
        getBrowserWithNotes(noteCount = 0)

        composeRule.onNodeWithContentDescription("Search cards").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("(flag:4 OR flag:1)")
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.waitUntil(10_000) { composeRule.onAllNodesWithText("Noon").fetchSemanticsNodes().isEmpty() }
        waitForText("Dawn")
        waitForText("Midnight")

        val red = TR.actionsFlagRed()
        val blue = TR.actionsFlagBlue()
        composeRule.onNodeWithText("$red +1").performScrollTo().performClick()
        composeRule.onNodeWithText(red).assertIsOn()
        val sheetList = hasScrollToIndexAction() and hasAnyDescendant(hasText(red))
        composeRule.onNode(sheetList).performScrollToNode(hasText(blue))
        composeRule.onNodeWithText(blue).assertIsOn()
        composeRule.onNodeWithText("Clear").assertIsDisplayed()

        // Tapping a flag applies immediately without a Done button.
        composeRule.onNode(sheetList).performScrollToNode(hasText(red))
        composeRule.onNodeWithText(red).performClick()
        waitForText("Midnight")
        composeRule.waitUntil(10_000) { composeRule.onAllNodesWithText("Dawn").fetchSemanticsNodes().isEmpty() }

        // Clear removes the remaining flag filter immediately.
        composeRule.onNodeWithText("Clear").performClick()
        waitForText("Noon")
        composeRule.onNodeWithText("Clear").assertDoesNotExist()
    }

    @Test
    fun `notes mode collapses sibling cards and tapping the note opens its editor`() {
        addBasicAndReversedNote("Ginkgo", "Tree")
        val browser = getBrowserWithNotes(noteCount = 0)
        waitForText("2 cards shown")

        composeRule.onNodeWithText("Notes").performClick()
        waitForText("1 note shown")
        waitForText("Ginkgo")
        composeRule.onNodeWithText("Ginkgo").performClick()
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            shadowOf(browser).peekNextStartedActivity() != null
        }
        val editorIntent = assertNotNull(shadowOf(browser).nextStartedActivity)
        assertTrue(editorIntent.component?.className?.contains("NoteEditor") == true, editorIntent.toString())
    }

    @Test
    fun `reselecting Browse opens search and closing search brings back the bar`() {
        addBasicNote("Ginkgo")
        withDeckPicker(deckCount = 0) { deckPicker ->
            val bar = requireNotNull(deckPicker.binding.bottomNavigation)
            composeRule.onNodeWithTag("tab-browser").performClick()
            deckPicker.supportFragmentManager.executePendingTransactions()
            waitForText("Ginkgo")

            composeRule.onNodeWithTag("tab-browser").performClick()
            composeRule.waitUntil(10_000) { !bar.isVisible }
            composeRule.onNode(hasSetTextAction()).assertIsDisplayed()
            assertFalse(bar.isVisible)

            deckPicker.onBackPressedDispatcher.onBackPressed()
            waitForText("Ginkgo")
            assertTrue(bar.isVisible)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun `the selection bar starts at the bottom of the window on its first frame`() {
        addBasicNote("Ginkgo")
        withDeckPicker(deckCount = 0) { deckPicker ->
            composeRule.onNodeWithTag("tab-browser").performClick()
            deckPicker.supportFragmentManager.executePendingTransactions()
            waitForText("Ginkgo")
            assertTrue(deckPicker.bottomNavContentClearance.intValue > 0, "Bottom nav should reserve space before selection")

            val windowBottom =
                deckPicker.window.decorView.height
                    .toFloat()
            composeRule.mainClock.autoAdvance = false
            try {
                composeRule.onNodeWithText("Ginkgo").performTouchInput { down(center) }
                var frames = 0
                while (
                    composeRule
                        .onAllNodesWithContentDescription("Flag card")
                        .fetchSemanticsNodes()
                        .isEmpty() &&
                    frames < 120
                ) {
                    composeRule.mainClock.advanceTimeByFrame()
                    ShadowLooper.idleMainLooper()
                    frames++
                }
                val flagNode = composeRule.onNodeWithContentDescription("Flag card").fetchSemanticsNode()
                val actualBottom = flagNode.boundsInWindow.bottom
                assertEquals(
                    windowBottom,
                    actualBottom,
                    absoluteTolerance = 2f,
                    message = "Selection bar bottom ($actualBottom) must equal window bottom ($windowBottom) on first frame",
                )
            } finally {
                composeRule.mainClock.autoAdvance = true
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun `long pressing extends the selection and Select all includes the remaining results`() {
        listOf("Birch", "Ginkgo", "Lotus", "Maple").forEach { addBasicNote(it) }
        getBrowserWithNotes(noteCount = 0)

        composeRule.onNodeWithText("Birch").performTouchInput { longClick() }
        waitForText("1 selected")
        composeRule.onNodeWithText("Lotus").performTouchInput { longClick() }
        waitForText("3 selected")
        composeRule.onNodeWithText("Ginkgo").assertIsOn()
        composeRule.onNodeWithText("Maple").assertIsOff()

        composeRule.onNodeWithContentDescription("Select all").performClick()
        waitForText("4 selected")
        composeRule.onNodeWithText("Maple").assertIsOn()

        // Deselect all appears while rows are selected, clears the selection, and hides when empty.
        composeRule.onNodeWithContentDescription("Select none").assertIsDisplayed().performClick()
        waitForText("0 selected")
        composeRule.onNodeWithContentDescription("Select none").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Select all").performClick()
        waitForText("4 selected")

        composeRule.onNodeWithText("Ginkgo").performClick()
        waitForText("3 selected")
        composeRule.onNodeWithText("Ginkgo").assertIsOff()

        composeRule.onNodeWithContentDescription("Toggle suspend").performClick()
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            // the rows, not the Suspended chip
            composeRule.onAllNodes(hasText("Suspended") and !isSelectable()).fetchSemanticsNodes().size == 3
        }
    }

    @Test
    fun `flagging a selected note flags its sibling cards and a selected card opens preview`() {
        addBasicAndReversedNote("Ginkgo", "Tree")
        val browser = getBrowserWithNotes(noteCount = 0)
        composeRule.onNodeWithText("Notes").performClick()
        waitForText("1 note shown")

        composeRule.onNodeWithText("Ginkgo").performTouchInput { longClick() }
        waitForText("1 selected")
        composeRule.onNodeWithContentDescription("Flag card").performClick()
        val red = TR.actionsFlagRed()
        waitForText(red)
        composeRule.onNodeWithText(red).performClick()
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithContentDescription(red).fetchSemanticsNodes().size == 1
        }

        composeRule.onNodeWithContentDescription("Cancel").performClick()
        composeRule.onNodeWithText("Cards").performClick()
        waitForText("2 cards shown")
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithContentDescription(red).fetchSemanticsNodes().size == 2
        }

        composeRule.onAllNodesWithText("Ginkgo")[0].performTouchInput { longClick() }
        waitForText("1 selected")
        composeRule.onNodeWithContentDescription("More").performClick()
        composeRule.onNodeWithText("Preview").performClick()
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            shadowOf(browser).peekNextStartedActivity() != null
        }
        assertEquals(CardViewerActivity::class.java.name, shadowOf(browser).nextStartedActivity.component?.className)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xlarge-land")
    fun `the tablet keeps an editor next to the results`() {
        addBasicNote("Ginkgo", "Tree in the first row")
        addBasicNote("Lotus", "Flower in the second row")
        getBrowserWithNotes(noteCount = 0)

        waitForText("Lotus")
        onView(withText("Tree in the first row")).check(matches(isDisplayed()))
        composeRule.onNodeWithText("Lotus").performClick()
        // the editor loads its Note in the background
        val editor = onView(withText("Flower in the second row"))
        advanceRobolectricLooperUntil { runCatching { editor.check(matches(isDisplayed())) }.isSuccess }
        composeRule.onNodeWithText("Ginkgo").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xlarge-land")
    fun `the tablet edit pane shows Save, enables it after an edit, and stores the change`() {
        val note = addBasicNote("Ginkgo", "Tree in the first row")
        getBrowserWithNotes(noteCount = 0)

        waitForText("Ginkgo")
        onView(withText("Tree in the first row")).check(matches(isDisplayed()))
        val save = composeRule.onNode(hasText("Save") and hasClickAction())
        save.assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText("Edit note").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Preview").assertIsDisplayed()

        onView(withText("Tree in the first row")).perform(replaceText("Saved from tablet pane"))
        advanceRobolectricLooper()
        save.assertIsEnabled().performClick()
        advanceRobolectricLooperUntil { col.getNote(note.id).fields[1] == "Saved from tablet pane" }
        save.assertIsNotEnabled()

        // The pane's overflow omits "Add note", which the list's bar already has.
        composeRule
            .onNodeWithContentDescription(
                targetContext.getString(androidx.appcompat.R.string.abc_action_menu_overflow_description),
            ).performClick()
        composeRule.onNodeWithText("Copy note").assertIsDisplayed()
        composeRule.onNodeWithText("Add note").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xlarge-land")
    fun `the tablet edit pane prompts to choose a Note when none is open`() {
        getBrowserWithNotes(noteCount = 0)
        waitForText("Choose a Note to edit it here")
    }

    @Test
    fun `the search field shows only what the chips do not say`() {
        addBasicNote("Pine")
        addBasicNote("Ginkgo").moveToDeck("Trees")
        val browser = getBrowserWithNotes(noteCount = 0)
        waitForText("Pine")
        browser.viewModel.setSelectedDeck(deck("Trees"))
        waitForGone("Pine")

        // the Deck chip names the Deck, so the field has its placeholder and speaks the search
        waitForNode(searchFieldSpeaking("deck:Trees") and hasText("Search cards"))
        // the search page has it all
        composeRule.onNodeWithContentDescription("Search cards").performClick()
        waitForNode(hasSetTextAction() and hasText("deck:Trees"))
        composeRule.onNode(hasSetTextAction()).performImeAction()
        waitForNode(searchFieldSpeaking("deck:Trees") and hasText("Search cards"))

        // text the user typed stays, word for word, even where a chip shows the same
        search("deck:Trees  is:new", "Search cards")
        waitForNode(searchFieldSpeaking("deck:Trees  is:new") and hasText("deck:Trees  is:new"))
        waitUntilSelected("New", true)
        composeRule.onNodeWithContentDescription("Search cards").performClick()
        waitForNode(hasSetTextAction() and hasText("deck:Trees  is:new"))
        composeRule.onNode(hasSetTextAction()).performImeAction()

        // until a chip changes the search
        chip("New").performScrollTo().performClick()
        waitForNode(searchFieldSpeaking("deck:Trees") and hasText("Search cards"))
    }

    @Test
    fun `an empty Deck is named and offers the other Decks`() {
        addBasicNote("Pine")
        addDeck("Trees::Conifers")
        val browser = getBrowserWithNotes(noteCount = 0)
        waitForText("Pine")
        browser.viewModel.setSelectedDeck(deck("Trees::Conifers"))

        waitForText("No cards in Trees › Conifers")
        composeRule.onNodeWithText("0 cards shown").assertDoesNotExist()
        composeRule.onNodeWithText("Clear search").assertDoesNotExist()
        composeRule.onNodeWithText("Search all decks").performClick()
        waitForText("Pine")
        waitForText("1 card shown")
        assertNull(browser.viewModel.deckId)
    }

    @Test
    fun `with no match each button removes only its own part of the search`() {
        addBasicNote("Pine")
        addBasicNote("Ginkgo").moveToDeck("Trees")
        val browser = getBrowserWithNotes(noteCount = 0)
        waitForText("Pine")

        search("deck:Trees Pine", "Search cards")
        waitForText("No cards match this search")
        composeRule.onNodeWithText("Clear search").performClick()
        waitForText("Ginkgo")
        assertEquals(col.decks.idForName("Trees"), browser.viewModel.deckId)

        search("deck:Trees Pine", "Search cards")
        waitForText("No cards match this search")
        composeRule.onNodeWithText("Search all decks").performClick()
        waitForText("1 card shown")
        assertNull(browser.viewModel.deckId)
        assertEquals("Pine", browser.viewModel.searchTerms)

        // without a Deck in the search there is no Deck to leave
        search("Oak", "Search cards")
        waitForText("No cards match this search")
        composeRule.onNodeWithText("Search all decks").assertDoesNotExist()
        composeRule.onNodeWithText("Clear search").performClick()
        waitForText("Pine")
        waitForText("Ginkgo")
    }

    @Test
    fun `an empty collection offers Add note and no button which would do nothing`() {
        val browser = getBrowserWithNotes(noteCount = 0)
        waitForText("No cards yet")
        composeRule.onNodeWithText("Search all decks").assertDoesNotExist()
        composeRule.onNodeWithText("Clear search").assertDoesNotExist()
        composeRule.onNodeWithText("Add note").assertIsDisplayed()

        browser.viewModel.setSelectedDeck(deck("Default"))
        browser.waitForSearchResults()
        waitForText("No cards yet")
        composeRule.onNodeWithText("Search all decks").assertDoesNotExist()
        composeRule.onNodeWithText("Add note").assertIsDisplayed()
        composeRule.onNodeWithText("Notes").performClick()
        waitForText("No notes yet")
        composeRule.onNodeWithText("Add note").assertIsDisplayed()
    }

    @Test
    fun `recent searches describe filters in words with syntax underneath and can be removed`() {
        flaggedNote("Dawn", Flag.RED)
        getBrowserWithNotes(noteCount = 0)
        waitForText("Dawn")

        search("flag:1 Dawn", "Search cards")
        waitForText("Dawn")

        composeRule.onNodeWithContentDescription("Search cards").performClick()
        val red = TR.actionsFlagRed()
        waitForText("$red · Dawn")
        composeRule.onNodeWithText("Dawn flag:1").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Remove from recent searches").performClick()
        waitForGone("$red · Dawn")
    }

    @Test
    fun `the line above the results is the only Sort control`() {
        addBasicNote("Pine")
        getBrowserWithNotes(noteCount = 0)
        waitForText("1 card shown")

        composeRule.onNodeWithContentDescription("Sort").assertDoesNotExist()
        composeRule
            .onNode(hasText("sorted by Sort Field") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        val sortSheetList = hasScrollToIndexAction() and hasAnyDescendant(hasText("Sort Field"))
        composeRule.onNode(sortSheetList).performScrollToNode(hasText("No sorting"))
        waitForText("No sorting")
        composeRule.onNodeWithText("No sorting").performClick()
        waitForNode(hasText("No sorting") and hasClickAction())
        composeRule.onNodeWithText("1 card shown").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-port")
    fun `the pinned search bar starts the first result higher and aligns the count line at 32dp`() {
        addBasicNote("Pine", "Conifer")
        getBrowserWithNotes(noteCount = 0)
        waitForText("Pine")

        val pane = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Browse")
        composeRule.onNode(pane).assertExists()

        val countBounds = composeRule.onNodeWithText("1 card shown").getUnclippedBoundsInRoot()
        assertEquals(32.dp, countBounds.left)

        val rowBounds = composeRule.onNodeWithText("Pine").getUnclippedBoundsInRoot()
        assertTrue(rowBounds.top <= 196.dp, "First result should start higher than the old 244dp head, was ${rowBounds.top}")
    }

    @Test
    fun `the bar and the rows stay in place when selection starts`() {
        val browser = getBrowserWithNotes(noteCount = 40)
        waitForText("40 cards shown")
        // Browse searches again when it has started, which takes the list back to its top
        settleBrowse()
        browser.waitForSearchResults()
        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        val list = composeRule.onNode(hasScrollToIndexAction())

        for (index in listOf(1, 20)) {
            list.performScrollToIndex(index)
            waitForText("$index")
            val row = composeRule.onNodeWithText("$index")
            val rowTop = row.getUnclippedBoundsInRoot().top
            val menu = composeRule.onNodeWithContentDescription("More actions").getUnclippedBoundsInRoot()

            row.performTouchInput { longClick() }
            waitForText("1 selected")
            composeRule.onNode(heading and hasText("1 selected")).assertIsDisplayed()
            assertEquals(menu, composeRule.onNodeWithContentDescription("More actions").getUnclippedBoundsInRoot())
            assertEquals(rowTop, row.getUnclippedBoundsInRoot().top)

            composeRule.onNodeWithContentDescription("Cancel").performClick()
            waitForGone("1 selected")
        }
        assertFalse(browser.viewModel.isInMultiSelectMode)
    }

    @Test
    fun `saved searches are buttons, as none of them is a current choice`() {
        col.config.savedFilters = listOf(SavedSearch("Conifers", "Pine"))
        val browser = getBrowserWithNotes(noteCount = 0)
        browser.cardBrowserFragment.showSavedSearches()
        waitForText("Conifers")
        composeRule.onNodeWithText("Conifers").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

    @Test
    fun `adding a Note is in the bar and nothing covers the last row`() {
        val browser = getBrowserWithNotes(noteCount = 40)
        waitForText("40 cards shown")
        // Browse searches again when it has started, which takes the list back to its top
        settleBrowse()
        browser.waitForSearchResults()
        val list = composeRule.onNode(hasScrollToIndexAction())
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            // rows are measured again once they have loaded, which moves the last one
            list.performScrollToIndex(40)
            composeRule.onAllNodesWithText("39").fetchSemanticsNodes().isNotEmpty()
        }
        val lastRow = composeRule.onNodeWithText("39").getUnclippedBoundsInRoot()
        assertTrue(lastRow.bottom <= list.getUnclippedBoundsInRoot().bottom, "The last row ($lastRow) is cut off")

        val add = composeRule.onNodeWithContentDescription("Add note").assertIsDisplayed()
        val button = add.getUnclippedBoundsInRoot()
        assertTrue(button.bottom <= list.getUnclippedBoundsInRoot().top, "$button is over the list")
        assertTrue(button.right <= composeRule.onNodeWithContentDescription("More actions").getUnclippedBoundsInRoot().left)

        add.performClick()
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            shadowOf(browser).peekNextStartedActivity() != null
        }
        assertTrue(assertNotNull(shadowOf(browser).nextStartedActivity.component).className.contains("NoteEditor"))
    }

    @Test
    fun `a chip writes its term into the search and takes it out again`() {
        addBasicNote("Ginkgo")
        col.sched.suspendCards(listOf(addBasicNote("Lotus").firstCard().id))
        getBrowserWithNotes(noteCount = 0)
        waitForText("Lotus")

        chip("Suspended").performScrollTo().assertIsNotSelected().performClick()
        waitForGone("Ginkgo")
        waitForNode(searchFieldSpeaking("is:suspended"))
        chip("Suspended").assertIsSelected().performClick()
        waitForText("Ginkgo")
        assertEquals(0, composeRule.onAllNodes(searchFieldSpeaking("is:suspended")).fetchSemanticsNodes().size)
        chip("Suspended").assertIsNotSelected()
    }

    @Test
    fun `typing a chip's term selects it and deleting the term deselects it`() {
        flaggedNote("Dawn", Flag.RED)
        addBasicNote("Noon")
        getBrowserWithNotes(noteCount = 0)
        waitForText("Noon")

        composeRule.onNodeWithContentDescription("Search cards").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("-flag:0 added:1")
        waitUntilSelected("Flagged", true)
        waitUntilSelected("Added today", true)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("-flag:0")
        waitUntilSelected("Added today", false)

        // and the chips write into the search being typed
        chip("Due today").performScrollTo().performClick()
        waitForNode(hasSetTextAction() and hasText("-flag:0 is:due"))
        chip("Due today").performClick()
        waitForNode(hasSetTextAction() and hasText("-flag:0"))

        composeRule.onNode(hasSetTextAction()).performImeAction()
        waitForGone("Noon")
        waitForText("Dawn")
        waitUntilSelected("Flagged", true)
    }

    @Test
    fun `chips tapped while results load all count`() {
        addBasicNote("Ginkgo")
        val browser = getBrowserWithNotes(noteCount = 0)
        waitForText("Ginkgo")
        val taps = listOf(QuickFilter.Flagged, QuickFilter.AddedToday, QuickFilter.New)

        taps.forEach(browser.cardBrowserFragment::toggleQuickFilter)
        waitForNode(searchFieldSpeaking("-flag:0") and searchFieldSpeaking("added:1") and searchFieldSpeaking("is:new"))

        // and in the search being typed
        composeRule.onNodeWithContentDescription("Search cards").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("dog")
        taps.forEach(browser.cardBrowserFragment::toggleQuickFilter)
        waitForNode(
            hasSetTextAction() and
                hasText("dog", substring = true) and
                hasText("-flag:0", substring = true) and
                hasText("added:1", substring = true) and
                hasText("is:new", substring = true),
        )
    }

    @Test
    fun `due labels count down while Browse stays open`() {
        val card =
            addBasicNote("Ginkgo").firstCard().apply {
                type = CardType.Lrn
                queue = QueueType.Lrn
                due = (TimeManager.time.intTime() + 6 * 60).toInt()
            }
        col.updateCard(card)
        val browser = getBrowserWithNotes(noteCount = 0)
        waitForNode(hasContentDescription("in \u20686\u2069 minutes"))
        val search = browser.viewModel.searchJob

        (TimeManager.time as MockTime).addM(2)
        ShadowLooper.idleMainLooper(1, TimeUnit.MINUTES)
        waitForNode(hasContentDescription("in \u20684\u2069 minutes"))
        assertSame(search, browser.viewModel.searchJob, "the results are not searched for again")
    }

    @Test
    fun `rows name the Card Template only when the results list several`() {
        addBasicNote("Pine", "Conifer")
        val browser = getBrowserWithNotes(noteCount = 0)
        waitForText("Conifer · Default")

        addBasicAndReversedNote("Ginkgo", "Tree")
        browser.viewModel.launchSearchForCards()
        waitForText("Tree · Default · Card 1")
        waitForText("Ginkgo · Default · Card 2")
        waitForText("Conifer · Default · Card 1")

        composeRule.onNodeWithText("Notes").performClick()
        waitForText("Tree · Default")
    }

    private fun search(
        text: String,
        field: String,
    ) {
        composeRule.onNodeWithContentDescription(field).performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement(text)
        composeRule.onNode(hasSetTextAction()).performImeAction()
    }

    private fun deck(name: String) = SelectableDeck.Deck(assertNotNull(col.decks.idForName(name)), name)

    /** The results' search field, while the search TalkBack reads out with it contains [term] */
    private fun searchFieldSpeaking(term: String) =
        hasContentDescription("Search cards") and
            SemanticsMatcher("speaks '$term'") { node ->
                node.config.getOrNull(SemanticsProperties.StateDescription)?.contains(term) == true
            }

    private fun chip(label: String) = composeRule.onNode(hasText(label) and isSelectable())

    private fun waitUntilSelected(
        label: String,
        selected: Boolean,
    ) = waitForNode(hasText(label) and isSelectable() and if (selected) isSelected() else isNotSelected())

    private fun waitForNode(matcher: SemanticsMatcher) =
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }

    private fun waitForGone(text: String) =
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }

    private fun flaggedNote(
        title: String,
        flag: Flag,
    ) {
        assertEquals(1, col.setUserFlagForCards(listOf(addBasicNote(title).firstCard().id), flag.code).count)
    }

    @Test
    fun `returning to Browse shows cached row text on the very first frame`() {
        addBasicNote("Ginkgo", "Tree in the first row")
        val browser = getBrowserWithNotes(noteCount = 0)
        val fragment = browser.cardBrowserFragment
        waitForText("Ginkgo")
        waitForText("Tree in the first row · Default")

        fragment.parentFragmentManager.commitNow { setMaxLifecycle(fragment, Lifecycle.State.CREATED) }
        assertNull(fragment.view)

        composeRule.mainClock.autoAdvance = false
        try {
            fragment.parentFragmentManager.commitNow { setMaxLifecycle(fragment, Lifecycle.State.RESUMED) }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithText("Ginkgo").assertIsDisplayed()
            composeRule.onNodeWithText("Tree in the first row · Default").assertIsDisplayed()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun `the list stays where it was after another screen has covered Browse`() {
        val browser = getBrowserWithNotes(noteCount = 60)
        val fragment = browser.cardBrowserFragment
        waitForText("60 cards shown")
        // item 0 is the search field, the chips and the count
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(51)
        waitForText("50")

        fragment.parentFragmentManager.commitNow { setMaxLifecycle(fragment, Lifecycle.State.CREATED) }
        assertNull(fragment.view)
        fragment.parentFragmentManager.commitNow { setMaxLifecycle(fragment, Lifecycle.State.RESUMED) }
        browser.waitForSearchResults()
        // rows are shown again, wherever the list is
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            listOf("0", "50").any { composeRule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        }
        composeRule.onNodeWithText("50").assertIsDisplayed()

        // another search is still shown from its top
        fragment.searchViewModel.submitBrowserSearch("deck:*")
        browser.waitForSearchResults()
        waitForText("60 cards shown")
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }
}
