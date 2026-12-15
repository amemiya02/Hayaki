// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ichi2.anki.deckpicker.segmentShape
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import java.text.NumberFormat
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import com.ichi2.anki.common.android.R as CommonR

/** The session in figures, and the share each Rating has in it, in the signal colours */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinishedSessionCard(summary: ReviewSessionSummary) {
    val foundation = MaterialTheme.foundation
    val locale = LocalConfiguration.current.locales[0]
    val elapsed = summary.elapsedMillis.milliseconds
    val signals = LocalHayakiSignals.current
    val good = stringResource(CommonR.string.ease_button_good)
    val easy = stringResource(CommonR.string.ease_button_easy)
    val ratings =
        listOf(
            RatingCount(CommonR.string.ease_button_again, signals.learning, summary.again),
            RatingCount(CommonR.string.ease_button_hard, signals.hard, summary.hard),
            RatingCount(CommonR.string.ease_button_good, signals.due, summary.good),
            RatingCount(CommonR.string.ease_button_easy, signals.new, summary.easy),
        )

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(segmentShape(isFirst = true, isLast = true))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val figures =
            listOf(
                Figure(
                    value = NumberFormat.getIntegerInstance(locale).format(summary.reviewCount),
                    label = stringResource(CommonR.string.finished_cards_studied),
                ),
                Figure(
                    value = elapsed.clock(locale),
                    label = stringResource(CommonR.string.finished_time_spent),
                    spokenValue = elapsed.spoken(locale),
                ),
                Figure(
                    value = NumberFormat.getPercentInstance(locale).format(summary.goodOrEasyShare),
                    label = stringResource(CommonR.string.finished_good_or_easy, good, easy),
                ),
            )
        if (LocalDensity.current.fontScale >= LARGE_TEXT) {
            for (figure in figures) SessionFigure(figure)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (figure in figures) SessionFigure(figure, Modifier.weight(1f))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (rating in ratings) {
                if (rating.count > 0) {
                    Box(Modifier.weight(rating.count.toFloat()).height(8.dp).background(rating.color, CircleShape))
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (rating in ratings) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).background(color = rating.color, shape = CircleShape))
                    Text(
                        text = stringResource(CommonR.string.finished_rating_count, stringResource(rating.label), rating.count),
                        style = foundation.type.caption.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionFigure(
    figure: Figure,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val spokenValue = figure.spokenValue
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = figure.value,
            style = foundation.type.summary.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = if (spokenValue == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = spokenValue },
        )
        Text(
            text = figure.label,
            style = foundation.type.caption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private class Figure(
    val value: String,
    val label: String,
    val spokenValue: String? = null,
)

private data class RatingCount(
    @StringRes val label: Int,
    val color: Color,
    val count: Int,
)

private fun Duration.clock(locale: Locale): String =
    toComponents { hours, minutes, seconds, _ ->
        if (hours > 0) {
            String.format(locale, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(locale, "%d:%02d", minutes, seconds)
        }
    }

private fun Duration.spoken(locale: Locale): String =
    toComponents { hours, minutes, seconds, _ ->
        val components =
            buildList {
                if (hours > 0) add(Measure(hours, MeasureUnit.HOUR))
                if (minutes > 0) add(Measure(minutes, MeasureUnit.MINUTE))
                if (seconds > 0 || isEmpty()) add(Measure(seconds, MeasureUnit.SECOND))
            }
        MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(*components.toTypedArray())
    }

/** From this text size on, the figures go below each other */
private const val LARGE_TEXT = 1.75f
