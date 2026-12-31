// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import com.google.testing.junit.testparameterinjector.TestParameter
import com.ichi2.anki.Flag
import com.ichi2.anki.LanguageConfig
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.ToolbarPosition
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.testutils.ext.clear
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestParameterInjector
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

/** What the study bar shows in the room that the whole study screen leaves it */
@RunWith(RobolectricTestParameterInjector::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudyBarRoomTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    override fun getCollectionStorageMode() = CollectionStorageMode.IN_MEMORY_WITH_MEDIA

    @After
    override fun tearDown() {
        super.tearDown()
        Prefs.clear()
    }

    /** From narrow to wide, as a tablet keeps the room of the widest so far. A Chinese letter is as wide as two Latin ones */
    private val names =
        listOf(
            "N3 語彙",
            "Biology",
            "Medicine",
            "English · CET-6 词汇",
            "日语核心词汇",
            "日本語の単語",
            "日本語能力試験の単語",
        )

    private val marks =
        listOf(
            CardMarks(),
            CardMarks(Flag.GREEN, "Green"),
            CardMarks(isMarked = true),
            CardMarks(Flag.GREEN, "Green", isMarked = true),
        )

    private val ratings =
        listOf(
            CommonR.string.ease_button_again,
            CommonR.string.ease_button_hard,
            CommonR.string.ease_button_good,
            CommonR.string.ease_button_easy,
        )

    @Test
    fun `on a tablet the answer buttons leave the Deck's name six letters and keep their own names whole`(
        @TestParameter("ENGLISH", "SIMPLIFIED_CHINESE", "JAPANESE") language: LanguageConfig,
        @TestParameter("1.0", "1.3", "1.5", "1.74", "2.0") fontScale: Float,
    ) {
        RuntimeEnvironment.setQualifiers("${language.qualifiers}-sw720dp-w720dp-h1100dp-xhdpi")
        Prefs.toolbarPosition = ToolbarPosition.BOTTOM
        inStudyScreen(fontScale) { layout ->
            for (direction in listOf(View.LAYOUT_DIRECTION_LTR, View.LAYOUT_DIRECTION_RTL)) {
                assertNamesAreReadable(layout, direction)
                val fromStart = listOf(layout.studyBarTitles, layout.answerArea, layout.reviewerMenuView)
                val fromLeft = if (direction == View.LAYOUT_DIRECTION_RTL) fromStart.reversed() else fromStart
                fromLeft.zipWithNext { left, right -> assertTrue(left.right <= right.left, "${left.right}, then ${right.left}") }
                for (name in ratings.map(targetContext::getString)) {
                    val shown = composeRule.onNodeWithText(name, substring = true, useUnmergedTree = true).textLayout()
                    assertEquals(
                        shown.layoutInput.text
                            .lines()
                            .size,
                        shown.lineCount,
                        "$name is broken",
                    )
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "sw1100dp-w1100dp-h1200dp-xhdpi")
    fun `on a larger tablet the answers are in the middle of the bar`(
        @TestParameter("1.0", "1.5") fontScale: Float,
    ) {
        Prefs.toolbarPosition = ToolbarPosition.BOTTOM
        inStudyScreen(fontScale) { layout ->
            assertNamesAreReadable(layout, View.LAYOUT_DIRECTION_LTR)
            assertEquals(layout.toolsLayout.width.toFloat(), layout.answerArea.x + layout.answerArea.right, absoluteTolerance = 2f)
        }
    }

    @Test
    fun `on a phone the time leaves the Deck's name six letters`(
        @TestParameter("ENGLISH", "SIMPLIFIED_CHINESE", "JAPANESE") language: LanguageConfig,
        @TestParameter("1.0", "1.15", "1.3", "1.5", "1.65", "1.74", "2.0") fontScale: Float,
    ) {
        RuntimeEnvironment.setQualifiers("${language.qualifiers}-sw411dp-w411dp-h914dp-420dpi")
        inStudyScreen(fontScale) { layout ->
            assertNamesAreReadable(layout, View.LAYOUT_DIRECTION_LTR)
            assertNamesAreReadable(layout, View.LAYOUT_DIRECTION_RTL)
        }
    }

    /** Runs [check] with the answer of a Card shown */
    private fun inStudyScreen(
        fontScale: Float,
        check: (ReviewerLayout) -> Unit,
    ) = runTest {
        RuntimeEnvironment.setFontScale(fontScale)
        addBasicNote()
        Robolectric.buildActivity(CardViewerActivity::class.java, ReviewerFragment.getIntent(targetContext)).use { controller ->
            controller.setup()
            advanceUntilIdle()
            val fragment = controller.get().fragment as ReviewerFragment
            fragment.viewModel.onPageFinished(false)
            advanceUntilIdle()
            fragment.viewModel.onShowAnswer()
            advanceUntilIdle()
            assertTrue(fragment.viewModel.showingAnswer.value)
            check(fragment.binding)
        }
    }

    private fun assertNamesAreReadable(
        layout: ReviewerLayout,
        direction: Int,
    ) {
        val counts = StudyCounts(newCount = 0, learnCount = 2, reviewCount = 199, activeQueue = Counts.Queue.REV)
        var name by mutableStateOf(names.first())
        var cardMarks by mutableStateOf(CardMarks())
        composeRule.runOnUiThread {
            layout.layoutDirection = direction
            layout.studyBarTitles.setContent {
                AnkiDroidTheme { StudyBarTitles(StudyBarState(listOf(name), counts, minutesLeft = 139), marks = cardMarks) }
            }
        }
        val cut =
            names.flatMap { nextName ->
                marks.mapNotNull { nextMarks ->
                    composeRule.runOnUiThread {
                        name = nextName
                        cardMarks = nextMarks
                        Snapshot.sendApplyNotifications()
                    }
                    composeRule.waitForIdle()
                    val shown = visibleLetters(nextName)
                    "$shown…, Flag: ${nextMarks.flag != null}, mark: ${nextMarks.isMarked}, direction: $direction"
                        .takeIf { shown != nextName && shown.length < 6 }
                }
            }
        assertEquals(emptyList(), cut)
    }

    /** The part of [name] before the ellipsis, if there is one */
    private fun visibleLetters(name: String): String {
        val layout = composeRule.onNodeWithText(name, useUnmergedTree = true).textLayout()
        return name.take(layout.getLineEnd(0, visibleEnd = true))
    }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(results)
        return results.single()
    }
}
