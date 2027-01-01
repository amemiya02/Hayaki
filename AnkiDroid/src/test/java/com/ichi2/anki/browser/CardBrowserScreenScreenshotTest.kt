// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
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
import com.ichi2.anki.CardBrowser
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
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.waitForSearchResults
import com.ichi2.testutils.ext.reopenWithLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment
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
            composeRule
                .onNodeWithContentDescription(
                    browser.getString(androidx.appcompat.R.string.abc_action_bar_up_description),
                ).performClick()
        }

        val sort = browser.getString(R.string.browse_sort)
        composeRule.onNode(SemanticsMatcher("sorts") { it.config.getOrNull(SemanticsActions.OnClick)?.label == sort }).performClick()
        val firstOption =
            browser.viewModel
                .sortableColumns(browser.viewModel.cardsOrNotes)
                .first()
                .second
        waitForText(firstOption)
        composeRule.onNodeWithText(firstOption).assertIsDisplayed()
        captureScreen("sort")
    }

    @Test
    fun `Browse opens on Cards and says why a search has none`() {
        runBlocking { col.reopenWithLanguage(language.option) }
        val noteType = col.notetypes.current().name
        val studied = "日本語::JLPT N3::1-高频-常用词汇与例句"
        listOf("猶予 · Grace period" to "Postponement", "把握 · Grasp" to "Understanding").forEach { (front, back) ->
            addNoteUsingNoteTypeName(noteType, front, back).moveToDeck(studied)
        }
        addNoteUsingNoteTypeName(noteType, "alleviate", "To make less severe").moveToDeck("English · CET-6")
        addDeck("English · CET-6::Listening")
        setWidth()
        val browser = getBrowserWithNotes(noteCount = 0)

        fun show(
            deck: String,
            capture: String,
        ) {
            browser.viewModel.setSelectedDeck(SelectableDeck.Deck(checkNotNull(col.decks.idForName(deck)), deck))
            settle(browser)
            captureScreen(capture)
        }
        settle(browser)
        captureScreen("first_open")
        show(studied, "deck")
        show("English · CET-6::Listening", "empty_deck")
        browser.cardBrowserFragment.searchViewModel.submitBrowserSearch("\"deck:English · CET-6::Listening\" is:new severe")
        settle(browser)
        captureScreen("no_match")
    }

    @Test
    fun `an empty collection has no Cards yet`() {
        runBlocking { col.reopenWithLanguage(language.option) }
        setWidth()
        settle(getBrowserWithNotes(noteCount = 0))
        captureScreen("empty_collection")
    }

    @Test
    fun `tablet Browse shows the edit pane with Save`() {
        setTabletQualifiers()
        runBlocking { col.reopenWithLanguage(language.option) }
        val noteType = col.notetypes.current().name
        addNoteUsingNoteTypeName(noteType, "桜 · Cherry blossom", "Spring")
        addNoteUsingNoteTypeName(noteType, "熟悉 · Familiar", "Know well")
        val browser = getBrowserWithNotes(noteCount = 0)
        settle(browser)
        waitForText("桜 · Cherry blossom")
        val save = browser.getString(CommonString.save)
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodes(hasText(save) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(browser.getString(CommonString.cardeditor_title_edit_card)).assertIsDisplayed()
        captureScreen("tablet_edit_pane_loaded")
    }

    @Test
    fun `tablet Browse shows the empty pane prompt when no Note is open`() {
        setTabletQualifiers()
        runBlocking { col.reopenWithLanguage(language.option) }
        val browser = getBrowserWithNotes(noteCount = 0)
        settle(browser)
        waitForText(browser.getString(R.string.browse_pane_empty_title))
        captureScreen("tablet_edit_pane_empty")
    }

    /**
     * The narrow phone leaves the Deck chip the least room. On the tablet the last chip must not be cut
     * down to a strip of two pixels, whose contrast cannot be measured.
     */
    private fun setWidth() = RuntimeEnvironment.setQualifiers(if (device == DeviceConfig.PHONE) "+w360dp-h800dp" else "+w1270dp")

    /** The chips and the empty state read the collection once more after the results are there */
    private fun settle(browser: CardBrowser) {
        repeat(3) {
            advanceRobolectricLooper()
            browser.waitForSearchResults()
            composeRule.waitForIdle()
        }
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
