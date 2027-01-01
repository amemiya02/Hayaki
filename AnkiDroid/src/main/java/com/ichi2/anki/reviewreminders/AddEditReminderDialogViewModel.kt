// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2025 Eric Li <ericli3690@gmail.com>

package com.ichi2.anki.reviewreminders

import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.ichi2.anki.common.ALL_DECKS_ID
import com.ichi2.anki.libanki.DeckId
import kotlinx.parcelize.Parcelize

@Parcelize
internal data class ReminderDraft(
    val time: ReviewReminderTime,
    val deckId: DeckId,
    val threshold: String,
    val filter: ReviewReminderThresholdFilter,
    val onlyIfNotStudied: Boolean,
    val days: ReviewReminderDays = ReviewReminderDays.ALL,
) : Parcelable {
    val validThreshold get() = threshold.toIntOrNull()?.takeIf { it >= 0 }
}

class AddEditReminderDialogViewModel(
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val mode = requireNotNull(savedStateHandle.get<AddEditReminderDialog.DialogMode>(AddEditReminderDialog.ARG_DIALOG_MODE))
    private val existingReminder = (mode as? AddEditReminderDialog.DialogMode.Edit)?.reminderToBeEdited
    private val scope = existingReminder?.scope ?: (mode as AddEditReminderDialog.DialogMode.Add).schedulerScope

    private val defaultDraft =
        ReminderDraft(
            time = existingReminder?.time ?: ReviewReminderTime.getCurrentTime(),
            deckId = (scope as? ReviewReminderScope.DeckSpecific)?.did ?: ALL_DECKS_ID,
            threshold = (existingReminder?.cardTriggerThreshold?.threshold ?: 1).toString(),
            filter = existingReminder?.thresholdFilter ?: ReviewReminderThresholdFilter(),
            onlyIfNotStudied = existingReminder?.onlyNotifyIfNoReviews ?: false,
            days = existingReminder?.days ?: ReviewReminderDays.ALL,
        )

    private var initialDraft: ReminderDraft
        get() = savedStateHandle[STATE_INITIAL_DRAFT] ?: defaultDraft
        set(value) {
            savedStateHandle[STATE_INITIAL_DRAFT] = value
        }

    internal val draft =
        savedStateHandle.getMutableStateFlow(
            "reminder_draft",
            defaultDraft,
        )

    internal val hasUnsavedChanges: Boolean
        get() = draft.value != initialDraft

    /** Keeps automatic fallback deck resolution (e.g. empty default deck) from marking the sheet dirty. */
    internal fun applyResolvedDeckId(resolvedId: DeckId) {
        val current = draft.value
        if (current == initialDraft && current.deckId != resolvedId) {
            val updated = current.copy(deckId = resolvedId)
            initialDraft = updated
            draft.value = updated
        } else if (current.deckId != resolvedId) {
            draft.value = current.copy(deckId = resolvedId)
        }
    }

    fun outputStateAsReminder(): ReviewReminder? {
        val current = draft.value
        val threshold = current.validThreshold ?: return null
        if (current.days.isEmpty) return null
        return ReviewReminder.createReviewReminder(
            time = current.time,
            cardTriggerThreshold = ReviewReminderCardTriggerThreshold(threshold),
            scope = if (current.deckId == ALL_DECKS_ID) ReviewReminderScope.Global else ReviewReminderScope.DeckSpecific(current.deckId),
            enabled = existingReminder?.enabled ?: true,
            onlyNotifyIfNoReviews = current.onlyIfNotStudied,
            thresholdFilter = current.filter,
            days = current.days,
        )
    }

    companion object {
        private const val STATE_INITIAL_DRAFT = "reminder_initial_draft"
    }
}
