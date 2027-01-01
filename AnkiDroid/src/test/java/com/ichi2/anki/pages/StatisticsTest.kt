// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.webkit.WebView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.stats.GraphsResponse
import anki.stats.graphsRequest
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
import com.ichi2.anki.libanki.stats.graphsRaw
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.testutils.dispatchInsets
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.json.JSONObject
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
import com.ichi2.anki.common.android.R as CommonR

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
                val heading =
                    compose
                        .onNodeWithText(targetContext.getString(R.string.statistics_screen_title))
                        .assertIsDisplayed()
                        .fetchSemanticsNode()
                val deck = compose.onNodeWithText(allDecks).assertIsDisplayed().fetchSemanticsNode()
                assertTrue(heading.boundsInWindow.top >= 64 * targetContext.resources.displayMetrics.density)
                assertTrue(deck.boundsInWindow.top >= heading.boundsInWindow.bottom)
            }
        }

    @Test
    @Config(qualifiers = "zh-rCN-w360dp-h800dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a long nested deck name stays on one line and fits within half the row`() =
        runTest {
            val name = "日语::eggrolls-JLPT10k-v3.5::3-N3::1-高频"
            addDeck(name)
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use {
                advanceUntilIdle()
                chooseDeck(name)
                val title = compose.onNodeWithText("1-高频", substring = true, useUnmergedTree = true).assertIsDisplayed()
                val node = title.fetchSemanticsNode()
                val layouts = mutableListOf<TextLayoutResult>()
                checkNotNull(node.config[SemanticsActions.GetTextLayoutResult].action)(layouts)
                val layout = layouts.single()
                assertEquals(1, layout.lineCount, "Deck chip must stay on one line")
                val rowWidthPx = (360 - 32) * targetContext.resources.displayMetrics.density
                assertTrue(
                    node.boundsInWindow.width <= rowWidthPx / 2f,
                    "Deck chip width ${node.boundsInWindow.width} must be at most half the row ($rowWidthPx)",
                )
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
    fun `the graphs the page opens on are those of the chosen scope, whichever Deck is current`() =
        runTest {
            val current = addDeck("Current")
            val chosen = addDeck("Chosen")
            col.setDeck(listOf(addBasicNote("one").firstCard().id), current)
            col.setDeck(listOf(addBasicNote("two").firstCard().id, addBasicNote("three").firstCard().id), chosen)
            withCol { decks.select(current) }
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                lateinit var statistics: Statistics
                scenario.onActivity { statistics = it.fragment as Statistics }

                suspend fun shown(days: Int = 365) =
                    GraphsResponse.parseFrom(
                        statistics.handlePostRequest(PostRequestUri("/_anki/graphs"), graphsRequestFor("deck:current", days)),
                    )

                fun graphs(
                    search: String,
                    days: Int = 365,
                ) = GraphsResponse.parseFrom(col.graphsRaw(graphsRequestFor(search, days)))

                assertEquals(3, shown().cardCounts.includingInactive.newCards)
                assertEquals(graphs(""), shown())
                // the page still names the current Deck when only the time range is changed
                assertEquals(graphs("", days = 0), shown(days = 0))

                chooseDeck("Chosen")
                assertEquals(2, shown().cardCounts.includingInactive.newCards)
                assertEquals(graphs("deck:Chosen"), shown())
            }
        }

    @Test
    fun `switching period drives the hidden range radio inputs`() =
        runTest {
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                compose.onNodeWithText(TR.statisticsRangeAllHistory()).performClick()
                advanceUntilIdle()
                val script = scenario.lastScript()
                assertContains(script, "hayakiStatisticsPeriodIndex = 1")
                assertContains(script, """.range-box > div:not(:has(> #statisticsSearchText)) input[type="radio"]""")
                assertContains(script, """Event("change"""")
            }
        }

    @Test
    fun `search opens in the top bar, shows a clearable search chip, and returns to the Deck on clear`() =
        runTest {
            addDeck("Spanish")
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                chooseDeck("Spanish")

                compose.onNodeWithContentDescription(TR.actionsSearch()).performClick()
                advanceUntilIdle()
                compose.onNode(hasSetTextAction()).performTextReplacement("is:due")
                compose.onNode(hasSetTextAction()).performImeAction()
                advanceUntilIdle()

                val chipText = targetContext.getString(R.string.statistics_search_chip, "is:due")
                compose.onNodeWithText(chipText).assertIsDisplayed()
                val applied = scenario.lastScript()
                assertContains(applied, "deck:Spanish is:due")

                compose
                    .onNode(hasContentDescription(targetContext.getString(CommonR.string.search_field_clear)))
                    .performClick()
                advanceUntilIdle()

                compose.onNodeWithText("Spanish").assertIsDisplayed()
                assertContains(scenario.lastScript(), "deck:Spanish")
                assertFalse("is:due" in scenario.lastScript())
            }
        }

    @Test
    fun `scrolling updates the scrolled bar state`() =
        runTest {
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                scenario.onActivity { activity ->
                    val stats = activity.fragment as Statistics
                    val webView = activity.statisticsWebView
                    assertFalse(stats.isPageScrolledForTest)
                    webView.scrollTo(0, 120)
                    assertTrue(stats.isPageScrolledForTest)
                    webView.scrollTo(0, 0)
                    assertFalse(stats.isPageScrolledForTest)
                }
            }
        }

    @Test
    fun `opening the page fills in its search box without asking for the graphs again`() =
        runTest {
            addDeck("Spanish")
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                scenario.onActivity { activity ->
                    val webView = activity.statisticsWebView
                    shadowOf(webView).webViewClient.onPageFinished(webView, webView.url)
                }
                advanceUntilIdle()
                val onOpen = scenario.lastScript()
                assertContains(onOpen, """Event("focus")""")
                assertContains(onOpen, """Event("input"""")
                assertFalse("""Event("change")""" in onOpen, "The page has asked for its graphs already: $onOpen")

                chooseDeck("Spanish")
                assertContains(scenario.lastScript(), """Event("change")""", message = "Only 'change' makes the page draw another Deck")
            }
        }

    @Test
    fun `opening the page marks the graph of the Rating buttons by its title`() =
        runTest {
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                scenario.onActivity { activity ->
                    // a second WebView, as the search box is then filled in by a later script in the page's own
                    val loaded = WebView(activity)
                    shadowOf(activity.statisticsWebView).webViewClient.onPageFinished(loaded, activity.statisticsWebView.url)
                    val script = shadowOf(loaded).lastEvaluatedJavascript.orEmpty()
                    assertContains(script, JSONObject.quote(TR.statisticsAnswerButtonsTitle()))
                    assertContains(script, "answer-buttons")
                }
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
    fun `applying scope dispatches focus before setting search value and CSS hides range box only on screen`() =
        runTest {
            val deck = addDeck("Spanish")
            withCol { decks.select(deck) }
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                chooseDeck("Spanish")
                val script = scenario.lastScript()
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
                message = "CSS must hide the page's Deck/Collection scope radios in print mode",
            )
            assertContains(
                css,
                """html[data-hayaki-route="graphs"] .range-box,""",
                message = "CSS must hide the page's own range bar on screen while keeping it in print",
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
                val search = JSONTokener(scenario.lastScript().substringAfter("window.hayakiStatisticsSearch = ")).nextValue() as String

                assertEquals(listOf(card.id), col.findCards(search), "found by '$search'")
            }
        }

    @Test
    fun `tooltip coordinates are written to documentElement, flip below near top edge, and keep calendar day tip`() {
        val script = Statistics.buildMarkGraphsScript(TR)
        assertContains(script, """document.documentElement.style.setProperty("--hayaki-tip-x"""")
        assertContains(script, """document.documentElement.style.setProperty("--hayaki-tip-y"""")
        assertFalse("""tip.style.setProperty("--hayaki-tip-x"""" in script)
        assertFalse("""tip.style.setProperty("--hayaki-tip-y"""" in script)
        assertContains(script, "const above = clientY - h - 12;")
        assertContains(script, "above >= 8 ? above : Math.min(Math.max(8, window.innerHeight - h - 8), clientY + 24)")
        assertContains(script, "tipObserver.observe(tip,")
        assertContains(script, "activeTarget.dataset.hayakiDayTip")
        assertContains(script, "d && typeof d.x0 === \"number\"")
        assertContains(script, """.replace(/\u2212/g, "-")""")
        assertContains(script, "isRtl ? -(maxScroll - rawScroll) : rawScroll")

        val css =
            targetContext.assets
                .open("anki-pages.css")
                .bufferedReader()
                .use { it.readText() }
        assertContains(css, """html[data-hayaki-route="graphs"][dir="rtl"] .graph > div > span > button::before""")
        assertContains(css, "transform: scaleX(-1);")

        val (one, many) = Statistics.formatReviewCountTemplates(TR)
        assertContains(one, "{n}")
        assertContains(many, "{n}")
    }

    @Test
    fun `enhanceToday preserves Svelte Text nodes in a hidden source span and observes characterData`() {
        val script = Statistics.buildMarkGraphsScript(TR)
        assertContains(script, """src.className = "hayaki-today-src"""")
        assertContains(script, "src.hidden = true;")
        assertContains(script, "while (line.firstChild) {")
        assertContains(script, "src.appendChild(line.firstChild);")
        assertContains(script, """out.className = "hayaki-today-out"""")
        assertFalse("line.textContent = \"\"" in script, "enhanceToday must not detach Svelte-owned Text nodes")
        assertContains(script, "{ childList: true, subtree: true, characterData: true }")
    }

    @Test
    fun `re-selecting the active Deck or submitting an unchanged Search does not trigger reloading state`() =
        runTest {
            addDeck("Spanish")
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                advanceUntilIdle()
                // Initial page open applies All decks ("") without redrawing.
                scenario.onActivity { activity ->
                    val webView = activity.statisticsWebView
                    shadowOf(webView).webViewClient.onPageFinished(webView, webView.url)
                }
                advanceUntilIdle()

                // Re-selecting All decks must be a no-op (no reloading state).
                scenario.markSentinelScript()
                compose.onNodeWithText(allDecks).performClick()
                advanceUntilIdle()
                compose
                    .onAllNodes(hasText(allDecks) and hasClickAction() and !hasSetTextAction())
                    .onLast()
                    .performClick()
                advanceUntilIdle()
                scenario.onActivity { assertEquals(null, it.supportFragmentManager.findFragmentByTag(DeckSelectionDialog.TAG)) }
                assertEquals(SCRIPT_SENTINEL, scenario.lastScript(), "Re-selecting active All decks must not run reloading JS")

                // Selecting Spanish triggers a real reload.
                chooseDeck("Spanish")
                assertContains(scenario.lastScript(), "deck:Spanish")
                assertContains(scenario.lastScript(), """Event("change")""")

                // Re-selecting Spanish must not trigger reloading state.
                scenario.markSentinelScript()
                compose.onNodeWithText("Spanish").performClick()
                advanceUntilIdle()
                compose
                    .onAllNodes(hasText("Spanish") and hasClickAction() and !hasSetTextAction())
                    .onLast()
                    .performClick()
                advanceUntilIdle()
                scenario.onActivity { assertEquals(null, it.supportFragmentManager.findFragmentByTag(DeckSelectionDialog.TAG)) }
                assertEquals(SCRIPT_SENTINEL, scenario.lastScript(), "Re-selecting active Deck must not trigger reloading")

                // Submitting a search whose effective query equals the current deck search must not redraw.
                scenario.markSentinelScript()
                compose.onNodeWithContentDescription(TR.actionsSearch()).performClick()
                advanceUntilIdle()
                compose.onNode(hasSetTextAction()).performTextReplacement("deck:Spanish")
                compose.onNode(hasSetTextAction()).performImeAction()
                advanceUntilIdle()
                assertFalse("hayakiReloading" in scenario.lastScript())
                assertFalse("""Event("change")""" in scenario.lastScript())

                // Re-submitting the exact same search must also be a no-op.
                scenario.markSentinelScript()
                compose.onNodeWithText(targetContext.getString(R.string.statistics_search_chip, "deck:Spanish")).performClick()
                advanceUntilIdle()
                compose.onNode(hasSetTextAction()).performImeAction()
                advanceUntilIdle()
                assertEquals(SCRIPT_SENTINEL, scenario.lastScript(), "Re-submitting unchanged search must not trigger reloading")
            }

            // Clearing reloading state must also clear locked svg minHeight.
            val startReload = Statistics.buildChartsReloadingScript(reloading = true)
            val endReload = Statistics.buildChartsReloadingScript(reloading = false)
            assertContains(startReload, "svg.style.minHeight =")
            assertContains(startReload, """container.dataset.hayakiReloading = "true"""")
            assertContains(endReload, "delete container.dataset.hayakiReloading;")
            assertContains(endReload, """svg.style.minHeight = "";""")
        }

    private fun ActivityScenario<SingleFragmentActivity>.markSentinelScript() {
        onActivity { it.statisticsWebView.evaluateJavascript(SCRIPT_SENTINEL, null) }
    }

    private fun graphsRequestFor(
        search: String,
        days: Int,
    ) = graphsRequest {
        this.search = search
        this.days = days
    }.toByteArray()

    private val SingleFragmentActivity.statisticsWebView
        get() = (fragment as Statistics).webViewLayout.getChildAt(0) as WebView

    private fun ActivityScenario<SingleFragmentActivity>.lastScript(): String {
        var script = ""
        onActivity { script = shadowOf(it.statisticsWebView).lastEvaluatedJavascript.orEmpty() }
        return script
    }

    private fun TestScope.chooseDeck(name: String) {
        compose.onNodeWithText(allDecks).performClick()
        advanceUntilIdle()
        compose.onNode(hasSetTextAction()).performTextReplacement(name)
        advanceUntilIdle()
        compose.onNode(hasText(Decks.basename(name)) and hasClickAction() and !hasSetTextAction()).performClick()
        advanceUntilIdle()
    }

    companion object {
        private const val SCRIPT_SENTINEL = "/*hayaki-sentinel*/"
    }
}
