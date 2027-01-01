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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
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
                item {
                    deckName?.let {
                        Text(it, Modifier.padding(horizontal = 16.dp), style = paper.type.rowTitle, color = paper.colors.onBackground)
                    }
                    Text(
                        stringResource(R.string.review_reminders_intro, stringResource(R.string.app_name)),
                        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        style = paper.type.body,
                        color = paper.colors.onBackgroundMuted,
                    )
                }
                if (rows?.isEmpty() == true) {
                    item {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                stringResource(CommonString.you_have_no_review_reminders),
                                style = paper.type.body,
                                color = paper.colors.onBackgroundMuted,
                                textAlign = TextAlign.Center,
                            )
                            FilledTonalButton(onAdd, Modifier.heightIn(min = paper.spacing.secondaryButton)) {
                                Text(add, style = paper.type.button)
                            }
                        }
                    }
                }
                itemsIndexed(rows.orEmpty(), key = { _, row -> row.reminder.id.value }) { index, row ->
                    ReviewReminderRow(row, index == 0, index == rows?.lastIndex, { onEdit(row.reminder) }) { onToggle(row.reminder, it) }
                }
                item {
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
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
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
                if (threshold > 1) {
                    add(pluralStringResource(R.plurals.review_reminders_condition_due, threshold, threshold))
                }
                if (reminder.onlyNotifyIfNoReviews) add(stringResource(R.string.review_reminders_condition_unstudied))
            }
        }.joinToString(" · ")
    val interactions = remember { MutableInteractionSource() }
    Row(Modifier.segment(isFirst, isLast, interactions = interactions), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .weight(1f)
                .clickable(role = Role.Button, interactionSource = interactions, onClick = onEdit)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                time,
                style = paper.type.pageTitle,
                color = if (active) paper.colors.onBackground else paper.colors.onBackgroundMuted,
                textDecoration = if (row.deletedDeck) TextDecoration.LineThrough else null,
            )
            Text(
                conditions,
                style = paper.type.caption,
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
