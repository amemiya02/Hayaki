// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import com.google.testing.junit.testparameterinjector.TestParameter
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.getBrowserWithNotes
import com.ichi2.anki.model.SelectableDeck
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestParameterInjector
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestParameterInjector::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrowserDeckChipTest : RobolectricTest() {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `the Deck chip is on screen however long its path is`(
        @TestParameter("en", "zh-rCN", "ja") language: String,
        // a length in dp is rounded to other pixels on each
        @TestParameter("xhdpi", "420dpi", "xxhdpi") density: String,
        @TestParameter("1", "1.15", "1.3") textSize: Float,
    ) {
        RuntimeEnvironment.setQualifiers("$language-w360dp-h800dp-$density")
        RuntimeEnvironment.setFontScale(textSize)
        val path = "日本語::JLPT N3::1-高频-常用词汇与例句"
        addDeck(path)
        val browser = getBrowserWithNotes(noteCount = 0)

        browser.viewModel.setSelectedDeck(SelectableDeck.Deck(assertNotNull(col.decks.idForName(path)), path))
        // spoken in full
        val shown = path.replace("::", " › ")
        val deckChip = hasContentDescription(shown, substring = true) and isSelectable()
        composeRule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            composeRule.onAllNodes(deckChip).fetchSemanticsNodes().isNotEmpty()
        }

        val chip = composeRule.onNode(deckChip).getUnclippedBoundsInRoot()
        assertTrue(chip.right <= 344.dp, "The Deck chip ($chip) ends outside the 360dp screen's margin")
        val chipText = composeRule.onNode(hasText(shown) and hasAnyAncestor(deckChip), useUnmergedTree = true)
        val label = chipText.getUnclippedBoundsInRoot()
        val letter = with(Density(browser)) { 14.sp.toDp() }
        assertTrue(label.width > letter * 2, "The Deck chip has no room for both ends of the path ($label)")
        val dueToday = hasText(browser.getString(R.string.browse_filter_due_today)) and isSelectable()
        val next = composeRule.onNode(dueToday).getUnclippedBoundsInRoot()
        assertTrue(next.left < 360.dp, "Nothing shows that more chips follow ($next)")
    }
}
