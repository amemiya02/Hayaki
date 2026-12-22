// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.Flag
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.libanki.BrowserDefaults
import com.ichi2.anki.libanki.Note
import com.ichi2.anki.model.CardsOrNotes
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What a Browse row shows, with Anki's starting columns and with the user's own. */
@RunWith(AndroidJUnit4::class)
class BrowserResultRowTest : RobolectricTest() {
    private val cardDefaults = columns(BrowserDefaults.CARD_COLUMNS)
    private val noteDefaults = columns(BrowserDefaults.NOTE_COLUMNS)

    @Test
    fun `the standard row is the sort field, then the answer and the Deck, and when it is due`() =
        runTest {
            val note = addBasicNote("伴う", "to accompany").apply { moveToDeck("Japanese::N3") }
            val row = loadCard(note, cardDefaults)
            assertEquals("伴う", row.title)
            assertEquals(listOf("to accompany", "Japanese › N3"), row.details)
            assertEquals("Card 1", row.template)
            assertEquals(listOf("New"), row.labels.map { it.text })
        }

    @Test
    fun `the standard row of a Note names no Card Template`() =
        runTest {
            val note = addBasicAndReversedNote("Ginkgo", "Tree")
            assertEquals(1, col.setUserFlagForCards(listOf(note.cards()[1].id), Flag.RED.code).count)
            val row = load(note.id, CardsOrNotes.NOTES, noteDefaults)
            assertEquals("Ginkgo", row.title)
            assertEquals(listOf("Tree", "Default"), row.details)
            assertEquals("", row.template)
            assertEquals(listOf(Flag.RED), row.flags)
        }

    @Test
    fun `chosen columns make the row in their order, with Due at its end`() =
        runTest {
            val note = addBasicNote("Ginkgo", "Tree")
            val row = loadCard(note, columns("answer", "cardDue", "note", "noteFld"))
            assertEquals("Tree", row.title)
            assertEquals(listOf("Basic", "Ginkgo"), row.details)
            assertEquals("", row.template)
            assertEquals(listOf("New"), row.labels.map { it.text })
        }

    @Test
    fun `chosen columns without Due still show that a Card is suspended`() =
        runTest {
            val note = addBasicNote("Ginkgo", "Tree")
            assertEquals(emptyList(), loadCard(note, columns("noteFld", "deck")).labels)
            col.sched.suspendCards(listOf(note.firstCard().id))
            val row = loadCard(note, columns("noteFld", "deck"))
            assertEquals(listOf("Suspended"), row.labels.map { it.text })
            assertTrue(row.inactive)
        }

    @Test
    fun `dates are never shown as the Engine writes them`() =
        runTest {
            val note = addBasicNote("Ginkgo", "Tree")
            val dates = loadCard(note, columns("noteFld", "noteCrt", "noteMod", "cardMod")).details
            assertEquals(3, dates.size)
            assertFalse(dates.any { Regex("""\d{4}-\d{2}-\d{2}""").containsMatchIn(it) }, dates.toString())

            assertEquals("Dec 15, 2026", localizedDate("2026-12-15", Locale.US))
            assertEquals("2026年12月15日", localizedDate("2026-12-15", Locale.CHINA))
            assertTrue("09:56" in localizedDate("2026-12-15 @ 09:56", Locale.UK))
            assertEquals("not a date", localizedDate("not a date", Locale.US))
        }

    @Test
    fun `a Flag does not hide that the Note is marked`() =
        runTest {
            val note = addBasicNote("Ginkgo", "Tree")
            note.addTag("marked")
            assertTrue(col.updateNote(note).note)
            assertEquals(1, col.setUserFlagForCards(listOf(note.firstCard().id), Flag.BLUE.code).count)
            val row = loadCard(note, cardDefaults)
            assertTrue(row.marked)
            assertEquals(listOf(Flag.BLUE), row.flags)
        }

    @Test
    fun `Card Templates are named once the results list several`() {
        val listed = ListedTemplates()
        listed.add("Card 1")
        listed.add("Card 1")
        listed.add("")
        assertFalse(listed.areSeveral)
        listed.add("Card 2")
        assertTrue(listed.areSeveral)
    }

    private fun columns(keys: List<String>) = BrowserColumnCollection(keys.map(CardBrowserColumn::fromColumnKey))

    private fun columns(vararg keys: String) = columns(keys.toList())

    private suspend fun loadCard(
        note: Note,
        columns: BrowserColumnCollection,
    ) = load(note.firstCard().id, CardsOrNotes.CARDS, columns)

    private suspend fun load(
        id: Long,
        mode: CardsOrNotes,
        columns: BrowserColumnCollection,
    ): BrowserResultRow {
        withCol {
            // as BrowserOptionsRepository does first: it tells the Engine whether an id is a Card's or a Note's
            mode.saveToCollection(this)
            backend.setActiveBrowserColumns(columns.engineKeys(mode))
        }
        return assertNotNull(loadBrowserResultRow(CardOrNoteId(id), mode, showMediaFilenames = false, columns = columns))
    }
}
