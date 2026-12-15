// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.scheduler.CardAnswer.Rating
import app.cash.turbine.test
import com.ichi2.anki.Flag
import com.ichi2.anki.MetaDB
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.utils.ext.cardStateCustomizer
import com.ichi2.anki.preferences.reviewer.ViewerAction
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.anki.utils.ext.flag
import com.ichi2.themes.Themes
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class ReviewerViewModelTest : RobolectricTest() {
    private val viewModelStore = ViewModelStore()

    override fun getCollectionStorageMode() = CollectionStorageMode.IN_MEMORY_WITH_MEDIA

    @Before
    fun disableAutoplay() {
        // stored in collection; no need for a reset
        updateDeckConfig(col.decks.selected()) { autoplay = false }
    }

    @After
    fun clearViewModels() {
        viewModelStore.clear()
    }

    @Test
    fun `HTML answer marks nosuggest fields and requests a Done key`() =
        runTest {
            val field = htmlAnswerField("nosuggest:type")

            assertEquals("true", field.attr("data-ankidroid-nosuggest"))
            assertEquals("done", field.attr("enterkeyhint"))
        }

    @Test
    fun `ordinary HTML answers keep their keyboard defaults`() =
        runTest {
            val field = htmlAnswerField("type")

            assertFalse(field.hasAttr("data-ankidroid-nosuggest"))
            assertFalse(field.hasAttr("enterkeyhint"))
        }

    private suspend fun TestScope.htmlAnswerField(filter: String): Element {
        targetContext.sharedPrefs().edit { putBoolean("useInputTag", true) }
        val card = addBasicWithTypingNote("front", "back").firstCard()
        val noteType = card.noteType(col)
        noteType.templates[0].qfmt = "{{Front}}{{$filter:Back}}"
        col.notetypes.save(noteType)
        val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer", it) }
        lateinit var html: String
        viewModel.eval
            .filter { it.startsWith("_showQuestion(") }
            .test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                // The first argument is a JSON string containing the question HTML.
                html = assertIs<String>(JSONTokener(awaitItem().removePrefix("_showQuestion(")).nextValue())
                cancelAndIgnoreRemainingEvents()
            }
        return assertNotNull(Jsoup.parseBodyFragment(html).selectFirst("input#typeans"))
    }

    @Test
    fun `the study bar names the Deck of the Card as a path`() =
        runTest {
            val did = addDeck("中文::HSK 4", setAsSelected = true)
            val card = addBasicNote().firstCard()
            col.setDeck(listOf(card.id), did)

            val studyBar = startStudying().studyBarFlow.value

            assertEquals(listOf("中文", "HSK 4"), studyBar.deckPath)
        }

    @Test
    fun `the study bar shows the remaining counts and the time-remaining estimate`() =
        runTest {
            repeat(6) { addBasicNote("front $it") }

            val studyBar = startStudying().studyBarFlow.value

            assertEquals(6, studyBar.counts?.newCount)
            // With no review history the estimate assumes 20 seconds a rep: 6 new cards are 2 minutes
            assertEquals(2, studyBar.minutesLeft)
        }

    @Test
    fun `the study bar hides what is left when the collection hides the remaining count`() =
        runTest {
            addBasicNote()
            CollectionPreferences.setShowRemainingDueCounts(false)

            val studyBar = startStudying().studyBarFlow.value

            assertNull(studyBar.counts)
            assertNull(studyBar.minutesLeft)
            assertNull(studyBar.progress)
        }

    @Test
    fun `the progress line fills as Cards leave the session`() =
        runTest {
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()
            assertEquals(0f, viewModel.studyBarFlow.value.progress)

            viewModel.onShowAnswer()
            advanceUntilIdle()
            viewModel.answerCard(Rating.EASY)
            advanceUntilIdle()

            assertEquals(0.5f, viewModel.studyBarFlow.value.progress)
        }

    @Test
    fun `the progress line is what was studied of everything in the session, and an undo takes it back`() =
        runTest {
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()

            viewModel.onShowAnswer()
            advanceUntilIdle()
            viewModel.answerCard(Rating.AGAIN)
            advanceUntilIdle()
            // one Card studied, and both are still to come
            assertEquals(1f / 3, viewModel.studyBarFlow.value.progress)

            viewModel.executeAction(ViewerAction.UNDO)
            advanceUntilIdle()
            assertEquals(0f, viewModel.studyBarFlow.value.progress)
        }

    @Test
    fun `a Rating shows the Undo chip with its button's interval, and tapping the chip undoes it`() =
        runTest {
            val card = addBasicNote().firstCard()
            val viewModel = startStudying()
            viewModel.onShowAnswer()
            advanceUntilIdle()

            viewModel.answerCard(Rating.GOOD)
            runCurrent()

            val chip = assertIs<StudyBarNotice.Rated>(viewModel.studyBarNotices.current.value)
            assertEquals(Rating.GOOD, chip.rating)

            // a new Card's Good is its second learning step: 10 minutes, in the Engine's words
            // (which isolate the number for right-to-left text)
            fun String.withoutIsolates() = filterNot { it == '\u2068' || it == '\u2069' }
            assertEquals("<10m", chip.interval.withoutIsolates())
            assertEquals("10 minutes", chip.spokenInterval.withoutIsolates())
            assertEquals(1, col.getCard(card.id).reps)

            viewModel.onUndoChipClicked()
            runCurrent()

            assertEquals(0, col.getCard(card.id).reps)
            assertIs<StudyBarNotice.Message>(viewModel.studyBarNotices.current.value, "the undo is confirmed in the slot")
        }

    @Test
    fun `with answer feedback off a Rating shows no Undo chip`() =
        runTest {
            editPreferences { putBoolean(targetContext.getString(R.string.show_answer_feedback_key), false) }
            val card = addBasicNote().firstCard()
            val viewModel = startStudying()
            viewModel.onShowAnswer()
            advanceUntilIdle()

            viewModel.answerCard(Rating.GOOD)
            runCurrent()

            assertNull(viewModel.studyBarNotices.current.value)
            viewModel.onUndoChipClicked()
            runCurrent()
            assertEquals(1, col.getCard(card.id).reps, "with no chip there is nothing to undo from it")
        }

    @Test
    fun `Card Templates can style for the Dark theme with ankidroid_dark_mode`() =
        runTest {
            addBasicNote()
            Themes.currentTheme = NightTheme.DARK
            try {
                assertContains(questionBodyClasses(), "ankidroid_dark_mode")
                Themes.currentTheme = NightTheme.BLACK
                assertFalse("ankidroid_dark_mode" in questionBodyClasses())
            } finally {
                Themes.currentTheme = DayTheme.LIGHT
            }
        }

    @Test
    fun `short Cards are centred vertically when the setting is on`() =
        runTest {
            addBasicNote()
            assertFalse("vertically_centered" in questionBodyClasses())

            targetContext.sharedPrefs().edit { putBoolean("centerVertically", true) }

            assertContains(questionBodyClasses(), "vertically_centered")
        }

    @Test
    fun `the whiteboard and the voice recorder are remembered for each Deck`() =
        runTest {
            MetaDB.resetDB(targetContext)
            val kanji = addDeck("Kanji")
            val english = addDeck("English")
            listOf(kanji, english).forEach { did ->
                val card = addBasicNote("front $did").firstCard()
                col.setDeck(listOf(card.id), did)
            }

            col.decks.select(kanji)
            startStudying().apply {
                assertFalse(whiteboardEnabledFlow.value)
                executeAction(ViewerAction.TOGGLE_WHITEBOARD)
                executeAction(ViewerAction.RECORD_VOICE)
                advanceUntilIdle()
            }

            assertTrue(startStudying().whiteboardEnabledFlow.value, "the whiteboard stays on for Kanji")
            assertTrue(startStudying().voiceRecorderEnabledFlow.value, "the recorder stays on for Kanji")

            col.decks.select(english)
            assertFalse(startStudying().whiteboardEnabledFlow.value, "English has no whiteboard")
            assertFalse(startStudying().voiceRecorderEnabledFlow.value, "English has no recorder")
        }

    @Test
    fun `a Deck with no whiteboard or recorder of its own follows the earlier setting for every Deck`() =
        runTest {
            MetaDB.resetDB(targetContext)
            addBasicNote()
            StudyScreenRepository().apply {
                isWhiteboardEnabled = true
                isRecordVoiceEnabled = true
            }

            startStudying().apply {
                assertTrue(whiteboardEnabledFlow.value)
                assertTrue(voiceRecorderEnabledFlow.value)
            }
        }

    /** The classes the study screen gives the Card's `<body>` when it shows the question */
    private suspend fun TestScope.questionBodyClasses(): List<String> {
        val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer${viewModelStore.keys().size}", it) }
        lateinit var classes: String
        viewModel.eval
            .filter { it.startsWith("_showQuestion(") }
            .test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                classes = awaitItem().substringAfterLast(", '").substringBefore("');")
                cancelAndIgnoreRemainingEvents()
            }
        return classes.split(" ")
    }

    private fun TestScope.startStudying(): ReviewerViewModel {
        val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer${viewModelStore.keys().size}", it) }
        viewModel.onPageFinished(false)
        advanceUntilIdle()
        viewModel.onStateMutationCallback()
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `answering waits for the custom scheduler of the first card`() =
        runTest {
            val card = addBasicNote().firstCard()
            col.config.cardStateCustomizer = "await new Promise(resolve => setTimeout(resolve, 5000));"
            val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer", it) }

            viewModel.onShowAnswer()
            viewModel.answerCard(Rating.GOOD)
            viewModel.onPageFinished(false)
            advanceUntilIdle()
            assertFalse(viewModel.showingAnswer.value)
            assertEquals(0, col.getCard(card.id).reps)

            viewModel.onStateMutationCallback()
            advanceUntilIdle()
            assertEquals(1, col.getCard(card.id).reps)
        }

    @Test
    fun `restored answer can be graded after process death`() =
        runTest {
            val card = addBasicNote().firstCard()
            val savedStateHandle = SavedStateHandle(mapOf("showingAnswer" to true))
            val viewModel = ReviewerViewModel(savedStateHandle).also { viewModelStore.put("reviewer", it) }

            viewModel.onPageFinished(true)
            advanceUntilIdle()
            assertTrue(viewModel.showingAnswer.value)

            viewModel.answerCard(Rating.GOOD)
            advanceUntilIdle()
            assertEquals(1, col.getCard(card.id).reps)
        }

    @Test
    fun `restored answer waits for the custom scheduler after process death`() =
        runTest {
            val card = addBasicNote().firstCard()
            col.config.cardStateCustomizer = "await new Promise(resolve => setTimeout(resolve, 5000));"
            val savedStateHandle = SavedStateHandle(mapOf("showingAnswer" to true))
            val viewModel = ReviewerViewModel(savedStateHandle).also { viewModelStore.put("reviewer", it) }

            viewModel.statesMutationEvalFlow.test {
                viewModel.onPageFinished(true)
                advanceUntilIdle()
                assertTrue(viewModel.showingAnswer.value)
                assertTrue(awaitItem().contains(col.config.cardStateCustomizer))

                viewModel.answerCard(Rating.GOOD)
                advanceUntilIdle()
                assertEquals(0, col.getCard(card.id).reps)
                cancelAndIgnoreRemainingEvents()

                viewModel.onStateMutationCallback()
                advanceUntilIdle()
                assertEquals(1, col.getCard(card.id).reps)
            }
        }

    @Test
    fun `restoring answer with retained view model does not rerun custom scheduler`() =
        runTest {
            val card = addBasicNote().firstCard()
            col.config.cardStateCustomizer = "await new Promise(resolve => setTimeout(resolve, 5000));"
            val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer", it) }

            viewModel.statesMutationEvalFlow.test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                awaitItem()
                viewModel.onStateMutationCallback()
                viewModel.onShowAnswer()
                advanceUntilIdle()
                assertTrue(viewModel.showingAnswer.value)

                viewModel.onPageFinished(true)
                advanceUntilIdle()
                expectNoEvents()
                assertTrue(viewModel.showingAnswer.value)
                cancelAndIgnoreRemainingEvents()

                viewModel.answerCard(Rating.GOOD)
                advanceUntilIdle()
                assertEquals(1, col.getCard(card.id).reps)
            }
        }

    @Test
    fun `undo right after switching to a Deck does not undo the Deck switch or end the session`() =
        runTest {
            val done = addDeck("Done")
            val next = addDeck("Next")
            val card = addBasicNote("front").firstCard()
            col.setDeck(listOf(card.id), next)
            col.decks.select(done)
            // Selecting the next Deck (as Continue or Study All does) pushes "Select Deck" onto the undo stack.
            col.decks.select(next)

            val viewModel = startStudying()
            assertNull(viewModel.undoLabelFlow.value, "Deck selection must not be offered as Undo")

            viewModel.executeAction(ViewerAction.UNDO)
            advanceUntilIdle()
            assertEquals(next, col.decks.selected(), "Undo must not switch back to the finished Deck")
            assertNull(viewModel.finishResultFlow.value, "session must stay open")

            // After answering a Card, Undo reverts the Rating and then stops at the Deck switch.
            viewModel.onShowAnswer()
            advanceUntilIdle()
            viewModel.answerCard(Rating.AGAIN)
            advanceUntilIdle()
            assertNotNull(viewModel.undoLabelFlow.value)

            viewModel.executeAction(ViewerAction.UNDO)
            advanceUntilIdle()
            assertEquals(0, col.getCard(card.id).reps)
            assertEquals(next, col.decks.selected())
            assertNull(viewModel.undoLabelFlow.value, "Undo must stop before the Deck selection")

            viewModel.executeAction(ViewerAction.UNDO)
            advanceUntilIdle()
            assertEquals(next, col.decks.selected())
            assertNull(viewModel.finishResultFlow.value)
        }

    @Test
    fun `flagging a Card after rating drops the Undo chip and prevents undoing the flag`() =
        runTest {
            val first = addBasicNote("first").firstCard()
            val second = addBasicNote("second").firstCard()
            val viewModel = startStudying()
            viewModel.onShowAnswer()
            advanceUntilIdle()

            viewModel.answerCard(Rating.EASY)
            runCurrent()
            assertIs<StudyBarNotice.Rated>(viewModel.studyBarNotices.current.value)

            // Another undoable action starts while the Undo chip is showing.
            viewModel.executeAction(ViewerAction.FLAG_RED)
            runCurrent()
            assertNull(viewModel.studyBarNotices.current.value, "Undo chip must drop once another undoable action runs")

            // Tapping the chip cannot undo the flag either.
            viewModel.onUndoChipClicked()
            advanceUntilIdle()
            assertEquals(Flag.RED, col.getCard(second.id).flag, "the flag must not be undone by the Rating's chip")
            assertEquals(1, col.getCard(first.id).reps)
        }
}
