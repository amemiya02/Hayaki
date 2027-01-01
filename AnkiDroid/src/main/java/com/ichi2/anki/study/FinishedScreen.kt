// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.compose.theme.Haptic
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.perform
import com.ichi2.compose.ui.rememberScrolled
import com.ichi2.compose.ui.scrollingPageEdges
import com.ichi2.compose.ui.segment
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
 * The end of a Deck (docs/redesign/ink-and-signal.md §6.3): when there is more to study, the
 * session's figures, secondary actions, and the primary action docked in the exact box of the
 * study screen's answer area.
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
    val scrollState = rememberScrollState()
    val scrolled by rememberScrolled(scrollState)
    Column(modifier.fillMaxSize().scrollingPageEdges()) {
        ScreenTitleBar(
            title = "",
            onBack = actions::onBack,
            scrolled = scrolled,
        )
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = FINISHED_MAX_WIDTH)
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = foundation.spacing.screenMargin)
                        .padding(top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                FinishedHeadline(state, minutesLeft, canStudyNow)
                if (sessionSummary != null && sessionSummary.reviewCount > 0) {
                    FinishedSessionCard(sessionSummary)
                }
                FinishedSecondaryActions(state, actions)
                if (state.deckDescription.isNotBlank()) AboutDeck(state.deckDescription)
            }
        }
        FinishedDockedAction(state, canStudyNow, actions)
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
    val spokenTitle = stringResource(CommonR.string.finished_title, state.deckName)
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
                tint = foundation.colors.onBackgroundMuted,
                modifier = Modifier.size(24.dp),
            )
        }
        Column(
            modifier =
                Modifier
                    .padding(top = 16.dp)
                    .semantics {
                        heading()
                        contentDescription = spokenTitle
                    },
        ) {
            Text(
                text = stringResource(R.string.finished_headline),
                style = foundation.type.pageTitle,
                color = foundation.colors.onBackground,
            )
            Text(
                text = state.deckName,
                style = foundation.type.studyTitle,
                color = foundation.colors.onBackground,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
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
        lines.forEachIndexed { index, line ->
            Text(
                text = line,
                style = foundation.type.lead.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = if (index == 0) 8.dp else 4.dp),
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

/**
 * Primary action docked in the exact box of the study screen's answer area (64dp high, 16dp corners,
 * 16dp side margins, 12dp top, 8dp bottom + navigation bar inset, max 640dp on tablet).
 */
@Composable
private fun FinishedDockedAction(
    state: FinishedState,
    canStudyNow: Boolean,
    actions: FinishedActions,
) {
    val foundation = MaterialTheme.foundation
    val spacing = foundation.spacing
    val view = LocalView.current
    val nextDeck = state.nextDeck
    val isLargeText = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) Motion.PRESSED_BUTTON else 1f,
        animationSpec = foundation.motion.press(),
        label = "finished primary press",
    )
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(start = spacing.screenMargin, top = 12.dp, end = spacing.screenMargin, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Button(
            onClick = {
                view.perform(Haptic.MAIN_ACTION)
                when {
                    canStudyNow -> actions.onStudy(state.deckId)
                    nextDeck != null -> actions.onStudy(nextDeck.id)
                    else -> actions.onBack()
                }
            },
            interactionSource = interactions,
            modifier =
                Modifier
                    .widthIn(max = FINISHED_MAX_WIDTH)
                    .fillMaxWidth()
                    .heightIn(min = spacing.answerButton)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }.testTag(FINISHED_PRIMARY_ACTION_TAG),
            shape = foundation.shapes.large,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = foundation.colors.primary,
                    contentColor = foundation.colors.onPrimary,
                ),
            elevation = null,
            border = if (focused) BorderStroke(2.dp, foundation.colors.onPrimary) else null,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
        ) {
            when {
                canStudyNow ->
                    Text(
                        text = stringResource(CommonR.string.study_action),
                        style = foundation.type.answer,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                nextDeck != null ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = pluralStringResource(R.plurals.finished_next_deck, nextDeck.cards, nextDeck.cards),
                            style = foundation.type.caption.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                            color = foundation.colors.onPrimary.copy(alpha = NEXT_DECK_SUBTITLE_ALPHA),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = nextDeck.name,
                            style = foundation.type.answer,
                            color = foundation.colors.onPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = if (isLargeText) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                else ->
                    Text(
                        text = stringResource(CommonR.string.finished_back),
                        style = foundation.type.answer,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
            }
        }
    }
}

private class SecondaryAction(
    val title: String,
    @DrawableRes val icon: Int,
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
                icon = R.drawable.symbol_visibility,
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
            if (!state.isFiltered) {
                add(
                    SecondaryAction(
                        title = with(context) { TR.sentenceCase.customStudy },
                        icon = R.drawable.symbol_auto_stories,
                        onClick = actions::onCustomStudy,
                    ),
                )
            }
            add(
                SecondaryAction(
                    title = with(context) { TR.sentenceCase.deckOptions },
                    icon = R.drawable.symbol_tune,
                    onClick = actions::onDeckOptions,
                ),
            )
            if (state.reason != FinishedReason.Buried && unbury != null) add(unbury)
            if (state.isFiltered) {
                add(
                    SecondaryAction(
                        title = TR.actionsRebuild(),
                        icon = R.drawable.symbol_refresh,
                        opensScreen = false,
                        onClick = actions::onRebuild,
                    ),
                )
                add(
                    SecondaryAction(
                        title = empty,
                        icon = R.drawable.symbol_clear_all,
                        opensScreen = false,
                        onClick = actions::onEmpty,
                    ),
                )
            }
        }
    Column {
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
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier =
            Modifier
                .segment(isFirst, isLast, interactions = interactions)
                .heightIn(min = foundation.spacing.listRow)
                .clickable(role = Role.Button, interactionSource = interactions, onClick = action.onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            painter = painterResource(action.icon),
            contentDescription = null,
            tint = foundation.colors.onBackgroundMuted,
            modifier = Modifier.size(24.dp),
        )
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
    Column(Modifier.segment(isFirst = true, isLast = true, interactions = interactions)) {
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

internal const val FINISHED_PRIMARY_ACTION_TAG = "finished_primary_action"
private val FINISHED_MAX_WIDTH = 640.dp
private const val NEXT_DECK_SUBTITLE_ALPHA = 0.8f
private const val LARGE_TEXT_SCALE = 1.75f
