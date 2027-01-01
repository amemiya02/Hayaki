// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.reviewreminders

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.preferences.RepeatStepperButton
import com.ichi2.anki.preferences.SegmentedGroup
import com.ichi2.anki.preferences.SegmentedRow
import com.ichi2.anki.preferences.SettingsChevron
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.HayakiTextField
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.compose.ui.sheets.FoundationSheet
import java.util.Locale
import com.ichi2.anki.common.android.R as CommonR

@Composable
internal fun ReminderEditor(
    draft: ReminderDraft,
    deckName: String?,
    editing: Boolean,
    onDraftChange: (ReminderDraft) -> Unit,
    onTime: () -> Unit,
    onDeck: () -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    val paper = MaterialTheme.foundation
    val threshold = draft.validThreshold
    val sheetTitle =
        if (editing) {
            deckName ?: stringResource(CommonString.edit_review_reminder)
        } else {
            stringResource(CommonString.add_review_reminder)
        }

    FoundationSheet(
        title = sheetTitle,
        onDismiss = onDismiss,
        footer = {
            PrimaryButton(
                label = stringResource(CommonString.save),
                onClick = onSave,
                modifier = Modifier.fillMaxWidth(),
                size = ButtonSize.Large,
                enabled = threshold != null && deckName != null && !draft.days.isEmpty,
            )
        },
    ) {
        item(key = "editor") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ReminderTimeHero(draft.time, onTime)
                ReminderDaysPicker(draft.days) { nextDays ->
                    if (!nextDays.isEmpty) onDraftChange(draft.copy(days = nextDays))
                }
                SegmentedGroup {
                    row { isFirst, isLast ->
                        SegmentedRow(
                            title = stringResource(R.string.review_reminder_deck),
                            value = deckName,
                            onClick = onDeck,
                            isFirst = isFirst,
                            isLast = isLast,
                            trailing = { SettingsChevron() },
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.review_reminder_threshold),
                        style = paper.type.label,
                        color = paper.colors.onBackgroundMuted,
                    )
                    ReminderThreshold(draft.threshold, threshold) { onDraftChange(draft.copy(threshold = it)) }
                    ReminderCountFilters(draft.filter) { onDraftChange(draft.copy(filter = it)) }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(paper.shapes.medium)
                        .toggleable(
                            value = draft.onlyIfNotStudied,
                            role = Role.Checkbox,
                            onValueChange = { onDraftChange(draft.copy(onlyIfNotStudied = it)) },
                        ).heightIn(min = paper.spacing.touchTarget)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(checked = draft.onlyIfNotStudied, onCheckedChange = null)
                    Text(stringResource(R.string.review_reminder_only_if_unstudied), style = paper.type.body)
                }
                if (editing) {
                    SegmentedGroup {
                        row { isFirst, isLast ->
                            SegmentedRow(
                                title = stringResource(CommonString.dialog_positive_delete),
                                icon = CommonR.drawable.symbol_delete,
                                destructive = true,
                                onClick = onDelete,
                                isFirst = isFirst,
                                isLast = isLast,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderTimeHero(
    time: ReviewReminderTime,
    onClick: () -> Unit,
) {
    val paper = MaterialTheme.foundation
    val formatted = time.toFormattedString(LocalContext.current)
    val fontScale = LocalDensity.current.fontScale
    val timeStyle =
        if (fontScale >= TIME_HERO_LARGE_FONT_SCALE) {
            paper.type.pageTitle.copy(fontFeatureSettings = "tnum")
        } else {
            paper.type.pageTitle.copy(
                fontSize = paper.type.pageTitle.fontSize * 2f,
                lineHeight = paper.type.pageTitle.lineHeight * 1.78f,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
            )
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(paper.shapes.group)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.review_reminder_time),
            style = paper.type.caption,
            color = paper.colors.onBackgroundMuted,
        )
        Text(
            text = formatted,
            style = timeStyle,
            color = paper.colors.onBackground,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReminderDaysPicker(
    days: ReviewReminderDays,
    onChange: (ReviewReminderDays) -> Unit,
) {
    val locales = LocalConfiguration.current.locales
    val locale =
        if (!locales.isEmpty) {
            locales[0]
        } else {
            androidx.compose.ui.text.intl.Locale.current.platformLocale
        }
    val orderedDays = ReviewReminderDays.orderedCalendarDays(locale)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wrap = maxWidth < 336.dp || LocalDensity.current.fontScale >= 1.75f
        if (wrap) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                orderedDays.forEach { day ->
                    DayCircle(day, day in days, locale) { onChange(days.toggled(day)) }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                orderedDays.forEach { day ->
                    DayCircle(day, day in days, locale) { onChange(days.toggled(day)) }
                }
            }
        }
    }
}

@Composable
private fun DayCircle(
    calendarDay: Int,
    selected: Boolean,
    locale: Locale,
    onToggle: () -> Unit,
) {
    val paper = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    val narrow = ReviewReminderDays.narrowLabel(calendarDay, locale)
    val full = ReviewReminderDays.fullLabel(calendarDay, locale)
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { contentDescription = full },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (selected) scheme.secondaryContainer else scheme.surfaceContainerLow)
                    .then(if (selected) Modifier else Modifier.border(paper.shapes.hairline, scheme.outlineVariant, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = narrow,
                style = paper.type.body.copy(fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal),
                color = if (selected) scheme.onSecondaryContainer else paper.colors.onBackgroundMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ReminderThreshold(
    input: String,
    value: Int?,
    onChange: (String) -> Unit,
) {
    val paper = MaterialTheme.foundation
    val countLabel = stringResource(R.string.review_reminder_card_count)
    val cardsUnit = stringResource(R.string.review_reminder_cards)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.review_reminder_at_least), style = paper.type.body, color = paper.colors.onBackground)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            RepeatStepperButton(
                iconRes = CommonR.drawable.symbol_remove,
                contentDescription = stringResource(R.string.review_reminder_decrease),
                enabled = value != 0,
                onStep = { onChange(((value ?: 1) - 1).coerceAtLeast(0).toString()) },
            )
            // Providing suffix suppresses HayakiTextField's focus-only ClearButton so centered digits never jump left on focus.
            HayakiTextField(
                value = input,
                onValueChange = onChange,
                label = null,
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        .widthIn(min = 120.dp, max = 160.dp)
                        .semantics { contentDescription = countLabel },
                suffix = cardsUnit,
                textStyle = paper.type.summary.copy(textAlign = TextAlign.Center, fontFeatureSettings = "tnum"),
                isError = value == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            RepeatStepperButton(
                iconRes = CommonR.drawable.symbol_add,
                contentDescription = stringResource(R.string.review_reminder_increase),
                enabled = value != Int.MAX_VALUE,
                onStep = { onChange(((value ?: 0) + 1).toString()) },
            )
        }
        if (value == null) {
            Text(
                stringResource(
                    if ((input.toIntOrNull() ?: 0) < 0) {
                        CommonString.add_edit_reminder_card_threshold_error_negative
                    } else {
                        CommonString.add_edit_reminder_card_threshold_error_not_a_number
                    },
                ),
                // an input error, coloured as its field's error outline; the accent marks only actions
                color = MaterialTheme.colorScheme.error,
                style = paper.type.caption,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ReminderCountFilters(
    filter: ReviewReminderThresholdFilter,
    onChange: (ReviewReminderThresholdFilter) -> Unit,
) {
    val paper = MaterialTheme.foundation
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.review_reminder_count_these), style = paper.type.caption, color = paper.colors.onBackgroundMuted)
        ReminderCountChip(stringResource(R.string.review_reminder_new), filter.countNew) {
            onChange(filter.copy(countNew = !filter.countNew))
        }
        ReminderCountChip(stringResource(R.string.review_reminder_learning), filter.countLrn) {
            onChange(filter.copy(countLrn = !filter.countLrn))
        }
        ReminderCountChip(stringResource(R.string.review_reminder_due), filter.countRev) {
            onChange(filter.copy(countRev = !filter.countRev))
        }
    }
}

@Composable
private fun ReminderCountChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val paper = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = paper.type.caption) },
        leadingIcon =
            if (selected) {
                { Icon(painterResource(CommonR.drawable.symbol_check), contentDescription = null, modifier = Modifier.size(16.dp)) }
            } else {
                null
            },
        shape = paper.shapes.small,
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = scheme.secondaryContainer,
                selectedLabelColor = scheme.onSecondaryContainer,
                selectedLeadingIconColor = scheme.onSecondaryContainer,
            ),
        border = BorderStroke(paper.shapes.hairline, if (selected) scheme.secondaryContainer else scheme.outlineVariant),
    )
}

private const val TIME_HERO_LARGE_FONT_SCALE = 1.5f
