// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.R
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.minutesText
import com.ichi2.compose.theme.foundation
import com.ichi2.anki.common.android.R as CommonR

/** The Study action shows while a Deck has Cards left today. An empty collection has nothing to study. */
internal val DeckListScreenState.offersStudy: Boolean
    get() = !isEmptyCollection && dueToday > 0

/**
 * The Study action (docs/redesign/ink-and-signal.md §5.2): the one primary button of the deck list, "▶ Study 36". It
 * shrinks to its icon once the list scrolls.
 *
 * Studying one Deck is a tap on its row, and Custom Study is in the row's menu, so the button hides
 * no gesture. A screen reader gets both, for the current Deck, as custom actions.
 */
@Composable
internal fun StudyAction(
    state: DeckListScreenState,
    listState: LazyListState,
    actions: DeckListActions,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val context = LocalContext.current
    val resources = LocalResources.current
    val expanded by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    val left = state.dueToday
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
    val animate = remember(context) { Animations.areAnimationsEnabled(context) }
    // without animations the button is drawn anew in its other size, instead of stretching to it
    key(if (animate) Unit else expanded) {
        ExtendedFloatingActionButton(
            onClick = actions::onStudyAll,
            expanded = expanded,
            icon = { Icon(painterResource(R.drawable.symbol_play_arrow), contentDescription = label) },
            text = { Text(label, style = foundation.type.answer.copy(fontFeatureSettings = "tnum")) },
            shape = foundation.shapes.addButton,
            containerColor = foundation.colors.primary,
            contentColor = foundation.colors.onPrimary,
            modifier =
                modifier.testTag(STUDY_ACTION_TAG).semantics {
                    if (detail != null) stateDescription = detail
                    customActions = deckActions
                },
        )
    }
}

internal const val STUDY_ACTION_TAG = "study_action"
