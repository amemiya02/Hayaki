// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import com.ichi2.anki.common.destinations.StudyStart
import com.ichi2.anki.common.time.SECONDS_PER_DAY
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.Decks
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.libanki.Utils.ids2str
import com.ichi2.anki.libanki.sched.DeckNode

/** What the finished screen says about the selected Deck once it has nothing left to study. */
data class FinishedState(
    val deckId: DeckId,
    /** The Deck's own name, without its parents' */
    val deckName: String,
    val isFiltered: Boolean,
    /** Cards of this Deck which can be studied now: it was refilled while the screen showed */
    val cardsReady: Int,
    /** When the Deck has Cards again, or null for a filtered Deck, which gets none by itself tomorrow */
    val nextCards: NextCards?,
    /** New Cards are waiting, but the Deck's daily limit for new Cards was reached. */
    val newLimit: ReachedLimit?,
    /** Reviews are waiting, but the Deck's daily review limit was reached. */
    val reviewLimit: ReachedLimit?,
    /** Cards buried until the next day, by the person or as siblings. */
    val buriedCards: Int,
    /** Where Continue goes, or null if no other Deck has Cards. */
    val nextDeck: NextDeck?,
    /** The Deck's description as HTML, when the Deck shows it on this screen; otherwise empty. */
    val deckDescription: String,
    /** Seed for the study bar when continuing directly to [nextDeck]. */
    val nextDeckStart: StudyStart? = null,
) {
    /** The one reason the screen leads with. */
    val reason: FinishedReason
        get() =
            when {
                newLimit != null || reviewLimit != null -> FinishedReason.DailyLimit
                nextCards is NextCards.LaterToday -> FinishedReason.LearningLater
                buriedCards > 0 -> FinishedReason.Buried
                else -> FinishedReason.Done
            }
}

/** The four ways a Deck can be finished. */
enum class FinishedReason {
    DailyLimit,
    LearningLater,
    Buried,
    Done,
}

/** [studied] Cards today, where the Deck allows [limit]. A parent Deck can stop it earlier. */
data class ReachedLimit(
    val studied: Int,
    val limit: Int,
)

/** A Deck to go on with, and the Cards it has left */
data class NextDeck(
    val id: DeckId,
    val name: String,
    val cards: Int,
)

/** Read under the collection lock so every fact refers to the same Deck and moment. */
fun Collection.finishedState(): FinishedState {
    val deck = decks.current()
    // first: on a new day, the Engine unburies Cards when it builds the tree
    val deckTree = sched.deckDueTree()
    val cardsReady = sched.counts().count()
    val info = sched.congratulationsInfo()
    // Cards remain because of a limit only if none can be studied. A filtered Deck has no limits.
    val isLimited = cardsReady == 0 && !deck.isFiltered
    val learningLater =
        info.secsUntilNextLearn
            .takeIf { info.learnRemaining > 0 && it < SECONDS_PER_DAY }
            ?.let { NextCards.LaterToday(TimeManager.time.intTimeMS() + it * 1000L) }
    val (newLimit, reviewLimit) =
        if (isLimited) {
            reachedLimits(deck.id, info.newRemaining, info.reviewRemaining)
        } else {
            null to null
        }
    val nextNode = deckTree.nextDeckNodeAfter(deck.id)
    return FinishedState(
        deckId = deck.id,
        deckName = Decks.path(deck.name).last(),
        isFiltered = deck.isFiltered,
        cardsReady = cardsReady,
        nextCards = learningLater ?: if (deck.isFiltered) null else NextCards.NextDay(sched.dayCutoff * 1000),
        newLimit = newLimit,
        reviewLimit = reviewLimit,
        buriedCards = if (info.haveSchedBuried || info.haveUserBuried) buriedCards(deck.id) else 0,
        nextDeck = nextNode?.let { NextDeck(it.did, it.lastDeckNameComponent, it.newCount + it.lrnCount + it.revCount) },
        deckDescription = info.deckDescription,
        nextDeckStart =
            nextNode?.let {
                StudyStart(
                    deckId = it.did,
                    deckPath = Decks.path(it.fullDeckName),
                    new = it.newCount,
                    learning = it.lrnCount,
                    due = it.revCount,
                )
            },
    )
}

/**
 * The Deck to continue with once [finished] has nothing left: the next one in the order of the
 * deck list which has Cards, starting again from the top after the last. The finished Deck's own
 * children are done with it.
 */
internal fun DeckNode.nextDeckAfter(finished: DeckId): NextDeck? =
    nextDeckNodeAfter(finished)?.let { NextDeck(it.did, it.lastDeckNameComponent, it.newCount + it.lrnCount + it.revCount) }

private fun DeckNode.nextDeckNodeAfter(finished: DeckId): DeckNode? {
    val decks = filterNot { it.isSyntheticDeck }
    val index = decks.indexOfFirst { it.did == finished }
    val after =
        if (index < 0) {
            decks
        } else {
            decks.drop(index + 1).dropWhile { it.depth > decks[index].depth } + decks.take(index)
        }
    return after.firstOrNull { it.hasCardsReadyToStudy() }
}

/**
 * The Deck's own daily limits reached today, or `null` when stopped by a parent or child Deck's
 * limit instead. When `newCardsIgnoreReviewLimit` is off, new Cards count toward the review limit
 * and can be blocked by it even with no review Cards waiting.
 */
private fun Collection.reachedLimits(
    deckId: DeckId,
    newRemaining: Boolean,
    reviewRemaining: Boolean,
): Pair<ReachedLimit?, ReachedLimit?> {
    if (!newRemaining && !reviewRemaining) return null to null
    val config = decks.getDeckConfigsForUpdate(deckId)
    val limits = config.currentDeck.limits
    val preset = decks.configDictForDeckId(deckId)
    val studied = sched.countsForDeckToday(deckId)
    val newCap =
        when {
            limits.newTodayActive -> limits.newToday
            limits.hasNew() -> limits.new
            else -> preset.new.perDay
        }
    val newLimit =
        if (newRemaining && studied.new >= newCap) {
            ReachedLimit(studied = studied.new, limit = newCap)
        } else {
            null
        }
    val reviewCap =
        when {
            limits.reviewTodayActive -> limits.reviewToday
            limits.hasReview() -> limits.review
            else -> preset.rev.perDay
        }
    val includesNew = !config.newCardsIgnoreReviewLimit
    val reviewed = studied.review + if (includesNew) studied.new else 0
    val reviewLimit =
        if ((reviewRemaining || (newLimit == null && newRemaining && includesNew)) && reviewed >= reviewCap) {
            ReachedLimit(studied = reviewed, limit = reviewCap)
        } else {
            null
        }
    return newLimit to reviewLimit
}

private fun Collection.buriedCards(deckId: DeckId): Int {
    val queues = listOf(QueueType.ManuallyBuried, QueueType.SiblingBuried).joinToString { it.code.toString() }
    val deckIds = ids2str(decks.deckAndChildIds(deckId))
    return db.queryScalar("select count() from cards where queue in ($queues) and did in $deckIds")
}
