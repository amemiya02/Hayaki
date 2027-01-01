// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.Flag
import com.ichi2.anki.libanki.UndoStepCounter

/**
 * What the study bar above the Card shows.
 *
 * @param deckPath the Deck of the current Card, one entry per level (`中文::HSK 4` is `[中文, HSK 4]`)
 * @param counts the remaining counts, or `null` when the collection hides the remaining count
 * @param minutesLeft the time-remaining estimate in minutes, or `null` when it is not shown
 * @param progress how much of the session is done, from 0 to 1, or `null` when it is not shown
 * @param isLoaded false before the first Deck and count state arrive (for a cold launch with no [StudyStart])
 */
data class StudyBarState(
    val deckPath: List<String> = emptyList(),
    val counts: StudyCounts? = null,
    val minutesLeft: Int? = null,
    val progress: Float? = null,
    val isLoaded: Boolean = true,
)

/**
 * What the user put on the current Card to find it again.
 *
 * @param flag the Card's Flag, or `null` without one
 * @param flagName the Flag's name, which the user may have changed, for screen readers
 */
data class CardMarks(
    val flag: Flag? = null,
    val flagName: String? = null,
    val isMarked: Boolean = false,
)

/**
 * What briefly takes the place of the counts line in the study bar, so that nothing is drawn
 * over the Card. Each notice is its own event: two equal messages in a row both show.
 */
sealed class StudyBarNotice {
    /**
     * The Undo chip after a Rating: "↶ Good · 3d". Tapping it undoes the Rating.
     *
     * @param interval when the Card comes back, as its Rating button showed it: `3d`, `<10m`
     * @param spokenInterval the same in words, for screen readers: `3 days`
     * @param undoStep the collection's undo counter right after this Rating; 0 when unknown
     */
    class Rated(
        val rating: Rating,
        val interval: String,
        val spokenInterval: String,
        val undoStep: UndoStepCounter = 0,
    ) : StudyBarNotice()

    /**
     * A message that would otherwise cover the Card: a leech, a Card Template's toast, "Card buried".
     *
     * @param isLeech a leech warning: it is set in the Learning colour and stays until the next
     * Rating, instead of [StudyBarNotices.MESSAGE_HOLD]
     */
    class Message(
        val text: String,
        val isLeech: Boolean = false,
    ) : StudyBarNotice()
}
