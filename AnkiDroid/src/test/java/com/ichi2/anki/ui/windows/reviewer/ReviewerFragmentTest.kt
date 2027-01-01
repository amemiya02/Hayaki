// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import androidx.appcompat.widget.ThemeUtils
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.core.text.htmlEncode
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.scheduler.CardAnswer.Rating
import app.cash.turbine.test
import com.ichi2.anki.CommonString
import com.ichi2.anki.Flag
import com.ichi2.anki.MetaDB
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.cardviewer.Gesture
import com.ichi2.anki.cardviewer.TypeAnswerWebView
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.dialogs.tags.TagsDialog
import com.ichi2.anki.libanki.CardId
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.preferences.reviewer.ReviewerMenuRepository
import com.ichi2.anki.preferences.reviewer.ViewerAction
import com.ichi2.anki.preferences.reviewer.WhiteboardAction
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.reviewer.Binding
import com.ichi2.anki.reviewer.CardSide
import com.ichi2.anki.reviewer.FullScreenMode
import com.ichi2.anki.reviewer.MappableBinding.Companion.toPreferenceString
import com.ichi2.anki.reviewer.ReviewerBinding
import com.ichi2.anki.scheduling.ForgetCardsDialog
import com.ichi2.anki.scheduling.SetDueDateDialog
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.PrefsRepository
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.settings.enums.ToolbarPosition
import com.ichi2.anki.study.ReviewSessionSummary
import com.ichi2.anki.ui.windows.reviewer.whiteboard.WhiteboardFragment
import com.ichi2.anki.ui.windows.reviewer.whiteboard.overflowMenu
import com.ichi2.anki.utils.ext.DIALOG_FRAGMENT_TAG
import com.ichi2.testutils.RecordingInputMethodManager
import com.ichi2.testutils.ext.addNoSuggestNote
import com.ichi2.testutils.ext.createInputConnection
import com.ichi2.testutils.ext.snackbarText
import com.ichi2.testutils.parcelledCopy
import com.ichi2.testutils.saveState
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.Json
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import kotlin.reflect.jvm.jvmName
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class ReviewerFragmentTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    override fun getCollectionStorageMode() = CollectionStorageMode.IN_MEMORY_WITH_MEDIA

    @After
    fun resetPreferences() {
        Prefs.sharedPrefs.edit {
            remove(Prefs.key(R.string.disable_hardware_render_key))
            remove(Prefs.key(R.string.reviewer_toolbar_position_key))
        }
    }

    @Test
    fun `completed reviews travel with the reviewer result`() =
        runTest {
            addReviewSessionCards()
            withReviewer { controller ->
                for (rating in listOf(Rating.AGAIN, Rating.EASY, Rating.EASY)) {
                    grade(this, rating, minutes = 1)
                }

                val summary = completedSession(controller)
                assertEquals(3, summary.reviewCount)
                assertEquals(ReviewSessionSummary(again = 1, hard = 0, good = 0, easy = 2, elapsedMillis = 180_000), summary)
            }
        }

    @Test
    fun `undo removes a grade and its time and redo puts them back`() =
        runTest {
            addReviewSessionCards()
            withReviewer { controller ->
                grade(this, Rating.EASY, minutes = 1)
                viewModel.executeAction(ViewerAction.UNDO)
                advanceUntilIdle()
                viewModel.executeAction(ViewerAction.REDO)
                advanceUntilIdle()

                grade(this, Rating.AGAIN, minutes = 1)
                viewModel.executeAction(ViewerAction.UNDO)
                advanceUntilIdle()
                grade(this, Rating.EASY, minutes = 1)

                assertEquals(
                    ReviewSessionSummary(again = 0, hard = 0, good = 0, easy = 2, elapsedMillis = 120_000),
                    completedSession(controller),
                )
            }
        }

    @Test
    fun `completed reviews survive reviewer recreation`() =
        runTest {
            addReviewSessionCards()
            val intent = ReviewerFragment.getIntent(targetContext)
            val state =
                Robolectric.buildActivity(CardViewerActivity::class.java, intent).use { controller ->
                    controller.setup().windowFocusChanged(true)
                    advanceUntilIdle()
                    val reviewer = controller.get().fragment as ReviewerFragment
                    reviewer.viewModel.onPageFinished(false)
                    advanceUntilIdle()
                    grade(reviewer, Rating.EASY, minutes = 1)
                    controller.saveState().parcelledCopy(CardViewerActivity::class.java.classLoader)
                }

            Robolectric.buildActivity(CardViewerActivity::class.java, intent).use { controller ->
                controller.setup(state).windowFocusChanged(true)
                advanceUntilIdle()
                val reviewer = controller.get().fragment as ReviewerFragment
                reviewer.viewModel.onPageFinished(true)
                advanceUntilIdle()
                grade(reviewer, Rating.EASY, minutes = 1)

                assertEquals(
                    ReviewSessionSummary(again = 0, hard = 0, good = 0, easy = 2, elapsedMillis = 120_000),
                    completedSession(controller),
                )
            }
        }

    private fun addReviewSessionCards() {
        // Keep the simulated review clock independent of the audio playback dispatcher.
        updateDeckConfig(col.decks.selected()) { autoplay = false }
        addBasicNote("one")
        addBasicNote("two")
    }

    private fun TestScope.grade(
        reviewer: ReviewerFragment,
        rating: Rating,
        minutes: Long,
    ) {
        reviewer.viewModel.onShowAnswer()
        advanceUntilIdle()
        collectionTime.addM(minutes)
        reviewer.viewModel.answerCard(rating)
        advanceUntilIdle()
    }

    private fun completedSession(controller: ActivityController<CardViewerActivity>): ReviewSessionSummary {
        val result = shadowOf(controller.get())
        assertEquals(ReviewerFragment.RESULT_NO_MORE_CARDS, result.resultCode)
        return assertNotNull(ReviewSessionSummary.fromIntent(result.resultIntent), "Finished needs the session's reviews and time")
    }

    @Test
    fun `recreated WebView retains keyboard support`() =
        runTest {
            addBasicWithTypingNote("front", "back")
            withReviewer {
                val layout = binding.webViewLayout
                val original = assertIs<TypeAnswerWebView>(layout.getChildAt(0))
                layout.onRenderProcessGone(original)
                val replacement = assertIs<TypeAnswerWebView>(layout.getChildAt(0))
                assertNotSame(original, replacement)
                assertNotNull(shadowOf(replacement).getJavascriptInterface("AnkiDroidKeyboard"))
            }
        }

    @Test
    fun `images on the Card follow the image zoom setting`() =
        runTest {
            addBasicNote()
            targetContext.sharedPrefs().edit { putInt("imageZoom", 150) }

            withReviewer {
                val page = shadowOf(assertIs<WebView>(binding.webViewLayout.getChildAt(0))).lastLoadDataWithBaseURL.data
                assertContains(page, "img { zoom: 1.5 }")
            }
        }

    @Test
    fun `the study bar shows the toolbar actions chosen in settings`() =
        runTest {
            addBasicNote()
            ReviewerMenuRepository(targetContext.sharedPrefs()).setDisplayTypeActions(
                alwaysShowActions = listOf(ViewerAction.MARK, ViewerAction.TOGGLE_WHITEBOARD),
                menuOnlyActions = listOf(ViewerAction.CARD_INFO),
                disabledActions = listOf(ViewerAction.UNDO),
            )

            withReviewer {
                val menu = binding.reviewerMenuView
                assertTrue(assertNotNull(menu.findItem(ViewerAction.MARK.menuId)).requiresActionButton(), "mark in the bar")
                assertTrue(
                    assertNotNull(menu.findItem(ViewerAction.TOGGLE_WHITEBOARD.menuId)).requiresActionButton(),
                    "whiteboard in the bar",
                )
                assertFalse(assertNotNull(menu.findItem(ViewerAction.CARD_INFO.menuId)).requiresActionButton(), "Card info in the menu")
                assertNull(menu.findItem(ViewerAction.UNDO.menuId), "undo switched off")
            }
        }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a Flag and the mark show in the study bar, and the Card stays where it is`() =
        runTest {
            addBasicNote()
            Flag.RED.rename("Hard word")
            for (position in listOf(ToolbarPosition.TOP, ToolbarPosition.BOTTOM)) {
                Prefs.toolbarPosition = position
                withReviewer {
                    advanceRobolectricLooper()
                    compose.onNodeWithContentDescription("Default").assertIsDisplayed()
                    val card = binding.webViewContainer.bounds

                    flagAndMark(this)

                    compose.onNodeWithContentDescription("Hard word, marked, Default").assertIsDisplayed()
                    assertFalse(binding.flagIcon.isShown || binding.markIcon.isShown, "nothing is drawn over the Card")
                    assertEquals(card, binding.webViewContainer.bounds)

                    viewModel.executeAction(ViewerAction.UNSET_FLAG)
                    viewModel.executeAction(ViewerAction.MARK)
                    advanceUntilIdle()
                    advanceRobolectricLooper()

                    compose.onNodeWithContentDescription("Default").assertIsDisplayed()
                    assertEquals(card, binding.webViewContainer.bounds)
                }
            }
        }

    @Test
    fun `a Flag and a mark which the toolbar shows are not in the study bar twice`() =
        runTest {
            addBasicNote()
            showFlagAndMarkInToolbar()
            withReviewer {
                flagAndMark(this)

                compose.onNodeWithContentDescription("Default").assertIsDisplayed()
                assertFalse(binding.flagIcon.isShown || binding.markIcon.isShown)
            }
        }

    @Test
    fun `without a study bar the Flag and the mark are at the Card's corner`() =
        runTest {
            addBasicNote()
            Prefs.toolbarPosition = ToolbarPosition.NONE
            withReviewer {
                flagAndMark(this)
                assertTrue(binding.flagIcon.isShown && binding.markIcon.isShown)
            }
        }

    @Test
    fun `a Card Template that hides the study bar does not hide the Flag and the mark with it`() =
        runTest {
            addBasicNote()
            showFlagAndMarkInToolbar()
            withReviewer {
                flagAndMark(this)
                viewModel.cardTemplateFullscreenMode = FullScreenMode.BUTTONS_ONLY
                coverAndReturn(this)
                advanceRobolectricLooper()

                assertFalse(binding.studyBar.isVisible)
                assertTrue(binding.flagIcon.isShown && binding.markIcon.isShown)
            }
        }

    private fun showFlagAndMarkInToolbar() =
        ReviewerMenuRepository(targetContext.sharedPrefs()).setDisplayTypeActions(
            alwaysShowActions = listOf(ViewerAction.FLAG_MENU, ViewerAction.MARK),
            menuOnlyActions = emptyList(),
            disabledActions = emptyList(),
        )

    private fun TestScope.flagAndMark(reviewer: ReviewerFragment) {
        reviewer.viewModel.executeAction(ViewerAction.FLAG_RED)
        reviewer.viewModel.executeAction(ViewerAction.MARK)
        advanceUntilIdle()
        advanceRobolectricLooper()
    }

    private val View.bounds get() = Rect(left, top, right, bottom)

    @Test
    fun `the screen stays on while auto-advance is on`() =
        runTest {
            addBasicNote()
            withReviewer {
                fun isKeptOn() = requireActivity().window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
                assertFalse(isKeptOn())

                viewModel.executeAction(ViewerAction.TOGGLE_AUTO_ADVANCE)
                advanceUntilIdle()
                advanceRobolectricLooper()
                assertTrue(isKeptOn(), "auto-advance on")

                viewModel.executeAction(ViewerAction.TOGGLE_AUTO_ADVANCE)
                advanceUntilIdle()
                advanceRobolectricLooper()
                assertFalse(isKeptOn(), "auto-advance off")
            }
        }

    @Test
    fun `software rendering is applied to the study screen when enabled`() =
        runTest {
            addBasicNote()
            Prefs.useSoftwareRendering = true

            withReviewer {
                assertRenderingLayerType(View.LAYER_TYPE_SOFTWARE)
            }
        }

    @Test
    fun `software rendering is reapplied after the WebView is recreated`() =
        runTest {
            addBasicNote()
            Prefs.useSoftwareRendering = true

            withReviewer {
                val webViewLayout = binding.webViewLayout
                val originalWebView = assertIs<WebView>(webViewLayout.getChildAt(0))
                webViewLayout.onRenderProcessGone(originalWebView)

                assertNotSame(originalWebView, webViewLayout.getChildAt(0))
                assertRenderingLayerType(View.LAYER_TYPE_SOFTWARE)
            }
        }

    @Test
    fun `card WebView uses the theme background before the card loads`() =
        runTest {
            addBasicNote()
            RuntimeEnvironment.setQualifiers("+night")
            PrefsRepository(targetContext).apply {
                appTheme = AppTheme.NIGHT
                nightTheme = NightTheme.DARK
            }

            withReviewer {
                val background = ThemeUtils.getThemeAttrColor(requireContext(), com.ichi2.anki.common.android.R.attr.foundationStudyCanvas)
                val webViewLayout = binding.webViewLayout
                assertEquals(background, shadowOf(assertIs<WebView>(webViewLayout.getChildAt(0))).backgroundColor, "card WebView")

                webViewLayout.onRenderProcessGone(assertIs<WebView>(webViewLayout.getChildAt(0)))
                assertEquals(background, shadowOf(assertIs<WebView>(webViewLayout.getChildAt(0))).backgroundColor, "recreated WebView")
            }
        }

    @Test
    fun `default rendering is preserved when software rendering is disabled`() =
        runTest {
            addBasicNote()
            Prefs.useSoftwareRendering = false

            withReviewer {
                assertRenderingLayerType(View.LAYER_TYPE_NONE)
            }
        }

    @Test
    fun `default rendering is preserved when the rendering preference is unset`() =
        runTest {
            addBasicNote()
            Prefs.sharedPrefs.edit {
                remove(Prefs.key(R.string.disable_hardware_render_key))
            }

            withReviewer {
                assertRenderingLayerType(View.LAYER_TYPE_NONE)
            }
        }

    @Test
    fun `nosuggest supports Done`() =
        runTest {
            targetContext.sharedPrefs().edit { putBoolean("useInputTag", false) }
            col.addNoSuggestNote()
            withReviewer {
                val field = binding.typeAnswerEditText
                assertTrue(field.onCheckIsTextEditor())
                assertNotEquals(InputType.TYPE_NULL, field.inputType)
                val info = EditorInfo()
                val connection = field.createInputConnection(info)
                assertEquals(InputType.TYPE_NULL, info.inputType)

                connection.performEditorAction(EditorInfo.IME_ACTION_DONE)
                advanceUntilIdle()
                assertTrue(viewModel.showingAnswer.value)
            }
        }

    @Test
    fun `an answer typed in Chinese is compared, even while the keyboard is still composing it`() = checkTypedAnswer("熟悉", composing = true)

    @Test
    fun `an answer typed in Japanese is compared`() = checkTypedAnswer("勉強する", composing = false)

    @Test
    fun `Enter while composing in Chinese or Japanese does not show the answer, and shows it once committed`() =
        runTest {
            targetContext.sharedPrefs().edit { putBoolean("useInputTag", false) }
            addBasicWithTypingNote("question", "勉強")
            withReviewer {
                assertTrue(binding.typeAnswerContainer.isVisible)
                val field = binding.typeAnswerEditText
                assertEquals(getString(R.string.polish_study_type_answer_hint), field.hint?.toString())
                val connection = field.createInputConnection()

                // IME is actively composing Japanese kana: Enter must NOT submit.
                connection.setComposingText("べんきょう", 1)
                field.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                field.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                advanceUntilIdle()
                assertFalse(viewModel.showingAnswer.value, "Enter while composing must not reveal the answer")

                // Once IME commits the text, Enter reveals the answer and folds the field away.
                connection.commitText("勉強", 1)
                field.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                field.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                advanceUntilIdle()
                assertTrue(viewModel.showingAnswer.value, "Enter after committing composition reveals the answer")
                assertFalse(binding.typeAnswerContainer.isVisible, "Typed answer field folds away on reveal")
            }
        }

    @Test
    fun `IME_ACTION_DONE still reveals answer after a composing Enter without ACTION_UP`() =
        runTest {
            targetContext.sharedPrefs().edit { putBoolean("useInputTag", false) }
            addBasicWithTypingNote("question", "勉強")
            withReviewer {
                val field = binding.typeAnswerEditText
                val connection = field.createInputConnection()

                // Composing Enter DOWN arrives without a matching UP (e.g. IME swallowed UP).
                connection.setComposingText("べんきょう", 1)
                field.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                advanceUntilIdle()
                assertFalse(viewModel.showingAnswer.value)

                // Soft keyboard Done (event == null) must clear the latch and reveal the answer.
                connection.commitText("勉強", 1)
                connection.performEditorAction(EditorInfo.IME_ACTION_DONE)
                advanceUntilIdle()
                assertTrue(viewModel.showingAnswer.value, "Soft IME_ACTION_DONE must not stay blocked")
            }
        }

    /** Types [answer] with an input method as a person would, presses Done and reads the comparison */
    private fun checkTypedAnswer(
        answer: String,
        composing: Boolean,
    ) = runTest {
        targetContext.sharedPrefs().edit { putBoolean("useInputTag", false) }
        addBasicWithTypingNote("question", answer)
        withReviewer {
            assertTrue(binding.typeAnswerContainer.isVisible)
            val connection = binding.typeAnswerEditText.createInputConnection()

            // an input method first composes the reading, then converts it
            connection.setComposingText("x", 1)
            connection.setComposingText(answer, 1)
            if (!composing) connection.finishComposingText()
            viewModel.eval.filter { it.startsWith("_showAnswer(") }.test {
                connection.performEditorAction(EditorInfo.IME_ACTION_DONE)
                advanceUntilIdle()
                val html = JSONTokener(awaitItem().removePrefix("_showAnswer(")).nextValue() as String
                assertEquals(answer, Jsoup.parse(html).select(".typeGood").text(), "the typed answer matches: $html")
                cancelAndIgnoreRemainingEvents()
            }
            assertTrue(viewModel.showingAnswer.value)
        }
    }

    @Test
    fun `an answer typed in the Card's own field keeps its quotes and tags`() =
        runTest {
            val answer = """a"b <i> c\d"""
            targetContext.sharedPrefs().edit { putBoolean("useInputTag", true) }
            addBasicWithTypingNote("question", answer.htmlEncode())
            withReviewer {
                viewModel.eval.filter { it.startsWith("_showAnswer(") }.test {
                    viewModel.onShowAnswer()
                    runCurrent()
                    val webView = shadowOf(assertIs<WebView>(binding.webViewLayout.getChildAt(0)))
                    assertContains(webView.lastEvaluatedJavascript, "typeans")
                    // evaluateJavascript() hands back the value as JSON
                    webView.lastEvaluatedJavascriptCallback.onReceiveValue(Json.encodeToString(answer))
                    advanceUntilIdle()

                    val html = JSONTokener(awaitItem().removePrefix("_showAnswer(")).nextValue() as String
                    assertEquals(answer, Jsoup.parse(html).select(".typeGood").text(), "the typed answer matches: $html")
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    @Config(shadows = [RecordingInputMethodManager::class])
    fun `nosuggest resets for the next typing card`() =
        runTest {
            targetContext.sharedPrefs().edit { putBoolean("useInputTag", false) }
            val noSuggestCard = col.addNoSuggestNote().firstCard()
            val normalCard = addBasicWithTypingNote("Normal question", "Answer").firstCard()
            withReviewer {
                val field = binding.typeAnswerEditText
                val originalInputType = field.inputType
                val inputMethodManager = Shadow.extract<RecordingInputMethodManager>(field.context.getSystemService<InputMethodManager>())
                assertEquals(noSuggestCard.id, viewModel.getCardId())
                assertTrue(field.onCheckIsTextEditor())
                assertNotEquals(InputType.TYPE_NULL, field.inputType)
                val noSuggestInfo = EditorInfo()
                field.createInputConnection(noSuggestInfo)
                assertEquals(InputType.TYPE_NULL, noSuggestInfo.inputType)

                viewModel.onShowAnswer()
                advanceUntilIdle()
                assertTrue(viewModel.showingAnswer.value)

                inputMethodManager.restartedViews.clear()
                viewModel.answerCard(Rating.EASY)
                advanceUntilIdle()
                assertEquals(normalCard.id, viewModel.getCardId())
                assertContains(inputMethodManager.restartedViews, field)
                assertTrue(field.onCheckIsTextEditor())
                assertEquals(originalInputType, field.inputType)
                val normalInfo = EditorInfo()
                field.createInputConnection(normalInfo)
                assertEquals(originalInputType, normalInfo.inputType)
            }
        }

    @Test
    fun `shaking does not stack set due date dialogs`() = assertShakeDoesNotStackDialogs(ViewerAction.RESCHEDULE_NOTE)

    @Test
    fun `shaking does not stack edit tags dialogs`() = assertShakeDoesNotStackDialogs(ViewerAction.TAG)

    @Test
    fun `repeated set due date actions preserve the open dialog`() =
        runTest {
            val cardId = addBasicNote().firstCard().id
            withReviewer {
                viewModel.executeAction(ViewerAction.RESCHEDULE_NOTE)
                advanceUntilIdle()
                advanceRobolectricLooper()
                val dialog = assertIs<SetDueDateDialog>(currentDialog)
                val input = compose.onNode(hasSetTextAction())
                input.performTextReplacement("12")
                val backStackCount = parentFragmentManager.backStackEntryCount

                repeat(3) {
                    viewModel.executeAction(ViewerAction.RESCHEDULE_NOTE)
                }
                advanceUntilIdle()
                advanceRobolectricLooper()

                assertSame(dialog, currentDialog)
                assertEquals(backStackCount, parentFragmentManager.backStackEntryCount)
                input.assertTextContains("12")
                assertEquals(listOf(cardId), dialog.cardIds)
            }
        }

    @Test
    fun `repeated edit tags actions preserve unconfirmed selections`() =
        runTest {
            addBasicNote()
            withReviewer {
                val dialog = openEditTags(this)
                dialog.addTag("unconfirmed")
                advanceUntilIdle()
                val tags = dialog.viewModel.tags.await()
                assertTrue(tags.isChecked("unconfirmed"))
                val backStackCount = parentFragmentManager.backStackEntryCount

                repeat(3) {
                    viewModel.executeAction(ViewerAction.TAG)
                }
                advanceUntilIdle()
                advanceRobolectricLooper()

                assertSame(dialog, currentDialog)
                assertEquals(backStackCount, parentFragmentManager.backStackEntryCount)
                assertTrue(tags.isChecked("unconfirmed"))
            }
        }

    @Test
    fun `edit tags can reopen after dismissal without unconfirmed selections`() =
        runTest {
            addBasicNote()
            withReviewer {
                val dialog = openEditTags(this)
                dialog.addTag("unconfirmed")
                advanceUntilIdle()
                val tags = dialog.viewModel.tags.await()
                assertTrue(tags.isChecked("unconfirmed"))

                dialog.dismiss()
                advanceRobolectricLooper()
                assertNull(currentDialog)

                val reopenedDialog = openEditTags(this)
                assertNotSame(dialog, reopenedDialog)
                assertTrue(reopenedDialog.requireDialog().isShowing)
                val reopenedTags = reopenedDialog.viewModel.tags.await()
                assertFalse(reopenedTags.isChecked("unconfirmed"))
            }
        }

    @Test
    fun `Reset progress is for the Card it was asked for, even if the next one came up meanwhile`() =
        runTest {
            addReviewCards()
            withReviewer {
                val (asked, next) = openResetProgressAndRate(this)
                confirmResetProgress(this)

                assertEquals(CardType.New, col.getCard(asked).type, "the Card it was asked for")
                assertEquals(CardType.Rev, col.getCard(next).type, "the Card which came up")
            }
        }

    @Test
    fun `Reset progress is still for the Card it was asked for after process death`() =
        runTest {
            addReviewCards()
            val intent = ReviewerFragment.getIntent(targetContext)
            lateinit var cards: Pair<CardId, CardId>
            val state =
                Robolectric.buildActivity(CardViewerActivity::class.java, intent).use { controller ->
                    controller.setup().windowFocusChanged(true)
                    advanceUntilIdle()
                    val reviewer = controller.get().fragment as ReviewerFragment
                    reviewer.viewModel.onPageFinished(false)
                    advanceUntilIdle()
                    cards = openResetProgressAndRate(reviewer)
                    controller.saveState().parcelledCopy(CardViewerActivity::class.java.classLoader)
                }

            Robolectric.buildActivity(CardViewerActivity::class.java, intent).use { controller ->
                controller.setup(state).windowFocusChanged(true)
                advanceUntilIdle()
                val reviewer = controller.get().fragment as ReviewerFragment
                reviewer.viewModel.onPageFinished(true)
                advanceUntilIdle()
                assertIs<ForgetCardsDialog>(reviewer.currentDialog)
                confirmResetProgress(reviewer)
            }

            assertEquals(CardType.New, col.getCard(cards.first).type, "the Card it was asked for")
            assertEquals(CardType.Rev, col.getCard(cards.second).type, "the Card which came up")
        }

    private fun addReviewCards() =
        repeat(2) {
            addBasicNote("$it").firstCard().update {
                type = CardType.Rev
                queue = QueueType.Rev
                due = 0
                ivl = 10
                factor = 2500
            }
        }

    /** @return the Card the dialog was opened for, which has a Rating now, and the one which came up behind the dialog */
    private suspend fun TestScope.openResetProgressAndRate(reviewer: ReviewerFragment): Pair<CardId, CardId> {
        val asked = reviewer.viewModel.getCardId()
        reviewer.viewModel.executeAction(ViewerAction.RESET_PROGRESS)
        advanceUntilIdle()
        advanceRobolectricLooper()
        assertIs<ForgetCardsDialog>(reviewer.currentDialog)
        reviewer.viewModel.onShowAnswer()
        advanceUntilIdle()
        reviewer.viewModel.answerCard(Rating.GOOD)
        advanceUntilIdle()
        val next = reviewer.viewModel.getCardId()
        assertNotEquals(asked, next)
        return asked to next
    }

    private fun TestScope.confirmResetProgress(reviewer: ReviewerFragment) {
        reviewer.parentFragmentManager.setFragmentResult(ForgetCardsDialog.REQUEST_KEY_FORGET, Bundle())
        advanceUntilIdle()
        advanceRobolectricLooper()
    }

    @Test
    fun `Auto Advance waits while something is in front of the study screen`() =
        runTest {
            withAutoAdvance { controller ->
                controller.windowFocusChanged(false)
                advanceTimeBy(60.seconds)
                assertFalse(viewModel.showingAnswer.value, "nothing happens behind a dialog")

                controller.windowFocusChanged(true)
                advanceTimeBy(4.seconds)
                assertFalse(viewModel.showingAnswer.value, "the wait starts again")
                advanceTimeBy(2.seconds)
                assertTrue(viewModel.showingAnswer.value)
            }
        }

    @Test
    fun `Auto Advance goes on after a menu which opened another screen`() =
        runTest {
            withAutoAdvance { controller ->
                // the menu closes only when the other screen has taken this one's view away
                controller.windowFocusChanged(false)
                coverAndReturn(this) { controller.windowFocusChanged(true) }
                viewModel.isPageLoaded = true
                viewModel.onPageFinished(true)
                advanceTimeBy(6.seconds)

                assertTrue(viewModel.showingAnswer.value)
            }
        }

    /** Shows a question, which turns over after 5 seconds */
    private suspend fun TestScope.withAutoAdvance(block: suspend ReviewerFragment.(ActivityController<CardViewerActivity>) -> Unit) {
        updateDeckConfig(col.decks.selected()) {
            autoplay = false
            secondsToShowQuestion = 5.0
        }
        addBasicNote()
        withReviewer { controller ->
            viewModel.isPageLoaded = true
            viewModel.executeAction(ViewerAction.TOGGLE_AUTO_ADVANCE)
            runCurrent()
            assertFalse(viewModel.showingAnswer.value)
            block(controller)
        }
    }

    /** Does what the navigation does when another screen covers [reviewer] */
    private fun TestScope.coverAndReturn(
        reviewer: ReviewerFragment,
        whileCovered: () -> Unit = {},
    ) {
        reviewer.parentFragmentManager.commitNow { setMaxLifecycle(reviewer, Lifecycle.State.CREATED) }
        assertNull(reviewer.view)
        whileCovered()
        reviewer.parentFragmentManager.commitNow { setMaxLifecycle(reviewer, Lifecycle.State.RESUMED) }
        assertNotNull(reviewer.view)
        runCurrent()
    }

    @Test
    fun `the menu of a view which was covered is not kept up to date`() =
        runTest {
            addBasicNote()
            withReviewer {
                advanceRobolectricLooper()
                val collectors = viewModel.undoLabelFlow.subscriptionCount.value
                assertNotEquals(0, collectors)

                repeat(2) { coverAndReturn(this) }
                advanceRobolectricLooper()

                assertEquals(collectors, viewModel.undoLabelFlow.subscriptionCount.value)
            }
        }

    @Test
    fun `shake reaches the study screen while the whiteboard is hidden`() =
        runTest {
            val cardId = addBasicNote().firstCard().id
            bindToStudyScreenAndWhiteboard(ReviewerBinding.fromGesture(Gesture.SHAKE))
            withReviewer {
                hideWhiteboard(this)
                hearShake()
                advanceUntilIdle()
                advanceRobolectricLooper()
                assertEquals(listOf(cardId), assertIs<SetDueDateDialog>(currentDialog).cardIds)
            }
        }

    @Test
    fun `key press reaches the study screen while the whiteboard is hidden`() =
        runTest {
            val cardId = addBasicNote().firstCard().id
            bindToStudyScreenAndWhiteboard(ReviewerBinding(Binding.KeyCode(KeyEvent.KEYCODE_F5), CardSide.BOTH))
            withReviewer {
                hideWhiteboard(this)
                dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F5))
                advanceUntilIdle()
                advanceRobolectricLooper()
                assertEquals(listOf(cardId), assertIs<SetDueDateDialog>(currentDialog).cardIds)
            }
        }

    @Test
    fun `the whiteboard's drawing can be saved as an image`() =
        runTest {
            addBasicNote()
            StudyScreenRepository().isWhiteboardEnabled = true
            withReviewer {
                advanceRobolectricLooper()
                val whiteboard = assertIs<WhiteboardFragment>(childFragmentManager.findFragmentByTag(WhiteboardFragment::class.jvmName))
                whiteboard.viewModel.addPath(Path().apply { lineTo(10f, 10f) })

                whiteboard.onMenuItemClick(whiteboard.overflowMenu().findItem(R.id.action_save_whiteboard))
                // the image is written away from the main thread
                // (idle only what is due: running every task would also time the snackbar out)
                repeat(100) {
                    advanceUntilIdle()
                    shadowOf(Looper.getMainLooper()).idle()
                    if (snackbarText != null) return@repeat
                    Thread.sleep(20)
                }

                val saved = targetContext.getString(CommonString.white_board_image_saved, "")
                assertTrue(snackbarText.orEmpty().startsWith(saved), "said: $snackbarText (${whiteboard.whiteboardView.width})")
            }
        }

    @Test
    fun `a hidden whiteboard drawing stays hidden for the Deck`() =
        runTest {
            MetaDB.resetDB(targetContext)
            addBasicNote()
            StudyScreenRepository().isWhiteboardEnabled = true
            withReviewer {
                advanceRobolectricLooper()
                val whiteboard = assertIs<WhiteboardFragment>(childFragmentManager.findFragmentByTag(WhiteboardFragment::class.jvmName))
                whiteboard.onMenuItemClick(whiteboard.overflowMenu().findItem(R.id.action_toggle_drawing))
                advanceUntilIdle()
                advanceRobolectricLooper()
            }
            withReviewer {
                advanceUntilIdle()
                advanceRobolectricLooper()
                val whiteboard = assertIs<WhiteboardFragment>(childFragmentManager.findFragmentByTag(WhiteboardFragment::class.jvmName))
                assertFalse(whiteboard.whiteboardView.isVisible, "the drawing is still hidden")
            }
        }

    @Test
    fun `with the study bar hidden, rating shows a snackbar with Undo and leech messages stay until the next answer`() =
        runTest {
            val previousToolbar = Prefs.toolbarPosition
            Prefs.toolbarPosition = ToolbarPosition.NONE
            try {
                updateDeckConfig(col.decks.selected()) { autoplay = false }
                val first = addBasicNote("one").firstCard()
                addBasicNote("two")
                withReviewer {
                    assertFalse(binding.studyBar.isVisible)
                    viewModel.onShowAnswer()
                    advanceUntilIdle()
                    viewModel.answerCard(Rating.GOOD)
                    runCurrent()
                    shadowOf(Looper.getMainLooper()).idle()

                    val shown = assertNotNull(snackbarText, "Rating feedback snackbar should show when study bar is hidden")
                    assertContains(shown, "Good")
                    val action =
                        assertNotNull(
                            requireActivity().findViewById<android.widget.Button>(com.google.android.material.R.id.snackbar_action),
                            "Rating snackbar should offer Undo",
                        )
                    assertTrue(action.isVisible)
                    action.performClick()
                    runCurrent()
                    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
                    assertEquals(0, col.getCard(first.id).reps, "tapping snackbar Undo must undo the Rating")
                    advanceUntilIdle()
                    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))

                    // A leech warning stays until the next answer rather than timing out after 2.5 seconds.
                    editPreferences { putBoolean(targetContext.getString(R.string.show_answer_feedback_key), false) }
                    viewModel.studyBarNotices.showMessage("Card was a leech.", isLeech = true)
                    runCurrent()
                    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
                    assertEquals("Card was a leech.", snackbarText)

                    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(10))
                    assertEquals("Card was a leech.", snackbarText, "leech snackbar must stay until the next answer")

                    viewModel.onShowAnswer()
                    advanceUntilIdle()
                    viewModel.answerCard(Rating.EASY)
                    runCurrent()
                    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
                    assertNull(snackbarText, "next answer dismisses the leech snackbar")
                }
            } finally {
                Prefs.toolbarPosition = previousToolbar
            }
        }

    private fun bindToStudyScreenAndWhiteboard(binding: ReviewerBinding) {
        val bindings = listOf(binding).toPreferenceString()
        targetContext.sharedPrefs().edit {
            putString(ViewerAction.RESCHEDULE_NOTE.preferenceKey, bindings)
            putString(WhiteboardAction.CLEAR.preferenceKey, bindings)
        }
        StudyScreenRepository().isWhiteboardEnabled = true
    }

    private fun TestScope.hideWhiteboard(reviewer: ReviewerFragment) {
        advanceRobolectricLooper()
        val whiteboard =
            assertIs<WhiteboardFragment>(reviewer.childFragmentManager.findFragmentByTag(WhiteboardFragment::class.jvmName))
        reviewer.viewModel.whiteboardEnabledFlow.value = false
        advanceUntilIdle()
        advanceRobolectricLooper()
        assertTrue(whiteboard.isHidden)
    }

    private fun ReviewerFragment.assertRenderingLayerType(expected: Int) {
        assertEquals(expected, requireView().layerType, "study screen root")
        assertEquals(expected, binding.backButton.layerType, "toolbar button")
        assertEquals(expected, binding.answerArea.layerType, "answer buttons")
        assertEquals(expected, assertIs<WebView>(binding.webViewLayout.getChildAt(0)).layerType, "card WebView")
    }

    private suspend fun TestScope.openEditTags(reviewer: ReviewerFragment): TagsDialog {
        reviewer.viewModel.executeAction(ViewerAction.TAG)
        advanceUntilIdle()
        advanceRobolectricLooper()
        return assertIs<TagsDialog>(reviewer.currentDialog)
    }

    private fun assertShakeDoesNotStackDialogs(action: ViewerAction) =
        runTest {
            addBasicNote()
            targetContext.sharedPrefs().edit {
                putString(action.preferenceKey, listOf(ReviewerBinding.fromGesture(Gesture.SHAKE)).toPreferenceString())
            }

            withReviewer { controller ->
                fun shake() {
                    hearShake()
                    advanceUntilIdle()
                    advanceRobolectricLooper()
                }

                shake()
                val dialog = assertNotNull(currentDialog)
                assertTrue(dialog.requireDialog().isShowing)
                val backStackCount = parentFragmentManager.backStackEntryCount

                // Android transfers window focus to the dialog while the reviewer remains resumed.
                controller.windowFocusChanged(false)
                repeat(3) { shake() }
                assertSame(dialog, currentDialog)
                assertEquals(backStackCount, parentFragmentManager.backStackEntryCount)

                dialog.dismiss()
                advanceRobolectricLooper()
                assertNull(currentDialog)
                controller.windowFocusChanged(true)

                shake()
                val reopenedDialog = assertNotNull(currentDialog)
                assertNotSame(dialog, reopenedDialog)
                assertTrue(reopenedDialog.requireDialog().isShowing)
            }
        }

    private val ReviewerFragment.currentDialog: DialogFragment?
        get() = parentFragmentManager.findFragmentByTag(DIALOG_FRAGMENT_TAG) as DialogFragment?

    private suspend fun TestScope.withReviewer(block: suspend ReviewerFragment.(ActivityController<CardViewerActivity>) -> Unit) {
        val intent = ReviewerFragment.getIntent(targetContext)
        Robolectric.buildActivity(CardViewerActivity::class.java, intent).use { controller ->
            controller.setup().windowFocusChanged(true)
            advanceUntilIdle()
            val reviewer = controller.get().fragment as ReviewerFragment
            reviewer.viewModel.onPageFinished(false)
            advanceUntilIdle()
            reviewer.block(controller)
        }
    }
}
