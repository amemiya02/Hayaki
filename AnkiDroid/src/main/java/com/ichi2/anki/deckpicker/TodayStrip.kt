// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import android.content.Context
import android.content.res.Resources
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.libanki.sched.Counts.Queue
import com.ichi2.anki.study.NextCards
import com.ichi2.anki.study.minutesUntil
import com.ichi2.anki.study.nextCardInText
import com.ichi2.anki.study.rememberMinutesUntil
import com.ichi2.anki.study.timeOfDayText
import com.ichi2.anki.ui.color
import com.ichi2.anki.ui.minutesText
import com.ichi2.anki.ui.of
import com.ichi2.anki.ui.queueCount
import com.ichi2.anki.ui.spokenCounts
import com.ichi2.anki.ui.spokenMinutesLeft
import com.ichi2.anki.ui.spokenSentences
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import com.ichi2.anki.common.android.R as CommonR

/** Nothing was studied today and nothing is due: there is no day to sum up, so the list starts at the top */
internal val DeckListScreenState.showsToday: Boolean
    get() = studiedToday > 0 || dueToday > 0

/** "36 cards left" */
internal fun Resources.cardsLeftText(left: Int): String = getQuantityString(CommonR.plurals.today_cards_left, left, left)

/** "about 14 min", and from an hour up "about 2 hr, 5 min" */
internal fun Resources.aboutMinutesText(minutes: Int): String =
    if (minutes < 60) {
        getString(CommonR.string.today_minutes, minutes.coerceAtLeast(1))
    } else {
        getString(CommonR.string.today_time, minutesText(minutes))
    }

internal fun Resources.studiedTodayText(studied: Int): String = getQuantityString(CommonR.plurals.today_studied, studied, studied)

/**
 * "Next cards tomorrow at 04:00" or "Next card in 8 min". Between midnight and the start of the
 * Engine's day, that day is not tomorrow's.
 */
internal fun Context.nextCardsText(
    next: NextCards,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): String =
    when (next) {
        is NextCards.LaterToday -> nextCardInText(minutesUntil(next.atMillis, nowMillis))
        is NextCards.NextDay -> {
            val sameDate =
                Instant.ofEpochMilli(next.atMillis).atZone(zone).toLocalDate() ==
                    Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            val text = if (sameDate) CommonR.string.new_day_at else CommonR.string.today_next_tomorrow
            getString(text, timeOfDayText(next.atMillis))
        }
    }

/**
 * The strip as one sentence each for what is left, its queues and what is done:
 * "36 cards left, about 14 minutes. 12 new, 4 learning, 20 due. 9 studied."
 */
internal fun DeckListScreenState.todayDescription(
    resources: Resources,
    nextCards: String?,
): String =
    resources.spokenSentences(
        buildList {
            if (dueToday > 0) {
                val headline = listOfNotNull(resources.cardsLeftText(dueToday), minutesLeft?.let(resources::spokenMinutesLeft))
                add(headline.joinToString(resources.getString(CommonR.string.spoken_separator)))
                add(resources.spokenCounts(queuesToday))
            } else {
                add(resources.getString(CommonR.string.today_caught_up))
                nextCards?.let(::add)
            }
            if (studiedToday > 0) add(resources.studiedTodayText(studiedToday))
        },
    )

/**
 * Schedules a reload of Decks when the next learning Card becomes ready or the study day rolls
 * over. If nothing is ready yet at that moment (e.g. clock jitter around the Engine's cutoff),
 * retries once a second until the list updates.
 */
@Composable
internal fun ScheduleNextCardsRefresh(
    nextCards: NextCards?,
    dueToday: Int,
    onRefresh: () -> Unit,
) {
    val next = nextCards ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(next, dueToday, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val wait = next.atMillis - TimeManager.time.intTimeMS()
            if (wait > 0) delay(wait)
            onRefresh()
            if (dueToday == 0) {
                while (true) {
                    delay(READY_RETRY_MILLIS)
                    onRefresh()
                }
            }
        }
    }
}

/**
 * The current time for formatting [NextCards.NextDay], updating automatically at midnight so
 * "Next cards tomorrow at 04:00" turns into "New day starts at 04:00" without leaving Decks.
 */
@Composable
private fun rememberNowForNextDay(
    nextDayMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var nowMillis by remember(nextDayMillis, zone) { mutableLongStateOf(TimeManager.time.intTimeMS()) }
    LaunchedEffect(nextDayMillis, zone, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val current = TimeManager.time.intTimeMS()
            nowMillis = current
            val midnightMillis =
                Instant
                    .ofEpochMilli(nextDayMillis)
                    .atZone(zone)
                    .toLocalDate()
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli()
            val wait = midnightMillis - current
            if (wait > 0) {
                delay(wait)
                nowMillis = maxOf(TimeManager.time.intTimeMS(), midnightMillis)
            }
        }
    }
    return nowMillis
}

/**
 * Today over every Deck, above the deck list (docs/redesign/ink-and-signal.md §5.1): how many Cards
 * are left and how long they will take, the day as a bar, then the counts in words. It holds no
 * button: the Study action is the floating button, and a Deck is studied from its row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TodayStrip(
    state: DeckListScreenState,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val resources = LocalResources.current
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val left = state.dueToday
    val nextCards =
        when (val next = state.nextCards.takeIf { left == 0 }) {
            is NextCards.LaterToday -> context.nextCardInText(rememberMinutesUntil(next.atMillis))
            is NextCards.NextDay -> context.nextCardsText(next, rememberNowForNextDay(next.atMillis))
            null -> null
        }
    val description = state.todayDescription(resources, nextCards)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = foundation.spacing.screenMargin)
                .padding(top = 4.dp, bottom = 12.dp)
                .testTag(TODAY_STRIP_TAG)
                .clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text =
                buildAnnotatedString {
                    append(if (left > 0) resources.cardsLeftText(left) else resources.getString(CommonR.string.today_caught_up))
                    val minutes = state.minutesLeft.takeIf { left > 0 }
                    if (minutes != null) {
                        withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Normal)) {
                            append(" · ")
                            append(resources.aboutMinutesText(minutes))
                        }
                    }
                },
            style = foundation.type.lead.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            color = foundation.colors.onBackground,
        )
        TodayBar(state, animate)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val style = foundation.type.body.copy(fontFeatureSettings = "tnum")
            if (left > 0) {
                val signals = LocalHayakiSignals.current
                Queue.entries.forEach { queue ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).background(queue.color(signals), CircleShape))
                        // the words carry the meaning, so colour is never the only cue (docs/redesign/ink-and-signal.md §5.1)
                        Text(resources.queueCount(queue, state.queuesToday.of(queue)), style = style, color = muted)
                    }
                }
            } else if (nextCards != null) {
                Text(nextCards, style = style, color = muted)
            }
            if (state.studiedToday > 0) {
                val studied = resources.studiedTodayText(state.studiedToday)
                Text(if (left > 0 || nextCards != null) "· $studied" else studied, style = style, color = muted)
            }
        }
    }
}

/**
 * The day as one bar: what was studied, in muted ink, then the New, Learning and Due Cards left.
 * Once nothing is left the bar is full in the studied tone.
 */
@Composable
private fun TodayBar(
    state: DeckListScreenState,
    animate: Boolean,
) {
    val signals = LocalHayakiSignals.current
    val studied =
        MaterialTheme.foundation.colors.onBackgroundMuted
            .copy(alpha = STUDIED_ALPHA)
    val segments: List<Pair<Int, Color>> =
        listOf((if (state.dueToday == 0) 1 else state.studiedToday) to studied) +
            Queue.entries.map { state.queuesToday.of(it) to it.color(signals) }
    val total = segments.sumOf { it.first }.coerceAtLeast(1)
    Row(
        modifier = Modifier.fillMaxWidth().height(6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        segments.forEach { (count, colour) ->
            val share = count.toFloat() / total
            val weight =
                if (animate) {
                    val animated by animateFloatAsState(share, tween(BAR_FILL_MILLIS), label = "today bar")
                    animated
                } else {
                    share
                }
            // a share too small to see still shows that the queue is not empty
            if (count > 0) {
                Box(Modifier.weight(weight.coerceAtLeast(MIN_SHARE)).fillMaxHeight().background(colour, CircleShape))
            }
        }
    }
}

/** Marks the Today strip, apart from the Decks' own counts */
internal const val TODAY_STRIP_TAG = "today_strip"

/** The studied part of the bar: muted ink, faint enough to stay behind the signal colours */
private const val STUDIED_ALPHA = 0.4f

/** docs/redesign/ink-and-signal.md §4.7: the Today bar fills in this time */
private const val BAR_FILL_MILLIS = 300

/** The least of the bar a segment takes */
private const val MIN_SHARE = 0.015f

/** Retry delay if the Engine still reports nothing ready right at the scheduled timestamp */
private const val READY_RETRY_MILLIS = 1_000L
