// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.R
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.minutesText
import com.ichi2.compose.theme.Haptic
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.perform
import com.ichi2.anki.common.android.R as CommonR

/** The Study action shows while a Deck has Cards left today. An empty collection has nothing to study. */
internal val DeckListScreenState.offersStudy: Boolean
    get() = !isEmptyCollection && dueToday > 0

/**
 * The Study action (docs/redesign/ink-and-signal.md §5.2): the one primary button of the deck list,
 * "▶ Study 36" — 56dp high, 16dp corners, filled play symbol (24dp), padding 16 / 8 / 20.
 *
 * When [expanded] is supplied (from the navigation bar's hide signal on phones), it collapses to a
 * 56x56 icon button together with the navigation bar using `settle` physics; otherwise it follows
 * [listState] scrolling. Leaves by alpha + scale 0.9 in 150ms when the last Card is studied.
 */
@Composable
internal fun StudyAction(
    state: DeckListScreenState,
    listState: LazyListState,
    actions: DeckListActions,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    visible: Boolean = state.offersStudy,
) {
    val foundation = MaterialTheme.foundation
    val motion = foundation.motion
    val context = LocalContext.current
    val resources = LocalResources.current
    val view = LocalView.current
    val isExpanded by remember(listState, expanded) {
        derivedStateOf { expanded ?: (listState.firstVisibleItemIndex == 0) }
    }
    val left = state.dueToday.coerceAtLeast(1)
    val label = resources.getQuantityString(CommonR.plurals.study_action_count, left, left)
    val detail =
        state.minutesLeft?.let {
            resources.getQuantityString(CommonR.plurals.study_action_detail, left, left, resources.minutesText(it.coerceAtLeast(1)))
        }
    val currentDeck = state.decks.firstOrNull { it.isSelected } ?: state.currentStudyDeck
    val deckActions =
        buildList {
            state.currentStudyDeck?.let { deck ->
                val studyDeck = resources.getString(CommonR.string.study_deck, deck.lastDeckNameComponent)
                add(
                    CustomAccessibilityAction(studyDeck) {
                        actions.onStudyCurrentDeck(deck.did)
                        true
                    },
                )
            }
            // the Engine has no Custom Study of a Filtered Deck
            if (currentDeck != null && !currentDeck.filtered) {
                add(
                    CustomAccessibilityAction(with(context) { TR.sentenceCase.customStudy }) {
                        actions.onCustomStudy(currentDeck.did)
                        true
                    },
                )
            }
        }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter =
            if (motion.enabled) {
                fadeIn(motion.state()) + scaleIn(motion.state(), initialScale = EXIT_SCALE)
            } else {
                EnterTransition.None
            },
        exit =
            if (motion.enabled) {
                fadeOut(motion.state()) + scaleOut(motion.state(), targetScale = EXIT_SCALE)
            } else {
                ExitTransition.None
            },
        label = "study action visibility",
    ) {
        val interactions = remember { MutableInteractionSource() }
        val pressed by interactions.collectIsPressedAsState()
        val focused by interactions.collectIsFocusedAsState()
        val pressScale by animateFloatAsState(
            targetValue = if (pressed && motion.enabled) Motion.PRESSED_BUTTON else 1f,
            animationSpec = motion.press(),
            label = "study action press",
        )
        val shape = foundation.shapes.large
        val labelEnterSpec = if (motion.enabled) tween<Float>(LABEL_IN_MILLIS, delayMillis = LABEL_IN_DELAY_MILLIS) else snap()
        Box(
            modifier =
                Modifier
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }.defaultMinSize(minWidth = STUDY_ACTION_HEIGHT, minHeight = STUDY_ACTION_HEIGHT)
                    .height(STUDY_ACTION_HEIGHT)
                    .clip(shape)
                    .background(foundation.colors.primary)
                    .then(if (focused) Modifier.border(BorderStroke(2.dp, foundation.colors.onPrimary), shape) else Modifier)
                    .clickable(
                        interactionSource = interactions,
                        indication = androidx.compose.material3.ripple(color = foundation.colors.onPrimary),
                        role = Role.Button,
                        onClick = {
                            view.perform(Haptic.MAIN_ACTION)
                            actions.onStudyAll()
                        },
                    ).animateContentSize(animationSpec = motion.settle())
                    .padding(
                        start = if (isExpanded) EXPANDED_START_PADDING else 0.dp,
                        end = if (isExpanded) EXPANDED_END_PADDING else 0.dp,
                    ).testTag(STUDY_ACTION_TAG)
                    .semantics {
                        if (detail != null) stateDescription = detail
                        customActions = deckActions
                    },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isExpanded) ICON_LABEL_GAP else 0.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.symbol_play_arrow_filled),
                    contentDescription = if (isExpanded) null else label,
                    tint = foundation.colors.onPrimary,
                    modifier = Modifier.size(24.dp),
                )
                AnimatedVisibility(
                    visible = isExpanded,
                    enter = if (motion.enabled) fadeIn(labelEnterSpec) else EnterTransition.None,
                    exit = if (motion.enabled) fadeOut(motion.quick()) else ExitTransition.None,
                    label = "study action label",
                ) {
                    Text(
                        text = label,
                        style = foundation.type.answer.copy(fontFeatureSettings = "tnum"),
                        color = foundation.colors.onPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

internal const val STUDY_ACTION_TAG = "study_action"
private val STUDY_ACTION_HEIGHT = 56.dp
private val EXPANDED_START_PADDING = 16.dp
private val ICON_LABEL_GAP = 8.dp
private val EXPANDED_END_PADDING = 20.dp
private const val LABEL_IN_MILLIS = 120
private const val LABEL_IN_DELAY_MILLIS = 40
private const val EXIT_SCALE = 0.9f
