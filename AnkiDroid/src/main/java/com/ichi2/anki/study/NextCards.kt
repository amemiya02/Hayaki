// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.ui.minutesText
import kotlinx.coroutines.delay
import java.util.Date
import com.ichi2.anki.common.android.R as CommonR

/** When there is something to study again, once nothing is left now */
sealed interface NextCards {
    val atMillis: Long

    /** A learning Card is back later today */
    data class LaterToday(
        override val atMillis: Long,
    ) : NextCards

    /** The Engine's next day starts, and resets today's limits */
    data class NextDay(
        override val atMillis: Long,
    ) : NextCards
}

/**
 * When the next Cards come over every Deck. It reads the same queue as the Engine's
 * congratulations info, which answers for the current Deck only: a learning Card is handed out
 * up to the learn-ahead limit early.
 */
fun Collection.nextCards(): NextCards {
    val nextDay = sched.dayCutoff
    val learnAhead = sched.learnAheadSeconds()
    val cutoff = TimeManager.time.intTime() + learnAhead
    // The Engine counts learning Cards with due < now + learnAhead, so the earliest uncounted one
    // has due >= cutoff and becomes ready one second after due - learnAhead.
    val firstLearningDue =
        db.queryLongScalar(
            "select min(due) from cards where queue = ${QueueType.Lrn.code} and due >= ?",
            cutoff,
        )
    val readyAt = firstLearningDue - learnAhead + 1
    return if (firstLearningDue > 0 && readyAt < nextDay) {
        NextCards.LaterToday(readyAt * 1000)
    } else {
        NextCards.NextDay(nextDay * 1000)
    }
}

/** "Next card in 8 min". The Engine never says less than a minute. */
internal fun Context.nextCardInText(minutes: Int): String =
    getString(CommonR.string.next_card_in, resources.minutesText(minutes.coerceAtLeast(1)))

/** The time of day, as the device shows it: "04:00", "4:00 AM" */
internal fun Context.timeOfDayText(millis: Long): String = DateFormat.getTimeFormat(this).format(Date(millis))

internal fun minutesUntil(
    atMillis: Long,
    nowMillis: Long,
): Int = ((atMillis - nowMillis + MINUTE_MILLIS - 1) / MINUTE_MILLIS).toInt().coerceAtLeast(0)

/**
 * The whole minutes until [atMillis], counted down while the screen is in front; 0 once it is
 * reached. The clock is read when the screen comes to the front, then the wait is counted, so that
 * the countdown ends even under a test's fixed clock.
 */
@Composable
internal fun rememberMinutesUntil(atMillis: Long): Int {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var minutes by remember(atMillis) { mutableIntStateOf(minutesUntil(atMillis, TimeManager.time.intTimeMS())) }
    LaunchedEffect(atMillis, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var left = atMillis - TimeManager.time.intTimeMS()
            while (left > 0) {
                minutes = minutesUntil(left, 0)
                val step = (left - 1) % MINUTE_MILLIS + 1
                delay(step)
                left -= step
            }
            minutes = 0
        }
    }
    return minutes
}

private const val MINUTE_MILLIS = 60_000L
