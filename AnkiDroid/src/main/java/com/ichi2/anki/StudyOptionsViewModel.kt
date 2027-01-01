// SPDX-FileCopyrightText: 2026 Ashish Yadav <mailtoashish693@gmail.com>
// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import anki.collection.OpChanges
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CollectionManager.withOpenColOrNull
import com.ichi2.anki.common.destinations.StudyStart
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.Decks
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.libanki.Utils
import com.ichi2.anki.libanki.mediaFolder
import com.ichi2.anki.libanki.sched.DeckNode
import com.ichi2.anki.libanki.sched.REPORT_LIMIT
import com.ichi2.anki.observability.undoableOp
import com.ichi2.anki.progress.HasProgress
import com.ichi2.anki.progress.ProgressManager
import com.ichi2.anki.study.DeckKind
import com.ichi2.anki.study.StudyAvailability
import com.ichi2.anki.study.currentDeckStudyState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File

class StudyOptionsViewModel :
    ViewModel(),
    HasProgress<StudyOptionsProgress> {
    override val progressManager = ProgressManager<StudyOptionsProgress>()

    val flowOfState: StateFlow<StudyOptionsState>
        field = MutableStateFlow<StudyOptionsState>(StudyOptionsState.Loading)
    val state: StudyOptionsState get() = flowOfState.value

    val flowOfIsFilteredDeck: StateFlow<Boolean>
        field = MutableStateFlow(false)
    val isFilteredDeck: Boolean get() = flowOfIsFilteredDeck.value

    val flowOfHaveBuried: StateFlow<Boolean>
        field = MutableStateFlow(false)
    val haveBuried: Boolean get() = flowOfHaveBuried.value

    val flowOfSelectedDeckId: StateFlow<DeckId>
        field = MutableStateFlow(0L)
    val selectedDeckId: DeckId get() = flowOfSelectedDeckId.value

    /** The collection's media directory, used to resolve images in deck descriptions. */
    val flowOfMediaDir: StateFlow<File?>
        field = MutableStateFlow<File?>(null)
    val mediaDir: File? get() = flowOfMediaDir.value

    private var hasLoadedOnce = false
    private var preferVisibleDeck = false
    private var initialFallbackDeckId: DeckId? = null

    /**
     * Refreshes the deck statistics, deck name, description, and menu-state flags from
     * the collection. When [preferVisibleDeck] is true (two-pane tablet layout, S-12) and
     * the collection's selected deck is hidden from the due tree (e.g. an empty Default Deck),
     * displays the first visible deck that has cards left (or the first visible deck) without
     * mutating the collection's selected deck.
     */
    suspend fun refreshData(preferVisibleDeck: Boolean = false) {
        this.preferVisibleDeck = preferVisibleDeck
        withOpenColOrNull { updateStateFromCollection(preferVisibleDeck) }
    }

    suspend fun rebuildCram(deckId: DeckId) {
        Timber.d("doInBackground - RebuildCram")
        progressManager.withProgress(message = StudyOptionsProgress.REBUILDING_FILTERED_DECK) {
            undoableOp { sched.rebuildFilteredDeck(deckId) }
            withCol { updateStateFromCollection(preferVisibleDeck) }
        }
    }

    suspend fun emptyCram(deckId: DeckId) {
        Timber.d("doInBackgroundEmptyCram")
        progressManager.withProgress(message = StudyOptionsProgress.EMPTYING_FILTERED_DECK) {
            undoableOp { sched.emptyFilteredDeck(deckId) }
            withCol { updateStateFromCollection(preferVisibleDeck) }
        }
    }

    fun unbury(deckId: DeckId): Job =
        viewModelScope.launch {
            undoableOp<OpChanges> { sched.unburyDeck(deckId) }
        }

    /**
     * See https://github.com/ankitects/anki/blob/b05c9d15986ab4e33daa2a47a947efb066bb69b6/qt/aqt/overview.py#L226-L272
     */
    private fun Collection.updateStateFromCollection(preferVisibleDeck: Boolean = false) {
        val isInitialLoad = !hasLoadedOnce
        hasLoadedOnce = true
        val fallbackNode =
            if (preferVisibleDeck) {
                val fullTree = sched.deckDueTree()
                if (fullTree.find(decks.selected()) != null) {
                    initialFallbackDeckId = null
                    null
                } else if (isInitialLoad) {
                    (
                        fullTree.children.firstOrNull { it.newCount + it.lrnCount + it.revCount > 0 }
                            ?: fullTree.children.firstOrNull()
                    ).also { initialFallbackDeckId = it?.did }
                } else {
                    initialFallbackDeckId?.let { fullTree.find(it) }.also {
                        if (it == null) initialFallbackDeckId = null
                    }
                }
            } else {
                initialFallbackDeckId = null
                null
            }
        if (fallbackNode != null) {
            updateStateFromVisibleNode(fallbackNode)
            return
        }
        val deck = decks.current()
        val study = currentDeckStudyState()
        val deckId = study.deckId
        var buriedNew = 0
        var buriedLearning = 0
        var buriedReview = 0
        val tree = sched.deckDueTree(deckId)
        if (tree != null) {
            buriedNew = tree.newCount - study.newCardsAvailable
            buriedLearning = tree.learnCount - study.learningCardsAvailable
            buriedReview = tree.reviewCount - study.reviewCardsAvailable
        }
        val isDynamic = study.kind == DeckKind.Filtered
        val description =
            if (isDynamic) {
                null
            } else {
                if (deck.descriptionAsMarkdown) {
                    @Suppress("DEPRECATION")
                    renderMarkdown(deck.description, sanitize = true)
                } else {
                    deck.description
                }
            }
        val data =
            DeckStudyData(
                newCardsToday = study.newCardsAvailable,
                lrnCardsToday = study.learningCardsAvailable,
                revCardsToday = study.reviewCardsAvailable,
                buriedNew = buriedNew,
                buriedLearning = buriedLearning,
                buriedReview = buriedReview,
                totalNewCards = sched.totalNewForCurrentDeck(),
                numberOfCardsInDeck = study.cardCount,
            )

        flowOfIsFilteredDeck.value = isDynamic
        flowOfHaveBuried.value = sched.haveBuried()
        flowOfSelectedDeckId.value = study.deckId
        flowOfMediaDir.value = mediaFolder

        flowOfState.value =
            when {
                study.isEmptyRegularDeck ->
                    StudyOptionsState.Empty(
                        deckId = deckId,
                        deckName = deck.name,
                        data = data,
                    )
                study.availability == StudyAvailability.NoCardsAvailable ->
                    StudyOptionsState.Congrats(
                        deckId = deckId,
                        deckName = deck.name,
                        isDynamic = isDynamic,
                        data = data,
                    )
                else ->
                    StudyOptionsState.StudyOptions(
                        deckId = deckId,
                        deckName = deck.name,
                        deckDescription = description,
                        isDynamic = isDynamic,
                        data = data,
                    )
            }
    }

    private fun Collection.updateStateFromVisibleNode(node: DeckNode) {
        val deckId = node.did
        val deck = decks.getLegacy(deckId) ?: decks.current()
        val isDynamic = deck.isFiltered
        val cardCount = decks.cardCount(deckId, includeSubdecks = true)
        val idsSql = Utils.ids2str(decks.deckAndChildIds(deckId))
        val totalNew =
            db.queryScalar(
                "SELECT count() FROM cards WHERE id IN (SELECT id FROM cards WHERE did IN $idsSql AND queue = ${QueueType.New.code} LIMIT ?)",
                REPORT_LIMIT,
            )
        val haveBuried =
            db.queryScalar(
                "SELECT EXISTS(SELECT 1 FROM cards WHERE did IN $idsSql AND queue IN (${QueueType.SiblingBuried.code}, ${QueueType.ManuallyBuried.code}))",
            ) != 0
        val description =
            if (isDynamic) {
                null
            } else if (deck.descriptionAsMarkdown) {
                @Suppress("DEPRECATION")
                renderMarkdown(deck.description, sanitize = true)
            } else {
                deck.description
            }
        val data =
            DeckStudyData(
                newCardsToday = node.newCount,
                lrnCardsToday = node.lrnCount,
                revCardsToday = node.revCount,
                buriedNew = 0,
                buriedLearning = 0,
                buriedReview = 0,
                totalNewCards = totalNew,
                numberOfCardsInDeck = cardCount,
            )
        flowOfIsFilteredDeck.value = isDynamic
        flowOfHaveBuried.value = haveBuried
        flowOfSelectedDeckId.value = deckId
        flowOfMediaDir.value = mediaFolder
        flowOfState.value =
            when {
                !isDynamic && cardCount == 0 ->
                    StudyOptionsState.Empty(
                        deckId = deckId,
                        deckName = deck.name,
                        data = data,
                    )
                node.newCount + node.lrnCount + node.revCount == 0 ->
                    StudyOptionsState.Congrats(
                        deckId = deckId,
                        deckName = deck.name,
                        isDynamic = isDynamic,
                        data = data,
                    )
                else ->
                    StudyOptionsState.StudyOptions(
                        deckId = deckId,
                        deckName = deck.name,
                        deckDescription = description,
                        isDynamic = isDynamic,
                        data = data,
                    )
            }
    }
}

enum class StudyOptionsProgress {
    REBUILDING_FILTERED_DECK,
    EMPTYING_FILTERED_DECK,
}

class DeckStudyData(
    val newCardsToday: Int,
    val lrnCardsToday: Int,
    val revCardsToday: Int,
    val buriedNew: Int,
    val buriedLearning: Int,
    val buriedReview: Int,
    val totalNewCards: Int,
    val numberOfCardsInDeck: Int,
) {
    /** True if any cards (new, learning, or review) are buried. */
    val hasBuriedCards: Boolean get() = buriedNew > 0 || buriedLearning > 0 || buriedReview > 0
}

sealed interface StudyOptionsState {
    data object Loading : StudyOptionsState

    data class StudyOptions(
        val deckId: DeckId,
        val deckName: String,
        val deckDescription: String?,
        val isDynamic: Boolean,
        val data: DeckStudyData,
    ) : StudyOptionsState

    data class Congrats(
        val deckId: DeckId,
        val deckName: String,
        val isDynamic: Boolean,
        val data: DeckStudyData,
    ) : StudyOptionsState

    data class Empty(
        val deckId: DeckId,
        val deckName: String,
        val data: DeckStudyData,
    ) : StudyOptionsState
}

/** The [DeckStudyData] for any non-[StudyOptionsState.Loading] state, or `null` while loading. */
fun StudyOptionsState.dataOrNull(): DeckStudyData? =
    when (this) {
        is StudyOptionsState.StudyOptions -> data
        is StudyOptionsState.Congrats -> data
        is StudyOptionsState.Empty -> data
        is StudyOptionsState.Loading -> null
    }

/** The deck name for any non-[StudyOptionsState.Loading] state, or `null` while loading. */
fun StudyOptionsState.deckNameOrNull(): String? =
    when (this) {
        is StudyOptionsState.StudyOptions -> deckName
        is StudyOptionsState.Congrats -> deckName
        is StudyOptionsState.Empty -> deckName
        is StudyOptionsState.Loading -> null
    }

fun StudyOptionsState.isFiltered(): Boolean =
    when (this) {
        is StudyOptionsState.StudyOptions -> isDynamic
        is StudyOptionsState.Congrats -> isDynamic
        is StudyOptionsState.Empty -> false
        is StudyOptionsState.Loading -> false
    }

fun StudyOptionsState.deckIdOrNull(): DeckId? =
    when (this) {
        is StudyOptionsState.StudyOptions -> deckId
        is StudyOptionsState.Congrats -> deckId
        is StudyOptionsState.Empty -> deckId
        is StudyOptionsState.Loading -> null
    }

internal fun StudyOptionsState.toStudyStart(): StudyStart? {
    val deckId = deckIdOrNull() ?: return null
    val deckName = deckNameOrNull() ?: return null
    val data = dataOrNull() ?: return null
    return StudyStart(
        deckId = deckId,
        deckPath = Decks.path(deckName),
        new = data.newCardsToday,
        learning = data.lrnCardsToday,
        due = data.revCardsToday,
    )
}
