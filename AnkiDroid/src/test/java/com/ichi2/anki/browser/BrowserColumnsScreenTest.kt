// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CardBrowser
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.getBrowserWithNotes
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.testutils.simulateSystemBars
import com.ichi2.testutils.windowInsetsOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import androidx.appcompat.R as AppCompatR

@RunWith(AndroidJUnit4::class)
class BrowserColumnsScreenTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `each mode remembers which column starts the result row`() {
        ensureCollectionLoadIsSynchronous()
        addBasicNote("Ginkgo", "Fan-shaped leaf")
        val navigateUp = targetContext.getString(AppCompatR.string.abc_action_bar_up_description)
        ActivityScenario.launch(CardBrowser::class.java).use {
            waitForText("Ginkgo")
            openColumns()
            composeRule.onNodeWithText("Each row shows the sort field", substring = true).assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Hide Due").performClick()
            composeRule.onNodeWithText("The first column is the row’s title", substring = true).assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Reorder Card Type").performClick()
            composeRule.onNodeWithText("Move up").performClick()

            composeRule.onNode(inColumns and hasText("Notes")).performClick()
            composeRule.onNodeWithContentDescription("Reorder Note Type").performClick()
            composeRule.onNodeWithText("Move up").performClick()
            composeRule.onNode(inColumns and hasContentDescription(navigateUp)).performClick()
            waitForText("Card 1")
        }

        ActivityScenario.launch(CardBrowser::class.java).use {
            waitForText("Card 1")
            composeRule.onNodeWithText("Notes").performClick()
            waitForText("Basic")

            openColumns()
            composeRule.onNode(inColumns and hasClickAction() and hasText("Cards")).performClick()
            val columns = composeRule.onNode(inColumns and hasScrollToIndexAction())
            columns.performScrollToNode(hasContentDescription("Show Due"))
            composeRule.onNodeWithContentDescription("Show Due").performClick()
            columns.performScrollToNode(hasContentDescription("Hide Due"))
            composeRule.onNodeWithContentDescription("Hide Due").assertIsDisplayed()
            composeRule.onNode(inColumns and hasContentDescription(navigateUp)).performClick()
            waitForText("Basic")
            composeRule.onNodeWithText("Cards").performClick()
            waitForText("Card 1")
        }
    }

    @Test
    fun `dragging a shown column updates the title and survives scrolling away`() {
        addBasicNote("Ginkgo", "Fan-shaped leaf")
        getBrowserWithNotes(noteCount = 0)
        openColumns()
        val navigateUp = targetContext.getString(AppCompatR.string.abc_action_bar_up_description)
        val handle = composeRule.onNodeWithContentDescription("Reorder Card Type")
        val firstHandle = composeRule.onNodeWithContentDescription("Reorder Sort Field")
        val delta =
            firstHandle
                .fetchSemanticsNode()
                .boundsInRoot.center.y -
                handle
                    .fetchSemanticsNode()
                    .boundsInRoot.center.y
        handle.performTouchInput { swipe(center, center + Offset(0f, delta), durationMillis = 400) }

        val list = composeRule.onNode(inColumns and hasScrollToIndexAction())
        list.performScrollToNode(hasText("Position"))
        composeRule.onNodeWithText("Position").assertIsDisplayed()
        composeRule.onNode(inColumns and hasContentDescription(navigateUp)).performClick()
        waitForText("Card 1")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `columns title fits on one line at 360dp and toggle starts each shown row`() {
        addBasicNote("Ginkgo", "Fan-shaped leaf")
        getBrowserWithNotes(noteCount = 0)
        openColumns()
        val titleBounds = composeRule.onNode(inColumns and hasText("Columns")).fetchSemanticsNode().boundsInRoot
        assertTrue("Columns title should fit on one line at 360dp, got height ${titleBounds.height}", titleBounds.height <= 40f)
        val toggleBounds = composeRule.onNodeWithContentDescription("Hide Sort Field").fetchSemanticsNode().boundsInRoot
        val dragBounds = composeRule.onNodeWithContentDescription("Reorder Sort Field").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Shown column toggle (${toggleBounds.left}) should stand before drag handle (${dragBounds.left})",
            toggleBounds.left < dragBounds.left,
        )
    }

    @Test
    fun `columns dialog clears top cutout and bottom navigation bar insets`() {
        addBasicNote("Ginkgo", "Fan-shaped leaf")
        val browser = getBrowserWithNotes(noteCount = 0)
        val fragment = BrowserColumnSelectionFragment.createInstance(CardsOrNotes.CARDS)
        fragment.showNow(browser.supportFragmentManager, "columns")
        advanceRobolectricLooper()
        try {
            val window = fragment.requireDialog().window!!
            val insets = with(targetContext) { windowInsetsOf(navBarBottom = 48.dp, cutoutTop = 40.dp) }
            window.simulateSystemBars(insets)
            waitForText("Shown")
            val cutoutPx = with(targetContext) { 40.dp.toPx(targetContext) }
            val navPx = with(targetContext) { 48.dp.toPx(targetContext) }
            val titleBounds = composeRule.onNode(inColumns and hasText("Columns")).fetchSemanticsNode().boundsInRoot
            val titleTop = titleBounds.top
            assertTrue(
                "Columns title top ($titleTop) must clear 40dp cutout ($cutoutPx)",
                titleTop >= cutoutPx,
            )
            val list = composeRule.onNode(inColumns and hasScrollToIndexAction())
            list.performScrollToNode(hasText("Position"))
            list.performTouchInput { swipeUp() }
            val posBounds = composeRule.onNodeWithText("Position").fetchSemanticsNode().boundsInRoot
            val posBottom = posBounds.bottom
            val windowHeight = window.decorView.height.toFloat()
            assertTrue(
                "Last column bottom ($posBottom) must clear 48dp nav bar (limit ${windowHeight - navPx})",
                posBottom <= windowHeight - navPx,
            )
        } finally {
            fragment.dismissNow()
        }
    }

    private val inColumns = hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Columns"))

    private fun openColumns() {
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Columns").performClick()
        waitForText("Shown")
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }
}
