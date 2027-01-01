// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.view.WindowInsetsCompat
import com.ichi2.anki.CommonString
import com.ichi2.anki.LanguageConfig
import com.ichi2.anki.R
import com.ichi2.anki.ScreenshotTest
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.anki.withCardBrowser
import com.ichi2.testutils.ext.reopenWithLanguage
import com.ichi2.testutils.simulateSystemBars
import com.ichi2.testutils.windowInsetsOf
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper

/** Covers the status bar, cutout, and last column on the full-screen Columns page. */
class BrowserColumnSelectionFragmentScreenshotTest : ScreenshotTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun portrait() =
        captureColumns(
            "portrait",
            with(targetContext) { windowInsetsOf(navBarBottom = 48.dp) },
        )

    @Test
    fun gestureNavigation() =
        captureColumns(
            "gesture_navigation",
            with(targetContext) { windowInsetsOf(navBarBottom = 24.dp) },
        )

    @Test
    fun portraitCutout() =
        captureColumns(
            "portrait_cutout",
            with(targetContext) { windowInsetsOf(navBarBottom = 48.dp, cutoutTop = 40.dp) },
        )

    @Test
    fun landscape() {
        RuntimeEnvironment.setQualifiers("+land")
        captureColumns(
            "landscape",
            with(targetContext) { windowInsetsOf(navBarRight = 48.dp, cutoutLeft = 32.dp) },
        )
    }

    @Test
    fun englishNarrow360dp() {
        RuntimeEnvironment.setQualifiers("+en-w360dp-h640dp")
        runBlocking { col.reopenWithLanguage(LanguageConfig.ENGLISH.option) }
        captureColumns(
            "en_360dp_portrait",
            with(targetContext) { windowInsetsOf(navBarBottom = 48.dp) },
        )
    }

    private fun captureColumns(
        name: String,
        insets: WindowInsetsCompat,
    ) = withCardBrowser(noteCount = 1) { browser ->
        val mode = CardsOrNotes.CARDS
        val position = col.allBrowserColumns().first { it.key == CardBrowserColumn.ORIGINAL_POSITION.ankiColumnKey }.getLabel(mode)
        val fragment = BrowserColumnSelectionFragment.createInstance(mode)
        fragment.showNow(browser.supportFragmentManager, "columns")
        advanceRobolectricLooper()
        try {
            fragment.requireDialog().window!!.simulateSystemBars(insets)
            val shown = browser.getString(R.string.browse_columns_shown)
            composeRule.waitUntil(10_000) {
                ShadowLooper.idleMainLooper()
                composeRule.onAllNodesWithText(shown).fetchSemanticsNodes().isNotEmpty()
            }
            captureScreen(name)

            val title = browser.getString(CommonString.browse_manage_columns_main_heading)
            val inColumns = hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title))
            val list = composeRule.onNode(inColumns and hasScrollToIndexAction())
            list.performScrollToNode(hasText(position))
            list.performTouchInput { swipeUp() }
            composeRule.onNodeWithText(position).assertIsDisplayed()
            captureScreen("${name}_scrolled_to_bottom")
        } finally {
            fragment.dismissNow()
        }
    }
}
