// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.ichi2.anki.CheckAccessibility
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.Flag
import com.ichi2.anki.FontSizeConfig.PERCENT_200
import com.ichi2.anki.IncludeFontSizes
import com.ichi2.anki.IncludeLanguages
import com.ichi2.anki.LanguageConfig.ARABIC
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.anki.R
import com.ichi2.anki.ScreenshotTest
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.getBrowserWithNotes
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.testutils.ext.reopenWithLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.robolectric.shadows.ShadowLooper
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@CheckAccessibility
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
@IncludeFontSizes(PERCENT_200)
class CardBrowserScreenScreenshotTest : ScreenshotTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `the browser displays results from the collection`() {
        runBlocking { col.reopenWithLanguage(language.option) }
        val noteType = col.notetypes.current().name
        val cherry = addNoteUsingNoteTypeName(noteType, "桜 · Cherry blossom", "Spring").firstCard()
        assertEquals(1, col.setUserFlagForCards(listOf(cherry.id), Flag.RED.code).count)
        val familiarity = addNoteUsingNoteTypeName(noteType, "熟悉 · Familiar", "Know well")
        familiarity.addTag("marked")
        assertTrue(col.updateNote(familiarity).note)
        col.sched.suspendCards(listOf(familiarity.firstCard().id))
        addNoteUsingNoteTypeName(noteType, "諦める · Give up", "Recognition")
        scheduledNote(noteType, "把握 · Grasp", "Understanding") { today, _ ->
            type = CardType.Rev
            queue = QueueType.Rev
            due = today
        }
        scheduledNote(noteType, "Femur", "The longest bone in the body") { today, _ ->
            type = CardType.Rev
            queue = QueueType.Rev
            due = today + 12
        }
        scheduledNote(noteType, "猶予 · Grace period", "Postponement") { _, now ->
            type = CardType.Lrn
            queue = QueueType.Lrn
            due = (now + 360).toInt()
        }
        val browser = getBrowserWithNotes(noteCount = 0)
        waitForText("桜 · Cherry blossom")
        captureScreen("results")
        composeRule.onNode(hasText(TR.browsingSuspended()) and isSelectable()).performScrollTo().performClick()
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithText("Femur").fetchSemanticsNodes().isEmpty()
        }
        captureScreen("filtered")
        composeRule.onNode(hasText(TR.browsingSuspended()) and isSelectable()).performScrollTo().performClick()
        waitForText("Femur")

        // Robolectric stalls in the IME transition while the tablet editor pane is present.
        // Exercise that keyboard transition on Android, with the rest of the tablet window scanned here.
        if (device != DeviceConfig.TABLET) {
            composeRule.onNodeWithContentDescription(browser.getString(R.string.browse_search_cards)).performClick()
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            composeRule.onNode(hasSetTextAction()).performTextReplacement("(flag:1 OR flag:4)")
            waitForText("${TR.actionsFlagRed()} +1")
            captureScreen("search")
            composeRule.onNodeWithContentDescription(browser.getString(CommonString.dialog_cancel)).performClick()
        }

        composeRule.onNodeWithContentDescription(browser.getString(R.string.browse_sort)).performScrollTo().performClick()
        val noSorting = browser.getString(CommonString.card_browser_order_no_sorting_title)
        waitForText(noSorting)
        composeRule.onNodeWithText(noSorting).assertIsDisplayed()
        captureScreen("sort")
    }

    private fun scheduledNote(
        noteType: String,
        front: String,
        back: String,
        schedule: Card.(today: Int, now: Long) -> Unit,
    ) {
        val card = addNoteUsingNoteTypeName(noteType, front, back).firstCard()
        card.schedule(col.sched.today, TimeManager.time.intTime())
        col.updateCard(card, skipUndoEntry = true)
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
