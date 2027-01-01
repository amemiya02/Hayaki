// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.collection.opChanges
import anki.frontend.SchedulingStatesWithContext
import anki.frontend.SetSchedulingStatesRequest
import anki.scheduler.CardAnswer.Rating
import anki.scheduler.SchedulingStates
import app.cash.turbine.Event
import app.cash.turbine.test
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.Flag
import com.ichi2.anki.MetaDB
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.cardviewer.Gesture
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.utils.ext.cardStateCustomizer
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.observability.undoableOp
import com.ichi2.anki.pages.PostRequestUri
import com.ichi2.anki.preferences.reviewer.ViewerAction
import com.ichi2.anki.reviewer.Binding
import com.ichi2.anki.reviewer.CardSide
import com.ichi2.anki.reviewer.ReviewerBinding
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.ui.windows.reviewer.autoadvance.AnswerAction
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.anki.utils.ext.flag
import com.ichi2.testutils.withCollectionAccessOn
import com.ichi2.themes.Themes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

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
        viewModel.onStateMutationCallback(viewModel.stateMutationKey)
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

            viewModel.onStateMutationCallback(viewModel.stateMutationKey)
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
                assertTrue(awaitItem().js.contains(col.config.cardStateCustomizer))

                viewModel.answerCard(Rating.GOOD)
                advanceUntilIdle()
                assertEquals(0, col.getCard(card.id).reps)
                cancelAndIgnoreRemainingEvents()

                viewModel.onStateMutationCallback(viewModel.stateMutationKey)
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
                viewModel.onStateMutationCallback(viewModel.stateMutationKey)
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

    @Test
    fun `a second quick Rating does not answer the next Card before it is seen`() =
        runTest {
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()
            viewModel.onShowAnswer()
            advanceUntilIdle()

            twiceAtOnce { viewModel.executeAction(ViewerAction.ANSWER_GOOD) }

            assertEquals(1, revlogCount(), "review log entries")
            assertFalse(viewModel.showingAnswer.value)

            viewModel.onShowAnswer()
            advanceUntilIdle()
            viewModel.executeAction(ViewerAction.ANSWER_GOOD)
            advanceUntilIdle()
            assertEquals(2, revlogCount(), "the next Card can be rated once its answer is shown")
        }

    @Test
    fun `a second quick Rating does not answer the same Card again when it comes straight back`() =
        runTest {
            addBasicNote("only one")
            val viewModel = startStudying()
            viewModel.onShowAnswer()
            advanceUntilIdle()

            twiceAtOnce { viewModel.executeAction(ViewerAction.ANSWER_AGAIN) }

            assertEquals(1, revlogCount())
        }

    @Test
    fun `a Rating bound to the question side answers without showing the answer, once per press`() =
        runTest {
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()
            val binding = ReviewerBinding(Binding.GestureInput(Gesture.SWIPE_LEFT), CardSide.BOTH)

            twiceAtOnce { assertTrue(viewModel.processAction(ViewerAction.ANSWER_GOOD, binding)) }
            assertEquals(1, revlogCount())

            assertTrue(viewModel.processAction(ViewerAction.ANSWER_GOOD, binding))
            advanceUntilIdle()
            assertEquals(2, revlogCount())
        }

    @Test
    fun `a double tap on Bury, Suspend or Delete leaves the next Card alone`() =
        runTest {
            val actions =
                listOf(
                    ViewerAction.BURY_CARD,
                    ViewerAction.BURY_NOTE,
                    ViewerAction.BURY_MENU,
                    ViewerAction.SUSPEND_CARD,
                    ViewerAction.SUSPEND_NOTE,
                    ViewerAction.SUSPEND_MENU,
                    ViewerAction.DELETE,
                )
            repeat(actions.size + 1) { addBasicNote("front $it") }
            val viewModel = startStudying()

            val cardsLeft =
                actions.associateWith { action ->
                    twiceAtOnce { viewModel.executeAction(action) }
                    col.db.queryScalar("select count() from cards where queue >= 0")
                }

            assertEquals(actions.withIndex().associate { (index, action) -> action to actions.size - index }, cardsLeft)
        }

    @Test
    fun `a Rating is ignored while the message that the timebox is over waits`() =
        runTest {
            col.config.set("timeLim", 60)
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()
            val errors = mutableListOf<String>()
            backgroundScope.launch { viewModel.onError.toList(errors) }
            viewModel.onShowAnswer()
            advanceUntilIdle()

            collectionTime.addM(2)
            repeat(2) {
                viewModel.answerCard(Rating.GOOD)
                advanceUntilIdle()
            }

            assertEquals(emptyList(), errors)
            assertEquals(1, revlogCount())
        }

    @Test
    fun `Reset progress says which Card it is for`() =
        runTest {
            addBasicNote()
            val viewModel = startStudying()

            viewModel.resetProgressFlow.test {
                viewModel.executeAction(ViewerAction.RESET_PROGRESS)
                assertEquals<Any>(viewModel.getCardId(), awaitItem())
            }
        }

    @Test
    fun `an answer restored after process death can be rated when a timebox is set`() =
        runTest {
            col.config.set("timeLim", 60)
            val card = addBasicNote().firstCard()
            val savedState = SavedStateHandle(mapOf("showingAnswer" to true, "hasShownCard" to true))
            val viewModel = ReviewerViewModel(savedState).also { viewModelStore.put("reviewer", it) }
            viewModel.onPageFinished(isAfterRecreation = true)
            advanceUntilIdle()

            viewModel.answerCard(Rating.GOOD)
            advanceUntilIdle()

            assertEquals(1, col.getCard(card.id).reps)
        }

    @Test
    fun `Auto Advance goes on with an answer which another screen covered`() =
        runTest {
            val (viewModel) = startAutoAdvancing(waitForAudio = false)
            viewModel.onShowAnswer()
            runCurrent()

            viewModel.stopAutoAdvance()
            viewModel.onPageFinished(isAfterRecreation = true)
            runCurrent()
            assertEquals(0, revlogCount())
            advanceTimeBy(6.seconds)

            assertEquals(1, revlogCount())
        }

    @Test
    fun `Auto Advance goes on with a question which another screen covered after its audio`() =
        runTest {
            val (viewModel) = startAutoAdvancing(waitForAudio = true)

            viewModel.stopAutoAdvance()
            viewModel.onPageFinished(isAfterRecreation = true)
            runCurrent()
            assertFalse(viewModel.showingAnswer.value)
            advanceTimeBy(6.seconds)

            assertTrue(viewModel.showingAnswer.value)
        }

    @Test
    fun `Auto Advance leaves a Card alone which came up under another screen`() =
        runTest {
            val (viewModel, page) = startAutoAdvancing(waitForAudio = false)
            val firstCard = viewModel.getCardId()

            viewModel.stopAutoAdvance()
            page.cancel()
            undoableOp { sched.suspendCards(listOf(firstCard)) }
            runCurrent()
            assertNotEquals(firstCard, viewModel.getCardId())
            advanceTimeBy(60.seconds)

            assertFalse(viewModel.showingAnswer.value)
            assertEquals(0, revlogCount())
        }

    @Test
    fun `a Rating is ignored if its Card is loading again, with states its Deck's script has not seen`() =
        runTest {
            col.config.cardStateCustomizer = "states.good.normal.learning.scheduledSecs = 1;"
            addBasicNote()
            val (viewModel, scripts) = startStudyingWithScript()
            viewModel.onStateMutationCallback(scripts.single().key)
            viewModel.onShowAnswer()
            advanceUntilIdle()
            assertTrue(viewModel.showingAnswer.value)

            withHeldCollection { queue ->
                viewModel.opExecuted(opChanges { studyQueues = true }, handler = null)
                queue.runNext() // the Undo label. The queue is read next
                viewModel.answerCard(Rating.GOOD)
                queue.runAll()
            }
            assertEquals(0, revlogCount(), "review log entries")

            assertEquals(2, scripts.size, "runs of the script")
            viewModel.onStateMutationCallback(scripts.last().key)
            viewModel.onShowAnswer()
            advanceUntilIdle()
            viewModel.answerCard(Rating.GOOD)
            advanceUntilIdle()
            assertEquals(1, revlogCount(), "the Card can be rated once its script has run")
        }

    @Test
    fun `the script of a buried Card leaves the next Card alone, whenever it finishes`() =
        runTest {
            col.config.cardStateCustomizer = "await new Promise(resolve => setTimeout(resolve, 5000));"
            addBasicNote("one")
            addBasicNote("two")
            val (viewModel, scripts) = startStudyingWithScript()
            val buriedCard = viewModel.getCardId()
            val slowScript = scripts.single()

            withHeldCollection { queue ->
                viewModel.executeAction(ViewerAction.BURY_CARD)
                queue.runNext() // buried. All that follows is for the next Card
                while (queue.isBusy) {
                    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                        viewModel.finishScript(slowScript, goodSeconds = 111)
                    }
                    queue.runNext()
                }
            }
            advanceUntilIdle()
            viewModel.finishScript(slowScript, goodSeconds = 111)

            assertNotEquals(buriedCard, viewModel.getCardId())
            assertEquals(2, scripts.size, "the next Card's own script runs")
            assertNotEquals(111, viewModel.goodSeconds())
            viewModel.onShowAnswer()
            advanceUntilIdle()
            assertFalse(viewModel.showingAnswer.value, "released by the script of another Card")

            viewModel.finishScript(scripts.last(), goodSeconds = 222)
            advanceUntilIdle()
            assertTrue(viewModel.showingAnswer.value)
            assertEquals(222, viewModel.goodSeconds())
        }

    @Test
    fun `a script whose page went away after it changed the states does not run on them again`() =
        runTest {
            col.config.cardStateCustomizer = "states.good.normal.learning.scheduledSecs *= 2;"
            addBasicNote()
            val (viewModel, scripts) = startStudyingWithScript()
            viewModel.setGoodSeconds(scripts.single(), 111)

            // another screen covers this one before the page can say that the script has finished
            viewModel.onPageFinished(isAfterRecreation = true)
            advanceUntilIdle()

            assertEquals(1, scripts.size, "runs of the script")
            viewModel.onShowAnswer()
            advanceUntilIdle()
            assertTrue(viewModel.showingAnswer.value)
            assertEquals(111, viewModel.goodSeconds())
        }

    @Test
    fun `the message that the timebox is over is not lost when the queue changes twice`() =
        runTest {
            col.config.set("timeLim", 60)
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()
            val questions = mutableListOf<String>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.eval.filter { it.startsWith("_showQuestion(") }.toList(questions)
            }

            collectionTime.addM(2)
            withHeldCollection { queue ->
                repeat(2) { viewModel.opExecuted(opChanges { studyQueues = true }, handler = null) }
                queue.runAll()
            }
            advanceUntilIdle()

            assertNotNull(viewModel.timeBoxReachedFlow.value, "the message")
            assertEquals(emptyList(), questions, "Cards which came up beneath the message")

            viewModel.continueAfterTimebox()
            advanceUntilIdle()
            assertEquals(1, questions.size)
            viewModel.onShowAnswer()
            viewModel.answerCard(Rating.GOOD)
            advanceUntilIdle()
            assertEquals(1, revlogCount())
        }

    /** @return the study screen with its first Card, and every run of the Deck's script it asks a page for */
    private fun TestScope.startStudyingWithScript(): Pair<ReviewerViewModel, List<ReviewerViewModel.StateMutation>> {
        val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer", it) }
        val scripts = mutableListOf<ReviewerViewModel.StateMutation>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.statesMutationEvalFlow.toList(scripts) }
        viewModel.onPageFinished(false)
        advanceUntilIdle()
        return viewModel to scripts
    }

    /** Does what the page does when [script] has changed how long Good waits */
    private suspend fun ReviewerViewModel.finishScript(
        script: ReviewerViewModel.StateMutation,
        goodSeconds: Int,
    ) {
        setGoodSeconds(script, goodSeconds)
        handlePostRequest(PostRequestUri(PostRequestUri.ANKIDROID_PREFIX + "statesMutated"), script.key.encodeToByteArray())
    }

    private suspend fun ReviewerViewModel.setGoodSeconds(
        script: ReviewerViewModel.StateMutation,
        seconds: Int,
    ) {
        val states = schedulingStates()
        val good = states.good
        val learning =
            good.normal.learning
                .toBuilder()
                .setScheduledSecs(seconds)
        val normal = good.normal.toBuilder().setLearning(learning)
        val request =
            SetSchedulingStatesRequest
                .newBuilder()
                .setKey(script.key)
                .setStates(states.toBuilder().setGood(good.toBuilder().setNormal(normal)))
                .build()
        handlePostRequest(PostRequestUri(PostRequestUri.ANKI_PREFIX + "setSchedulingStates"), request.toByteArray())
    }

    private suspend fun ReviewerViewModel.goodSeconds() =
        schedulingStates()
            .good.normal.learning.scheduledSecs

    private suspend fun ReviewerViewModel.schedulingStates(): SchedulingStates {
        val uri = PostRequestUri(PostRequestUri.ANKI_PREFIX + "getSchedulingStatesWithContext")
        return SchedulingStatesWithContext.parseFrom(handlePostRequest(uri, byteArrayOf())).states
    }

    /** Collection calls made in [block] wait until its queue runs them, so that something else can happen in between */
    private suspend fun withHeldCollection(block: suspend (HeldQueue) -> Unit) {
        val queue = HeldQueue()
        withCollectionAccessOn(queue) {
            block(queue)
            queue.runAll()
        }
    }

    private class HeldQueue : CoroutineDispatcher() {
        private val calls = ArrayDeque<Runnable>()
        val isBusy get() = calls.isNotEmpty()

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            calls += block
        }

        fun runNext() = calls.removeFirst().run()

        fun runAll() {
            while (isBusy) runNext()
        }
    }

    /** Each side of the two Cards shows for 5 seconds, then the answer is rated Good. @return the page which shows them, too */
    private fun TestScope.startAutoAdvancing(waitForAudio: Boolean): Pair<ReviewerViewModel, Job> {
        updateDeckConfig(col.decks.selected()) {
            secondsToShowQuestion = 5.0
            secondsToShowAnswer = 5.0
            jsonObject.put("waitForAudio", waitForAudio)
            jsonObject.put("answerAction", AnswerAction.ANSWER_GOOD.code)
        }
        addBasicNote("one")
        addBasicNote("two")
        val viewModel = startStudying()
        val page = backgroundScope.launch { viewModel.eval.collect {} }
        viewModel.isPageLoaded = true
        viewModel.executeAction(ViewerAction.TOGGLE_AUTO_ADVANCE)
        runCurrent()
        return viewModel to page
    }

    /** Presses twice while the collection is still busy with the first [press], as it is on a device */
    private suspend fun TestScope.twiceAtOnce(press: () -> Unit) =
        withCollectionAccessOn(StandardTestDispatcher(testScheduler)) {
            repeat(2) { press() }
            advanceUntilIdle()
        }

    private fun revlogCount() = col.db.queryScalar("select count() from revlog")

    @Test
    fun `the next Card is shown with few collection calls after a Rating`() =
        runTest {
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()
            viewModel.onShowAnswer()
            advanceUntilIdle()

            val calls = CollectionCallCounter()
            var callsBeforeNextCard: Int? = null
            var chipBeforeNextCard: StudyBarNotice? = null
            val collector =
                CoroutineScope(Dispatchers.Unconfined).launch {
                    viewModel.eval.filter { it.startsWith("_showQuestion(") }.collect {
                        if (callsBeforeNextCard == null) {
                            callsBeforeNextCard = calls.count
                            chipBeforeNextCard = viewModel.studyBarNotices.current.value
                        }
                    }
                }
            withCollectionAccessOn(calls) {
                viewModel.answerCard(Rating.GOOD)
                runCurrent()
            }
            collector.cancel()

            assertTrue(assertNotNull(callsBeforeNextCard) <= MAX_CALLS_BEFORE_NEXT_CARD, "$callsBeforeNextCard collection calls")
            assertNull(chipBeforeNextCard, "the Undo chip waits for the next Card")
            assertIs<StudyBarNotice.Rated>(viewModel.studyBarNotices.current.value)
        }

    /** Every collection call is dispatched once to the collection's queue: runs it at once and counts it */
    private class CollectionCallCounter : CoroutineDispatcher() {
        private val calls = AtomicInteger()
        val count get() = calls.get()

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            calls.incrementAndGet()
            block.run()
        }
    }

    @Test
    fun `a leech says so after its Rating, and the next Card is up`() =
        runTest {
            updateDeckConfig(col.decks.selected()) {
                lapse.jsonObject.put("leechFails", 1)
                lapse.leechAction = 0 // suspend
            }
            val leech = addBasicNote("leech").firstCard()
            leech.update {
                type = CardType.Rev
                queue = QueueType.Rev
                due = 0
                ivl = 10
                factor = 2500
            }
            addBasicNote("next")
            val viewModel = startStudying()
            assertEquals(leech.id, viewModel.getCardId())
            viewModel.onShowAnswer()
            advanceUntilIdle()

            viewModel.answerCard(Rating.AGAIN)
            runCurrent()

            assertNotEquals(leech.id, viewModel.getCardId())
            val notice = assertIs<StudyBarNotice.Message>(viewModel.studyBarNotices.current.value)
            assertContains(notice.text, TR.studyingCardWasALeech())
            assertContains(notice.text, TR.studyingItHasBeenSuspended())
        }

    @Test
    fun `deleting a Note loads the next Card once`() =
        runTest {
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()

            viewModel.onCardUpdatedFlow.test {
                viewModel.executeAction(ViewerAction.DELETE)
                advanceUntilIdle()
                assertEquals(1, cancelAndConsumeRemainingEvents().filterIsInstance<Event.Item<Unit>>().size, "Cards loaded")
            }
            assertEquals(1, col.noteCount())
        }

    @Test
    fun `after a Rating, displayedSide stays on ANSWER with pendingRating until the next question paints`() =
        runTest {
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()
            val paints = mutableListOf<CardPaintRequest>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.cardPaintFlow.toList(paints)
            }
            viewModel.onShowAnswer()
            advanceUntilIdle()
            val answerPaint = paints.last()
            assertEquals(DisplayedCardSide.ANSWER, answerPaint.side)
            assertEquals(DisplayedCardSide.ANSWER, viewModel.displayedSide.value)

            viewModel.answerCard(Rating.GOOD)
            runCurrent()

            // Before the next Card's question paints, Ratings stay on screen with GOOD held.
            assertEquals(DisplayedCardSide.ANSWER, viewModel.displayedSide.value)
            assertEquals(Rating.GOOD, viewModel.pendingRatingFlow.value)
            val nextQuestionPaint = paints.last()
            assertEquals(DisplayedCardSide.QUESTION, nextQuestionPaint.side)

            // Stale paint signal is ignored.
            viewModel.onSidePainted(answerPaint.card, answerPaint.renderVersion, DisplayedCardSide.QUESTION)
            assertEquals(DisplayedCardSide.ANSWER, viewModel.displayedSide.value)
            assertEquals(Rating.GOOD, viewModel.pendingRatingFlow.value)

            // Matching paint signal flips displayedSide and clears pendingRating.
            viewModel.onSidePainted(nextQuestionPaint.card, nextQuestionPaint.renderVersion, DisplayedCardSide.QUESTION)
            assertEquals(DisplayedCardSide.QUESTION, viewModel.displayedSide.value)
            assertNull(viewModel.pendingRatingFlow.value)
        }

    @Test
    fun `a Show answer tap while the next Card is painting waits for paint and flips Card 2 without rating it`() =
        runTest {
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()
            val paints = mutableListOf<CardPaintRequest>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.cardPaintFlow.toList(paints)
            }
            viewModel.onShowAnswer()
            advanceUntilIdle()

            viewModel.answerCard(Rating.GOOD)
            runCurrent()
            val nextQuestionPaint = paints.last()
            assertEquals(1, revlogCount())

            // Tap Show answer before Card 2 paints: queued, does not flip yet.
            viewModel.onShowAnswer()
            runCurrent()
            assertFalse(viewModel.showingAnswer.value)
            assertEquals(1, revlogCount())

            // Once Card 2 paints, the queued Show answer runs cleanly.
            viewModel.onSidePainted(nextQuestionPaint.card, nextQuestionPaint.renderVersion, DisplayedCardSide.QUESTION)
            runCurrent()
            assertTrue(viewModel.showingAnswer.value)
            assertEquals(1, revlogCount())
        }

    @Test
    fun `if the WebView paint callback never fires, the 120ms fallback reveals Show answer`() =
        runTest {
            addBasicNote("one")
            addBasicNote("two")
            val viewModel = startStudying()
            viewModel.onShowAnswer()
            advanceUntilIdle()

            viewModel.answerCard(Rating.GOOD)
            runCurrent()
            assertEquals(DisplayedCardSide.ANSWER, viewModel.displayedSide.value)
            assertEquals(Rating.GOOD, viewModel.pendingRatingFlow.value)

            advanceTimeBy(150)
            runCurrent()
            assertEquals(DisplayedCardSide.QUESTION, viewModel.displayedSide.value)
            assertNull(viewModel.pendingRatingFlow.value)
        }

    private companion object {
        const val MAX_CALLS_BEFORE_NEXT_CARD = 7
    }
}
