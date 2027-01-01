// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.AnkiDroidApp
import com.ichi2.anki.IntentHandler
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.libanki.Consts
import com.ichi2.anki.observability.ChangeManager
import com.ichi2.anki.observability.undoableOp
import com.ichi2.widget.AppWidgetId.Companion.getAppWidgetId
import com.ichi2.widget.cardanalysis.CardAnalysisWidget
import com.ichi2.widget.cardanalysis.CardAnalysisWidgetConfig
import com.ichi2.widget.cardanalysis.CardAnalysisWidgetPreferences
import com.ichi2.widget.deckpicker.DeckPickerWidget
import com.ichi2.widget.deckpicker.DeckPickerWidgetPreferences
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppWidgetManager
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class DeckWidgetUpdateTest : RobolectricTest() {
    private val deckReads = AtomicInteger()

    @Test
    fun `the deck list fits a compact total under 80dp and deck rows after resize`() =
        runTest {
            val first = addDeck("Japanese").also { addNoteToDeck(it, count = 2) }
            val second = addDeck("Chinese").also { addNoteToDeck(it, count = 1) }
            DeckPickerWidgetPreferences(targetContext).saveSelectedDecks(WIDGET_ID, listOf(first.toString(), second.toString()))

            val compact = targetContext.renderWidget(DeckPickerWidget(), width = 120, height = 50, id = WIDGET_ID)
            assertTrue("3 left" in compact.labels())

            val shortWide = targetContext.renderWidget(DeckPickerWidget(), width = 260, height = 50, id = WIDGET_ID)
            assertTrue("3 left" in shortWide.labels())
            assertTrue("Start" in shortWide.labels())

            val expanded = targetContext.renderWidget(DeckPickerWidget(), width = 320, height = 180, id = WIDGET_ID)
            assertEquals(listOf("Japanese", "Chinese"), expanded.labels().filter { it == "Japanese" || it == "Chinese" })
            expanded.tapWidgetText("Chinese")

            val opened = assertNotNull(shadowOf(targetContext as Application).nextStartedActivity)
            assertEquals(IntentHandler::class.java.name, opened.component?.className)
            assertEquals(second, opened.getLongExtra(IntentHandler.EXTRA_DECK_ID, 0))
            assertEquals(IntentHandler.LaunchType.REVIEW, IntentHandler.getLaunchType(opened))
        }

    @Test
    @Config(qualifiers = "ja")
    fun `the narrow home-screen labels fit the Japanese layout`() =
        runTest {
            val deck = addDeck("日本語")
            val noteType = col.notetypes.current()
            repeat(2) { index ->
                val note = col.newNote(noteType)
                note.setField(0, "Front $index")
                col.addNote(note, deck)
            }
            DeckPickerWidgetPreferences(targetContext).saveSelectedDecks(WIDGET_ID, listOf(deck.toString()))

            val addNoteCompact = targetContext.renderWidget(AddNoteWidget(), width = 76, height = 76)
            assertTrue(addNoteCompact.labels().isEmpty(), "1x1 Add Note widget hides label")
            val addNoteWide = targetContext.renderWidget(AddNoteWidget(), width = 160, height = 76)
            assertTrue(targetContext.getString(com.ichi2.anki.CommonString.menu_add_note) in addNoteWide.labels())

            val deckList = targetContext.renderWidget(DeckPickerWidget(), width = 240, height = 50, id = WIDGET_ID)
            assertTrue("残り 2\u00A0枚" in deckList.labels())
            assertTrue("開始" in deckList.labels())
        }

    @Test
    fun `due count widget shows ink count when due and neutral check when done`() =
        runTest {
            widgetRepository.storeSmallWidgetStatus(SmallWidgetStatus(26, 14))
            val dueWidget = targetContext.renderWidget(AnkiDroidWidgetSmall(), width = 76, height = 76)
            assertTrue("26" in dueWidget.labels())
            assertTrue("due" in dueWidget.labels())

            widgetRepository.storeSmallWidgetStatus(SmallWidgetStatus(0, 0))
            val doneWidget = targetContext.renderWidget(AnkiDroidWidgetSmall(), width = 76, height = 76)
            assertTrue(doneWidget.labels().isEmpty(), "done small widget shows neutral check without zero")
        }

    @Test
    fun `the one Deck widget prioritizes the selected Deck name at minimum width`() =
        runTest {
            val deck = addDeck("Japanese::Vocabulary")
            CardAnalysisWidgetPreferences(targetContext).saveSelectedDeck(WIDGET_ID, deck)

            val compact = targetContext.renderWidget(CardAnalysisWidget(), width = 84, height = 56, id = WIDGET_ID)
            val expanded = targetContext.renderWidget(CardAnalysisWidget(), width = 166, height = 166, id = WIDGET_ID)

            assertTrue("Vocabulary" in compact.labels())
            assertTrue("Japanese › Vocabulary" in expanded.labels())
        }

    @Test
    fun `a deleted selected Deck opens its own widget setup`() =
        runTest {
            CardAnalysisWidgetPreferences(targetContext).saveSelectedDeck(WIDGET_ID, 987654321)

            val widget = targetContext.renderWidget(CardAnalysisWidget(), width = 166, height = 166, id = WIDGET_ID)
            widget.tapWidgetText("This Deck is gone")

            val opened = assertNotNull(shadowOf(targetContext as Application).nextStartedActivity)
            assertEquals(CardAnalysisWidgetConfig::class.java.name, opened.component?.className)
            assertEquals(WIDGET_ID, opened.getAppWidgetId())
        }

    @Test
    fun `deck picker widget has a recovery state when the collection cannot be opened`() =
        runTest {
            DeckPickerWidgetPreferences(targetContext).saveSelectedDecks(WIDGET_ID, listOf(Consts.DEFAULT_DECK_ID.toString()))
            enableNullCollection()

            val widget = targetContext.renderWidget(DeckPickerWidget(), width = 320, height = 166, id = WIDGET_ID)
            assertTrue("Collection unavailable" in widget.labels())
        }

    @Test
    fun `one Deck widget has a recovery state when the collection cannot be opened`() =
        runTest {
            CardAnalysisWidgetPreferences(targetContext).saveSelectedDeck(WIDGET_ID, Consts.DEFAULT_DECK_ID)
            enableNullCollection()

            val widget = targetContext.renderWidget(CardAnalysisWidget(), width = 166, height = 166, id = WIDGET_ID)
            assertTrue("Collection unavailable" in widget.labels())
        }

    /** The next Card waits on the same queue as these reads. */
    @Test
    fun `covered widgets read the Decks once, when the app leaves the screen`() =
        withPlacedWidgets { process ->
            process.handleLifecycleEvent(Lifecycle.Event.ON_START)

            repeat(3) { answerCard() }
            assertDeckReads(0)

            process.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            assertDeckReads(PLACED_WIDGETS)

            process.handleLifecycleEvent(Lifecycle.Event.ON_START)
            process.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            assertDeckReads(PLACED_WIDGETS)
        }

    @Test
    fun `a change in the background refreshes the widgets at once`() =
        withPlacedWidgets {
            answerCard()
            assertDeckReads(PLACED_WIDGETS)
        }

    /** Places a Deck list and a one Deck widget, with the app in the background. */
    private fun withPlacedWidgets(block: suspend (process: LifecycleRegistry) -> Unit) =
        runTest {
            val deck = addDeck("Japanese").also { addNoteToDeck(it, count = 3) }
            col.decks.select(deck)
            val process = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
            process.currentState = Lifecycle.State.CREATED
            ChangeManager.subscribe(targetContext as AnkiDroidApp) // setUp removed its subscription
            DeckPickerWidgetPreferences(targetContext).saveSelectedDecks(WIDGET_ID, listOf(deck.toString()))
            CardAnalysisWidgetPreferences(targetContext).saveSelectedDeck(AppWidgetId(2), deck)
            placeWidget(WIDGET_ID, DeckPickerWidget::class.java)
            placeWidget(AppWidgetId(2), CardAnalysisWidget::class.java)
            mockkObject(col.sched)
            every { col.sched.deckDueTree() } answers {
                deckReads.incrementAndGet()
                callOriginal()
            }
            try {
                block(process)
            } finally {
                WorkManager.getInstance(targetContext).cancelAllWork() // Glance keeps its sessions open for later changes
                unmockkObject(col.sched)
                ShadowAppWidgetManager.reset()
                process.currentState = Lifecycle.State.CREATED
            }
        }

    private fun placeWidget(
        id: AppWidgetId,
        receiver: Class<out AnalyticsWidgetProvider>,
    ) = shadowOf(AppWidgetManager.getInstance(targetContext))
        .addBoundWidget(id.id, AppWidgetProviderInfo().apply { provider = ComponentName(targetContext, receiver) })

    private suspend fun answerCard() = undoableOp { sched.answerCard(sched.currentQueueState()!!, Rating.GOOD) }

    /** Glance reads on its own threads: waits for [count] reads, then looks for one too many. */
    private fun assertDeckReads(count: Int) {
        advanceRobolectricLooperUntil { deckReads.get() >= count }
        assertEquals(count, deckReads.get())
    }

    private fun View.labels() =
        (this as ViewGroup)
            .descendants
            .filterIsInstance<TextView>()
            .map { it.text.toString() }
            .toList()

    private fun View.tapWidgetText(text: String) {
        val label = (this as ViewGroup).descendants.filterIsInstance<TextView>().first { it.text.toString() == text }
        val button = generateSequence<View>(label) { it.parent as? View }.first { it.hasOnClickListeners() }
        assertTrue(button.performClick())
    }

    companion object {
        private val WIDGET_ID = AppWidgetId(1)
        private const val PLACED_WIDGETS = 2
    }
}
