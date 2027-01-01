// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.view.ContextThemeWrapper
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ichi2.anki.BottomNavController.NavigationItem
import com.ichi2.anki.FontSizeConfig.PERCENT_200
import com.ichi2.anki.LanguageConfig.ARABIC
import com.ichi2.anki.LanguageConfig.JAPANESE
import com.ichi2.anki.LanguageConfig.SIMPLIFIED_CHINESE
import com.ichi2.themes.HayakiTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/**
 * The phone's bottom bar and the More surface against the Core Loop Mockup
 * (`docs/redesign/core-loop/more-*.png`, the bar in `decks-*.png`), across the Quality Bar:
 *
 * `./gradlew :AnkiDroid:recordRoborazziPlayDebug -Pscreenshot -Ptheme=light,dark,black --tests '*.BottomBarScreenshotTest'`
 */
@CheckAccessibility
@IncludeLanguages(SIMPLIFIED_CHINESE, JAPANESE, ARABIC)
@IncludeFontSizes(PERCENT_200)
class BottomBarScreenshotTest : ScreenshotTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun decks() =
        withDeckPicker(deckCount = 3) {
            composeRule.waitUntil(10_000) {
                advanceRobolectricLooper()
                composeRule.onAllNodesWithText("Test Deck 0").fetchSemanticsNodes().isNotEmpty()
            }
            captureScreen("decks")
        }

    @Test
    fun more() =
        withDeckPicker(deckCount = 3) {
            composeRule.onNodeWithTag("tab-more").performClick()
            advanceRobolectricLooper()
            composeRule.onNodeWithText(targetContext.getString(R.string.settings_studying)).assertExists()
            captureScreen("more")
        }

    @Test
    fun every_theme() {
        // ten bars with the largest text would not fit, and a Theme changes no size
        assumeTrue(fontSize == FontSizeConfig.NORMAL)
        withDeckPicker(deckCount = 1) { deckPicker ->
            val bars = LinearLayout(deckPicker).apply { orientation = LinearLayout.VERTICAL }
            for (palette in HayakiTheme.entries) {
                val themed = ContextThemeWrapper(deckPicker, palette.styleFor(theme.theme))
                bars.addView(DeckBottomBar(themed).apply { selectedTab = NavigationItem.STATS }, MATCH_PARENT, WRAP_CONTENT)
            }
            deckPicker.setContentView(bars)
            advanceRobolectricLooper()
            captureScreen("every_theme")
        }
    }
}
