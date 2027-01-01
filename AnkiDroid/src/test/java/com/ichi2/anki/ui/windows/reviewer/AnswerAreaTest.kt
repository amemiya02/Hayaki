// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki.ui.windows.reviewer

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.Prefs
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.preview.AnkiDroidPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class AnswerAreaTest : RobolectricTest() {
    @get:Rule
    val composeRule = createComposeRule()

    private val showAnswer get() = targetContext.getString(CommonR.string.show_answer)
    private val again get() = targetContext.getString(CommonR.string.ease_button_again)
    private val hard get() = targetContext.getString(CommonR.string.ease_button_hard)
    private val good get() = targetContext.getString(CommonR.string.ease_button_good)
    private val easy get() = targetContext.getString(CommonR.string.ease_button_easy)

    private fun setAnswerArea(
        isAnswerShown: Boolean,
        nextTimes: AnswerButtonsNextTime? = null,
        showHardAndEasyButtons: Boolean = true,
        onRatingClicked: (Rating) -> Unit = {},
        onShowAnswerClicked: () -> Unit = {},
    ) {
        composeRule.setContent {
            AnkiDroidTheme {
                AnswerArea(
                    isAnswerShown = isAnswerShown,
                    nextTimes = nextTimes,
                    onRatingClicked = onRatingClicked,
                    onShowAnswerClicked = onShowAnswerClicked,
                    showHardAndEasyButtons = showHardAndEasyButtons,
                )
            }
        }
    }

    @Test
    fun `four ratings reflow into reading order at double text size`() {
        var revealed by mutableStateOf(false)
        val ratings = mutableListOf<Rating>()
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                AnkiDroidTheme {
                    Box(Modifier.width(320.dp)) {
                        AnswerArea(
                            isAnswerShown = revealed,
                            nextTimes = AnswerButtonsNextTime(again = "<1m", hard = "6m", good = "10m", easy = "4d"),
                            onRatingClicked = { ratings += it },
                            onShowAnswerClicked = { revealed = true },
                        )
                    }
                }
            }
        }

        val reveal = composeRule.onNodeWithText(showAnswer)
        val revealBounds = reveal.getUnclippedBoundsInRoot()
        assertTrue(revealBounds.right - revealBounds.left >= 48.dp && revealBounds.bottom - revealBounds.top >= 48.dp)
        reveal.performTouchInput { click() }

        val actions = listOf("<1m\n$again", "6m\n$hard", "10m\n$good", "4d\n$easy").map { composeRule.onNodeWithText(it) }
        val (againBounds, hardBounds, goodBounds, easyBounds) =
            actions.map { action ->
                action.assertIsDisplayed()
                action.getUnclippedBoundsInRoot().also {
                    assertTrue(it.right - it.left >= 48.dp && it.bottom - it.top >= 48.dp)
                }
            }
        assertEquals(againBounds.top, hardBounds.top)
        assertTrue(againBounds.right <= hardBounds.left)
        assertTrue(goodBounds.top >= againBounds.bottom, "Good and Easy must be in the second row")
        assertEquals(goodBounds.top, easyBounds.top)
        assertTrue(goodBounds.right <= easyBounds.left)
        assertTrue(revealBounds.top >= againBounds.bottom, "Show answer takes the place of the second row")
        assertEquals(revealBounds.bottom, goodBounds.bottom)
        actions[2].performTouchInput { click() }
        assertEquals(listOf(Rating.GOOD), ratings)
    }

    @Test
    fun `a rating keeps its size when pressed with Remove animations enabled`() {
        Prefs.sharedPrefs.edit { putBoolean(Prefs.key(R.string.safe_display_key), true) }
        setAnswerArea(isAnswerShown = true)
        val button = composeRule.onNodeWithText(good)
        val restingBounds = button.fetchSemanticsNode().boundsInRoot

        button.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(200)

        assertEquals(restingBounds, button.fetchSemanticsNode().boundsInRoot)
        button.performTouchInput { cancel() }
    }

    @Test
    fun `clicking show answer button calls onShowAnswerClicked`() {
        var clicks = 0
        setAnswerArea(isAnswerShown = false, onShowAnswerClicked = { clicks++ })

        composeRule.onNodeWithText(showAnswer).performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun `clicking rating buttons calls onRatingClicked with correct rating`() {
        val ratings = mutableListOf<Rating>()
        setAnswerArea(isAnswerShown = true, onRatingClicked = { ratings += it })

        listOf(again, hard, good, easy).forEach { composeRule.onNodeWithText(it).performClick() }

        assertEquals(listOf(Rating.AGAIN, Rating.HARD, Rating.GOOD, Rating.EASY), ratings)
    }

    @Test
    fun `showing the answer shows rating buttons and hides show answer button`() {
        setAnswerArea(isAnswerShown = true)

        composeRule.onNodeWithText(showAnswer).assertIsNotDisplayed()
        listOf(again, hard, good, easy).forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test
    fun `showing the question hides rating buttons and shows show answer button`() {
        setAnswerArea(isAnswerShown = false)

        composeRule.onNodeWithText(showAnswer).assertIsDisplayed()
        listOf(again, hard, good, easy).forEach { composeRule.onNodeWithText(it).assertIsNotDisplayed() }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `Show answer has the label size of the Ratings, and ends where they end`() {
        var isAnswerShown by mutableStateOf(false)
        composeRule.setContent {
            AnkiDroidTheme {
                AnswerArea(
                    isAnswerShown = isAnswerShown,
                    nextTimes = null,
                    onRatingClicked = {},
                    onShowAnswerClicked = {},
                )
            }
        }
        val showAnswerBounds = composeRule.onNodeWithText(showAnswer).getUnclippedBoundsInRoot()
        val label = labelSize(showAnswer)

        isAnswerShown = true

        val rating = composeRule.onNodeWithText(good)
        assertEquals(64.dp, showAnswerBounds.bottom - showAnswerBounds.top)
        assertEquals(rating.getUnclippedBoundsInRoot().bottom, showAnswerBounds.bottom)
        assertEquals(labelSize(good), label)
    }

    @Test
    @Config(qualifiers = "xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.O)
    fun `Show answer and the Ratings have corners of 16dp`() {
        var isAnswerShown by mutableStateOf(false)
        var primary = Color.Unspecified
        var againTint = Color.Unspecified
        composeRule.setContent {
            // the test's activity has no Hayaki Theme, and without one the buttons are transparent
            AnkiDroidPreview {
                primary = MaterialTheme.foundation.colors.primary
                againTint = LocalHayakiSignals.current.learningTint
                AnswerArea(
                    isAnswerShown = isAnswerShown,
                    nextTimes = null,
                    onRatingClicked = {},
                    onShowAnswerClicked = {},
                )
            }
        }
        assertCornersOf16dp(showAnswer, primary)

        isAnswerShown = true

        // not Good, which has a border in another colour
        assertCornersOf16dp(again, againTint)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun assertCornersOf16dp(
        text: String,
        color: Color,
    ) {
        val button = composeRule.onNodeWithText(text).captureToImage().toPixelMap()

        /** Whether each of the four corners is filled at [inset] pixels from both of its edges */
        fun cornersFilledAt(inset: Int) =
            listOf(inset, button.width - 1 - inset).flatMap { x ->
                listOf(inset, button.height - 1 - inset).map { y -> button[x, y].toArgb() == color.toArgb() }
            }

        // on the diagonal, a corner of 16dp cuts off 4.7dp; one of 12dp cuts off 3.5dp, and one of 20dp 5.9dp
        val (outside, inside) = with(composeRule.density) { 4.dp.roundToPx() to 5.dp.roundToPx() }
        assertEquals(color.toArgb(), button[button.width / 2, inside].toArgb(), "$text is not in the picture")
        assertEquals(List(4) { false }, cornersFilledAt(outside), "$text has corners smaller than 16dp")
        assertEquals(List(4) { true }, cornersFilledAt(inside), "$text has corners larger than 16dp")
    }

    private fun labelSize(text: String): TextUnit {
        val results = mutableListOf<TextLayoutResult>()
        val label = composeRule.onNodeWithText(text, useUnmergedTree = true)
        label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        return layout.layoutInput.style.fontSize
    }

    @Test
    fun `toggling the answer state swaps the visible buttons`() {
        var isAnswerShown by mutableStateOf(false)
        composeRule.setContent {
            AnkiDroidTheme {
                AnswerArea(
                    isAnswerShown = isAnswerShown,
                    nextTimes = null,
                    onRatingClicked = {},
                    onShowAnswerClicked = {},
                )
            }
        }

        isAnswerShown = true

        composeRule.onNodeWithText(showAnswer).assertIsNotDisplayed()
        composeRule.onNodeWithText(good).assertIsDisplayed()
    }

    @Test
    fun `hard and easy buttons can be hidden`() {
        val ratings = mutableListOf<Rating>()
        setAnswerArea(isAnswerShown = true, showHardAndEasyButtons = false, onRatingClicked = { ratings += it })

        composeRule.onNodeWithText(hard).assertDoesNotExist()
        composeRule.onNodeWithText(easy).assertDoesNotExist()
        composeRule.onNodeWithText(again).assertIsDisplayed()
        composeRule.onNodeWithText(good).assertIsDisplayed().performTouchInput { click() }
        assertEquals(listOf(Rating.GOOD), ratings)
    }

    @Test
    fun `next times are shown above the ease names`() {
        val nextTimes = AnswerButtonsNextTime(again = "<1m", hard = "6m", good = "10m", easy = "4d")
        setAnswerArea(isAnswerShown = true, nextTimes = nextTimes)

        composeRule.onNodeWithText("<1m\n$again").assertIsDisplayed()
        composeRule.onNodeWithText("6m\n$hard").assertIsDisplayed()
        composeRule.onNodeWithText("10m\n$good").assertIsDisplayed()
        composeRule.onNodeWithText("4d\n$easy").assertIsDisplayed()
    }

    @Test
    fun `buttons height percentage scales the answer area height`() {
        var percentage by mutableIntStateOf(100)
        composeRule.setContent {
            AnkiDroidTheme {
                AnswerArea(
                    isAnswerShown = true,
                    nextTimes = null,
                    onRatingClicked = {},
                    onShowAnswerClicked = {},
                    modifier = Modifier.testTag("answer_area"),
                    buttonsHeightPercentage = percentage,
                )
            }
        }
        val node = composeRule.onNodeWithTag("answer_area")
        val defaultHeight = node.fetchSemanticsNode().size.height
        assertTrue(defaultHeight > 0)

        percentage = 200

        assertEquals(defaultHeight * 2, node.fetchSemanticsNode().size.height)
    }

    @Test
    fun `with a minimum press time, Show answer needs a press that long`() {
        var shown = 0
        var hints = 0
        composeRule.setContent {
            AnkiDroidTheme {
                AnswerArea(
                    isAnswerShown = false,
                    nextTimes = null,
                    onRatingClicked = {},
                    onShowAnswerClicked = { shown++ },
                    onShowAnswerPressTooShort = { hints++ },
                    showAnswerMinimumPressMs = 500,
                )
            }
        }
        val button = composeRule.onNodeWithText(showAnswer)

        button.performTouchInput { click() }
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(0, shown, "a tap does not show the answer")
        assertEquals(1, hints, "a tap says why nothing happened")

        button.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(600)
        assertEquals(1, shown, "a press held for the minimum time shows the answer")
        button.performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(100)
        assertEquals(1, shown)
        assertEquals(1, hints, "releasing after the answer showed is not a tap")
    }

    @Test
    fun `a screen reader can show the answer with a saved minimum press time`() {
        Prefs.sharedPrefs.edit { putInt(Prefs.key(R.string.pref_card_minimal_click_time), 500) }
        var shown = 0
        var hints = 0
        composeRule.setContent {
            AnkiDroidTheme {
                AnswerArea(
                    isAnswerShown = false,
                    nextTimes = null,
                    onRatingClicked = {},
                    onShowAnswerClicked = { shown++ },
                    onShowAnswerPressTooShort = { hints++ },
                    showAnswerMinimumPressMs = Prefs.showAnswerMinimumPressMs,
                )
            }
        }

        composeRule.onNodeWithText(showAnswer).performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(1, shown)
        assertEquals(0, hints)
    }

    @Test
    fun `a second press within the double tap interval is ignored`() {
        var isAnswerShown by mutableStateOf(false)
        val presses = mutableListOf<String>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AnkiDroidTheme {
                AnswerArea(
                    isAnswerShown = isAnswerShown,
                    nextTimes = null,
                    onRatingClicked = { presses += it.name },
                    onShowAnswerClicked = {
                        presses += "show"
                        isAnswerShown = true
                    },
                    doubleTapIntervalMs = 200,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithText(showAnswer).performClick()
        composeRule.mainClock.advanceTimeBy(50)
        composeRule.onNodeWithText(again).performClick()
        assertEquals(listOf("show"), presses, "Again pressed right after Show answer is a double tap")

        composeRule.mainClock.advanceTimeBy(300)
        composeRule.onNodeWithText(good).performClick()
        assertEquals(listOf("show", "GOOD"), presses)
    }

    @Test
    fun `a tap while waiting for the next Card to paint queues Show answer instead of rating again`() {
        val ratings = mutableListOf<Rating>()
        var reveals = 0
        composeRule.setContent {
            AnkiDroidTheme {
                AnswerArea(
                    isAnswerShown = true,
                    nextTimes = null,
                    pendingRating = Rating.GOOD,
                    onRatingClicked = { ratings += it },
                    onShowAnswerClicked = { reveals++ },
                )
            }
        }

        composeRule.onNodeWithText(again).performClick()

        assertEquals(emptyList(), ratings)
        assertEquals(1, reveals)
    }

    @Test
    fun `reveal crossfade keeps both layers active mid-transition so the area never blanks`() {
        var isAnswerShown by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AnkiDroidTheme {
                AnswerArea(
                    isAnswerShown = isAnswerShown,
                    nextTimes = null,
                    onRatingClicked = {},
                    onShowAnswerClicked = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.runOnUiThread {
            isAnswerShown = true
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeBy(48)

        // Ratings are already displayed during the 90ms crossfade
        composeRule.onNodeWithText(good).assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithText(showAnswer).assertIsNotDisplayed()
        composeRule.onNodeWithText(good).assertIsDisplayed()
    }
}
