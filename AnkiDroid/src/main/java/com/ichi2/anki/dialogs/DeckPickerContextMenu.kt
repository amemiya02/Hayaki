// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2015 Timothy Rae <perceptualchaos2@gmail.com>

package com.ichi2.anki.dialogs

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.analytics.AnalyticsDialogFragment
import com.ichi2.anki.compat.requireSerializableCompat
import com.ichi2.anki.contextmenu.DeckPickerMenuContentProvider
import com.ichi2.anki.dialogs.DeckPickerContextMenu.DeckPickerContextMenuOption
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.Decks
import com.ichi2.anki.libanki.sched.Counts.Queue
import com.ichi2.anki.ui.color
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.queueCount
import com.ichi2.anki.utils.ext.requireLong
import com.ichi2.anki.utils.ext.setFragmentResultListener
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.dialogs.SheetAction
import com.ichi2.compose.ui.dialogs.createSheetDialog
import com.ichi2.compose.ui.segment
import com.ichi2.compose.ui.sheets.FoundationSheet
import com.ichi2.anki.common.android.R as CommonR

/**
 * What can be done with a Deck, as a [FoundationSheet] showing the Deck's parent path, name,
 * today's remaining counts, and grouped commands.
 */
class DeckPickerContextMenu : AnalyticsDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        require(args.containsKey(ARG_DECK_ID)) { "Missing argument deck id" }
        require(args.containsKey(ARG_DECK_NAME)) { "Missing argument deck name" }
        require(args.containsKey(ARG_DECK_IS_DYN)) { "Missing argument deck is dynamic" }
        require(args.containsKey(ARG_DECK_HAS_BURIED_IN_DECK)) { "Missing argument deck has buried" }
        val deckId = args.getLong(ARG_DECK_ID)
        val path = Decks.path(args.getString(ARG_DECK_NAME).orEmpty())
        val parents = path.dropLast(1).joinToString(" › ").takeIf { it.isNotEmpty() }
        val deckName = path.lastOrNull().orEmpty()
        val hasCounts = args.containsKey(ARG_NEW_COUNT)
        val newCount = args.getInt(ARG_NEW_COUNT, 0)
        val learnCount = args.getInt(ARG_LEARN_COUNT, 0)
        val reviewCount = args.getInt(ARG_REVIEW_COUNT, 0)
        val manager = parentFragmentManager
        val commands =
            createOptionGroups().map { group ->
                group.map { option ->
                    SheetAction(
                        label = option.label(requireContext()),
                        icon = option.icon,
                        destructive = option == DeckPickerContextMenuOption.DELETE_DECK,
                        onClick = { manager.setDeckPickerContextMenuResult(DeckPickerContextMenuResult(deckId, option)) },
                    )
                }
            }
        return createSheetDialog(requireContext()) {
            FoundationSheet(
                title = deckName,
                subtitle = parents,
                head =
                    if (hasCounts) {
                        { DeckSheetCountsLine(newCount = newCount, learnCount = learnCount, reviewCount = reviewCount) }
                    } else {
                        null
                    },
                onDismiss = ::dismiss,
            ) {
                commands.forEachIndexed { index, group ->
                    if (index > 0) item { Spacer(Modifier.height(8.dp)) }
                    itemsIndexed(group) { row, action ->
                        DeckSheetActionRow(
                            action = action,
                            isFirst = row == 0,
                            isLast = row == group.lastIndex,
                        ) {
                            dismiss()
                            action.onClick()
                        }
                    }
                }
            }
        }
    }

    private fun createOptionGroups(): List<List<DeckPickerContextMenuOption>> =
        sheetOptionGroups(
            isDynamic = requireArguments().getBoolean(ARG_DECK_IS_DYN),
            hasBuriedInDeck = requireArguments().getBoolean(ARG_DECK_HAS_BURIED_IN_DECK),
        )

    enum class DeckPickerContextMenuOption(
        @DrawableRes val icon: Int,
    ) {
        RENAME_DECK(R.drawable.symbol_edit),
        DECK_OPTIONS(R.drawable.symbol_tune),
        CUSTOM_STUDY(R.drawable.symbol_auto_stories),
        DELETE_DECK(CommonR.drawable.symbol_delete),
        EXPORT_DECK(R.drawable.symbol_file_export),
        UNBURY(R.drawable.symbol_visibility),
        CUSTOM_STUDY_REBUILD(R.drawable.symbol_refresh),
        CUSTOM_STUDY_EMPTY(R.drawable.symbol_clear_all),
        CREATE_SUBDECK(R.drawable.symbol_create_new_folder),
        CREATE_SHORTCUT(R.drawable.symbol_keep),
        BROWSE_CARDS(CommonR.drawable.symbol_search),
        EDIT_DESCRIPTION(R.drawable.symbol_description),
        ADD_CARD(CommonR.drawable.symbol_add),
        SCHEDULE_REMINDERS(R.drawable.symbol_notifications),
        STUDY_OPTIONS(R.drawable.symbol_school),
        ;

        fun label(context: Context): String =
            with(context) {
                when (this@DeckPickerContextMenuOption) {
                    RENAME_DECK -> TR.sentenceCase.renameDeck
                    DECK_OPTIONS -> TR.sentenceCase.deckOptions
                    CUSTOM_STUDY -> TR.sentenceCase.customStudy
                    DELETE_DECK -> TR.sentenceCase.deleteDeck
                    EXPORT_DECK -> getString(CommonString.export_deck)
                    UNBURY -> TR.studyingUnbury()
                    CUSTOM_STUDY_REBUILD -> TR.actionsRebuild()
                    CUSTOM_STUDY_EMPTY -> getString(CommonString.empty_cram_label)
                    CREATE_SUBDECK -> getString(CommonString.create_subdeck)
                    CREATE_SHORTCUT -> getString(CommonString.create_shortcut)
                    BROWSE_CARDS -> getString(CommonString.browse_cards)
                    EDIT_DESCRIPTION -> getString(CommonString.edit_deck_description)
                    ADD_CARD -> TR.actionsAdd()
                    SCHEDULE_REMINDERS -> getString(CommonString.schedule_reminders_title)
                    STUDY_OPTIONS -> getString(CommonString.menu__study_options)
                }
            }
    }

    companion object {
        /**
         * S-09 sheet grouping:
         * 1. Study & deck options (filtered: Rebuild, Empty)
         * 2. Cards & subdecks (Add, Browse, Create subdeck)
         * 3. Manage deck (Rename, Edit description, Reminders, Export, Shortcut, Unbury)
         * 4. Delete (destructive, alone at the end)
         *
         * Every option returned by [DeckPickerMenuContentProvider.createOptionGroups] appears in
         * exactly one group.
         */
        @VisibleForTesting
        internal fun sheetOptionGroups(
            isDynamic: Boolean,
            hasBuriedInDeck: Boolean,
        ): List<List<DeckPickerContextMenuOption>> {
            val allowed = DeckPickerMenuContentProvider.createOptionGroups(isDynamic, hasBuriedInDeck).flatten().toSet()
            val groups =
                listOf(
                    listOf(
                        DeckPickerContextMenuOption.STUDY_OPTIONS,
                        DeckPickerContextMenuOption.DECK_OPTIONS,
                        DeckPickerContextMenuOption.CUSTOM_STUDY,
                        DeckPickerContextMenuOption.CUSTOM_STUDY_REBUILD,
                        DeckPickerContextMenuOption.CUSTOM_STUDY_EMPTY,
                    ),
                    listOf(
                        DeckPickerContextMenuOption.ADD_CARD,
                        DeckPickerContextMenuOption.BROWSE_CARDS,
                        DeckPickerContextMenuOption.CREATE_SUBDECK,
                    ),
                    listOf(
                        DeckPickerContextMenuOption.RENAME_DECK,
                        DeckPickerContextMenuOption.EDIT_DESCRIPTION,
                        DeckPickerContextMenuOption.SCHEDULE_REMINDERS,
                        DeckPickerContextMenuOption.EXPORT_DECK,
                        DeckPickerContextMenuOption.CREATE_SHORTCUT,
                        DeckPickerContextMenuOption.UNBURY,
                    ),
                    listOf(DeckPickerContextMenuOption.DELETE_DECK),
                ).map { group -> group.filter { it in allowed } }
                    .filter { it.isNotEmpty() }
            val grouped = groups.flatten().toSet()
            val remainder = allowed.filter { it !in grouped }
            return if (remainder.isEmpty()) groups else groups.dropLast(1) + listOf(remainder) + groups.takeLast(1)
        }

        /**
         * Builds a [DeckPickerContextMenu] for [deckId], reading the deck's name, today's due
         * counts, and dynamic / has-buried flags from the collection.
         */
        suspend fun newInstance(deckId: DeckId): DeckPickerContextMenu =
            withCol {
                val node = sched.deckDueTree(deckId)
                DeckPickerContextMenu().apply {
                    arguments =
                        Bundle().apply {
                            putLong(ARG_DECK_ID, deckId)
                            putString(ARG_DECK_NAME, decks.name(deckId))
                            putBoolean(ARG_DECK_IS_DYN, decks.isFiltered(deckId))
                            putBoolean(ARG_DECK_HAS_BURIED_IN_DECK, sched.haveBuried())
                            putInt(ARG_NEW_COUNT, node?.newCount ?: 0)
                            putInt(ARG_LEARN_COUNT, node?.learnCount ?: 0)
                            putInt(ARG_REVIEW_COUNT, node?.reviewCount ?: 0)
                        }
                }
            }

        @VisibleForTesting
        const val ARG_DECK_ID = "arg_deck_id"

        @VisibleForTesting
        const val ARG_DECK_NAME = "arg_deck_name"

        @VisibleForTesting
        const val ARG_DECK_IS_DYN = "arg_deck_is_dyn"

        @VisibleForTesting
        const val ARG_DECK_HAS_BURIED_IN_DECK = "arg_deck_has_buried_in_deck"

        @VisibleForTesting
        const val ARG_NEW_COUNT = "arg_new_count"

        @VisibleForTesting
        const val ARG_LEARN_COUNT = "arg_learn_count"

        @VisibleForTesting
        const val ARG_REVIEW_COUNT = "arg_review_count"
    }
}

/** Today's counts in the Deck's row colours ("8 new · 1 learning · 12 due"), or "Done for today". */
@Composable
private fun DeckSheetCountsLine(
    newCount: Int,
    learnCount: Int,
    reviewCount: Int,
) {
    val foundation = MaterialTheme.foundation
    val resources = LocalResources.current
    val signals = LocalHayakiSignals.current
    val muted = foundation.colors.onBackgroundMuted
    val style = foundation.type.body.copy(fontFeatureSettings = "tnum")
    val total = newCount + learnCount + reviewCount
    if (total == 0) {
        Text(
            text = stringResource(R.string.finished_headline),
            style = style,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
        )
        return
    }
    val entries =
        listOf(
            Queue.NEW to newCount,
            Queue.LRN to learnCount,
            Queue.REV to reviewCount,
        )
    val summary =
        buildAnnotatedString {
            entries.forEachIndexed { index, (queue, count) ->
                if (index > 0) {
                    withStyle(SpanStyle(color = muted)) { append(" · ") }
                }
                val color = if (count == 0) muted else queue.color(signals)
                val weight = if (count == 0) FontWeight.Normal else FontWeight.Medium
                withStyle(SpanStyle(color = color, fontWeight = weight)) {
                    append(resources.queueCount(queue, count))
                }
            }
        }
    Text(
        text = summary,
        style = style,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
    )
}

@Composable
private fun DeckSheetActionRow(
    action: SheetAction,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val command = MaterialTheme.colorScheme.error.takeIf { action.destructive }
    val interactions = remember { MutableInteractionSource() }
    Row(
        Modifier
            .segment(isFirst, isLast, interactions = interactions)
            .clickable(enabled = action.enabled, role = Role.Button, interactionSource = interactions, onClick = onClick)
            .heightIn(min = foundation.spacing.settingsRow)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(action.icon), contentDescription = null, Modifier.size(24.dp), tint = command ?: colors.onBackgroundMuted)
        Column(Modifier.weight(1f)) {
            Text(
                action.label,
                style = foundation.type.rowTitle,
                color = command ?: colors.onBackground,
            )
        }
    }
}

/**
 * Result delivered by the deck-picker context menus
 *
 * @see DeckPickerContextMenuOption
 * @see DeckPickerContextMenu
 * @see DeckPickerMenuContentProvider
 */
data class DeckPickerContextMenuResult(
    val deckId: DeckId,
    val option: DeckPickerContextMenuOption,
) {
    fun toBundle(): Bundle =
        Bundle().apply {
            putLong(RESULT_DECK_ID, deckId)
            putSerializable(RESULT_CONTEXT_MENU_OPTION, option)
        }

    companion object {
        const val REQUEST_KEY = "request_key_deck_picker_context_menu"
        private const val RESULT_DECK_ID = "deck_id"
        private const val RESULT_CONTEXT_MENU_OPTION = "option"

        fun fromBundle(bundle: Bundle) =
            DeckPickerContextMenuResult(
                deckId = bundle.requireLong(RESULT_DECK_ID),
                option = bundle.requireSerializableCompat<DeckPickerContextMenuOption>(RESULT_CONTEXT_MENU_OPTION),
            )
    }
}

fun FragmentManager.setDeckPickerContextMenuResult(result: DeckPickerContextMenuResult) {
    setFragmentResult(DeckPickerContextMenuResult.REQUEST_KEY, result.toBundle())
}

fun FragmentActivity.setDeckPickerContextMenuResultListener(listener: (DeckPickerContextMenuResult) -> Unit) {
    setFragmentResultListener(DeckPickerContextMenuResult.REQUEST_KEY) { _, bundle ->
        listener(DeckPickerContextMenuResult.fromBundle(bundle))
    }
}
