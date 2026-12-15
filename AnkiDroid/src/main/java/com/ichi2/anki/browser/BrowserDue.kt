// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.ui.graphics.Color
import anki.i18n.FormatTimespanRequest
import com.ichi2.anki.AnkiDroidApp
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.R
import com.ichi2.anki.browser.search.CardState
import com.ichi2.anki.common.time.SECONDS_PER_DAY
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.QueueType
import com.ichi2.compose.theme.HayakiSignals
import kotlin.math.absoluteValue

/** When a Card is due, or the state that gives it no due date. */
internal sealed interface BrowserDue {
    data object New : BrowserDue

    data object Suspended : BrowserDue

    data object Buried : BrowserDue

    /** Due [days] days from today; a negative number is overdue */
    data class InDays(
        val days: Int,
        val learning: Boolean,
    ) : BrowserDue

    /** A learning step, due in [seconds]; its time has come at 0 */
    data class InSeconds(
        val seconds: Long,
    ) : BrowserDue

    /** For comparing the Cards of a Note; null without a due date */
    val daysAway: Double?
        get() =
            when (this) {
                is InDays -> days.toDouble()
                is InSeconds -> seconds.toDouble() / SECONDS_PER_DAY
                New, Suspended, Buried -> null
            }

    companion object {
        /**
         * @param today the scheduler's day number
         * @param now the current time, in seconds since the epoch
         */
        fun of(
            card: Card,
            today: Int,
            now: Long,
        ): BrowserDue {
            when (card.queue) {
                QueueType.Suspended -> return Suspended
                QueueType.ManuallyBuried, QueueType.SiblingBuried -> return Buried
                QueueType.New -> return New
                else -> if (card.type == CardType.New) return New
            }
            // a Filtered Deck borrows the Card: its own due date waits in oDue (matching Engine's due_time)
            val due = if (card.oDid != 0L && card.oDue != 0) card.oDue else card.due
            return if (due > FIRST_TIMESTAMP) {
                InSeconds((due - now).coerceAtLeast(0))
            } else {
                InDays(due - today, learning = card.type == CardType.Lrn || card.type == CardType.Relearning)
            }
        }

        /** A Note's: its Card due soonest, or else the first of New, Buried and Suspended that it has. */
        fun ofNote(cards: List<BrowserDue>): BrowserDue? =
            cards.filter { it.daysAway != null }.minByOrNull { it.daysAway!! }
                ?: cards.firstOrNull { it == New }
                ?: cards.firstOrNull { it == Buried }
                ?: cards.firstOrNull()

        /** Smaller values of a Card's due are a day number or a position, larger ones a time */
        private const val FIRST_TIMESTAMP = 1_000_000_000
    }
}

/**
 * The end of a Browse row: "in 3d", "Today", "New" or "Suspended".
 *
 * @param spoken [text] with its units in full, for screen readers
 */
internal data class DueLabel(
    val text: String,
    val spoken: String,
    val tone: Tone,
) {
    enum class Tone {
        New,
        Learning,
        Due,

        /** No signal: the Card is not due yet, or is suspended or buried */
        Muted,
    }
}

/** The label's colour: the signal of its queue, which every Theme shares, or [muted] ink */
internal fun DueLabel.Tone.color(
    signals: HayakiSignals,
    muted: Color,
): Color =
    when (this) {
        DueLabel.Tone.New -> signals.new
        DueLabel.Tone.Learning -> signals.learning
        DueLabel.Tone.Due -> signals.due
        DueLabel.Tone.Muted -> muted
    }

/** Lengths of time are the Engine's, as on the Rating buttons. */
internal fun Collection.dueLabel(due: BrowserDue): DueLabel {
    fun state(
        state: CardState,
        tone: DueLabel.Tone = DueLabel.Tone.Muted,
    ) = DueLabel(state.label, state.label, tone)

    fun relative(
        seconds: Long,
        tone: DueLabel.Tone,
    ): DueLabel {
        if (seconds == 0L) return TR.browsingToday().let { DueLabel(it, it, tone) }
        val sentence = if (seconds > 0) R.string.browse_due_in else R.string.browse_due_ago
        val length = seconds.absoluteValue.coerceAtLeast(SECONDS_PER_MINUTE).toFloat()

        fun text(context: FormatTimespanRequest.Context) =
            AnkiDroidApp.instance.getString(sentence, backend.formatTimespan(length, context))
        return DueLabel(
            text = text(FormatTimespanRequest.Context.ANSWER_BUTTONS),
            spoken = text(FormatTimespanRequest.Context.INTERVALS),
            tone = tone,
        )
    }

    return when (due) {
        BrowserDue.New -> state(CardState.New, DueLabel.Tone.New)
        BrowserDue.Suspended -> state(CardState.Suspended)
        BrowserDue.Buried -> state(CardState.Buried)
        is BrowserDue.InSeconds -> relative(due.seconds, DueLabel.Tone.Learning)
        is BrowserDue.InDays ->
            relative(
                seconds = due.days * SECONDS_PER_DAY,
                tone =
                    when {
                        due.learning -> DueLabel.Tone.Learning
                        due.days <= 0 -> DueLabel.Tone.Due
                        else -> DueLabel.Tone.Muted
                    },
            )
    }
}

internal fun Collection.browserDue(cards: List<Card>): BrowserDue? {
    val today = sched.today
    val now = TimeManager.time.intTime()
    return BrowserDue.ofNote(cards.map { BrowserDue.of(it, today, now) })
}

private const val SECONDS_PER_MINUTE = 60L
