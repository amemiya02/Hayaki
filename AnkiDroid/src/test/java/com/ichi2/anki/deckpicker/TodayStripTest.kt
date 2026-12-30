// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyIsDefined
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.time.MockTime
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.anki.study.NextCards
import com.ichi2.anki.study.nextCards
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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What the Today strip says, and when it shows (docs/redesign/ink-and-signal.md 5.1) */
@RunWith(AndroidJUnit4::class)
class TodayStripTest : RobolectricTest() {
    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.systemDefault()

    private fun state(
        queues: Counts = Counts(),
        studied: Int = 0,
        minutes: Int? = null,
    ) = DeckListScreenState(
        decks = emptyList(),
        isEmptyCollection = false,
        queuesToday = queues,
        studiedToday = studied,
        minutesLeft = minutes,
    )

    private fun millis(
        hour: Int,
        day: Int = 15,
    ) = LocalDateTime
        .of(2026, 12, day, hour, 0)
        .atZone(zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun `the strip hides only when nothing was studied and nothing is due`() {
        assertFalse(state().showsToday)
        assertTrue(state(queues = Counts(rev = 1)).showsToday)
        assertTrue(state(studied = 1).showsToday)
    }

    @Test
    fun `Cards left are read with their time, their queues and what is done`() {
        assertEquals(
            "36 cards left, about 14 minutes. 12 new, 4 learning, 20 due. 9 studied.",
            state(Counts(new = 12, lrn = 4, rev = 20), studied = 9, minutes = 14).todayDescription(resources, nextCards = null),
        )
    }

    @Test
    fun `the counts read as the bar does, studied then new, learning and due`() {
        showLegend(state(Counts(new = 12, lrn = 4, rev = 20), studied = 9))
        assertEquals(listOf("9 studied", "12 new", "4 learning", "20 due"), legend())
    }

    @Test
    fun `nothing studied is left out of the counts`() {
        showLegend(state(Counts(new = 12, rev = 20)))
        assertEquals(listOf("12 new", "0 learning", "20 due"), legend())
    }

    @Test
    fun `once caught up, what was studied follows when there is more`() {
        showLegend(state(studied = 9), nextCards = "Next card in 8 min")
        assertEquals(listOf("Next card in 8 min", "9 studied"), legend())
    }

    @Test
    fun `a figure stands out from its word, and a zero does not`() {
        showLegend(state(Counts(new = 12), studied = 9))
        for ((text, figure) in listOf("12 new" to "12", "9 studied" to "9")) {
            val emphasis = legendText(text).spanStyles.single()
            assertEquals(figure, text.substring(emphasis.start, emphasis.end))
            assertEquals(FontWeight.Medium, emphasis.item.fontWeight)
        }
        assertEquals(emptyList(), legendText("0 due").spanStyles)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `in large text the headline breaks between the count and the time`() {
        RuntimeEnvironment.setFontScale(2f)
        composeRule.setContent {
            AnkiDroidTheme { Box(Modifier.width(379.dp)) { TodayHeadline(state(Counts(rev = 800), minutes = 156)) } }
        }
        val lines = shownLines()
        assertEquals(2, lines.size, "$lines")
        assertTrue(resources.cardsLeftText(800) in lines.first(), "$lines")
        assertEquals(resources.aboutMinutesText(156), lines.last())
    }

    private fun shownLines(): List<String> =
        composeRule.onAllNodes(keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { node ->
            val layout = buildList { node.config[SemanticsActions.GetTextLayoutResult].action!!(this) }.single()
            val text = layout.layoutInput.text
            List(layout.lineCount) { text.substring(layout.getLineStart(it), layout.getLineEnd(it, visibleEnd = true)) }
        }

    private fun showLegend(
        state: DeckListScreenState,
        nextCards: String? = null,
    ) = composeRule.setContent {
        AnkiDroidTheme { Box(Modifier.width(400.dp)) { TodayLegend(state, nextCards) } }
    }

    /** What the legend shows, in reading order */
    private fun legend(): List<String> =
        composeRule
            .onAllNodes(keyIsDefined(SemanticsProperties.Text))
            .fetchSemanticsNodes()
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
            .map { it.config[SemanticsProperties.Text].single().text }

    private fun legendText(text: String): AnnotatedString =
        composeRule
            .onNodeWithText(text)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .single()

    @Test
    fun `without an estimate the count stands alone, and nothing studied is not said`() {
        assertEquals(
            "1 card left. 1 new, 0 learning, 0 due.",
            state(Counts(new = 1)).todayDescription(resources, nextCards = null),
        )
    }

    @Test
    fun `once caught up it says when there is more`() {
        assertEquals(
            "All caught up. Next card in 8 min. 9 studied.",
            state(studied = 9).todayDescription(resources, nextCards = "Next card in 8 min"),
        )
    }

    @Test
    fun `the time left is in minutes, then in hours, and never below a minute`() {
        assertEquals("about 1 min", resources.aboutMinutesText(0))
        assertEquals("about 14 min", resources.aboutMinutesText(14))
        assertEquals("about 2 hr, 5 min", resources.aboutMinutesText(125))
        assertEquals("about 2 hr", resources.aboutMinutesText(120))
    }

    @Test
    fun `the next Cards come in minutes, or tomorrow when the Engine's day starts`() {
        val now = millis(hour = 22)
        val inEightMinutes = NextCards.LaterToday(now + 7 * 60_000 + 1)
        assertEquals("Next card in 8 min", targetContext.nextCardsText(inEightMinutes, now, zone))

        val rollover = NextCards.NextDay(millis(hour = 4, day = 16))
        assertEquals("Next cards tomorrow at 4:00 AM", targetContext.nextCardsText(rollover, now, zone))
        // between midnight and the rollover hour, the next day starts on the same date
        assertEquals("New day starts at 4:00 AM", targetContext.nextCardsText(rollover, millis(hour = 1, day = 16), zone))
    }

    @Test
    @Config(qualifiers = "zh-rCN")
    fun `Chinese puts the count after the queue's name`() {
        val description = state(Counts(new = 12, rev = 20), studied = 9).todayDescription(resources, nextCards = null)
        assertTrue("12" in description && "20" in description, description)
        assertFalse("new" in description, description)
    }

    @Test
    fun `a learning Card at the learn-ahead cutoff is scheduled one second later so the Engine counts it`() {
        col.config.set("collapseTime", 60)
        val now = System.currentTimeMillis() / 1000
        TimeManager.resetWith(MockTime(now * 1000, step = 0))
        val learnAhead = col.sched.learnAheadSeconds()
        val dueAt = now + learnAhead
        val card =
            addBasicNote().firstCard().apply {
                type = CardType.Lrn
                queue = QueueType.Lrn
                due = dueAt.toInt()
                left = 1
            }
        col.updateCard(card)

        // Engine counts learning Cards with due < cutoff, so at due == now + learnAhead it is not yet counted.
        assertEquals(0, col.sched.deckDueTree().totalCardsDue())
        val next = assertIs<NextCards.LaterToday>(col.nextCards())
        assertEquals((dueAt - learnAhead + 1) * 1000, next.atMillis)

        // One second earlier (equivalent to now + 1s): due < cutoff, so the Engine counts the Card.
        card.due = (dueAt - 1).toInt()
        col.updateCard(card)
        assertEquals(1, col.sched.deckDueTree().totalCardsDue())
    }

    @Test
    fun `today details still schedule the next learning Card or day rollover while Cards are due`() {
        addBasicNote()
        val details = col.todayDetails(Counts(new = 1))
        assertIs<NextCards.NextDay>(assertNotNull(details.nextCards))

        col.config.set("collapseTime", 0)
        val dueAt = TimeManager.time.intTime() + 300
        val learning =
            addBasicNote("learning").firstCard().apply {
                type = CardType.Lrn
                queue = QueueType.Lrn
                due = dueAt.toInt()
                left = 1
            }
        col.updateCard(learning)
        val withLearning = col.todayDetails(Counts(new = 1))
        val later = assertIs<NextCards.LaterToday>(withLearning.nextCards)
        assertEquals((dueAt + 1) * 1000, later.atMillis)
    }
}
