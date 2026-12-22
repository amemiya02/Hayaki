// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.notes.Note
import anki.notes.NoteFieldsCheckResponse
import com.ichi2.anki.noteeditor.openNoteEditorWithArgs
import com.ichi2.testutils.rules.BackendOverrideRule
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import net.ankiweb.rsdroid.Backend
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The Note Editor says when the first field is already used by another Note, as it is typed */
@RunWith(AndroidJUnit4::class)
class NoteEditorDuplicateCheckTest : RobolectricTest() {
    @get:Rule
    val backendOverride = BackendOverrideRule()

    private data class Check(
        val text: String,
        val onMainThread: Boolean,
    )

    private val checks = CopyOnWriteArrayList<Check>()

    @Volatile
    private var whileChecking: (String) -> Unit = {}

    private lateinit var previousQueue: CoroutineDispatcher

    @Before
    fun recordChecks() {
        backendOverride.replaceWith {
            object : Backend() {
                override fun noteFieldsCheck(input: Note): NoteFieldsCheckResponse {
                    val text = input.getFields(0)
                    checks += Check(text, Looper.getMainLooper().isCurrentThread)
                    whileChecking(text)
                    return super.noteFieldsCheck(input)
                }
            }
        }
        addBasicNote("cat", "meows")
        previousQueue = CollectionManager.setTestDispatcher(Dispatchers.IO.limitedParallelism(1), useReentrantLock = false)
    }

    @After
    fun restoreQueue() {
        CollectionManager.setTestDispatcher(previousQueue)
    }

    @Test
    fun `typing checks for duplicates once it pauses, away from the main thread`() {
        val editor = openEditor()

        for (text in listOf("c", "ca", "cat")) editor.setFieldValueFromUi(0, text)
        advanceRobolectricLooperUntil { editor.saysDuplicate }

        assertEquals(listOf(Check("cat", onMainThread = false)), checks)

        editor.setFieldValueFromUi(0, "cats")
        advanceRobolectricLooperUntil { !editor.saysDuplicate }
    }

    @Test
    fun `an answer for text which has changed since is ignored`() {
        val editor = openEditor()
        val checkingOldText = CountDownLatch(1)
        val newTextTyped = CountDownLatch(1)
        whileChecking = { text ->
            if (text == "cat") {
                checkingOldText.countDown()
                newTextTyped.await(5, TimeUnit.SECONDS)
            } else {
                assertFalse(editor.saysDuplicate, "the answer for the old text")
            }
        }

        editor.setFieldValueFromUi(0, "cat")
        advanceRobolectricLooperUntil { checkingOldText.count == 0L }
        editor.setFieldValueFromUi(0, "cats")
        newTextTyped.countDown()
        advanceRobolectricLooperUntil { checks.last().text == "cats" }

        assertFalse(editor.saysDuplicate)
    }

    @Test
    fun `the first field is still marked after a visit to its Card Templates`() {
        val editor = openEditor()
        editor.setFieldValueFromUi(0, "cat")
        advanceRobolectricLooperUntil { editor.saysDuplicate }

        editor.onTemplateEditorResult()

        advanceRobolectricLooperUntil(lazyMessage = { "the duplicate mark is gone" }) { editor.saysDuplicate }
    }

    private fun openEditor(): NoteEditorFragment {
        val editor = openNoteEditorWithArgs(NoteEditorFragment.addNoteArgs())
        advanceRobolectricLooper()
        // the check of the empty field, when the editor opens
        advanceRobolectricLooperUntil { checks.isNotEmpty() }
        checks.clear()
        return editor
    }

    private val NoteEditorFragment.saysDuplicate: Boolean
        get() = generateSequence(getFieldForTest(0).parent) { it.parent }.firstNotNullOf { it as? FieldEditLine }.duplicate
}
