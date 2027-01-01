// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.reviewreminders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.preferences.ScreenTitleAction
import com.ichi2.anki.preferences.SegmentedGroup
import com.ichi2.anki.preferences.SegmentedRow
import com.ichi2.anki.preferences.SettingsChevron
import com.ichi2.anki.preferences.SettingsPage
import com.ichi2.anki.preferences.SettingsSwitch
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.PageHead
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.compose.ui.segment
import com.ichi2.utils.LanguageUtil.withUnicodeIsolation
import com.ichi2.anki.common.android.R as CommonR

internal data class ReminderRow(
    val reminder: ReviewReminder,
    val deckName: String?,
) {
    val deletedDeck get() = reminder.scope is ReviewReminderScope.DeckSpecific && deckName == null
}

/** @param rows null while they load */
@Composable
internal fun ReviewRemindersScreen(
    rows: List<ReminderRow>?,
    deckName: String?,
    onNavigateUp: () -> Unit,
    showWarning: Boolean,
    snackbar: SnackbarHostState,
    onAdd: () -> Unit,
    onEdit: (ReviewReminder) -> Unit,
    onToggle: (ReviewReminder, Boolean) -> Unit,
    onCheck: () -> Unit,
    onSettings: () -> Unit,
) {
    val paper = MaterialTheme.foundation
    val add = stringResource(CommonString.add_reminder)
    val list = rememberLazyListState()
    SettingsPage(
        stringResource(CommonString.review_reminders_title),
        onNavigateUp,
        scroll = list,
        actions = { ScreenTitleAction(CommonR.drawable.symbol_add, add, onAdd) },
    ) { edges ->
        Box(Modifier.fillMaxSize()) {
            // the last row can scroll clear of the snackbar
            val end = edges.calculateBottomPadding() + 48.dp
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = edges.calculateTopPadding(), bottom = end)) {
                if (showWarning) {
                    item(key = "permission-warning") {
                        SegmentedGroup(Modifier.padding(bottom = 16.dp)) {
                            row { isFirst, isLast ->
                                SegmentedRow(
                                    title = stringResource(CommonString.schedule_reminders_unavailable),
                                    summary = stringResource(R.string.review_reminders_check_action),
                                    icon = CommonR.drawable.symbol_warning,
                                    onClick = onCheck,
                                    isFirst = isFirst,
                                    isLast = isLast,
                                    trailing = { SettingsChevron() },
                                )
                            }
                        }
                    }
                }
                if (deckName != null) {
                    item(key = "deck-subtitle") {
                        Text(
                            deckName,
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            style = paper.type.rowTitle,
                            color = paper.colors.onBackground,
                        )
                    }
                }
                if (rows?.isEmpty() == true) {
                    item(key = "empty") {
                        PageHead(
                            icon = R.drawable.symbol_notifications,
                            title = stringResource(CommonString.you_have_no_review_reminders),
                            lines = listOf(stringResource(R.string.polish_reminders_empty_body)),
                            actions = {
                                PrimaryButton(label = add, onClick = onAdd, size = ButtonSize.Large)
                            },
                        )
                    }
                }
                itemsIndexed(rows.orEmpty(), key = { _, row -> row.reminder.id.value }) { index, row ->
                    ReviewReminderRow(row, index == 0, index == rows?.lastIndex, { onEdit(row.reminder) }) { onToggle(row.reminder, it) }
                }
                item(key = "system-controls") {
                    SegmentedGroup(Modifier.padding(top = 24.dp)) {
                        row { isFirst, isLast ->
                            SegmentedRow(
                                title = stringResource(R.string.review_reminders_check_action),
                                summary =
                                    stringResource(
                                        if (showWarning) {
                                            CommonString.schedule_reminders_unavailable
                                        } else {
                                            R.string.review_reminders_check_summary
                                        },
                                    ),
                                icon = R.drawable.symbol_health_and_safety,
                                onClick = onCheck,
                                isFirst = isFirst,
                                isLast = isLast,
                                trailing = { SettingsChevron() },
                            )
                        }
                        row { isFirst, isLast ->
                            SegmentedRow(
                                title = stringResource(CommonString.schedule_reminders_notification_settings_menu),
                                summary = stringResource(R.string.review_reminders_system_settings_summary),
                                icon = R.drawable.symbol_notifications,
                                onClick = onSettings,
                                isFirst = isFirst,
                                isLast = isLast,
                                trailing = {
                                    Icon(
                                        painterResource(R.drawable.symbol_open_in_new),
                                        contentDescription = null,
                                        tint = paper.colors.onBackgroundMuted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = edges.calculateBottomPadding() + 8.dp),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = paper.shapes.medium,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.inversePrimary,
                )
            }
        }
    }
}

@Composable
private fun ReviewReminderRow(
    row: ReminderRow,
    isFirst: Boolean,
    isLast: Boolean,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val paper = MaterialTheme.foundation
    val context = LocalContext.current
    val reminder = row.reminder
    val time = reminder.time.toFormattedString(context)
    val active = !row.deletedDeck && reminder.enabled
    val threshold = reminder.cardTriggerThreshold.threshold
    val conditions =
        buildList {
            if (row.deletedDeck) {
                add(stringResource(R.string.review_reminders_deleted_deck))
            } else {
                add(row.deckName?.let(::withUnicodeIsolation) ?: with(context) { TR.sentenceCase.allDecks })
                add(reminder.days.formatShort(context))
                if (threshold > 1) {
                    add(pluralStringResource(R.plurals.review_reminders_condition_due, threshold, threshold))
                }
                if (reminder.onlyNotifyIfNoReviews) add(stringResource(R.string.review_reminders_condition_unstudied))
            }
        }.joinToString(" · ")
    val interactions = remember { MutableInteractionSource() }
    Row(
        Modifier
            .segment(isFirst, isLast, interactions = interactions)
            .heightIn(min = 72.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .clickable(role = Role.Button, interactionSource = interactions, onClick = onEdit)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                time,
                style = paper.type.summary.copy(fontFeatureSettings = "tnum"),
                color = if (active) paper.colors.onBackground else paper.colors.onBackgroundMuted,
                textDecoration = if (row.deletedDeck) TextDecoration.LineThrough else null,
            )
            Text(
                conditions,
                style = paper.type.body,
                color = if (row.deletedDeck) MaterialTheme.colorScheme.error else paper.colors.onBackgroundMuted,
            )
        }
        val label = stringResource(R.string.review_reminder_switch, time)
        SettingsSwitch(
            checked = active,
            enabled = !row.deletedDeck,
            modifier = Modifier.padding(end = 16.dp).semantics { contentDescription = label },
            onChange = onToggle,
        )
    }
}
