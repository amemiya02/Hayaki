// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2026 Ashish Yadav <mailtoashish693@gmail.com>

package com.ichi2.anki.instanteditor

import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentDialog
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.NoteEditorFragment
import com.ichi2.anki.NoteEditorPaneFragment
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.instantnoteeditor.InstantEditorViewModel
import com.ichi2.anki.instantnoteeditor.InstantNoteEditorFragment
import com.ichi2.anki.progress.ViewModelProgress
import com.ichi2.testutils.withCollectionAccessOn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import kotlin.coroutines.CoroutineContext

@RunWith(AndroidJUnit4::class)
class InstantNoteEditorActivityTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun `ignored Save does not overwrite the note being saved`() =
        runTest {
            val originalText = "{{c1::Hello}} world"
            val activity = startInstantNoteEditor(originalText)
            compose.onNodeWithContentDescription(getResourceString(CommonString.change_editor_mode)).performClick()
            val viewModel = ViewModelProvider(checkNotNull(activity.currentScreenFragment))[InstantEditorViewModel::class.java]
            val notesBefore = col.noteCount()
            val pendingOperations = ArrayDeque<Runnable>()
            val dispatcher =
                object : CoroutineDispatcher() {
                    override fun dispatch(
                        context: CoroutineContext,
                        block: Runnable,
                    ) {
                        pendingOperations.addLast(block)
                    }
                }

            withCollectionAccessOn(dispatcher) {
                compose.onNodeWithText(getResourceString(CommonString.menu_add)).performClick()
                assertTrue(viewModel.progressManager.progress.value is ViewModelProgress.Active)

                // Complete field validation, but leave insertion queued while the dialog is interactive.
                pendingOperations.removeFirst().run()
                assertEquals("note insertion is pending", 1, pendingOperations.size)
                compose.onNode(hasSetTextAction() and hasText(originalText)).performTextReplacement("")
                compose.onNodeWithText(getResourceString(CommonString.menu_add)).performClick()

                while (pendingOperations.isNotEmpty()) {
                    pendingOperations.removeFirst().run()
                }
            }
            advanceUntilIdle()

            compose.waitUntil(10_000) { activity.currentScreenFragment !is InstantNoteEditorFragment }
            assertEquals("notes added", notesBefore + 1, col.noteCount())
            assertEquals("saved fields must match the validated fields", originalText, col.getNote(viewModel.editorNote.id).fields[0])
        }

    @Test
    fun `tapping Save twice in the no-cloze confirmation adds one note`() =
        runTest {
            startInstantNoteEditor("Hello world")
            val notesBefore = col.noteCount()
            compose.onNodeWithText(getResourceString(CommonString.menu_add)).performClick()
            advanceUntilIdle()
            val save = compose.onNodeWithText(TR.actionsSave()).assertIsDisplayed()

            withCollectionAccessOn(StandardTestDispatcher(testScheduler)) {
                save.performTouchInput { doubleClick() }
                shadowOf(Looper.getMainLooper()).idle()
            }
            advanceUntilIdle()
            assertEquals("notes added", notesBefore + 1, col.noteCount())
        }

    @Test
    fun `tapping Save twice while the note is saving adds one note`() =
        runTest {
            startInstantNoteEditor("{{c1::Hello}} world")
            val notesBefore = col.noteCount()

            withCollectionAccessOn(StandardTestDispatcher(testScheduler)) {
                repeat(2) {
                    compose.onNodeWithText(getResourceString(CommonString.menu_add)).performClick()
                }
            }
            advanceUntilIdle()

            assertEquals("notes added", notesBefore + 1, col.noteCount())
        }

    @Test
    fun `successful Quick Add removes the Instant Note dialog`() =
        runTest {
            val activity = startInstantNoteEditor("{{c1::Hello}} world")
            val notesBefore = col.noteCount()

            val save = compose.onNodeWithText(getResourceString(CommonString.menu_add))
            save.performClick()
            advanceUntilIdle()
            compose.waitUntil(10_000) { activity.currentScreenFragment !is InstantNoteEditorFragment }

            save.assertDoesNotExist()

            assertEquals("notes added", notesBefore + 1, col.noteCount())
        }

    @Test
    fun `back while the note is saving does not close the editor`() =
        runTest {
            val activity = startInstantNoteEditor("{{c1::Hello}} world")

            withCollectionAccessOn(StandardTestDispatcher(testScheduler)) {
                compose.onNodeWithText(getResourceString(CommonString.menu_add)).performClick()
                activity.onBackPressedDispatcher.onBackPressed()

                assertTrue("editor closed while saving", activity.currentScreenFragment is InstantNoteEditorFragment)
            }
            advanceUntilIdle()

            compose.waitUntil(10_000) { activity.currentScreenFragment !is InstantNoteEditorFragment }
        }

    @Test
    fun `Back from the dialog returns to the sharing app`() {
        val activity = startInstantNoteEditor("Shared text")
        compose.onNodeWithText("Shared").assertIsDisplayed()
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        dialog.onBackPressedDispatcher.onBackPressed()
        compose.waitUntil(10_000) { shadowOf(activity).isTaskMovedToBack }
        compose.waitUntil(10_000) { activity.currentScreenFragment !is InstantNoteEditorFragment }
    }

    @Test
    fun `recreation retains the edited shared text`() {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Shared text")
        val controller = openSharedInstantNote(intent, compose)
        compose.onNodeWithText("Shared").performClick().assertIsSelected()

        controller.recreate()

        compose.onNodeWithText("Shared").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun `tapping a word leaves the text around it as it was shared`() {
        val shared = "Pi is  3.14,\nor so\r\n\r\nthey say"
        val activity = startInstantNoteEditor(shared)
        val viewModel = ViewModelProvider(checkNotNull(activity.currentScreenFragment))[InstantEditorViewModel::class.java]

        compose.onNodeWithText("3.14,").performClick()
        compose.onNodeWithText("so").performClick()
        assertEquals("Pi is  {{c1::3.14}},\nor {{c2::so}}\r\n\r\nthey say", viewModel.actualClozeFieldText.value)

        compose.onNodeWithText("3.14,").performClick()
        compose.onNodeWithText("so").performClick()
        assertEquals(shared, viewModel.actualClozeFieldText.value)
    }

    @Test
    fun `neighbouring words of a sentence without spaces can each be hidden`() {
        val shared = "今天很冷，我想回家。"
        val activity = startInstantNoteEditor(shared)
        val viewModel = ViewModelProvider(checkNotNull(activity.currentScreenFragment))[InstantEditorViewModel::class.java]

        compose.onNodeWithText("今天很冷，").performClick()
        compose.onNodeWithText("我想回家。").performClick()
        compose.onNodeWithText("今天很冷，").assertIsSelected()
        compose.onNodeWithText("我想回家。").assertIsSelected()
        assertEquals("{{c1::今天很冷}}，{{c2::我想回家}}。", viewModel.actualClozeFieldText.value)
        assertEquals(3, viewModel.currentClozeNumber.value)

        compose.onNodeWithText("我想回家。").performClick()
        compose.onNodeWithText("今天很冷，").performClick()
        assertEquals(shared, viewModel.actualClozeFieldText.value)
    }

    @Test
    fun `the full editor goes on with the other fields and the Deck`() {
        val deck = addDeck("Shared notes")
        val activity = startInstantNoteEditor("{{c1::Hello}} world")
        val viewModel = ViewModelProvider(checkNotNull(activity.currentScreenFragment))[InstantEditorViewModel::class.java]
        viewModel.deckId = deck
        compose.onNodeWithContentDescription(getResourceString(CommonString.change_editor_mode)).performClick()
        compose.onNode(hasSetTextAction() and hasText("Back Extra")).performTextReplacement("typed\nextra")

        val editor = activity.openFullEditor()

        assertEquals("Cloze", editor.selectedNoteTypeName)
        assertEquals(listOf("{{c1::Hello}} world", "typed\nextra"), editor.currentFieldStrings.toList())
        assertEquals(deck, editor.deckId)
        assertTrue("Back asks before the text is lost", editor.hasUnsavedChanges())
        assertNotEquals("the Deck to study stays", deck, col.decks.selected())
    }

    @Test
    fun `the full editor keeps its own note type for text alone`() {
        val activity = startInstantNoteEditor("Hello world")

        val editor = activity.openFullEditor()

        assertEquals("Basic", editor.selectedNoteTypeName)
        assertEquals(listOf("Hello world", ""), editor.currentFieldStrings.toList())
    }

    private fun DeckPicker.openFullEditor(): NoteEditorFragment {
        compose.onNodeWithContentDescription(getResourceString(CommonString.open_note_editor)).performClick()
        compose.waitUntil(10_000) { (currentScreenFragment as? NoteEditorPaneFragment)?.view != null }
        advanceRobolectricLooper()
        return (currentScreenFragment as NoteEditorPaneFragment).noteEditorFragment
    }

    private fun startInstantNoteEditor(text: String): DeckPicker {
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
        return openSharedInstantNote(intent, compose).get()
    }
}
