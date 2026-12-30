// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import anki.scheduler.CardAnswer.Rating
import com.google.testing.junit.testparameterinjector.TestParameter
import com.ichi2.anki.CheckAccessibility
import com.ichi2.anki.Flag
import com.ichi2.anki.FontSizeConfig.PERCENT_200
import com.ichi2.anki.IncludeFontSizes
import com.ichi2.anki.IncludeLanguages
import com.ichi2.anki.LanguageConfig.ARABIC
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.anki.ScreenshotTest
import com.ichi2.anki.preferences.reviewer.ViewerAction
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.settings.enums.ToolbarPosition
import com.ichi2.testutils.ext.clear
import com.ichi2.themes.HayakiTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.robolectric.shadows.ShadowLooper
import com.ichi2.anki.common.android.R as CommonR

/**
 * The study screen's Card Frame against the Core Loop Mockup (`docs/redesign/core-loop/question-*.png`,
 * `answer-*.png`), across the Quality Bar:
 *
 * `./gradlew :AnkiDroid:recordRoborazziPlayDebug -Pscreenshot -Ptheme=light,dark,black --tests '*.StudyScreenCardFrameScreenshotTest'`
 */
@CheckAccessibility
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
@IncludeFontSizes(PERCENT_200)
class StudyScreenCardFrameScreenshotTest : ScreenshotTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    override fun getCollectionStorageMode() = CollectionStorageMode.IN_MEMORY_WITH_MEDIA

    @After
    override fun tearDown() {
        super.tearDown()
        Prefs.clear()
    }

    @Test
    fun question() =
        studying {
            composeRule.onNodeWithText(showAnswer).assertIsDisplayed()
            captureScreen("question")
        }

    @Test
    fun answer() =
        studying {
            composeRule.onNodeWithText(showAnswer).performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                ShadowLooper.idleMainLooper()
                runCatching { composeRule.onNodeWithText(again, substring = true).assertIsDisplayed() }.isSuccess
            }
            captureScreen("answer")
        }

    /** The answer in a Theme other than Hayaki: its accent marks Show Answer only, never a signal */
    @Test
    fun answer_matcha() {
        PrefsRepository(targetContext).hayakiTheme = HayakiTheme.MATCHA
        studying {
            composeRule.onNodeWithText(showAnswer).performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                ShadowLooper.idleMainLooper()
                runCatching { composeRule.onNodeWithText(again, substring = true).assertIsDisplayed() }.isSuccess
            }
            captureScreen("answer_matcha")
        }
    }

    /** After a Rating the Undo chip stands in for the counts, and nothing covers the next Card */
    @Test
    fun rated() =
        studying { viewModel ->
            // Answer through the view model: the buttons' double-tap guard waits on a clock that
            // Robolectric does not move, and a tapped Show Answer keeps its focus layer here.
            viewModel.onShowAnswer()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                ShadowLooper.idleMainLooper()
                runCatching { composeRule.onNodeWithText(good, substring = true).assertIsDisplayed() }.isSuccess
            }
            // Robolectric's WebView runs no Card Template scheduler: tell the study screen it ran
            viewModel.onStateMutationCallback(viewModel.stateMutationKey)
            viewModel.answerCard(Rating.GOOD)
            // the next Card is up, its question showing, with the chip in place of the counts
            composeRule.waitUntil(timeoutMillis = 10_000) {
                ShadowLooper.idleMainLooper()
                !viewModel.showingAnswer.value && composeRule.onAllNodes(undoChip).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()
            ShadowLooper.idleMainLooper()
            captureScreen("rated")
        }

    /** The Flag and the mark are in the study bar, or at the Card's corner where there is no bar */
    @Test
    fun flagged(
        @TestParameter toolbarPosition: ToolbarPosition,
    ) {
        Prefs.toolbarPosition = toolbarPosition
        studying { viewModel ->
            viewModel.executeAction(ViewerAction.FLAG_GREEN)
            viewModel.executeAction(ViewerAction.MARK)
            composeRule.waitUntil(timeoutMillis = 10_000) {
                ShadowLooper.idleMainLooper()
                viewModel.flagFlow.value == Flag.GREEN && viewModel.isMarkedFlow.value
            }
            composeRule.waitForIdle()
            ShadowLooper.idleMainLooper()
            captureScreen("flagged_bar=$toolbarPosition")
        }
    }

    private val showAnswer get() = targetContext.getString(CommonR.string.show_answer)
    private val again get() = targetContext.getString(CommonR.string.ease_button_again)
    private val good get() = targetContext.getString(CommonR.string.ease_button_good)
    private val undoChip = hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

    private fun studying(block: (ReviewerViewModel) -> Unit) {
        val did = addDeck("中文::HSK 4", setAsSelected = true)
        listOf("熟悉" to "shúxī — familiar with", "认真" to "rènzhēn — serious", "安排" to "ānpái — arrange")
            .forEach { (front, back) ->
                val card = addBasicNote(front, back).firstCard()
                col.setDeck(listOf(card.id), did)
            }
        ActivityScenario.launch<CardViewerActivity>(ReviewerFragment.getIntent(targetContext)).use { scenario ->
            // Robolectric's WebView never finishes loading the page: tell the study screen it did
            lateinit var viewModel: ReviewerViewModel
            scenario.onActivity {
                viewModel = (it.fragment as ReviewerFragment).viewModel
                viewModel.onPageFinished(false)
            }
            composeRule.waitUntil(timeoutMillis = 10_000) {
                ShadowLooper.idleMainLooper()
                viewModel.studyBarFlow.value.deckPath
                    .isNotEmpty()
            }
            composeRule.waitForIdle()
            block(viewModel)
        }
    }
}
