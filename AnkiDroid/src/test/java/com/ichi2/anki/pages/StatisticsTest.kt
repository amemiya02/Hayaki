// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.common.destinations.StatisticsDestination
import com.ichi2.anki.common.destinations.launchActivity
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.dialogs.DeckSelectionDialog
import com.ichi2.anki.libanki.Decks
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.testutils.dispatchInsets
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.json.JSONTokener
import org.junit.Rule
import org.junit.Test
import org.junit.jupiter.api.assertNotNull
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class StatisticsTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun `statistics heading and scope clear the top cutout`() =
        runTest {
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                scenario.onActivity { it.dispatchInsets(cutoutTop = 64.dp) }
                val heading = compose.onNodeWithText(TR.statisticsTitle()).assertIsDisplayed().fetchSemanticsNode()
                val deck = compose.onNodeWithText(allDecks).assertIsDisplayed().fetchSemanticsNode()
                assertTrue(heading.boundsInWindow.top >= 64 * targetContext.resources.displayMetrics.density)
                assertTrue(deck.boundsInWindow.top >= heading.boundsInWindow.bottom)
            }
        }

    @Test
    @Config(qualifiers = "zh-rCN-w360dp-h800dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a long nested deck name wraps between its levels`() =
        runTest {
            val name = "日语::eggrolls-JLPT10k-v3.5::3-N3::1-高频"
            addDeck(name)
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use {
                advanceUntilIdle()
                chooseDeck(name)
                val title = compose.onNodeWithText("1-高频", substring = true, useUnmergedTree = true).assertIsDisplayed()
                val layouts = mutableListOf<TextLayoutResult>()
                checkNotNull(title.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action)(layouts)
                val layout = layouts.single()
                val text = layout.layoutInput.text.text
                val levels = Decks.path(name)
                assertTrue(layout.lineCount > 1, "'$text' was expected to wrap")
                for (line in 1 until layout.lineCount) {
                    val rest = text.substring(layout.getLineStart(line)).removePrefix("› ")
                    assertTrue(levels.any { rest.startsWith(it) }, "Line $line of '$text' starts inside a level: '$rest'")
                }
            }
        }

    @Test
    fun `opens on the whole collection, whichever Deck is current`() =
        runTest {
            val deck = addDeck("Spanish")
            withCol { decks.select(deck) }
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use {
                advanceUntilIdle()
                compose.onNodeWithText(allDecks).assertIsDisplayed()
            }
        }

    @Test
    fun `changing decks shows new deck name`() =
        runTest {
            val testDeckName1 = "TestDeckName1"
            val testDeckName2 = "TestDeckName2"
            addDeck(testDeckName1)
            addDeck(testDeckName2)
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                chooseDeck(testDeckName1)
                scenario.recreate()
                advanceUntilIdle()
                compose.onNodeWithText(testDeckName1).assertIsDisplayed()
                compose.onNodeWithText(testDeckName1).performClick()
                advanceUntilIdle()
                // select test deck 2
                compose.onNodeWithText(testDeckName2).performClick()
                // check the activity that it has the new deck name
                advanceUntilIdle()
                compose.onNodeWithText(testDeckName2).assertIsDisplayed()
            }
        }

    @Test
    fun `uses expected constraints for decks list selection dialog`() =
        runTest {
            // the statistics screen offers 'All Decks' but no filtered decks, and no empty 'Default'
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                compose.onNodeWithText(allDecks).performClick()
                advanceUntilIdle()
                scenario.onActivity { activity ->
                    val statisticsFragment =
                        activity.supportFragmentManager.findFragmentById(R.id.fragment_container)
                    assertNotNull(statisticsFragment)
                    val deckSelectionDialog =
                        activity.supportFragmentManager.findFragmentByTag(DeckSelectionDialog.TAG)
                    assertNotNull(deckSelectionDialog)
                    assertTrue(deckSelectionDialog.requireArguments().getBoolean(DeckSelectionDialog.ARG_ALLOW_ALL, false))
                    assertFalse(deckSelectionDialog.requireArguments().getBoolean(DeckSelectionDialog.ARG_ALLOW_FILTERED, true))
                    assertTrue(deckSelectionDialog.requireArguments().getBoolean(DeckSelectionDialog.ARG_SKIP_EMPTY_DEFAULT, false))
                }
            }
        }

    private val allDecks get() = with(targetContext) { TR.sentenceCase.allDecks }

    @Test
    fun `applying scope dispatches focus before setting search value and CSS hides only scope radios`() =
        runTest {
            val deck = addDeck("Spanish")
            withCol { decks.select(deck) }
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                chooseDeck("Spanish")
                var script = ""
                scenario.onActivity { activity ->
                    val stats = activity.fragment as Statistics
                    val webView =
                        stats.requireView().findViewById<android.webkit.WebView>(R.id.web_view)
                            ?: (stats.webViewLayout.getChildAt(0) as android.webkit.WebView)
                    script = shadowOf(webView).lastEvaluatedJavascript.orEmpty()
                }
                val focusIndex = script.indexOf("Event(\"focus\")")
                val valueIndex = script.indexOf("textBox.value")
                assertTrue(focusIndex >= 0, "applyScope must dispatch focus so Svelte switches searchRange to Custom: $script")
                assertTrue(focusIndex < valueIndex, "focus must be dispatched before setting textBox.value: $script")
            }

            val css =
                targetContext.assets
                    .open("anki-pages.css")
                    .bufferedReader()
                    .use { it.readText() }
            assertContains(
                css,
                """html[data-hayaki-route="graphs"] .range-box > div:has(> #statisticsSearchText) > label:has(> input[type="radio"])""",
                message = "CSS must hide the page's Deck/Collection scope radios while keeping the search box and range radios",
            )
        }

    @Test
    fun `a Deck with an underscore in its name does not match other Decks`() =
        runTest {
            val chosen = addDeck("C_1")
            val other = addDeck("CA1")
            val card = addBasicNote("chosen").firstCard()
            val otherCard = addBasicNote("other").firstCard()
            col.setDeck(listOf(card.id), chosen)
            col.setDeck(listOf(otherCard.id), other)

            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                chooseDeck("C_1")
                var script = ""
                scenario.onActivity { activity ->
                    val webView = (activity.fragment as Statistics).webViewLayout.getChildAt(0) as android.webkit.WebView
                    script = shadowOf(webView).lastEvaluatedJavascript.orEmpty()
                }
                val search = JSONTokener(script.substringAfter("window.hayakiStatisticsSearch = ")).nextValue() as String

                assertEquals(listOf(card.id), col.findCards(search), "found by '$search'")
            }
        }

    private fun TestScope.chooseDeck(name: String) {
        compose.onNodeWithText(allDecks).performClick()
        advanceUntilIdle()
        compose.onNode(hasSetTextAction()).performTextReplacement(name)
        advanceUntilIdle()
        compose.onNode(hasText(name) and hasClickAction() and !hasSetTextAction()).performClick()
        advanceUntilIdle()
    }
}
