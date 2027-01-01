// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.decks.DeckTreeNode
import anki.decks.deckTreeNode
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.time.MockTime
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.anki.libanki.sched.DeckNode
import com.ichi2.anki.study.NextCards
import com.ichi2.anki.ui.formatCount
import com.ichi2.compose.theme.AnkiDroidTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The deck list ([DeckListScreen]), driven by what a person sees */
@RunWith(AndroidJUnit4::class)
class DeckListScreenTest : RobolectricTest() {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    private val actions =
        object : DeckListActions {
            override fun onStudyAll() {
                events += "study all"
            }

            override fun onStudyCurrentDeck(deckId: DeckId) {
                events += "study current ${name(deckId)}"
            }

            override fun onCustomStudy(deckId: DeckId) {
                events += "custom study ${name(deckId)}"
            }

            override fun onNextCardReady() {
                events += "next card ready"
            }

            override fun onDeckClick(deckId: DeckId) {
                events += "study ${name(deckId)}"
            }

            override fun onStudyOptions(deckId: DeckId) {
                events += "options ${name(deckId)}"
            }

            override fun onDeckLongClick(deckId: DeckId) {
                events += "menu ${name(deckId)}"
            }

            override fun onDeckRightClick(
                deckId: DeckId,
                x: Float,
                y: Float,
            ) {
                events += "right click ${name(deckId)}"
            }

            override fun onToggleExpand(deckId: DeckId) {
                events += "toggle ${name(deckId)}"
            }

            override fun onSync() {
                events += "sync"
            }

            override fun onImport() {
                events += "import"
            }

            override fun onGetSharedDecks() {
                events += "get shared decks"
            }

            override fun onCreateDeck() {
                events += "create deck"
            }

            override fun onTransferGuide() {
                events += "transfer guide"
            }

            override fun onSelfHostedServer() {
                events += "sync server"
            }
        }

    private fun name(deckId: DeckId) = col.decks.name(deckId)

    /** @param fontScale `null` for the system's, which makes large text grow less than small text */
    private fun show(
        state: DeckListScreenState,
        fontScale: Float? = 1f,
    ) {
        composeRule.setContent {
            val density = if (fontScale == null) LocalDensity.current else Density(LocalDensity.current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides density) {
                AnkiDroidTheme {
                    val listState = rememberLazyListState()
                    Box {
                        DeckListScreen(state = state, actions = actions, listState = listState)
                        if (state.offersStudy) StudyAction(state, listState, actions, Modifier.align(Alignment.BottomEnd))
                    }
                }
            }
        }
    }

    /** The Decks of the collection as the deck list would show them */
    private fun decks(): List<DisplayDeckNode> =
        col.sched.deckDueTree().filterAndFlattenDisplay(DeckFilters.create(""), col.decks.current().id)

    private fun stateWithDecks(
        dueToday: Int = 0,
        studiedToday: Int = 0,
    ) = DeckListScreenState(decks = decks(), isEmptyCollection = false, queuesToday = Counts(new = dueToday), studiedToday = studiedToday)

    @Test
    fun `a Deck shows every count, zeros included`() {
        val spanish = addDeck("Spanish")
        repeat(3) { addBasicNote("front $it").firstCard().let { card -> col.setDeck(listOf(card.id), spanish) } }
        show(stateWithDecks())

        composeRule.onNodeWithText("Spanish").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("New: 3", useUnmergedTree = true).assertIsDisplayed()
        // a blank column read as missing data, so a zero is shown in muted ink (audit A11)
        composeRule.onNodeWithContentDescription("Learning: 0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Due: 0", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h880dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a narrow deck list shows a full nested Chinese name and its counts`() {
        val name = "固定搭配与例句"
        show(nestedDecks(name))

        // five levels deep, the headed columns leave the name too little room: the counts move under it
        assertTextFits(name)
        assertCountsFit()
    }

    @Test
    @Config(qualifiers = "ja-w320dp-h880dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a narrow deck list shows a full nested Japanese name and its counts`() {
        val name = "複合動詞と敬語の使い分け"
        show(nestedDecks(name))

        // five levels deep, the headed columns leave the name too little room: the counts move under it
        assertTextFits(name)
        assertCountsFit()
    }

    @Test
    @Config(qualifiers = "ar-w320dp-h880dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a narrow right-to-left deck list wraps a long deck name at large text size`() {
        val name = "مراجعة قواعد اللغة اليابانية"
        show(nestedDecks(name), fontScale = 2f)
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(name))

        assertTextFits(name)
        assertCountsFit()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w340dp-h800dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `on a narrow phone every nested deck keeps its counts beside its name`() {
        show(
            deckChain(
                "日语" to Triple(31, 46, 5547),
                "eggrolls-JLPT10k-v3.5" to Triple(30, 45, 4859),
                "3-N3" to Triple(29, 44, 484),
                "1-高频" to Triple(28, 43, 123),
            ),
        )

        assertCountsBeside("eggrolls-JLPT10k-v3.5", "4,859")
        assertCountsBeside("3-N3", "484")
        assertCountsBeside("1-高频", "123")
        assertTextFits("1-高频")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a name of three lines keeps its counts on its first line`() {
        val name = "Pharmacology · Antibiotics and their mechanisms of action in hospital patients"
        show(deckChain(name to Triple(3, 12, 200)))

        assertTextFits(name)
        assertEquals(3, textLayout(name).lineCount)
        for (count in listOf("3", "12", "200")) {
            assertEquals(firstBaseline(composeRule.onNodeWithText(name, useUnmergedTree = true)), firstBaseline(deckCount(count)), 1f)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the count columns line up across the Decks and their headings`() {
        showDecksOfSeveralLengths(fontScale = 1f)

        assertColumnsLineUp()
        val new = right(deckCount("7"))
        assertTrue(right(deckCount("200")) - new < 48 * 2, "the columns are wider than their text needs")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `from 175 percent text the counts take three equal columns under the name`() {
        showDecksOfSeveralLengths(fontScale = 1.75f)

        assertColumnsLineUp()
        val (new, learn, due) = listOf("7", "12", "200").map { right(deckCount(it)) }
        assertEquals(learn - new, due - learn, 1.5f)
        assertTrue(due - learn > 100, "the columns do not share the width of the row: $new, $learn, $due")
        val name = composeRule.onNodeWithText("Anatomy", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(deckCount("200").getUnclippedBoundsInRoot().top >= name.bottom, "the counts are beside the name")
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h1400dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `on a narrow screen a name neither splits a word nor leaves its last character alone`() = assertNamesBreakWell()

    @Test
    @Config(qualifiers = "zh-rCN-w360dp-h1400dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `in large text a name neither splits a word nor leaves its last character alone`() {
        RuntimeEnvironment.setFontScale(1.3f)
        assertNamesBreakWell()
    }

    private fun assertNamesBreakWell() {
        val names =
            listOf(
                "English · CET-6 词汇",
                "中文 · HSK 5 汉字",
                "日本語",
                "Pharmacology · Antibiotics and their mechanisms of action",
                "文法 · 新完全マスター",
            )
        show(deckChain(*names.map { it to Triple(12, 3, 108) }.toTypedArray()), fontScale = null)

        for (name in names) {
            val layout = textLayout(name)
            val lines = List(layout.lineCount) { name.substring(layout.getLineStart(it), layout.getLineEnd(it, visibleEnd = true)) }
            assertTrue(lines.size == 1 || lines.last().length > 1, "The last character is alone: $lines")
            for (start in List(layout.lineCount, layout::getLineStart).drop(1)) {
                assertFalse(name[start - 1].isLatinLetter && name[start].isLatinLetter, "A word is split: $lines")
            }
        }
    }

    private val Char.isLatinLetter: Boolean
        get() = this in 'a'..'z' || this in 'A'..'Z'

    private fun showDecksOfSeveralLengths(fontScale: Float) =
        show(
            deckChain(
                "Anatomy" to Triple(7, 12, 200),
                "Pharmacology · Antibiotics and their mechanisms of action" to Triple(5, 34, 186),
                "文法 · 新完全マスター" to Triple(6, 9, 11),
            ),
            fontScale,
        )

    /** The end edges of [showDecksOfSeveralLengths]'s counts, column by column, with their headings */
    private fun assertColumnsLineUp() {
        val columns =
            mapOf("New" to listOf("7", "5", "6"), "Learn" to listOf("12", "34", "9"), "Due" to listOf("200", "186", "11"))
        columns.forEach { (heading, counts) ->
            val headingRight = right(composeRule.onNodeWithText(heading, useUnmergedTree = true))
            for (count in counts) assertEquals(headingRight, right(deckCount(count)), 1f, "$heading: $count")
        }
    }

    private fun right(node: SemanticsNodeInteraction): Float = node.getUnclippedBoundsInRoot().right.value

    private fun firstBaseline(node: SemanticsNodeInteraction): Float =
        node.getUnclippedBoundsInRoot().top.value + textLayout(node).firstBaseline

    /** A Deck row's [count], not the same number among today's totals in the summary */
    private fun deckCount(count: String) =
        composeRule.onNode(hasText(count) and !hasAnyAncestor(hasTestTag(TODAY_STRIP_TAG)), useUnmergedTree = true)

    /** The [count] shares a line with the Deck name: the counts did not drop under it */
    private fun assertCountsBeside(
        name: String,
        count: String,
    ) {
        deckCount(count).performScrollTo()
        val nameBounds = composeRule.onNodeWithText(name, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val countBounds = deckCount(count).getUnclippedBoundsInRoot()
        assertTrue(
            countBounds.top < nameBounds.bottom && countBounds.bottom > nameBounds.top,
            "The counts of '$name' ($countBounds) are not beside its name ($nameBounds)",
        )
    }

    private fun nestedDecks(leafName: String): DeckListScreenState =
        deckChain(
            "JLPT" to null,
            "コース" to null,
            "語彙" to null,
            "文法" to null,
            leafName to Triple(30, 41, 4966),
        )

    /** Each Deck is the only sub-Deck of the one before it, with its new, learning and due counts */
    private fun deckChain(vararg decks: Pair<String, Triple<Int, Int, Int>?>): DeckListScreenState {
        var child: DeckTreeNode? = null
        for (index in decks.indices.reversed()) {
            val (deckName, counts) = decks[index]
            child =
                deckTreeNode {
                    name = deckName
                    deckId = index.toLong() + 10
                    level = index + 1
                    if (counts != null) {
                        newCount = counts.first
                        learnCount = counts.second
                        reviewCount = counts.third
                    }
                    child?.let { children.add(it) }
                }
        }
        val deckList = DeckNode(checkNotNull(child), decks.first().first).filterAndFlattenDisplay(DeckFilters.create(""), 0L)
        return DeckListScreenState(decks = deckList, isEmptyCollection = false, queuesToday = Counts(30, 41, 4966), studiedToday = 0)
    }

    private fun assertCountsFit() {
        // in the figures of the language
        val counts = listOf(30, 41, 4966).map { targetContext.resources.formatCount(it) }
        deckCount(counts.last()).performScrollTo().assertIsDisplayed()
        counts.forEach { count ->
            val layout = textLayout(deckCount(count))
            assertEquals(1, layout.lineCount, "Count '$count' must fit on one line within ${layout.size}")
            assertFalse(layout.isLineEllipsized(0), "Count '$count' ends in an ellipsis")
            assertEquals(count.length, layout.getLineEnd(0, visibleEnd = true))
            for (digit in count.indices) {
                val glyph = layout.getBoundingBox(digit)
                assertTrue(
                    glyph.left >= -1f && glyph.right <= layout.size.width + 1f && glyph.top >= -1f &&
                        glyph.bottom <= layout.size.height + 1f,
                    "Digit $digit of '$count' falls outside the text layout: $glyph within ${layout.size}",
                )
            }
        }
    }

    private fun assertTextFits(text: String) {
        val layout = textLayout(text)
        assertTrue(layout.size.width > 0, "'$text' has no space to render")
        assertFalse(layout.hasVisualOverflow, "'$text' is clipped")
        val finalLine = layout.lineCount - 1
        assertFalse(layout.isLineEllipsized(finalLine), "'$text' ends in an ellipsis")
        assertEquals(text.length, layout.getLineEnd(finalLine, visibleEnd = true))
    }

    private fun textLayout(text: String): TextLayoutResult = textLayout(composeRule.onNodeWithText(text, useUnmergedTree = true))

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        checkNotNull(node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action)(layouts)
        return layouts.single()
    }

    @Test
    fun `the current Deck carries a bookmark and a Filtered Deck a funnel`() {
        val spanish = addDeck("Spanish")
        repeat(2) { addBasicNote("front $it").firstCard().let { card -> col.setDeck(listOf(card.id), spanish) } }
        addDynamicDeck("Cram", search = "deck:Spanish")
        col.decks.select(spanish)
        show(stateWithDecks())

        composeRule.onNodeWithContentDescription("Current Deck", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Filtered deck", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `a Deck with nothing left today says it is done`() {
        addDeck("Anatomy")
        show(stateWithDecks())

        composeRule.onNodeWithText("Done", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `the Today strip is one item for a screen reader`() {
        addDeck("Spanish")
        show(
            DeckListScreenState(
                decks = decks(),
                isEmptyCollection = false,
                queuesToday = Counts(new = 12, lrn = 4, rev = 20),
                studiedToday = 9,
                minutesLeft = 14,
            ),
        )

        composeRule
            .onNodeWithContentDescription("36 cards left, about 14 minutes. 12 new, 4 learning, 20 due. 9 studied.")
            .assertIsDisplayed()
            .assertHasNoClickAction()
    }

    @Test
    fun `a day not yet begun has no strip and hides headings when no deck has cards`() {
        addDeck("Spanish")
        show(stateWithDecks())

        composeRule.onNodeWithTag(TODAY_STRIP_TAG).assertDoesNotExist()
        for (heading in listOf("New", "Learn", "Due")) composeRule.onNodeWithText(heading, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the Study button studies every Deck and offers the current one to a screen reader`() {
        val spanish = addDeck("Spanish")
        col.setDeck(listOf(addBasicNote().firstCard().id), spanish)
        col.decks.select(spanish)
        show(
            stateWithDecks(dueToday = 1).copy(
                currentStudyDeck = decks().single { it.did == spanish },
            ),
        )

        val button = composeRule.onNodeWithTag(STUDY_ACTION_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Study 1", useUnmergedTree = true).assertIsDisplayed()
        button.performClick()
        val customActions = button.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Study Spanish", "Custom study"), customActions.map { it.label })
        customActions.forEach { it.action() }

        assertEquals(listOf("study all", "study current Spanish", "custom study Spanish"), events)
    }

    @Test
    fun `the Study button keeps its name for a screen reader once the list scrolls`() {
        repeat(40) { addDeck("Deck $it") }
        show(stateWithDecks(dueToday = 36))
        composeRule.onNodeWithText("Study 36", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Study 36", useUnmergedTree = true).assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("Study 36", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `there is no Study button when nothing is due`() {
        addDeck("Spanish")
        show(stateWithDecks(studiedToday = 9))

        composeRule.onNodeWithTag(STUDY_ACTION_TAG).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("All caught up", substring = true).assertIsDisplayed()
    }

    @Test
    fun `tapping a Deck anywhere studies it, its counts too, and a long press opens its menu`() {
        addDeck("Spanish")
        show(stateWithDecks())

        composeRule.onNodeWithText("Spanish").performClick()
        composeRule.onNodeWithText("Done", useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("Spanish").performTouchInput { longClick() }

        assertEquals(listOf("study Spanish", "study Spanish", "menu Spanish"), events)
    }

    @Test
    fun `a screen reader offers a Deck's actions by name`() {
        addDeck("Spanish")
        show(stateWithDecks())

        val longClick = composeRule.onNodeWithText("Spanish").fetchSemanticsNode().config[SemanticsActions.OnLongClick]
        assertEquals("Deck actions", longClick.label)
        longClick.action?.invoke()

        assertEquals(listOf("menu Spanish"), events)
    }

    @Test
    fun `a screen reader opens a Deck's study options from its row`() {
        addDeck("Spanish")
        show(stateWithDecks())

        val row = composeRule.onNodeWithText("Spanish").fetchSemanticsNode().config
        val action = row.getOrNull(SemanticsActions.CustomActions).orEmpty().single { it.label == "Study options" }
        assertTrue(action.action())

        assertEquals(listOf("options Spanish"), events)
    }

    @Test
    fun `a Deck with sub-Decks expands and collapses`() {
        addDeck("Japanese::N3")
        show(stateWithDecks())

        composeRule.onNodeWithContentDescription("Expand").performClick()

        assertEquals(listOf("toggle Japanese"), events)
    }

    @Test
    fun `an expanded Deck shows its sub-Decks and can be collapsed`() {
        val japanese = addDeck("Japanese::N3").let { col.decks.id("Japanese") }
        col.decks.setCollapsed(japanese, collapsed = false, anki.decks.SetDeckCollapsedRequest.Scope.REVIEWER)
        show(stateWithDecks())

        composeRule.onNodeWithText("N3").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Collapse").performClick()

        assertEquals(listOf("toggle Japanese"), events)
    }

    @Test
    fun `with no Decks, a Newcomer is told what to do first`() {
        show(DeckListScreenState(decks = decks(), isEmptyCollection = true, queuesToday = Counts(), studiedToday = 0))

        composeRule.onNodeWithText("Welcome to Hayaki").assertIsDisplayed()
        val choices =
            mapOf(
                "Sync with AnkiWeb" to "sync",
                "Import a file" to "import",
                "Get Shared Decks" to "get shared decks",
                "Create a Deck" to "create deck",
                "Transfer with a file" to "transfer guide",
                "Use a self-hosted sync server" to "sync server",
            )
        choices.keys.forEach { composeRule.onNodeWithText(it).performScrollTo().performClick() }

        assertEquals(choices.values.toList(), events)
    }

    @Test
    fun `when a learning Card is still not ready at the scheduled moment, Decks retries`() {
        addDeck("Spanish")
        val now = TimeManager.time.intTimeMS()
        show(
            stateWithDecks(studiedToday = 3).copy(
                nextCards = NextCards.LaterToday(now + 1_000),
            ),
        )

        composeRule.mainClock.advanceTimeBy(1_100)
        composeRule.waitForIdle()
        assertEquals(1, events.count { it == "next card ready" })

        composeRule.mainClock.advanceTimeBy(1_100)
        composeRule.waitForIdle()
        assertTrue(events.count { it == "next card ready" } >= 2, "expected a retry while nothing is ready, got $events")
    }

    @Test
    fun `Decks reloads at the next learning Card even while Cards are already due`() {
        addDeck("Spanish")
        val now = TimeManager.time.intTimeMS()
        show(
            stateWithDecks(dueToday = 2, studiedToday = 1).copy(
                nextCards = NextCards.LaterToday(now + 60_000),
            ),
        )

        composeRule.mainClock.advanceTimeBy(59_000)
        composeRule.waitForIdle()
        assertEquals(0, events.count { it == "next card ready" })

        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        assertTrue(events.contains("next card ready"), "expected scheduled reload while due cards exist: $events")
    }

    @Test
    fun `crossing midnight replaces tomorrow and rollover reloads Decks`() {
        addDeck("Spanish")
        val zone = ZoneId.systemDefault()
        val beforeMidnight =
            LocalDateTime
                .of(2026, 12, 15, 23, 55)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        val rollover =
            LocalDateTime
                .of(2026, 12, 16, 4, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        TimeManager.resetWith(MockTime(beforeMidnight, step = 0))
        show(
            stateWithDecks(studiedToday = 4).copy(
                nextCards = NextCards.NextDay(rollover),
            ),
        )

        composeRule.onNodeWithText("Next cards tomorrow at 4:00 AM", useUnmergedTree = true).assertIsDisplayed()

        // Move past midnight (6 minutes)
        (TimeManager.time as MockTime).addM(6)
        composeRule.mainClock.advanceTimeBy(6 * 60_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("New day starts at 4:00 AM", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, events.count { it == "next card ready" })

        // Move past rollover (4 more hours)
        (TimeManager.time as MockTime).addM(4 * 60)
        composeRule.mainClock.advanceTimeBy(4 * 60 * 60_000L)
        composeRule.waitForIdle()
        assertTrue(events.contains("next card ready"), "expected reload at day rollover: $events")
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `TodayStrip keeps equal height and first Deck row at the same y between studying and all done`() {
        val spanish = addDeck("Spanish")
        repeat(2) { addBasicNote("front $it").firstCard().let { card -> col.setDeck(listOf(card.id), spanish) } }
        var state by mutableStateOf(
            DeckListScreenState(
                decks = decks(),
                isEmptyCollection = false,
                queuesToday = Counts(new = 2, lrn = 0, rev = 0),
                studiedToday = 4,
                minutesLeft = 2,
            ),
        )
        composeRule.setContent {
            AnkiDroidTheme {
                DeckListScreen(state = state, actions = actions)
            }
        }

        val studyingStrip = composeRule.onNodeWithTag(TODAY_STRIP_TAG).getUnclippedBoundsInRoot()
        val studyingFirstDeck = composeRule.onNodeWithText("Spanish", useUnmergedTree = true).getUnclippedBoundsInRoot()

        composeRule.runOnUiThread {
            state =
                state.copy(
                    queuesToday = Counts(),
                    studiedToday = 6,
                    minutesLeft = null,
                    nextCards = NextCards.NextDay(TimeManager.time.intTimeMS() + 3_600_000L),
                )
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()

        val doneStrip = composeRule.onNodeWithTag(TODAY_STRIP_TAG).getUnclippedBoundsInRoot()
        val doneFirstDeck = composeRule.onNodeWithText("Spanish", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(studyingStrip.bottom - studyingStrip.top, doneStrip.bottom - doneStrip.top)
        assertEquals(studyingFirstDeck.top, doneFirstDeck.top)
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `flat deck list omits the 40dp chevron slot so names start at 32dp from screen edge, and bookmark follows name`() {
        val spanish = addDeck("Spanish")
        col.decks.select(spanish)
        show(stateWithDecks())

        val nameBounds = composeRule.onNodeWithText("Spanish", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val bookmarkBounds = composeRule.onNodeWithContentDescription("Current Deck", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(32f, nameBounds.left.value, 1f)
        assertTrue(bookmarkBounds.left >= nameBounds.right, "Bookmark ($bookmarkBounds) must follow Deck name ($nameBounds)")
    }
}
