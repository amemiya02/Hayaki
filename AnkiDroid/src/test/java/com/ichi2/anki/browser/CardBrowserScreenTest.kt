// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.browser.search.QuickFilter
import com.ichi2.anki.browser.search.SavedSearch
import com.ichi2.anki.common.time.MockTime
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.common.utils.ext.savedFilters
import com.ichi2.anki.getBrowserWithNotes
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.waitForSearchResults
import com.ichi2.anki.withDeckPicker
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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
        composeRule.onNodeWithText("$red +1").performScrollTo().performClick()
        composeRule.onNodeWithText(red).assertIsOn()
        composeRule.onNodeWithText(TR.actionsFlagBlue()).assertIsOn()

        composeRule.onNodeWithText(red).performClick()
        composeRule.onNodeWithText("Done").performClick()
        waitForText("Midnight")
        composeRule.waitUntil(10_000) { composeRule.onAllNodesWithText("Dawn").fetchSemanticsNodes().isEmpty() }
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
    @Config(qualifiers = "zh-rCN-w360dp-h800dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a long deck name leaves room for the next chip`() {
        val deck = "日语::eggrolls-JLPT10k-v3.5::3-N3::1-高频-常用词汇与例句"
        addDeck(deck)
        getBrowserWithNotes(noteCount = 0)

        search("\"deck:$deck\"", getResourceString(R.string.browse_search_cards))
        val deckChip = hasContentDescription(TR.decksDeck(), substring = true) and hasText("1-高频", substring = true)
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodes(deckChip).fetchSemanticsNodes().isNotEmpty()
        }
        val bounds = composeRule.onNode(deckChip).getUnclippedBoundsInRoot()
        assertTrue(bounds.right - bounds.left <= 220.dp, "The deck chip ($bounds) pushes the chips after it away")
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
            val title = composeRule.onNode(heading and hasText("Browse")).assertIsDisplayed().getUnclippedBoundsInRoot()
            val menu = composeRule.onNodeWithContentDescription("More actions").getUnclippedBoundsInRoot()

            row.performTouchInput { longClick() }
            waitForText("1 selected")
            val selected = composeRule.onNode(heading and hasText("1 selected")).getUnclippedBoundsInRoot()
            assertEquals(title.top to title.bottom, selected.top to selected.bottom)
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
        searchField("Search cards").assertTextContains("is:suspended", substring = true)
        chip("Suspended").assertIsSelected().performClick()
        waitForText("Ginkgo")
        assertEquals(0, composeRule.onAllNodesWithText("is:suspended", substring = true).fetchSemanticsNodes().size)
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
        waitForNode(
            hasContentDescription("Search cards") and
                hasText("-flag:0", substring = true) and
                hasText("added:1", substring = true) and
                hasText("is:new", substring = true),
        )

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

    private fun searchField(description: String) = composeRule.onNodeWithContentDescription(description)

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
