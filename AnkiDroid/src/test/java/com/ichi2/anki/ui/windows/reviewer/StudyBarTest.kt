// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getAlignmentLinePosition
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.LightSignals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class StudyBarTest : RobolectricTest() {
    @get:Rule
    val composeRule = createComposeRule()

    private val studying =
        StudyBarState(
            deckPath = listOf("中文", "HSK 4"),
            counts = StudyCounts(newCount = 8, learnCount = 2, reviewCount = 6, activeQueue = Counts.Queue.NEW),
            minutesLeft = 6,
            progress = 0.25f,
        )

    private fun show(
        state: StudyBarState,
        titleModifier: Modifier = Modifier,
    ) {
        composeRule.setContent {
            AnkiDroidTheme {
                StudyBarTitles(state, modifier = titleModifier)
                StudyProgress(state.progress)
            }
        }
    }

    private val countsDescription = "8 new, 2 learning, 6 due, current: new, about 6 minutes."

    @Test
    fun `the Deck's name and the time left are above the counts with their words`() {
        show(studying)

        val name = composeRule.onNodeWithText("HSK 4", useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNodeWithText(" · 6 min", useUnmergedTree = true).assertIsDisplayed()
        val counts =
            composeRule
                .onNodeWithText(" new", useUnmergedTree = true)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("8", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(" learning", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("6", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(" due", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(counts.top >= name.bottom)
    }

    @Test
    fun `a screen reader hears the whole Deck path, then the counts as one item`() {
        show(studying)

        composeRule.onNodeWithContentDescription("中文 › HSK 4").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(countsDescription).assertIsDisplayed()
    }

    private val flagAndMark = CardMarks(Flag.RED, "Red", isMarked = true)

    @Test
    fun `a screen reader hears the Flag and the mark before the Deck`() {
        composeRule.setContent {
            AnkiDroidTheme { StudyBarTitles(studying, marks = flagAndMark) }
        }

        composeRule.onNodeWithContentDescription("Red, marked, 中文 › HSK 4").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the study bar is as tall with a Flag and a mark as without, whatever the Deck's name and the text size`() {
        var state by mutableStateOf(studying)
        var marks by mutableStateOf(CardMarks())
        var fontScale by mutableFloatStateOf(1f)
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                AnkiDroidTheme { StudyBarTitles(state, Modifier.testTag("study_bar_titles"), marks) }
            }
        }

        fun heightOf(
            newState: StudyBarState,
            newMarks: CardMarks,
        ): Dp {
            composeRule.runOnUiThread {
                state = newState
                marks = newMarks
                Snapshot.sendApplyNotifications()
            }
            composeRule.waitForIdle()
            return composeRule.onNodeWithTag("study_bar_titles").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        }

        for (scale in listOf(0.85f, 1f, 1.75f, 2f)) {
            fontScale = scale
            val withTitle =
                listOf("Biology", "词汇", "English · CET-6 词汇").flatMap { name ->
                    listOf(6, null).flatMap { minutes ->
                        val titled = studying.copy(deckPath = listOf(name), minutesLeft = minutes)
                        listOf(heightOf(titled, CardMarks()), heightOf(titled, flagAndMark))
                    }
                }
            assertEquals(1, withTitle.distinct().size, "with a title, at $scale: $withTitle")

            val untitled = StudyBarState(counts = studying.counts)
            assertEquals(heightOf(untitled, CardMarks()), heightOf(untitled, flagAndMark), "without a title, at $scale")
            composeRule.onNodeWithContentDescription("Red").assertIsDisplayed()
        }
    }

    @Test
    fun `the counts say which queue the current Card is from`() {
        val counts = StudyCounts(newCount = 8, learnCount = 1, reviewCount = 12, activeQueue = Counts.Queue.REV)

        assertEquals(
            "8 new, 1 learning, 12 due, current: due, about 9 minutes.",
            targetContext.resources.studyCountsDescription(counts, minutesLeft = 9),
        )
        assertEquals(
            "8 new, 1 learning, 12 due, current: due.",
            targetContext.resources.studyCountsDescription(counts, minutesLeft = null),
        )
    }

    @Test
    fun `only the current queue's word takes its signal colour`() {
        val text = targetContext.resources.studyCountsText(checkNotNull(studying.counts), LightSignals, Color.Gray, words = true)

        val coloredWords = text.spanStyles.filter { it.item.color == LightSignals.new && it.end - it.start > 1 }
        assertEquals(listOf("8 new"), coloredWords.map { text.text.substring(it.start, it.end) })
    }

    @Test
    fun `a count of zero is regular weight, while non-zero counts are medium`() {
        val counts = StudyCounts(newCount = 0, learnCount = 2, reviewCount = 0, activeQueue = Counts.Queue.LRN)

        for (words in listOf(true, false)) {
            val text = targetContext.resources.studyCountsText(counts, LightSignals, Color.Gray, words)
            val medium = text.spanStyles.filter { it.item.fontWeight == FontWeight.Medium }
            val expected = if (words) listOf("2 learning", "2") else listOf("2")
            assertEquals(expected, medium.map { text.text.substring(it.start, it.end) }, text.text)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the Deck's name and the time left share a baseline when only the name is Chinese`() {
        show(studying.copy(deckPath = listOf("English · CET-6 词汇")))

        assertEquals(baselineOf("English · CET-6 词汇"), baselineOf(" · 6 min"))
    }

    private fun baselineOf(text: String) =
        with(composeRule.onNodeWithText(text, useUnmergedTree = true)) {
            getUnclippedBoundsInRoot().top + getAlignmentLinePosition(FirstBaseline)
        }

    @Test
    fun `with large text the time gives its room to the Deck's name, and is still spoken`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.75f)) {
                AnkiDroidTheme { StudyBarTitles(studying) }
            }
        }

        composeRule.onNodeWithText("HSK 4", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(" · 6 min", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(countsDescription).assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `in a narrow study bar the words give way and the numbers stay`() {
        show(studying.copy(deckPath = listOf("日语", "eggrolls-JLPT10000")), Modifier.width(124.dp))

        composeRule.onNodeWithText("8", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("6", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(" new", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(countsDescription).assertIsDisplayed()
        composeRule.onNodeWithText(" · 6 min", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `where the Flag and the mark leave too little room for the Deck's name, the time goes`() {
        composeRule.setContent {
            AnkiDroidTheme { StudyBarTitles(studying.copy(deckPath = listOf("Biology")), Modifier.width(120.dp), flagAndMark) }
        }

        composeRule.onNodeWithText("Biology", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(" · 6 min", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the progress line says how much of the session is done`() {
        show(studying)

        composeRule
            .onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.25f, 0f..1f)))
            .assertIsDisplayed()
    }

    @Test
    fun `the progress line updates immediately with Remove animations enabled`() {
        editPreferences { putBoolean(targetContext.getString(R.string.safe_display_key), true) }
        var progress by mutableFloatStateOf(0.25f)
        composeRule.setContent {
            AnkiDroidTheme { StudyProgress(progress) }
        }
        composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.25f, 0f..1f))).assertIsDisplayed()
        composeRule.mainClock.autoAdvance = false
        assertFalse(Animations.areAnimationsEnabled(targetContext))
        composeRule.runOnUiThread {
            progress = 0.5f
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeBy(32)
        val indicator = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        assertEquals(0.5f, indicator.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        indicator.assertIsDisplayed()
    }

    private val goodChip = StudyBarNotice.Rated(Rating.GOOD, interval = "3d", spokenInterval = "3 days")
    private val chipDescription = "Rated Good. Next review in 3 days. Double-tap to undo."

    @Test
    fun `after a Rating the Undo chip takes the place of the counts and tapping it undoes`() {
        var undone = 0
        composeRule.setContent {
            AnkiDroidTheme { StudyBarTitles(studying, notice = goodChip, onUndo = { undone++ }) }
        }

        composeRule.onNodeWithText("HSK 4", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Good", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("3d", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(countsDescription, useUnmergedTree = true).assertDoesNotExist()

        composeRule
            .onNodeWithContentDescription(chipDescription)
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        assertEquals(1, undone)
    }

    @Test
    fun `the Undo chip's touch target is at least 48dp tall`() {
        composeRule.setContent {
            AnkiDroidTheme { StudyBarTitles(StudyBarState(deckPath = listOf("Default")), notice = goodChip) }
        }

        val bounds = composeRule.onNodeWithContentDescription(chipDescription).getUnclippedBoundsInRoot()
        val (width, height) = (bounds.right - bounds.left) to (bounds.bottom - bounds.top)
        assertTrue(height >= 48.dp, "$height")
        assertTrue(width >= 48.dp, "$width")
    }

    @Test
    fun `the Undo chip names its action for screen readers`() {
        composeRule.setContent {
            AnkiDroidTheme { StudyBarTitles(studying, notice = goodChip) }
        }

        val onClick = composeRule.onNodeWithContentDescription(chipDescription).fetchSemanticsNode().config[SemanticsActions.OnClick]
        assertEquals("Undo Good", onClick.label)
    }

    @Test
    fun `a message takes the place of the counts and is not a button`() {
        composeRule.setContent {
            AnkiDroidTheme { StudyBarTitles(studying, notice = StudyBarNotice.Message("1 card buried.")) }
        }

        composeRule
            .onNodeWithContentDescription("1 card buried.")
            .assertIsDisplayed()
            .assertHasNoClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithContentDescription(countsDescription, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the counts changing after a Rating are not announced`() {
        show(studying)

        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `nothing about what is left is shown when the remaining count is hidden`() {
        show(StudyBarState(deckPath = listOf("Default")))

        composeRule.onNodeWithText("Default", useUnmergedTree = true).assertIsDisplayed()
        val tree = composeRule.onRoot(useUnmergedTree = true).printToString()
        assertFalse(" min" in tree, tree)
        assertFalse("ProgressBarRangeInfo" in tree, tree)
    }

    @Test
    fun `hiding remaining counts keeps the study bar height steady when the Undo chip appears`() {
        var notice by mutableStateOf<StudyBarNotice?>(null)
        composeRule.setContent {
            AnkiDroidTheme {
                StudyBarTitles(
                    state = StudyBarState(deckPath = listOf("Default")),
                    notice = notice,
                    modifier = Modifier.testTag("study_bar_titles"),
                )
            }
        }

        val atRest = composeRule.onNodeWithTag("study_bar_titles", useUnmergedTree = true).getUnclippedBoundsInRoot()
        composeRule.runOnUiThread {
            notice = goodChip
            Snapshot.sendApplyNotifications()
        }
        composeRule.waitForIdle()
        val withChip = composeRule.onNodeWithTag("study_bar_titles", useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertEquals(atRest.bottom - atRest.top, withChip.bottom - withChip.top)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the loading placeholder and the loaded study bar have the same height`() {
        var state by mutableStateOf(StudyBarState(isLoaded = false))
        composeRule.setContent {
            AnkiDroidTheme {
                StudyBarTitles(state = state, modifier = Modifier.testTag("study_bar_titles"))
            }
        }

        val placeholderBounds = composeRule.onNodeWithTag("study_bar_titles", useUnmergedTree = true).getUnclippedBoundsInRoot()
        composeRule.runOnUiThread {
            state = studying
            Snapshot.sendApplyNotifications()
        }
        composeRule.waitForIdle()
        val loadedBounds = composeRule.onNodeWithTag("study_bar_titles", useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertEquals(placeholderBounds.bottom - placeholderBounds.top, loadedBounds.bottom - loadedBounds.top)
    }

    @Test
    fun `the progress line reserves 4dp height even when hidden or loading`() {
        var isLoaded by mutableStateOf(false)
        var progress by mutableStateOf<Float?>(null)
        composeRule.setContent {
            AnkiDroidTheme {
                StudyProgress(progress = progress, isLoaded = isLoaded, modifier = Modifier.testTag("study_progress"))
            }
        }

        val loadingBounds = composeRule.onNodeWithTag("study_progress").getUnclippedBoundsInRoot()
        assertEquals(4.dp, loadingBounds.bottom - loadingBounds.top)

        composeRule.runOnUiThread {
            isLoaded = true
            Snapshot.sendApplyNotifications()
        }
        composeRule.waitForIdle()
        val hiddenBounds = composeRule.onNodeWithTag("study_progress").getUnclippedBoundsInRoot()
        assertEquals(4.dp, hiddenBounds.bottom - hiddenBounds.top)

        composeRule.runOnUiThread {
            progress = 0.4f
            Snapshot.sendApplyNotifications()
        }
        composeRule.waitForIdle()
        val activeBounds = composeRule.onNodeWithTag("study_progress").getUnclippedBoundsInRoot()
        assertEquals(4.dp, activeBounds.bottom - activeBounds.top)
    }
}
