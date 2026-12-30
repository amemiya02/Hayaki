// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2024 Ashish Yadav <mailtoashish693@gmail.com>

package com.ichi2.anki.instantnoteeditor

import androidx.annotation.CheckResult
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.NoteFieldsCheckResult
import com.ichi2.anki.OnErrorListener
import com.ichi2.anki.checkNoteFieldsResponse
import com.ichi2.anki.common.crashreporting.CrashReportService
import com.ichi2.anki.common.utils.ext.replaceWith
import com.ichi2.anki.instantnoteeditor.InstantNoteEditorActivity.DialogType
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.Note
import com.ichi2.anki.libanki.NotetypeJson
import com.ichi2.anki.observability.undoableOp
import com.ichi2.anki.progress.HasProgress
import com.ichi2.anki.progress.ProgressManager
import com.ichi2.anki.utils.ext.getAllClozeTextFields
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.text.BreakIterator
import kotlin.math.max

/**
 * ViewModel for managing instant note editing functionality.
 * This ViewModel provides methods for handling note editing operations and
 * managing the state related to instant note editing.
 */
class InstantEditorViewModel :
    ViewModel(),
    OnErrorListener,
    HasProgress<InstantEditorProgress> {
    override val onError = MutableSharedFlow<String>()

    override val progressManager = ProgressManager<InstantEditorProgress>()

    /** Errors or Warnings related to the edit fields that might occur when trying to save note */
    val instantEditorError = MutableSharedFlow<String?>()

    val currentClozeNumber: StateFlow<Int>
        field = MutableStateFlow(1)

    // List to store the cloze integers
    private val intClozeList = mutableListOf<Int>()

    /** The number of words which are marked as cloze deletions */
    @VisibleForTesting
    val clozeDeletionCount get() = intClozeList.size

    val currentClozeMode: StateFlow<InstantNoteEditorActivity.ClozeMode>
        field = MutableStateFlow(InstantNoteEditorActivity.ClozeMode.INCREMENT)

    val actualClozeFieldText: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    val editorMode: StateFlow<InstantNoteEditorActivity.EditMode>
        field = MutableStateFlow(InstantNoteEditorActivity.EditMode.SINGLE_TAP)

    /**
     * Gets the current editor note.
     */
    @VisibleForTesting
    lateinit var editorNote: Note

    /**
     * Representing the currently selected note type.
     *
     * @see NotetypeJson
     */
    val currentlySelectedNotetype: LiveData<NotetypeJson>
        field = MutableLiveData<NotetypeJson>()

    var deckId: DeckId? = null

    /** Representing the type of dialog to be displayed.
     * @see DialogType*/
    val dialogType: StateFlow<DialogType?>
        field = MutableStateFlow<DialogType?>(null)

    init {
        viewModelScope.launch {
            // get the current selected deck unless it's a filtered deck in which case use the
            // 'Default' deck
            val selectedDeck =
                withCol {
                    val selectedDeck = decks.getLegacy(decks.selected())
                    if (selectedDeck == null || selectedDeck.isFiltered) {
                        decks.getDefault()
                    } else {
                        selectedDeck
                    }
                }
            deckId = selectedDeck.id

            // setup the note type
            // TODO: Use did here
            val noteType = withCol { notetypes.all().firstOrNull { it.isCloze } }
            if (noteType == null) {
                dialogType.value = DialogType.NO_CLOZE_NOTE_TYPES_DIALOG
                return@launch
            }

            @Suppress("RedundantRequireNotNullCall") // postValue lint requires this
            val clozeNoteType = requireNotNull(noteType) { "noteType" }
            Timber.d("Changing to cloze type note")
            currentlySelectedNotetype.postValue(clozeNoteType)
            Timber.i("Using note type '%d", clozeNoteType.id)
            editorNote = withCol { Note.fromNotetypeId(this@withCol, clozeNoteType.id) }

            dialogType.value = DialogType.SHOW_EDITOR_DIALOG
        }
    }

    /**
     * Checks the note fields and calls [saveNote] if all fields are valid.
     * If [skipClozeCheck] is set to true, the cloze field check is skipped.
     *
     * @param skipClozeCheck Indicates whether to skip the cloze field check.
     * @return A [SaveNoteResult] indicating the outcome of the operation.
     */
    suspend fun checkAndSaveNote(skipClozeCheck: Boolean = false): SaveNoteResult =
        progressManager.withProgress(InstantEditorProgress.SAVING_NOTE) {
            if (skipClozeCheck) {
                return@withProgress saveNote()
            }

            val note = editorNote
            val result = checkNoteFieldsResponse(note)
            if (result is NoteFieldsCheckResult.Failure) {
                return@withProgress SaveNoteResult.Warning(result.localizedMessage)
            }
            Timber.d("Note fields check successful, saving note")
            instantEditorError.emit(null)
            saveNote()
        }

    /** Adds the note to the collection.
     * @return If the operation is successful, returns [SaveNoteResult.Success],
     * otherwise returns [SaveNoteResult.Failure].
     */
    private suspend fun saveNote(): SaveNoteResult {
        return try {
            val note = editorNote
            val deckId = deckId ?: return SaveNoteResult.Failure()

            Timber.d("Note and deck id not null, adding note")
            undoableOp { addNote(note, deckId) }

            SaveNoteResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Error saving note")
            CrashReportService.sendExceptionReport(e, "InstantEditorViewModel::saveNote")
            SaveNoteResult.Failure()
        }
    }

    private fun shouldResetClozeNumber(number: Int) {
        intClozeList.remove(number)

        currentClozeNumber.value =
            when {
                // Reset cloze number if the list is empty
                intClozeList.isEmpty() -> 1
                currentClozeMode.value == InstantNoteEditorActivity.ClozeMode.INCREMENT ->
                    (intClozeList.maxOrNull() ?: 0) + 1
                else -> currentClozeNumber.value
            }
    }

    /**
     * Extracts the cloze ordinals from text (if any).
     *
     * `"{{c2::text}} {{c1::more}}"` => `[2, 1]`
     */
    @CheckResult
    private fun getClozeOrdinals(text: String): List<Int> =
        clozePattern
            .findAll(text)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .toList()

    /**
     * Retrieves all cloze text fields from the current editor note's note type.
     *
     * This method accesses the `editorNote` property to fetch its associated note type
     * and then retrieves all cloze text fields using the [getAllClozeTextFields] method.
     *
     * @return A list of strings representing the cloze text fields in the current editor note's note type.
     */
    fun getClozeFields(): List<String> = editorNote.notetype.getAllClozeTextFields()

    /**
     * Set the warning message to be displayed in editor dialog
     */
    fun setWarningMessage(message: String?) {
        viewModelScope.launch {
            instantEditorError.emit(message)
        }
    }

    private fun incrementClozeNumber() {
        Timber.d("Incrementing cloze number: $currentClozeNumber")
        currentClozeNumber.value++
    }

    fun setClozeFieldText(text: String?) {
        actualClozeFieldText.value = text
        intClozeList.replaceWith(getClozeOrdinals(text ?: ""))
        currentClozeNumber.value =
            when (currentClozeMode.value) {
                InstantNoteEditorActivity.ClozeMode.INCREMENT -> (intClozeList.maxOrNull() ?: 0) + 1
                InstantNoteEditorActivity.ClozeMode.NO_INCREMENT -> intClozeList.maxOrNull() ?: 1
            }
    }

    /**
     * Creates or removes the cloze deletion for a word around the given offset.
     *
     * This method first checks if the provided text already contains a cloze deletion.
     * If it does, it returns the clean text. If not, it creates a new cloze
     * deletion for the text, optionally including punctuation if present at the end of the text.
     *
     * The method also handles incrementing the cloze number based on the current cloze mode.
     *
     * @param text the text to be converted into a cloze deletion
     * @return the cloze-deleted version of the input text or clean text if already cloze
     */
    fun buildClozeText(text: String): String {
        val cloze = processClozeUndo(text)
        if (cloze != null) {
            Timber.d("Text contains cloze, removed cloze")
            return cloze
        }

        Timber.d("Text doesn't have cloze, selecting and adding cloze")

        val clozeNumber = currentClozeNumber.value
        if (currentClozeMode.value == InstantNoteEditorActivity.ClozeMode.INCREMENT) {
            incrementClozeNumber()
        }
        intClozeList.add(clozeNumber)

        val range = clozeRange(text)
        return text.replaceRange(range, "{{c$clozeNumber::${text.substring(range)}}}")
    }

    /**
     * The part of [word] a cloze hides: all but the punctuation around it, or all if there is nothing else.
     *
     * `(Note(s)),` => `Note(s)`
     */
    private fun clozeRange(word: String): IntRange {
        val start = word.indexOfFirst { !it.isPunctuation() }
        // "::" would start a hint and "}}" would end the cloze
        if (start == -1) return 0 until (word.indexOf("}}").takeIf { it != -1 } ?: word.length)
        val limit = word.indexOfAny(listOf("::", "}}"), start).takeIf { it != -1 } ?: word.length
        var end = word.substring(0, limit).indexOfLast { !it.isPunctuation() }
        // brackets opened in the word are closed in it
        var open = 0
        for (i in start..end) {
            if (word[i].category == CharCategory.START_PUNCTUATION) open++
            if (word[i].category == CharCategory.END_PUNCTUATION) open--
        }
        while (open > 0 && end + 1 < limit && word[end + 1].category == CharCategory.END_PUNCTUATION) {
            open--
            end++
        }
        return start..end
    }

    /**
     * This method extracts the cloze number (if present) from a given word
     * that indicates a cloze deletion (a blank replaced with a number).
     * If the pattern matches, it extracts the number from the captured group
     * and converts it to an integer, otherwise it returns null.
     *
     * Example: word is {{c`number`::`text`}} then it extracts `number`
     *
     * @param word The word to be analyzed for a cloze number.
     * @return The extracted cloze number as an integer if found, otherwise null.
     */
    fun getWordClozeNumber(word: String): Int? {
        val matcher = clozePattern.find(word)
        return matcher
            ?.groups
            ?.get(1)
            ?.value
            ?.toIntOrNull()
    }

    fun getWordsFromFieldText(): List<String> {
        val sentence = actualClozeFieldText.value ?: ""
        return findWords(sentence).map { sentence.substring(it) }
    }

    /** Replaces the word at [index] of [getWordsFromFieldText], and leaves the text around it as it is */
    fun editWord(
        index: Int,
        edit: (String) -> String,
    ) {
        val sentence = actualClozeFieldText.value ?: return
        val range = findWords(sentence).getOrNull(index) ?: return
        setClozeFieldText(sentence.replaceRange(range, edit(sentence.substring(range))))
    }

    /** Where the words of [sentence] are: what is between spaces, with each cloze and each Chinese or Japanese word on its own */
    private fun findWords(sentence: String): List<IntRange> {
        val clozes = clozePattern.findAll(sentence).map { it.range }
        val clozeEdges = clozes.flatMap { listOf(it.first, it.last + 1) }.toSet()
        // A cloze is one word: with letters in its place, the spaces, punctuation and braces in it are not seen
        val text = clozePattern.replace(sentence) { "a".repeat(it.value.length) }

        return betweenSpaces.findAll(text).toList().flatMap { match ->
            val start = match.range.first
            val boundaries = match.range.filter { it in clozeEdges }.mapTo(mutableListOf()) { it - start }
            if (sentence.substring(match.range).any { Character.UnicodeScript.of(it.code) in scriptsWithoutSpaces }) {
                boundaries += dictionaryBoundaries(match.value)
            }
            val cuts = boundaries.mapNotNull { cutNear(it, match.value) }
            (cuts + 0 + match.value.length).toSortedSet().zipWithNext { from, to -> start + from until start + to }
        }
    }

    private fun dictionaryBoundaries(text: String): List<Int> {
        val boundaries = BreakIterator.getWordInstance().apply { setText(text) }
        return generateSequence(boundaries.first()) { boundaries.next().takeIf { it != BreakIterator.DONE } }.toList()
    }

    /**
     * Where to cut [text] at a [boundary] of two words: the punctuation between them stays with the first one,
     * and from an opening bracket or quote on with the second. Punctuation alone is not a word.
     */
    private fun cutNear(
        boundary: Int,
        text: String,
    ): Int? {
        var start = boundary
        while (start > 0 && text[start - 1].isPunctuation()) start--
        var end = boundary
        while (end < text.length && text[end].isPunctuation()) end++
        if (start == 0 || end == text.length) return null
        return (start until end).firstOrNull { text[it].opens() } ?: end
    }

    fun updateClozeNumber(
        word: String,
        newClozeNumber: Int,
    ): String = clozePattern.replace(word) { matchResult -> "{{c$newClozeNumber::${matchResult.groupValues[2]}}}" }

    /**
     * Removes the cloze deletion marker and surrounding delimiters from a word.
     *
     * @param word The word having a potential cloze deletion.
     * @return The cleaned word with the cloze deletion marker and delimiters removed,
     * or the original word if no match is found.
     */
    fun getCleanClozeWords(word: String): String = clozePattern.replace(word) { matchResult -> matchResult.groupValues[2] }

    /**
     * Processes a cloze-deleted word and removes cloze if any, if a user tap the words twice then
     * it will detect the cloze and remove it and revert the text to its original state.
     *
     * @param text The text to be analyzed for cloze deletion.
     * @return The processed text with the cloze deletion marker and delimiters removed
     *         (if applicable), the original text if no match is found, or null
     *         if an undo is confirmed.
     */
    private fun processClozeUndo(text: String): String? {
        val matchResult = clozePattern.find(text)
        val capturedClozeNumber = matchResult?.groups?.get(1)?.value
        if (capturedClozeNumber != null && currentClozeNumber.value - capturedClozeNumber.toInt() == 1) {
            decrementClozeNumber()
        }

        if (matchResult == null) {
            Timber.d("No match found for the input text")
            return null
        }

        matchResult.groups[1]
            ?.value
            ?.toInt()
            ?.let { shouldResetClozeNumber(it) }

        return getCleanClozeWords(text)
    }

    fun setEditorMode(mode: InstantNoteEditorActivity.EditMode) {
        editorMode.value = mode
    }

    private fun decrementClozeNumber() {
        val newValue = currentClozeNumber.value - 1
        currentClozeNumber.value = max(1, newValue)
    }

    fun toggleClozeMode() {
        val newMode =
            when (currentClozeMode.value) {
                InstantNoteEditorActivity.ClozeMode.INCREMENT -> {
                    if (intClozeList.isNotEmpty()) {
                        decrementClozeNumber()
                    }
                    InstantNoteEditorActivity.ClozeMode.NO_INCREMENT
                }
                InstantNoteEditorActivity.ClozeMode.NO_INCREMENT -> {
                    if (intClozeList.isNotEmpty()) {
                        incrementClozeNumber()
                    }
                    InstantNoteEditorActivity.ClozeMode.INCREMENT
                }
            }
        currentClozeMode.value = newMode
    }
}

enum class InstantEditorProgress {
    SAVING_NOTE,
}

/**
 * Represents the result of saving a note operation.
 * Has three possible outcomes: `Success`, `Failure`, and `Warning`.
 */
sealed class SaveNoteResult {
    /**
     * Indicates that the save note operation was successful.
     */
    data object Success : SaveNoteResult()

    /**
     * Indicates that the save note operation failed.
     *
     * @property message An optional message describing the reason for the failure.
     */
    data class Failure(
        val message: String? = null,
    ) : SaveNoteResult()

    /**
     * Indicates that the save note operation completed with a warning.
     *
     * Example, when user tries to save cloze field with no cloze
     *
     * @property message A message describing the warning.
     */
    data class Warning(
        val message: String?,
    ) : SaveNoteResult()
}

/**
 * A compiled regular expression pattern used to match cloze deletions within a string.
 *
 * This pattern is designed to identify text formatted as cloze deletions, which are commonly
 * used in educational materials. The pattern follows the format:
 * {{c`number`::`content`}}
 *
 * The first "}}" ends the cloze, as in the Engine. The punctuation around it is not part of the match, as it may be the
 * braces of the next cloze.
 */
val clozePattern = Regex("""\{\{c(\d+)::(.*?)\}\}""", RegexOption.DOT_MATCHES_ALL)

/** `\s` alone means only ASCII in unit tests, but Unicode on Android */
private val betweenSpaces = Regex("""[^\s\p{Z}]+""")

private val scriptsWithoutSpaces =
    setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)

private fun Char.isPunctuation() = category.code.startsWith('P')

private fun Char.opens() = category == CharCategory.START_PUNCTUATION || category == CharCategory.INITIAL_QUOTE_PUNCTUATION
