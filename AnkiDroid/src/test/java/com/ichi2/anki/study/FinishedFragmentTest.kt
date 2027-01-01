// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki.study

import android.app.Activity
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.content.IntentCompat
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.StudyOptionsActivity
import com.ichi2.anki.StudyOptionsFlowFragment
import com.ichi2.anki.common.destinations.StudyStart
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.dialogs.customstudy.CustomStudyDialog
import com.ichi2.anki.dialogs.customstudy.CustomStudyDialog.CustomStudyAction
import com.ichi2.anki.ioDispatcher
import com.ichi2.anki.libanki.Consts
import com.ichi2.anki.navigation.finishScreen
import com.ichi2.anki.observability.undoableOp
import com.ichi2.anki.pages.DeckOptions
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.anki.withDeckPicker
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.testutils.AnkiFragmentScenario
import com.ichi2.testutils.EmptyAnkiActivity
import com.ichi2.testutils.dispatchInsets
import com.ichi2.testutils.launchFragmentInContainer
import com.ichi2.testutils.parcelledCopy
import com.ichi2.testutils.saveState
import com.ichi2.testutils.uninitializeField
import com.ichi2.testutils.withFragment
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.ui.test.isDialog as isPaperDialog

@RunWith(AndroidJUnit4::class)
class FinishedFragmentTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    /** Showing a Card needs the media folder */
    override fun getCollectionStorageMode() = CollectionStorageMode.IN_MEMORY_WITH_MEDIA

    @Test
    fun `finished screen back button clears the status bar and side cutout`() =
        withDeckPicker(deckCount = 1) { host ->
            host.startActivity(FinishedFragment.getIntent(host))
            composeRule.waitUntil(10_000) { host.currentScreenFragment is FinishedFragment }
            val back = composeRule.onNodeWithContentDescription(host.getString(androidx.appcompat.R.string.abc_action_bar_up_description))
            back.assertIsDisplayed()
            host.dispatchInsets(cutoutLeft = 32.dp, cutoutTop = 36.dp)
            advanceRobolectricLooper()
            val bounds = back.fetchSemanticsNode().boundsInWindow
            assertTrue(bounds.top >= 36.dp.toPx(host), "Finished toolbar overlaps the status bar or top cutout: $bounds")
            assertTrue(bounds.left >= 32.dp.toPx(host), "Finished back button overlaps the side cutout: $bounds")
        }

    @Test
    fun `unburying returns to studying the Deck`() =
        runTest {
            val note = addBasicNote()
            // the Engine unburies once a day, when it first builds the Deck tree
            col.sched.deckDueTree()
            col.sched.buryCards(listOf(note.firstCard().id))

            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                val activity = scenario.withFragment { requireActivity() }
                advanceUntilIdle()

                composeRule.onNodeWithText("1 buried card", useUnmergedTree = true).assertExists()
                clickText(TR.studyingUnbury())
                advanceUntilIdle()
                shadowOf(Looper.getMainLooper()).idle()

                assertEquals(CardViewerActivity::class.java.name, shadowOf(activity).nextStartedActivity?.component?.className)
                assertTrue(activity.isFinishing)
                assertNotNull(col.sched.card, "the Card is no longer buried")
            }
        }

    @Test
    fun `Back to Decks closes a visit without a session`() =
        runTest {
            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                val activity = scenario.withFragment { requireActivity() }
                advanceUntilIdle()

                composeRule.onNodeWithContentDescription("Default is done for today").assertIsDisplayed()
                composeRule.onNodeWithText("Done for today", useUnmergedTree = true).assertIsDisplayed()
                composeRule.onNodeWithText("Default", useUnmergedTree = true).assertIsDisplayed()
                composeRule.onNodeWithText("New day starts at", substring = true).assertIsDisplayed()
                composeRule.onNodeWithText("Cards studied").assertDoesNotExist()
                composeRule.onNodeWithText("Time spent").assertDoesNotExist()
                clickText("Back to Decks")

                assertTrue(activity.isFinishing)
                assertNull(shadowOf(activity).nextStartedActivity)
            }
        }

    @Test
    fun `Continue studies the next Deck with Cards`() =
        runTest {
            val next = addDeck("Geography")
            repeat(4) { col.setDeck(listOf(addBasicNote("front $it").firstCard().id), next) }
            col.decks.select(Consts.DEFAULT_DECK_ID)

            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                val activity = scenario.withFragment { requireActivity() }
                advanceUntilIdle()

                composeRule.onNodeWithText("Back to Decks").assertDoesNotExist()
                composeRule.onNodeWithText("Continue · 4 cards", useUnmergedTree = true).assertIsDisplayed()
                clickText("Geography")
                advanceUntilIdle()
                shadowOf(Looper.getMainLooper()).idle()

                assertEquals(next, col.decks.selected())
                assertEquals(CardViewerActivity::class.java.name, shadowOf(activity).nextStartedActivity?.component?.className)
                assertTrue(activity.isFinishing)
            }
        }

    @Test
    fun `a reached daily limit says how many Cards it allowed`() =
        runTest {
            updateDeckConfig(Consts.DEFAULT_DECK_ID) { new.perDay = 2 }
            repeat(3) { addBasicNote("front $it") }
            repeat(2) { col.sched.answerCard(assertNotNull(col.sched.card), Rating.EASY) }

            launchFragmentInContainer<FinishedFragment>().use {
                advanceUntilIdle()

                composeRule.onNodeWithText("New card limit reached · 2 of 2").assertIsDisplayed()
            }
        }

    @Test
    fun `once the next learning Card is ready the Deck can be studied again`() {
        val actions = RecordedActions()
        val now = TimeManager.time.intTimeMS()
        showFinished(finished.copy(nextCards = NextCards.LaterToday(now + 90_000), nextDeck = NextDeck(2, "Geography", cards = 4)), actions)

        composeRule.onNodeWithText("Next card in 2 min").assertIsDisplayed()
        composeRule.onNodeWithText("Continue · 4 cards", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Geography", useUnmergedTree = true).assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(31_000)
        composeRule.onNodeWithText("Next card in 1 min").assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(60_000)
        composeRule.onNodeWithText("Next card in", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Study").performClick()

        assertEquals(listOf("next card ready", "study 1"), actions.events)
    }

    @Test
    fun `with only buried Cards left, Unbury comes first`() {
        val actions = RecordedActions()
        showFinished(finished.copy(buriedCards = 3), actions)

        val unbury = composeRule.onNodeWithText("3 buried cards").assertIsDisplayed()
        val customStudy = composeRule.onNodeWithText("Custom study")
        assertTrue(unbury.fetchSemanticsNode().boundsInRoot.bottom <= customStudy.fetchSemanticsNode().boundsInRoot.top)
        unbury.performClick()

        assertEquals(listOf("unbury"), actions.events)
    }

    @Test
    fun `the Deck's description is folded away until asked for`() {
        showFinished(finished.copy(deckDescription = "<b>Core</b> words"), RecordedActions())

        composeRule.onNodeWithText("Core words").assertDoesNotExist()
        composeRule.onNodeWithText("About this Deck").performScrollTo().performClick()
        composeRule.onNodeWithText("Core words").assertExists()
        composeRule.onNodeWithText("About this Deck").performSemanticsAction(SemanticsActions.Collapse)
        composeRule.onNodeWithText("Core words").assertDoesNotExist()
    }

    private val finished =
        FinishedState(
            deckId = 1,
            deckName = "N3 語彙",
            isFiltered = false,
            cardsReady = 0,
            nextCards = NextCards.NextDay(0),
            newLimit = null,
            reviewLimit = null,
            buriedCards = 0,
            nextDeck = null,
            deckDescription = "",
        )

    private fun showFinished(
        state: FinishedState,
        actions: FinishedActions,
    ) {
        val controller = Robolectric.buildActivity(EmptyAnkiActivity::class.java)
        saveControllerForCleanup(controller)
        controller.setup().get().setContent { AnkiDroidTheme { FinishedScreen(state, actions) } }
        composeRule.waitForIdle()
    }

    private class RecordedActions : FinishedActions {
        val events = mutableListOf<String>()

        override fun onBack() {
            events += "back"
        }

        override fun onStudy(deckId: Long) {
            events += "study $deckId"
        }

        override fun onCustomStudy() {
            events += "custom study"
        }

        override fun onDeckOptions() {
            events += "deck options"
        }

        override fun onUnbury() {
            events += "unbury"
        }

        override fun onRebuild() {
            events += "rebuild"
        }

        override fun onEmpty() {
            events += "empty"
        }

        override fun onNextCardReady() {
            events += "next card ready"
        }
    }

    @Test
    fun `session figures and Back to Decks are reachable at 200 percent text on phones and tablets`() =
        runTest {
            for (size in listOf("w320dp-h600dp", "w1280dp-h800dp")) {
                RuntimeEnvironment.setQualifiers(size)
                RuntimeEnvironment.setFontScale(2f)
                val summary = ReviewSessionSummary(again = 1, hard = 0, good = 3, easy = 2, elapsedMillis = 137_000)
                val intent = FinishedFragment.getIntent(targetContext, sessionSummary = summary)
                val savedState =
                    Robolectric.buildActivity(SingleFragmentActivity::class.java, intent).use { controller ->
                        controller.setup()
                        advanceUntilIdle()
                        controller.saveState().parcelledCopy(SingleFragmentActivity::class.java.classLoader)
                    }

                val restoredIntent = FinishedFragment.getIntent(targetContext)
                Robolectric.buildActivity(SingleFragmentActivity::class.java, restoredIntent).use { controller ->
                    controller.setup(savedState)
                    advanceUntilIdle()
                    composeRule.onNodeWithText("Cards studied").performScrollTo().assertIsDisplayed()
                    composeRule.onNodeWithText("6").assertExists()
                    composeRule.onNodeWithContentDescription("2 minutes", substring = true).assertExists()
                    composeRule.onNodeWithText("83%").assertExists()
                    composeRule.onNodeWithText("Good or Easy").assertExists()
                    composeRule.onNodeWithText("Again 1").assertExists()
                    composeRule.onNodeWithText("Hard 0").assertExists()
                    composeRule.onNodeWithText("Good 3").assertExists()
                    composeRule.onNodeWithText("Easy 2").assertExists()
                    val back = composeRule.onNodeWithText("Back to Decks").assertIsDisplayed()
                    assertTrue(back.fetchSemanticsNode().boundsInRoot.width <= 640.dp.toPx(controller.get()) + 1f)
                    back.performClick()
                    assertTrue(controller.get().isFinishing)
                }
            }
        }

    @Test
    fun `custom study is reachable`() =
        runTest {
            updateDeckConfig(Consts.DEFAULT_DECK_ID) { new.perDay = 0 }
            addBasicNote()

            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                advanceUntilIdle()

                clickText("Custom study")
                shadowOf(Looper.getMainLooper()).idle()
                advanceUntilIdle()

                composeRule.onNodeWithText(TR.customStudyIncreaseTodaysNewCardLimit()).assertIsDisplayed()
            }
        }

    @Test
    fun `deck options are reachable`() =
        runTest {
            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                val activity = scenario.withFragment { requireActivity() }
                advanceUntilIdle()

                clickText("Deck options")
                advanceUntilIdle()
                shadowOf(Looper.getMainLooper()).idle()

                val next = assertNotNull(shadowOf(activity).nextStartedActivity)
                assertEquals(DeckOptions::class.java.name, next.getStringExtra(com.ichi2.anki.SingleFragmentActivity.EXTRA_FRAGMENT_NAME))
            }
        }

    @Test
    fun `a filtered Deck offers Rebuild and Empty, and no custom study`() =
        runTest {
            addBasicNote()
            val filtered = addDynamicDeck("Filtered", "")
            withCol { sched.emptyFilteredDeck(filtered) }

            launchFragmentInContainer<FinishedFragment>().use {
                advanceUntilIdle()
                composeRule.waitForIdle()

                composeRule.onNodeWithText("Deck options").assertExists()
                composeRule.onNodeWithText("Custom study").assertDoesNotExist()
                composeRule.onNodeWithText(TR.actionsRebuild()).assertExists()
                composeRule.onNodeWithText(getResourceString(CommonString.empty_cram_label)).assertExists()
                composeRule.onNodeWithText("This is a special deck", substring = true).assertExists()
            }
        }

    // https://github.com/ankidroid/Anki-Android/pull/21409#pullrequestreview-3568785419
    @Test
    fun `resuming after a background rebuild refills the deck - navigates to study options`() =
        runTest {
            addBasicNote("Front", "Back")
            val deckId = addDynamicDeck("Filtered", "")
            withCol { sched.emptyFilteredDeck(deckId) }

            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                scenario.moveToState(Lifecycle.State.CREATED)

                // rebuild happens while the screen isn't visible - nobody is collecting congratsRefreshState
                undoableOp { sched.rebuildFilteredDeck(deckId) }

                scenario.moveToState(Lifecycle.State.RESUMED)
                advanceUntilIdle()

                scenario.onFragment { fragment ->
                    val next = shadowOf(fragment.requireActivity()).nextStartedActivity
                    assertEquals(StudyOptionsActivity::class.java.name, next?.component?.className)
                }
            }
        }

    @Test
    fun `custom study input dialog survives activity recreation`() =
        runTest {
            updateDeckConfig(Consts.DEFAULT_DECK_ID) { new.perDay = 0 }
            addBasicNote()
            ioDispatcher = StandardTestDispatcher(testScheduler)

            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                scenario.onFragment { it.onCustomStudy() }
                shadowOf(Looper.getMainLooper()).idle()
                advanceUntilIdle()
                clickText(TR.customStudyIncreaseTodaysNewCardLimit())
                advanceUntilIdle()

                scenario.recreate()

                composeRule
                    .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText) and hasAnyAncestor(isPaperDialog()))
                    .assertIsDisplayed()
            }
        }

    @Test
    fun `custom study results open study options and finish the screen`() =
        runTest {
            // Keep the deck finished so the finished screen stays open.
            updateDeckConfig(Consts.DEFAULT_DECK_ID) { new.perDay = 0 }
            addBasicNote()

            for (action in CustomStudyAction.entries) {
                // hosted by EmptyAnkiActivity, not SingleFragmentActivity: the screen handles the result itself
                launchFragmentInContainer<FinishedFragment>().use { scenario ->
                    val activity = scenario.withFragment { requireActivity() }
                    advanceUntilIdle()
                    assertNull(shadowOf(activity).nextStartedActivity, "$action: screen opened study options early")

                    scenario.postCustomStudyResult(action)

                    assertOpenedStudyOptionsAndFinished(activity)
                }
            }
        }

    @Test
    fun `custom study result is handled after the screen is recreated`() =
        runTest {
            updateDeckConfig(Consts.DEFAULT_DECK_ID) { new.perDay = 0 }
            addBasicNote()

            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                scenario.recreate()
                val activity = scenario.withFragment { requireActivity() }
                advanceUntilIdle()
                assertNull(shadowOf(activity).nextStartedActivity)

                scenario.postCustomStudyResult(CustomStudyAction.EXTEND_STUDY_LIMITS)

                assertOpenedStudyOptionsAndFinished(activity)
            }
        }

    /** Issue 22801: the activity owns the custom study operation, so its result can arrive while the screen is stopped */
    @Test
    fun `custom study result received while stopped is handled when the screen starts`() =
        runTest {
            updateDeckConfig(Consts.DEFAULT_DECK_ID) { new.perDay = 0 }
            addBasicNote()

            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                val activity = scenario.withFragment { requireActivity() }
                scenario.moveToState(Lifecycle.State.CREATED)

                scenario.postCustomStudyResult(CustomStudyAction.CUSTOM_STUDY_SESSION)
                assertNull(shadowOf(activity).nextStartedActivity, "a stopped screen should not navigate")
                assertTrue(!activity.isFinishing)

                scenario.moveToState(Lifecycle.State.RESUMED)
                advanceUntilIdle()

                assertOpenedStudyOptionsAndFinished(activity)
            }
        }

    @Test
    fun `custom study from the finished screen opens study options once`() {
        updateDeckConfig(Consts.DEFAULT_DECK_ID) { new.perDay = 0 }
        addBasicNote()
        withDeckPicker(deckCount = 0) { deckPicker ->
            deckPicker.openFinishedScreen().onCustomStudy()
            clickText(TR.customStudyPreviewNewCards())
            advanceRobolectricLooper()
            clickText(getResourceString(CommonString.dialog_positive_create))
            waitUntil { deckPicker.currentScreenFragment is StudyOptionsFlowFragment }

            deckPicker.leaveScreen()
            assertNull(deckPicker.currentScreenFragment, "Decks is under study options")
        }
    }

    @Test
    fun `custom study from Decks opens study options after a visit to the finished screen`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            deckPicker.openFinishedScreen()
            deckPicker.leaveScreen()

            deckPicker.supportFragmentManager.setFragmentResult(
                CustomStudyAction.REQUEST_KEY,
                Bundle().apply { putInt(CustomStudyAction.RESULT_CUSTOM_STUDY_ACTION, CustomStudyAction.CUSTOM_STUDY_SESSION.ordinal) },
            )
            waitUntil { deckPicker.currentScreenFragment is StudyOptionsFlowFragment }

            val finishedAgain = deckPicker.openFinishedScreen()
            advanceRobolectricLooper()
            assertEquals(finishedAgain, deckPicker.currentScreenFragment)
        }

    @Test
    fun `Deck options opens once after an earlier visit`() =
        withDeckPicker(deckCount = 1) { deckPicker ->
            val screen = deckPicker.openFinishedScreen()
            deckPicker.openDeckOptions(screen)
            deckPicker.leaveScreen()

            deckPicker.openDeckOptions(screen)

            deckPicker.leaveScreen()
            assertEquals(screen, deckPicker.currentScreenFragment)
        }

    @Test
    fun `Continue opens one study screen after a visit to Deck options`() =
        withDeckPicker(deckCount = 0) { deckPicker ->
            val next = addDeck("Geography")
            repeat(4) { col.setDeck(listOf(addBasicNote("front $it").firstCard().id), next) }
            col.decks.select(Consts.DEFAULT_DECK_ID)
            val screen = deckPicker.openFinishedScreen()
            deckPicker.openDeckOptions(screen)
            deckPicker.leaveScreen()

            composeRule.onNodeWithText("Continue · 4 cards", useUnmergedTree = true).assertIsDisplayed()
            clickText("Geography")
            waitUntil { deckPicker.currentScreenFragment is ReviewerFragment }

            deckPicker.leaveScreen()
            assertNull(deckPicker.currentScreenFragment, "Decks is under the study screen")
        }

    private fun DeckPicker.openFinishedScreen(): FinishedFragment {
        startActivity(FinishedFragment.getIntent(this))
        waitUntil { (currentScreenFragment as? FinishedFragment)?.view != null }
        return currentScreenFragment as FinishedFragment
    }

    private fun DeckPicker.openDeckOptions(screen: FinishedFragment) {
        clickText("Deck options")
        waitUntil { currentScreenFragment is DeckOptions && screen.view == null }
    }

    /** Closes the current screen and shows the one it covered: the same again if it was opened twice */
    private fun DeckPicker.leaveScreen() {
        val left = assertNotNull(currentScreenFragment)
        left.finishScreen()
        waitUntil { currentScreenFragment !== left }
        composeRule.waitForIdle()
        advanceRobolectricLooper()
    }

    /** Runs the main thread too: what the collection returns arrives there */
    private fun waitUntil(condition: () -> Boolean) =
        composeRule.waitUntil(10_000) {
            advanceRobolectricLooper()
            condition()
        }

    @Test
    fun `custom study tag selection survives process death`() =
        runTest {
            updateDeckConfig(Consts.DEFAULT_DECK_ID) { new.perDay = 0 }
            val selectedNote = addBasicNote().update { addTag("selected") }
            val otherNote = addBasicNote().update { addTag("other") }

            val savedState =
                Robolectric.buildActivity(EmptyAnkiActivity::class.java).use { controller ->
                    val activity = controller.setup().get()
                    val screen = FinishedFragment()
                    activity.supportFragmentManager.commitNow { add(android.R.id.content, screen) }
                    screen.onCustomStudy()
                    shadowOf(Looper.getMainLooper()).idle()
                    clickText(TR.customStudyStudyByCardStateOrTag())
                    clickText(with(screen) { TR.sentenceCase.chooseTags })
                    controller.saveState()
                }

            // recreate() retains ViewModels and process-local defaults. Restore a fresh activity
            // from saved state and clear the defaults to model process death with the picker open.
            uninitializeField<CustomStudyDialog>("deferredInitialization")
            Robolectric.buildActivity(EmptyAnkiActivity::class.java).use { controller ->
                controller.setup(savedState)
                shadowOf(Looper.getMainLooper()).idle()
                clickText("selected")
                clickText(getResourceString(CommonString.select))
            }

            assertEquals(assertNotNull(col.decks.customStudySession).id, selectedNote.firstCard().did)
            assertEquals(Consts.DEFAULT_DECK_ID, otherNote.firstCard().did)
        }

    private fun clickText(text: String) {
        composeRule.waitForIdle()
        val node = composeRule.onNodeWithText(text)
        // dialogs do not scroll
        runCatching { node.performScrollTo() }
        node.performClick()
        composeRule.waitForIdle()
    }

    /** Posts [action] where [CustomStudyDialog] posts it: the activity's fragment manager */
    private fun AnkiFragmentScenario<FinishedFragment>.postCustomStudyResult(action: CustomStudyAction) {
        onFragment { screen ->
            screen.requireActivity().supportFragmentManager.setFragmentResult(
                FinishedFragment.REQUEST_CUSTOM_STUDY,
                Bundle().apply { putInt(CustomStudyAction.RESULT_CUSTOM_STUDY_ACTION, action.ordinal) },
            )
        }
    }

    private fun assertOpenedStudyOptionsAndFinished(activity: Activity) {
        assertEquals(StudyOptionsActivity::class.java.name, shadowOf(activity).nextStartedActivity?.component?.className)
        assertNull(shadowOf(activity).nextStartedActivity, "study options should open once")
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `the docked primary action matches Show answer's 64dp height and 16dp side margins`() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        showFinished(finished.copy(nextDeck = NextDeck(2, "Geography", cards = 16)), RecordedActions())

        val button = composeRule.onNodeWithText("Geography", useUnmergedTree = true).assertIsDisplayed()
        val bounds = button.fetchSemanticsNode().parent!!.boundsInRoot
        val heightDp = bounds.height / targetContext.resources.displayMetrics.density
        val leftDp = bounds.left / targetContext.resources.displayMetrics.density
        val rightMarginDp = 411f - (bounds.right / targetContext.resources.displayMetrics.density)
        assertTrue(heightDp in 63f..65f, "Expected 64dp height, got ${heightDp}dp")
        assertTrue(leftDp in 15f..17f, "Expected 16dp start margin, got ${leftDp}dp")
        assertTrue(rightMarginDp in 15f..17f, "Expected 16dp end margin, got ${rightMarginDp}dp")
    }

    @Test
    fun `unburying current deck does not attach nextDeck StudyStart`() =
        runTest {
            val currentDeck = addDeck("Current", setAsSelected = true)
            val buriedCard = addBasicNote().firstCard()
            col.setDeck(listOf(buriedCard.id), currentDeck)
            val otherDeck = addDeck("Next Deck")
            val otherCard = addBasicNote().firstCard()
            col.setDeck(listOf(otherCard.id), otherDeck)
            // The Engine unburies once a day when it first builds the Deck tree.
            col.sched.deckDueTree()
            col.sched.buryCards(listOf(buriedCard.id))

            launchFragmentInContainer<FinishedFragment>().use { scenario ->
                val activity = scenario.withFragment { requireActivity() }
                val screen = scenario.withFragment { this }
                screen.awaitState()
                advanceRobolectricLooper()
                composeRule.waitForIdle()

                clickText(TR.studyingUnbury())
                waitUntil { shadowOf(activity).peekNextStartedActivity() != null }

                val started = assertNotNull(shadowOf(activity).nextStartedActivity)
                val extra = IntentCompat.getParcelableExtra(started, "study_start", StudyStart::class.java)
                assertNull(extra, "Unburying the current deck must not pass nextDeck's StudyStart")
                assertEquals(currentDeck, col.decks.selected())
            }
        }
}
