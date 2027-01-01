// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.common.destinations

import android.content.Intent
import android.os.Parcelable
import com.ichi2.anki.libanki.DeckId
import kotlinx.parcelize.Parcelize

/**
 * What the caller already knows about the Deck to study, so the study bar has its final text and
 * layout in its first frame before the Engine finishes loading the first Card.
 */
@Parcelize
data class StudyStart(
    val deckId: DeckId,
    val deckPath: List<String>,
    val new: Int,
    val learning: Int,
    val due: Int,
    val minutes: Int? = null,
) : Parcelable

/** Opens a study session for the current Deck or a Deck selected by an external launch. */
sealed class ReviewDeckDestination : Destination() {
    /**
     * Opens the reviewer for the currently selected deck.
     */
    data class CurrentDeck(
        val start: StudyStart? = null,
    ) : ReviewDeckDestination()

    /**
     * Opens the reviewer for [deckId] via the app's entry point, for entry points outside the
     * app: widgets, shortcuts and reminders.
     *
     * @see Intent.FLAG_ACTIVITY_CLEAR_TOP
     */
    data class ExternalLaunch(
        val deckId: DeckId,
    ) : ReviewDeckDestination()
}
