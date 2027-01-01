// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2024 Anoop <xenonnn4w@gmail.com>

package com.ichi2.widget.cardanalysis

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceComposable
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import com.ichi2.anki.CommonPlurals
import com.ichi2.anki.common.destinations.DeferredNavigation
import com.ichi2.anki.common.destinations.WidgetConfigDestination
import com.ichi2.anki.common.destinations.toIntent
import com.ichi2.anki.libanki.Consts.DEFAULT_DECK_ID
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.widgets.R
import com.ichi2.widget.AnalyticsWidgetProvider
import com.ichi2.widget.AppWidgetId
import com.ichi2.widget.PaperWidget
import com.ichi2.widget.WidgetAppearance
import com.ichi2.widget.WidgetSheet
import com.ichi2.widget.WidgetText
import com.ichi2.widget.deckpicker.DeckCount
import com.ichi2.widget.deckpicker.DeckWidgetData
import com.ichi2.widget.deckpicker.DeckWidgetSnapshot
import com.ichi2.widget.deckpicker.EmptyDeckWidget
import com.ichi2.widget.deckpicker.WidgetDoneCheck
import com.ichi2.widget.deckpicker.WidgetSegmentedBar
import com.ichi2.widget.deckpicker.counts
import com.ichi2.widget.deckpicker.getDeckWidgetSnapshot
import com.ichi2.widget.requestWidgetUpdate

/** One Deck with its new, learning and due counts. */
class CardAnalysisWidget : AnalyticsWidgetProvider() {
    override val usesRecurringAlarm = true
    override val glanceAppWidget: PaperWidget<*> get() = OneDeck

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) {
        super.onDeleted(context, appWidgetIds)
        val preferences = CardAnalysisWidgetPreferences(context)
        appWidgetIds.forEach { preferences.deleteDeckData(AppWidgetId(it)) }
    }

    companion object {
        fun updateCardAnalysisWidgets(context: Context) = OneDeck.refresh(context)

        fun updateWidget(
            context: Context,
            appWidgetId: AppWidgetId,
        ) = context.requestWidgetUpdate(CardAnalysisWidget::class.java, appWidgetId)
    }
}

private data class OneDeckDisplay(
    val id: AppWidgetId,
    val selected: DeckId?,
    val snapshot: DeckWidgetSnapshot,
)

private object OneDeck : PaperWidget<OneDeckDisplay>(CardAnalysisWidget::class.java) {
    override val previewSize = DpSize(175.dp, 220.dp)

    override fun previewData(context: Context) =
        OneDeckDisplay(
            id = AppWidgetId(0),
            selected = 1L,
            snapshot =
                DeckWidgetSnapshot(
                    decks =
                        listOf(
                            DeckWidgetData(
                                deckId = 1L,
                                name = context.getString(R.string.deck1Name_deck_picker_widget),
                                reviewCount = 21,
                                learnCount = 3,
                                newCount = 12,
                            ),
                        ),
                    totalDue = 36,
                    etaMinutes = 14,
                ),
        )

    override suspend fun load(
        context: Context,
        id: AppWidgetId,
    ): OneDeckDisplay {
        val selected = CardAnalysisWidgetPreferences(context).getSelectedDeckIdFromPreferences(id)
        return OneDeckDisplay(id, selected, getDeckWidgetSnapshot(listOfNotNull(selected)))
    }

    @Composable
    @GlanceComposable
    override fun Content(
        appearance: WidgetAppearance,
        data: OneDeckDisplay,
    ) {
        val deck = data.snapshot.decks.firstOrNull()
        if (deck == null || data.snapshot.emptyCollection) {
            EmptyDeckWidget(
                appearance,
                with(DeferredNavigation) { WidgetConfigDestination.CardAnalysis(data.id.id).toIntent() },
                snapshot = data.snapshot,
                selectedDeckMissing = data.selected != null && data.selected != DEFAULT_DECK_ID,
                singleDeck = true,
            )
            return
        }

        val size = LocalSize.current
        val strings = appearance.localizedContext.resources
        val colors = appearance.colors
        val horizontalPadding = if (size.width < 110.dp) 8.dp else 12.dp
        val verticalPadding = if (size.height < 80.dp) 6.dp else 12.dp
        val availableHeight = size.height - verticalPadding * 2
        val nameHeight = appearance.lineHeightDp(appearance.text14)
        val wide = size.width >= 220.dp
        val tiny = size.width < 110.dp || size.height < 80.dp
        val short = !tiny && size.height < 130.dp
        val barWidth = (size.width - horizontalPadding * 2).coerceAtLeast(24.dp)

        WidgetSheet(
            appearance,
            actionStartActivity(deck.studyIntent()),
            horizontalPadding = horizontalPadding,
            verticalPadding = verticalPadding,
        ) {
            Column(
                GlanceModifier.fillMaxSize(),
                verticalAlignment = if (tiny) Alignment.CenterVertically else Alignment.Top,
            ) {
                WidgetText(
                    if (size.width < 125.dp) deck.name else deck.fullName.replace("::", " › "),
                    colors.onBackground,
                    appearance.text14,
                    GlanceModifier.fillMaxWidth(),
                    weight = FontWeight.Medium,
                )
                when {
                    tiny -> {
                        if (availableHeight >= nameHeight + appearance.lineHeightDp(appearance.text14)) {
                            Spacer(GlanceModifier.height(4.dp))
                            if (deck.total == 0) {
                                WidgetDoneCheck(
                                    appearance,
                                    strings.getString(R.string.widget_deck_done_description, deck.name),
                                )
                            } else {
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

                    short -> {
                        val figureSize = appearance.text16
                        val showLabels =
                            availableHeight >=
                                nameHeight + appearance.lineHeightDp(figureSize) + appearance.lineHeightDp(appearance.text12) + 12.dp
                        val showBar =
                            availableHeight >=
                                nameHeight + appearance.lineHeightDp(figureSize) +
                                (if (showLabels) appearance.lineHeightDp(appearance.text12) else 0.dp) + 14.dp
                        Spacer(GlanceModifier.defaultWeight())
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            for (count in appearance.counts(deck)) {
                                Column(GlanceModifier.defaultWeight()) {
                                    DeckCount(appearance, count, figureSize)
                                    if (showLabels) {
                                        WidgetText(count.label, colors.onBackgroundMuted, appearance.text12)
                                    }
                                }
                            }
                        }
                        if (showBar) {
                            Spacer(GlanceModifier.height(6.dp))
                            WidgetSegmentedBar(appearance, deck, barWidth)
                        }
                    }

                    wide -> {
                        val figureSize = appearance.text22
                        val showLabels =
                            availableHeight >=
                                nameHeight + appearance.lineHeightDp(figureSize) + appearance.lineHeightDp(appearance.text12) + 24.dp
                        val showBar =
                            availableHeight >=
                                nameHeight + appearance.lineHeightDp(figureSize) +
                                (if (showLabels) appearance.lineHeightDp(appearance.text12) else 0.dp) + 22.dp
                        Spacer(GlanceModifier.defaultWeight())
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            for (count in appearance.counts(deck)) {
                                Column(GlanceModifier.defaultWeight()) {
                                    DeckCount(appearance, count, figureSize)
                                    if (showLabels) {
                                        WidgetText(count.label, colors.onBackgroundMuted, appearance.text12)
                                    }
                                }
                            }
                        }
                        if (showBar) {
                            Spacer(GlanceModifier.height(12.dp))
                            WidgetSegmentedBar(appearance, deck, barWidth)
                        }
                    }

                    else -> {
                        val figureSize = appearance.text16
                        val rowHeight = maxOf(appearance.lineHeightDp(figureSize), appearance.lineHeightDp(appearance.text12))
                        val showBar = availableHeight >= nameHeight + rowHeight * 3 + 20.dp
                        Spacer(GlanceModifier.defaultWeight())
                        for (count in appearance.counts(deck)) {
                            Row(
                                GlanceModifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(GlanceModifier.width(40.dp)) {
                                    DeckCount(appearance, count, figureSize)
                                }
                                Spacer(GlanceModifier.width(4.dp))
                                WidgetText(
                                    count.label,
                                    colors.onBackgroundMuted,
                                    appearance.text12,
                                    GlanceModifier.defaultWeight(),
                                )
                            }
                        }
                        if (showBar) {
                            Spacer(GlanceModifier.height(10.dp))
                            WidgetSegmentedBar(appearance, deck, barWidth)
                        }
                    }
                }
            }
        }
    }
}
