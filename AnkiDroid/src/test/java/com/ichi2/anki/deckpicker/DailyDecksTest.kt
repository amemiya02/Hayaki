// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.decks.SetDeckCollapsedRequest
import com.ichi2.anki.CommonString
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.time.MockTime
import com.ichi2.anki.common.time.SECONDS_PER_DAY
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.setIntroductionSlidesShown
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.anki.withDeckPicker
import com.ichi2.testutils.BackupManagerTestUtilities
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContains
import kotlin.test.assertFalse

@RunWith(AndroidJUnit4::class)
class DailyDecksTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    override fun getCollectionStorageMode() = CollectionStorageMode.IN_MEMORY_WITH_MEDIA

    @After
    override fun tearDown() {
        super.tearDown()
        BackupManagerTestUtilities.reset()
    }

    @Test
    fun `today's summary counts a subdeck once and shows empty queues`() {
        setTimeToStartOfStudyDay()
        val nested = addDeck("Japanese::N3")
        col.setDeck(listOf(addBasicNote("Vocabulary").firstCard().id), nested)
        addBasicNote("Anatomy")
        addRevBasicNoteDueToday("Geography", "Answer")

        withDeckPicker(deckCount = 0) {
            awaitText("Study 3")
            assertToday("3 cards left", "2 new, 0 learning, 1 due.")
        }
    }

    @Test
    fun `with nothing due and nothing studied the list starts at the top`() {
        val card = addBasicNote().firstCard()
        col.sched.suspendCards(listOf(card.id))

        withDeckPicker(deckCount = 0) {
            awaitText("Default")
            composeRule.onNodeWithTag(TODAY_STRIP_TAG).assertDoesNotExist()
            composeRule.onNodeWithTag(STUDY_ACTION_TAG).assertDoesNotExist()
            composeRule.onNodeWithText("Welcome to Hayaki").assertDoesNotExist()
        }
    }

    @Test
    fun `studying the current Deck under a collapsed parent finishes there and refreshes Decks`() {
        // Keep review timestamps on the Engine's current study day.
        setTimeToStartOfStudyDay()
        val nested = addDeck("Japanese::N3")
        col.setDeck(listOf(addBasicNote("Vocabulary").firstCard().id), nested)
        addBasicNote("Anatomy")
        col.decks.select(nested)
        col.decks.setCollapsed(col.decks.id("Japanese"), collapsed = true, SetDeckCollapsedRequest.Scope.REVIEWER)

        withDeckPicker(deckCount = 0) { deckPicker ->
            composeRule.onNodeWithText("N3").assertDoesNotExist()
            awaitText("Study 2")
            studyFromScreenReader("Study N3")
            reviewerPageLoaded(deckPicker)
            tap(deckPicker.getString(CommonString.show_answer))
            tapEasy(deckPicker)
            awaitText("Easy 1")
            composeRule.onNodeWithText("Cards studied").assertIsDisplayed()
            composeRule.onNodeWithText("Continue · 1 card", useUnmergedTree = true).assertExists()
            composeRule.onNodeWithText("Default", useUnmergedTree = true).assertExists()
            deckPicker.onBackPressedDispatcher.onBackPressed()

            awaitText("Study 1")
            assertToday("1 card left", "1 new, 0 learning, 0 due.", "1 studied.")
            assertFalse("Study N3" in studyActionLabels(), "N3 has no Cards left")
        }
    }

    @Test
    fun `Study reviews each top-level Deck including its children and Finished goes on to the next`() {
        setTimeToStartOfStudyDay()
        val geography = addDeck("Geography")
        val japanese = addDeck("Languages::Japanese")
        col.setDeck(listOf(addBasicNote("Capitals").firstCard().id), geography)
        col.setDeck(listOf(addBasicNote("Vocabulary").firstCard().id), japanese)

        withDeckPicker(deckCount = 0) { deckPicker ->
            val showAnswer = deckPicker.getString(CommonString.show_answer)
            tap("Study 2")
            reviewerPageLoaded(deckPicker)
            awaitDeck("Geography")
            awaitText(showAnswer)
            tap(showAnswer)
            tapEasy(deckPicker)
            awaitDeck("Geography is done for today")
            awaitText("Done for today")
            composeRule.onNodeWithText(showAnswer).assertDoesNotExist()
            awaitText("Continue · 1 card")
            tap("Languages")

            reviewerPageLoaded(deckPicker)
            awaitDeck("Languages › Japanese")
            tap(showAnswer)
            tapEasy(deckPicker)
            awaitDeck("Languages is done for today")
            awaitText("Done for today")
            tap("Back to Decks")

            advanceRobolectricLooperUntil(lazyMessage = { "the Today strip should show" }) {
                composeRule.onAllNodes(hasTestTag(TODAY_STRIP_TAG)).fetchSemanticsNodes().isNotEmpty()
            }
            assertToday("All caught up.", "2 studied.")
            composeRule.onNodeWithTag(STUDY_ACTION_TAG).assertDoesNotExist()
        }
    }

    @Test
    fun `Study stops if the learner backs out of a running review`() {
        addBasicNote("Geography")
        val languages = addDeck("Languages")
        col.setDeck(listOf(addBasicNote("Vocabulary").firstCard().id), languages)

        withDeckPicker(deckCount = 0) { deckPicker ->
            tap("Study 2")
            awaitText(deckPicker.getString(CommonString.show_answer))
            composeRule
                .onNodeWithContentDescription(deckPicker.getString(androidx.appcompat.R.string.abc_action_bar_up_description))
                .performClick()

            awaitText("Study 2")
            assertToday("2 cards left")
        }
    }

    @Test
    fun `Study restores review and completion and skips a Deck that became ineligible`() {
        setTimeToStartOfStudyDay()
        val geography = addDeck("Geography")
        val history = addDeck("History")
        val languages = addDeck("Languages")
        col.setDeck(listOf(addBasicNote("Capitals").firstCard().id), geography)
        val historyCard = addBasicNote("Timeline").firstCard()
        col.setDeck(listOf(historyCard.id), history)
        col.setDeck(listOf(addBasicNote("Vocabulary").firstCard().id), languages)

        ensureCollectionLoadIsSynchronous()
        setIntroductionSlidesShown(true)
        BackupManagerTestUtilities.setupSpaceForBackup(targetContext)
        editPreferences { putBoolean("backupPromptDisabled", true) }
        val activity = startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val showAnswer = activity.get().getString(CommonString.show_answer)
        tap("Study 3")
        awaitText(showAnswer)
        activity.recreate()
        advanceRobolectricLooper()
        reviewerPageLoaded(activity.get(), recreated = true)
        awaitDeck("Geography")
        tap(showAnswer)
        tapEasy(activity.get())
        awaitText("Continue · 1 card")
        awaitText("History")
        col.sched.suspendCards(listOf(historyCard.id))
        activity.recreate()
        advanceRobolectricLooper()
        awaitText("Continue · 1 card")
        tap("Languages")

        reviewerPageLoaded(activity.get())
        awaitDeck("Languages")
        awaitText(showAnswer)
    }

    // Robolectric does not run WebView JavaScript or dispatch its page-loaded callback.
    private fun reviewerPageLoaded(
        activity: DeckPicker,
        recreated: Boolean = false,
    ) {
        composeRule.waitUntil(10_000) {
            advanceRobolectricLooper()
            activity.currentScreenFragment is ReviewerFragment
        }
        (activity.currentScreenFragment as ReviewerFragment).viewModel.onPageFinished(recreated)
        advanceRobolectricLooper()
    }

    private fun setTimeToStartOfStudyDay() {
        TimeManager.resetWith(MockTime((col.sched.dayCutoff - SECONDS_PER_DAY + 60) * 1000, step = 10))
    }

    /** What the Today strip says to a screen reader holds each of [facts] */
    private fun assertToday(vararg facts: String) {
        val strip = composeRule.onNodeWithTag(TODAY_STRIP_TAG).assertIsDisplayed()
        val said = strip.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        for (fact in facts) assertContains(said, fact)
    }

    private fun studyActions() =
        composeRule
            .onNodeWithTag(STUDY_ACTION_TAG)
            .fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]

    private fun studyActionLabels() = studyActions().map { it.label }

    private fun studyFromScreenReader(label: String) {
        composeRule.runOnUiThread { studyActions().single { it.label == label }.action() }
        composeRule.waitForIdle()
    }

    /** The study bar names the Deck, with its parents for a screen reader */
    private fun awaitDeck(path: String) =
        advanceRobolectricLooperUntil(lazyMessage = { "Expected the study bar to name '$path'" }) {
            composeRule.onAllNodesWithContentDescription(path).fetchSemanticsNodes().isNotEmpty()
        }

    private fun awaitText(text: String) =
        advanceRobolectricLooperUntil(lazyMessage = {
            val visible =
                composeRule
                    .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                    .joinToString()
            "Expected '$text' in: $visible"
        }) {
            composeRule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }

    private fun tapEasy(activity: DeckPicker) {
        // The installed button combines the next interval and the rating into a single label.
        val label = "\n" + activity.getString(CommonString.ease_button_easy)
        composeRule.mainClock.advanceTimeBy(Prefs.doubleTapInterval.toLong())
        val button = composeRule.onNodeWithText(label, substring = true)
        composeRule.waitUntil(10_000) {
            advanceRobolectricLooper()
            button.isDisplayed()
        }
        button.performClick()
    }

    private fun tap(text: String) {
        awaitText(text)
        // the Study button speaks for its label, so the label is found only in the unmerged tree
        composeRule.onNodeWithText(text, useUnmergedTree = true).performClick()
    }
}
