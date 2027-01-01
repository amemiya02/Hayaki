// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.widget.deckpicker

import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.unit.ColorProvider
import com.ichi2.anki.CommonString
import com.ichi2.anki.widgets.R
import com.ichi2.widget.WidgetAppearance
import com.ichi2.widget.WidgetSheet
import com.ichi2.widget.WidgetText
import com.ichi2.anki.common.android.R as CommonR

internal data class DeckWidgetCount(
    val count: Int,
    val label: String,
    val color: Color,
)

internal fun WidgetAppearance.counts(deck: DeckWidgetData): List<DeckWidgetCount> =
    with(localizedContext) {
        listOf(
            DeckWidgetCount(deck.newCount, getString(R.string.widget_count_new), colors.countNew),
            DeckWidgetCount(deck.learnCount, getString(R.string.widget_count_learning), colors.countLearning),
            DeckWidgetCount(deck.reviewCount, getString(R.string.widget_count_due), colors.countDue),
        )
    }

@Composable
@GlanceComposable
internal fun CompactDeckCounts(
    appearance: WidgetAppearance,
    deck: DeckWidgetData,
    columnWidth: Dp = 36.dp,
    font: TextUnit = appearance.text14,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        for (count in appearance.counts(deck)) {
            Box(GlanceModifier.width(columnWidth), contentAlignment = Alignment.CenterEnd) {
                DeckCount(appearance, count, font)
            }
        }
    }
}

@Composable
@GlanceComposable
internal fun DeckCount(
    appearance: WidgetAppearance,
    count: DeckWidgetCount,
    font: TextUnit = appearance.text14,
) {
    val text = appearance.number(count.count)
    WidgetText(
        text,
        if (count.count == 0) appearance.colors.onBackgroundMuted else count.color,
        font,
        GlanceModifier.semantics {
            contentDescription = appearance.localizedContext.getString(CommonString.deck_list_count_description, count.label, count.count)
        },
        weight = if (count.count == 0) FontWeight.Normal else FontWeight.Medium,
    )
}

@Composable
@GlanceComposable
internal fun WidgetSegmentedBar(
    appearance: WidgetAppearance,
    deck: DeckWidgetData,
    totalWidth: Dp,
) {
    val segments =
        listOf(
            deck.newCount to appearance.colors.countNew,
            deck.learnCount to appearance.colors.countLearning,
            deck.reviewCount to appearance.colors.countDue,
        ).filter { it.first > 0 }
    val barCorner = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlanceModifier.cornerRadius(3.dp) else GlanceModifier
    if (segments.isEmpty()) {
        Box(
            GlanceModifier
                .fillMaxWidth()
                .height(6.dp)
                .background(ColorProvider(appearance.colors.progressTrack))
                .then(barCorner),
        ) {}
        return
    }
    val gap = 2.dp
    val availableWidth = (totalWidth - gap * (segments.size - 1)).coerceAtLeast(12.dp)
    val total = segments.sumOf { it.first }.toFloat()
    val rawWidths = segments.map { (count, _) -> maxOf(4f, availableWidth.value * (count / total)) }
    val scale = if (rawWidths.sum() > availableWidth.value) availableWidth.value / rawWidths.sum() else 1f
    Row(
        GlanceModifier.fillMaxWidth().height(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        segments.forEachIndexed { index, (_, color) ->
            val segModifier =
                if (index == segments.lastIndex) {
                    GlanceModifier.defaultWeight()
                } else {
                    GlanceModifier.width((rawWidths[index] * scale).dp)
                }
            Box(
                segModifier
                    .height(6.dp)
                    .background(ColorProvider(color))
                    .then(barCorner),
            ) {}
            if (index != segments.lastIndex) {
                Spacer(GlanceModifier.width(gap))
            }
        }
    }
}

@Composable
@GlanceComposable
internal fun EmptyDeckWidget(
    appearance: WidgetAppearance,
    configIntent: Intent,
    snapshot: DeckWidgetSnapshot,
    selectedDeckMissing: Boolean,
    singleDeck: Boolean = false,
) {
    val size = LocalSize.current
    val compactHeight = size.height < 80.dp
    val verticalPadding = if (compactHeight) 6.dp else 12.dp
    val horizontalPadding = if (size.width < 110.dp) 8.dp else 12.dp
    val availableHeight = size.height - verticalPadding * 2
    val titleHeight = appearance.lineHeightDp(appearance.text14)
    val hintHeight = appearance.lineHeightDp(appearance.text12)
    val showHint = availableHeight >= titleHeight + hintHeight + 2.dp
    WidgetSheet(
        appearance,
        actionStartActivity(configIntent),
        horizontalPadding = horizontalPadding,
        verticalPadding = verticalPadding,
    ) {
        Column(
            GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.Start,
        ) {
            WidgetText(
                appearance.localizedContext.getString(
                    when {
                        snapshot.unavailable -> R.string.widget_collection_unavailable
                        selectedDeckMissing -> R.string.widget_deck_missing
                        snapshot.emptyCollection -> R.string.widget_collection_empty
                        singleDeck -> CommonString.select_deck_title
                        else -> R.string.widget_choose_decks
                    },
                ),
                appearance.colors.onBackground,
                appearance.text14,
                modifier = GlanceModifier.fillMaxWidth(),
                weight = FontWeight.Medium,
                maxLines = if (showHint) 1 else 2,
            )
            if (showHint) {
                Spacer(GlanceModifier.height(2.dp))
                WidgetText(
                    appearance.localizedContext.getString(
                        when {
                            snapshot.unavailable -> R.string.widget_tap_to_open
                            selectedDeckMissing && size.width < 130.dp -> R.string.widget_choose_decks_hint_short
                            selectedDeckMissing -> R.string.widget_choose_decks_hint
                            snapshot.emptyCollection -> R.string.widget_collection_empty_hint
                            else -> R.string.widget_tap_to_open
                        },
                    ),
                    appearance.colors.onBackgroundMuted,
                    appearance.text12,
                    modifier = GlanceModifier.fillMaxWidth(),
                    maxLines = if (compactHeight) 1 else 2,
                )
            }
        }
    }
}

@Composable
@GlanceComposable
internal fun WidgetDoneCheck(
    appearance: WidgetAppearance,
    description: String,
    iconSize: Dp = 20.dp,
) {
    Image(
        ImageProvider(CommonR.drawable.symbol_check),
        contentDescription = description,
        modifier = GlanceModifier.size(iconSize),
        colorFilter = ColorFilter.tint(ColorProvider(appearance.colors.onBackgroundMuted)),
    )
}
