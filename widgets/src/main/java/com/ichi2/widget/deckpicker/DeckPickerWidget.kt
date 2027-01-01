// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2024 Anoop <xenonnn4w@gmail.com>

package com.ichi2.widget.deckpicker

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.unit.ColorProvider
import com.ichi2.anki.CommonPlurals
import com.ichi2.anki.CommonString
import com.ichi2.anki.common.destinations.DeferredNavigation
import com.ichi2.anki.common.destinations.WidgetConfigDestination
import com.ichi2.anki.common.destinations.toIntent
import com.ichi2.anki.widgets.R
import com.ichi2.widget.AnalyticsWidgetProvider
import com.ichi2.widget.AppWidgetId
import com.ichi2.widget.PaperWidget
import com.ichi2.widget.WidgetAppearance
import com.ichi2.widget.WidgetSheet
import com.ichi2.widget.WidgetText
import com.ichi2.widget.requestWidgetUpdate
import com.ichi2.widget.widgetInnerBackground

/** A configurable list of Decks with their new, learning and due counts. */
class DeckPickerWidget : AnalyticsWidgetProvider() {
    override val usesRecurringAlarm = true
    override val glanceAppWidget: PaperWidget<*> get() = DeckList

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) {
        super.onDeleted(context, appWidgetIds)
        val preferences = DeckPickerWidgetPreferences(context)
        appWidgetIds.forEach { preferences.deleteDeckData(AppWidgetId(it)) }
    }

    companion object {
        fun updateDeckPickerWidgets(context: Context) = DeckList.refresh(context)

        fun updateWidget(
            context: Context,
            appWidgetId: AppWidgetId,
        ) = context.requestWidgetUpdate(DeckPickerWidget::class.java, appWidgetId)
    }
}

class RefreshDeckPickerWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        DeckPickerWidget.updateDeckPickerWidgets(context)
    }
}

private data class DeckListDisplay(
    val id: AppWidgetId,
    val snapshot: DeckWidgetSnapshot,
)

private object DeckList : PaperWidget<DeckListDisplay>(DeckPickerWidget::class.java) {
    override val previewSize = DpSize(349.dp, 220.dp)

    override fun previewData(context: Context) =
        DeckListDisplay(
            id = AppWidgetId(0),
            snapshot =
                DeckWidgetSnapshot(
                    decks =
                        listOf(
                            DeckWidgetData(1L, context.getString(R.string.deck1Name_deck_picker_widget), 12, 2, 8),
                            DeckWidgetData(2L, context.getString(R.string.deck2Name_deck_picker_widget), 6, 0, 4),
                            DeckWidgetData(3L, context.getString(R.string.deck3Name_deck_picker_widget), 3, 1, 0),
                        ),
                    totalDue = 36,
                    etaMinutes = 14,
                ),
        )

    override suspend fun load(
        context: Context,
        id: AppWidgetId,
    ): DeckListDisplay {
        val selected = DeckPickerWidgetPreferences(context).getSelectedDeckIdsFromPreferences(id).take(5)
        return DeckListDisplay(id, getDeckWidgetSnapshot(selected))
    }

    @Composable
    @GlanceComposable
    override fun Content(
        appearance: WidgetAppearance,
        data: DeckListDisplay,
    ) {
        DeckListContent(appearance, data.snapshot) {
            with(DeferredNavigation) { WidgetConfigDestination.DeckPicker(data.id.id).toIntent() }
        }
    }
}

@Composable
@GlanceComposable
internal fun DeckListContent(
    appearance: WidgetAppearance,
    snapshot: DeckWidgetSnapshot,
    configure: () -> Intent,
) {
    if (snapshot.decks.isEmpty() || snapshot.emptyCollection) {
        EmptyDeckWidget(appearance, configure(), snapshot = snapshot, selectedDeckMissing = false)
        return
    }

    val size = LocalSize.current
    val strings = appearance.localizedContext.resources
    val colors = appearance.colors
    val due = snapshot.totalDue
    val remainingText =
        when {
            due == 0 -> strings.getString(R.string.widget_all_done)
            snapshot.etaMinutes > 0 ->
                strings.getQuantityString(R.plurals.widget_remaining_with_eta, due, due, snapshot.etaMinutes)
            else -> strings.getQuantityString(R.plurals.widget_remaining_cards, due, due)
        }
    val remainingShortText =
        if (due == 0) {
            strings.getString(R.string.widget_all_done)
        } else {
            strings.getQuantityString(R.plurals.widget_remaining_cards, due, due)
        }

    // Under 80dp high: one line with the total and a filled Start button.
    if (size.height < 80.dp) {
        val primaryDeck = snapshot.decks.firstOrNull { it.total > 0 } ?: snapshot.decks.first()
        val showStartButton = size.width >= 180.dp
        WidgetSheet(appearance, horizontalPadding = 12.dp, verticalPadding = 0.dp) {
            Row(
                GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    GlanceModifier
                        .defaultWeight()
                        .height(48.dp)
                        .clickable(actionStartActivity(primaryDeck.studyIntent())),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showStartButton) {
                        if (due == 0) {
                            WidgetDoneCheck(appearance, strings.getString(CommonString.finished_title_done))
                            Spacer(GlanceModifier.width(8.dp))
                        }
                        val label =
                            if (size.width >= 280.dp && appearance.fontScale < 1.5f) {
                                remainingText
                            } else {
                                remainingShortText
                            }
                        WidgetText(label, colors.onBackground, appearance.text14, weight = FontWeight.Medium)
                    } else {
                        val compactLabel = if (snapshot.decks.size == 1) primaryDeck.name else remainingShortText
                        WidgetText(
                            compactLabel,
                            colors.onBackground,
                            appearance.text14,
                            GlanceModifier.defaultWeight(),
                            weight = FontWeight.Medium,
                        )
                        if (snapshot.decks.size == 1) {
                            Spacer(GlanceModifier.width(8.dp))
                            if (primaryDeck.total == 0) {
                                WidgetDoneCheck(
                                    appearance,
                                    strings.getString(R.string.widget_deck_done_description, primaryDeck.name),
                                )
                            } else {
                                WidgetText(
                                    appearance.number(primaryDeck.total),
                                    colors.onBackground,
                                    appearance.text14,
                                    weight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
                if (showStartButton) {
                    Spacer(GlanceModifier.width(8.dp))
                    Box(
                        GlanceModifier
                            .height(48.dp)
                            .clickable(actionStartActivity(primaryDeck.studyIntent())),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            GlanceModifier
                                .height(36.dp)
                                .widgetInnerBackground(colors.primary)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            WidgetText(
                                strings.getString(R.string.widget_start_study),
                                colors.onPrimary,
                                appearance.text14,
                                weight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val verticalPadding = if (size.height < 116.dp) 2.dp else 12.dp
    val rowHeight = maxOf(48.dp, appearance.lineHeightDp(appearance.text14) + 16.dp)
    val headerMinHeight = maxOf(48.dp, appearance.lineHeightDp(appearance.text14) + appearance.lineHeightDp(appearance.text12) + 4.dp)
    val availableHeight = size.height - verticalPadding * 2
    val showHeader = availableHeight >= 48.dp + rowHeight
    val showHeaderSubtitle = availableHeight >= headerMinHeight + rowHeight
    val headerHeight =
        when {
            !showHeader -> 0.dp
            showHeaderSubtitle -> headerMinHeight
            else -> 48.dp
        }
    val visibleRowCapacity = ((availableHeight - headerHeight) / rowHeight).toInt().coerceAtLeast(1)
    val useLazyList = snapshot.decks.size > visibleRowCapacity && Build.FINGERPRINT != "robolectric"
    val showThreeColumns = size.width >= 200.dp

    WidgetSheet(appearance, horizontalPadding = 12.dp, verticalPadding = verticalPadding) {
        Column(GlanceModifier.fillMaxSize()) {
            if (showHeader) {
                Row(
                    GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(GlanceModifier.defaultWeight()) {
                        WidgetText(
                            strings.getString(R.string.widget_today_heading),
                            colors.onBackground,
                            appearance.text14,
                            weight = FontWeight.Medium,
                        )
                        if (showHeaderSubtitle) {
                            WidgetText(
                                if (size.width >= 220.dp) remainingText else remainingShortText,
                                colors.onBackgroundMuted,
                                appearance.text12,
                            )
                        }
                    }
                    Box(
                        GlanceModifier
                            .size(48.dp)
                            .clickable(actionRunCallback<RefreshDeckPickerWidgetAction>())
                            .semantics { contentDescription = strings.getString(R.string.widget_refresh) },
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Image(
                            ImageProvider(R.drawable.symbol_refresh_widget),
                            contentDescription = null,
                            modifier = GlanceModifier.size(20.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(colors.onBackgroundMuted)),
                        )
                    }
                }
            }
            if (useLazyList) {
                LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(snapshot.decks, itemId = { it.deckId }) { deck ->
                        DeckListRow(appearance, deck, rowHeight, showThreeColumns)
                    }
                }
            } else {
                Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    for (deck in snapshot.decks.take(visibleRowCapacity)) {
                        DeckListRow(appearance, deck, rowHeight, showThreeColumns)
                    }
                }
            }
        }
    }
}

@Composable
@GlanceComposable
private fun DeckListRow(
    appearance: WidgetAppearance,
    deck: DeckWidgetData,
    rowHeight: androidx.compose.ui.unit.Dp,
    showThreeColumns: Boolean,
) {
    val strings = appearance.localizedContext.resources
    val colors = appearance.colors
    Row(
        GlanceModifier
            .fillMaxWidth()
            .height(rowHeight)
            .clickable(actionStartActivity(deck.studyIntent())),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WidgetText(
            deck.name,
            colors.onBackground,
            appearance.text14,
            GlanceModifier.defaultWeight(),
            weight = FontWeight.Medium,
        )
        Spacer(GlanceModifier.width(8.dp))
        when {
            deck.total == 0 ->
                WidgetDoneCheck(
                    appearance,
                    strings.getString(R.string.widget_deck_done_description, deck.name),
                )
            showThreeColumns -> CompactDeckCounts(appearance, deck, columnWidth = 36.dp, font = appearance.text14)
            else ->
                WidgetText(
                    appearance.number(deck.total),
                    colors.onBackground,
                    appearance.text14,
                    GlanceModifier.semantics {
                        contentDescription =
                            strings.getQuantityString(CommonPlurals.widget_cards_due, deck.total, deck.total)
                    },
                    weight = FontWeight.Medium,
                )
        }
    }
}
