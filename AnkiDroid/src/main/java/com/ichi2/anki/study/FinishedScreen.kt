// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.ui.formatCount
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.segmentShape
import com.ichi2.compose.ui.focusRing
import com.ichi2.anki.common.android.R as CommonR

/** What the person can do once a Deck is finished */
interface FinishedActions {
    fun onBack()

    /** Studies the finished Deck again, or the next one */
    fun onStudy(deckId: Long)

    fun onCustomStudy()

    fun onDeckOptions()

    fun onUnbury()

    fun onRebuild()

    fun onEmpty()

    /** The countdown to the next learning Card ended */
    fun onNextCardReady()
}

/**
 * The end of a Deck (docs/redesign/ink-and-signal.md §6.3): when there is more to study, the session's figures, where
 * to go on, and what else the Deck offers.
 */
@Composable
fun FinishedScreen(
    state: FinishedState,
    actions: FinishedActions,
    modifier: Modifier = Modifier,
    sessionSummary: ReviewSessionSummary? = null,
) {
    val foundation = MaterialTheme.foundation
    val nextCards = state.nextCards
    val minutesLeft = if (nextCards is NextCards.LaterToday) rememberMinutesUntil(nextCards.atMillis) else null
    LaunchedEffect(minutesLeft) {
        if (minutesLeft == 0) actions.onNextCardReady()
    }
    val canStudyNow = state.cardsReady > 0 || minutesLeft == 0
    Box(modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 820.dp).fillMaxSize()) {
            IconButton(onClick = actions::onBack, modifier = Modifier.padding(4.dp)) {
                Icon(
                    painter = painterResource(CommonR.drawable.symbol_arrow_back),
                    contentDescription = stringResource(androidx.appcompat.R.string.abc_action_bar_up_description),
                    tint = foundation.colors.onBackground,
                )
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = foundation.spacing.screenMargin)
                        .padding(top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                FinishedHeadline(state, minutesLeft, canStudyNow)
                if (sessionSummary != null && sessionSummary.reviewCount > 0) {
                    FinishedSessionCard(sessionSummary)
                }
                FinishedPrimaryButton(state, canStudyNow, actions)
                FinishedSecondaryActions(state, actions)
                if (state.deckDescription.isNotBlank()) AboutDeck(state.deckDescription)
            }
        }
    }
}

@Composable
private fun FinishedHeadline(
    state: FinishedState,
    minutesLeft: Int?,
    canStudyNow: Boolean,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column {
        // a status, so neutral: the accent marks only actions (docs/redesign/ink-and-signal.md §4.1 rules 2 and 3)
        Box(
            modifier =
                Modifier
                    .size(foundation.spacing.pageMark)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(CommonR.drawable.symbol_check),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = stringResource(CommonR.string.finished_title, state.deckName),
            style = foundation.type.pageTitle,
            color = foundation.colors.onBackground,
            modifier = Modifier.padding(top = 16.dp).semantics { heading() },
        )
        val next =
            when (val nextCards = state.nextCards) {
                // the Study button says it
                is NextCards.LaterToday -> minutesLeft?.takeUnless { canStudyNow }?.let(context::nextCardInText)
                is NextCards.NextDay -> stringResource(CommonR.string.new_day_at, context.timeOfDayText(nextCards.atMillis))
                // the Engine's longer strings are wrapped with line breaks, which its web page collapsed
                null -> TR.studyingThisIsASpecialDeckFor().replace(Regex("""\s*\n\s*"""), " ").trim()
            }
        val lines =
            listOfNotNull(
                state.newLimit?.let { limitText(CommonR.string.finished_new_limit, it) },
                state.reviewLimit?.let { limitText(CommonR.string.finished_review_limit, it) },
                next,
            )
        for (line in lines) {
            Text(
                text = line,
                style = foundation.type.lead.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** "New card limit reached · 20 of 20". A limit that a parent Deck set stops this one before its own. */
@Composable
private fun limitText(
    reached: Int,
    limit: ReachedLimit,
): String {
    val text = stringResource(reached)
    if (limit.limit <= 0 || limit.studied < limit.limit) return text
    return text + " · " + stringResource(CommonR.string.finished_limit_progress, limit.studied, limit.limit)
}

/** Study this Deck again if it has Cards, or go on with the next one, or return to the deck list */
@Composable
private fun FinishedPrimaryButton(
    state: FinishedState,
    canStudyNow: Boolean,
    actions: FinishedActions,
) {
    val foundation = MaterialTheme.foundation
    val nextDeck = state.nextDeck
    val label =
        when {
            canStudyNow -> stringResource(CommonR.string.study_action)
            nextDeck != null ->
                stringResource(CommonR.string.finished_continue, nextDeck.name) + " · " + LocalResources.current.formatCount(nextDeck.cards)
            else -> stringResource(CommonR.string.finished_back)
        }
    Button(
        onClick = {
            when {
                canStudyNow -> actions.onStudy(state.deckId)
                nextDeck != null -> actions.onStudy(nextDeck.id)
                else -> actions.onBack()
            }
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = foundation.spacing.primaryButton),
        shape = CircleShape,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = foundation.colors.primary,
                contentColor = foundation.colors.onPrimary,
            ),
        elevation = null,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Text(label, style = foundation.type.button.copy(fontFeatureSettings = "tnum"), textAlign = TextAlign.Center)
    }
}

private class SecondaryAction(
    val title: String,
    val value: String? = null,
    val opensScreen: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
private fun FinishedSecondaryActions(
    state: FinishedState,
    actions: FinishedActions,
) {
    val context = LocalContext.current
    val unbury =
        if (state.buriedCards > 0) {
            SecondaryAction(
                title = TR.studyingUnbury(),
                value = pluralStringResource(CommonR.plurals.finished_buried_cards, state.buriedCards, state.buriedCards),
                opensScreen = false,
                onClick = actions::onUnbury,
            )
        } else {
            null
        }
    val empty = stringResource(CommonString.empty_cram_label)
    val rows =
        buildList {
            // with only buried Cards left, Unbury is the way on
            if (state.reason == FinishedReason.Buried && unbury != null) add(unbury)
            if (!state.isFiltered) add(SecondaryAction(with(context) { TR.sentenceCase.customStudy }, onClick = actions::onCustomStudy))
            add(SecondaryAction(with(context) { TR.sentenceCase.deckOptions }, onClick = actions::onDeckOptions))
            if (state.reason != FinishedReason.Buried && unbury != null) add(unbury)
            if (state.isFiltered) {
                add(SecondaryAction(TR.actionsRebuild(), opensScreen = false, onClick = actions::onRebuild))
                add(SecondaryAction(empty, opensScreen = false, onClick = actions::onEmpty))
            }
        }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, action ->
            SecondaryRow(action, isFirst = index == 0, isLast = index == rows.lastIndex)
        }
    }
}

@Composable
private fun SecondaryRow(
    action: SecondaryAction,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val shape = segmentShape(isFirst, isLast)
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(scheme.surfaceContainerLow)
                .focusRing(interactions, shape)
                .heightIn(min = foundation.spacing.listRow)
                .clickable(role = Role.Button, interactionSource = interactions, onClick = action.onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(action.title, Modifier.weight(1f), style = foundation.type.rowTitle, color = scheme.onSurface)
        if (action.value != null) {
            Text(action.value, style = foundation.type.body, color = scheme.onSurfaceVariant)
        }
        if (action.opensScreen) {
            Icon(
                painter = painterResource(CommonR.drawable.symbol_chevron_right),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The Deck's description, folded away until asked for */
@Composable
private fun AboutDeck(descriptionHtml: String) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(foundation.shapes.group)
            .background(scheme.surfaceContainerLow)
            .focusRing(interactions, foundation.shapes.group),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = foundation.spacing.listRow)
                    .clickable(role = Role.Button, interactionSource = interactions) { expanded = !expanded }
                    .semantics {
                        // screen readers say "expanded" or "collapsed" from the action on offer
                        if (expanded) {
                            collapse {
                                expanded = false
                                true
                            }
                        } else {
                            expand {
                                expanded = true
                                true
                            }
                        }
                    }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(CommonR.string.finished_about_deck),
                Modifier.weight(1f),
                style = foundation.type.rowTitle,
                color = scheme.onSurface,
            )
            Icon(
                painter = painterResource(CommonR.drawable.symbol_expand_more),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp).rotate(if (expanded) 180f else 0f),
            )
        }
        if (expanded) {
            Text(
                text = remember(descriptionHtml) { AnnotatedString.fromHtml(descriptionHtml) },
                style = foundation.type.body,
                color = scheme.onSurface,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            )
        }
    }
}
