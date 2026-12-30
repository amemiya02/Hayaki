// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2025 Hari Srinivasan <harisrini21@gmail.com>

package com.ichi2.anki.contextmenu

import android.view.Menu
import android.view.MenuItem
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.dialogs.DeckPickerContextMenu
import com.ichi2.anki.dialogs.DeckPickerContextMenu.DeckPickerContextMenuOption
import com.ichi2.anki.dialogs.DeckPickerContextMenuResult
import com.ichi2.anki.dialogs.setDeckPickerContextMenuResult
import com.ichi2.anki.libanki.DeckId

/**
 * MenuContentProvider implementation for DeckPicker for providing deck specific context menu items.
 */
class DeckPickerMenuContentProvider(
    private val id: DeckId,
    private val isDynamic: Boolean,
    private val hasBuriedInDeck: Boolean,
    private val deckPicker: DeckPicker,
) : MenuContentProvider {
    override fun populateMenu(menu: Menu) {
        val options = createOptionsList()
        options.forEachIndexed { index, option ->
            menu.add(0, index, index, option.label(deckPicker))
        }
    }

    override fun onMenuItemSelected(item: MenuItem): Boolean {
        val options = createOptionsList()
        val selectedOption = options.getOrNull(item.itemId) ?: return false

        deckPicker.supportFragmentManager.setDeckPickerContextMenuResult(
            DeckPickerContextMenuResult(deckId = id, option = selectedOption),
        )
        return true
    }

    override fun onPrepareMenu(menu: Menu) {
    }

    /** The commands of [DeckPickerContextMenu], in the same order */
    private fun createOptionsList(): List<DeckPickerContextMenuOption> = createOptionGroups(isDynamic, hasBuriedInDeck).flatten()

    companion object {
        /**
         * Builds a [DeckPickerMenuContentProvider] for [deckId] (reading the dynamic /
         * has-buried flags from the collection) and shows it as a popup anchored at
         * ([x], [y]) on the deck picker's recycler view.
         */
        suspend fun show(
            deckPicker: DeckPicker,
            deckId: DeckId,
            x: Float,
            y: Float,
        ) {
            val provider =
                withCol {
                    DeckPickerMenuContentProvider(
                        id = deckId,
                        isDynamic = decks.isFiltered(deckId),
                        hasBuriedInDeck = sched.haveBuried(),
                        deckPicker = deckPicker,
                    )
                }
            val anchorParent = deckPicker.deckPickerBinding.deckPickerContent
            val target = deckPicker.deckPickerBinding.deckList
            MouseContextMenuHandler(viewGroup = anchorParent, menuContentProvider = provider)
                .showContextMenu(view = target, x = x, y = y)
        }

        /** What can be done with a Deck: studying it first, then its Cards, its settings, and deleting it last and alone. */
        fun createOptionGroups(
            isDynamic: Boolean,
            hasBuriedInDeck: Boolean,
        ): List<List<DeckPickerContextMenuOption>> =
            listOf(
                listOfNotNull(
                    DeckPickerContextMenuOption.STUDY_OPTIONS,
                    DeckPickerContextMenuOption.CUSTOM_STUDY.takeIf { !isDynamic },
                    DeckPickerContextMenuOption.CUSTOM_STUDY_REBUILD.takeIf { isDynamic },
                    DeckPickerContextMenuOption.CUSTOM_STUDY_EMPTY.takeIf { isDynamic },
                    DeckPickerContextMenuOption.UNBURY.takeIf { hasBuriedInDeck },
                ),
                listOfNotNull(
                    DeckPickerContextMenuOption.ADD_CARD,
                    DeckPickerContextMenuOption.BROWSE_CARDS,
                    DeckPickerContextMenuOption.CREATE_SUBDECK.takeIf { !isDynamic },
                ),
                listOfNotNull(
                    DeckPickerContextMenuOption.DECK_OPTIONS,
                    DeckPickerContextMenuOption.SCHEDULE_REMINDERS,
                    DeckPickerContextMenuOption.EDIT_DESCRIPTION.takeIf { !isDynamic },
                    DeckPickerContextMenuOption.RENAME_DECK,
                ),
                listOf(DeckPickerContextMenuOption.EXPORT_DECK, DeckPickerContextMenuOption.CREATE_SHORTCUT),
                listOf(DeckPickerContextMenuOption.DELETE_DECK),
            )
    }
}
