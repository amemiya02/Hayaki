// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.ichi2.compose.theme.Haptic
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.perform

/**
 * The one slider: Material 3's, 48dp high, its track from edge to edge of the text above it. With up to [MOST_STOPS] steps
 * each of them has a dot. A step can be felt.
 *
 * @param label what it sets, for a screen reader. Where that is not already on the screen, use [LabelledSlider].
 * @param valueLabel the value as it is written, for a screen reader
 * @param steps how many values can be chosen between the two ends; 0 for all of them
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HayakiSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    valueLabel: String? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val view = LocalView.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val accent = MaterialTheme.colorScheme.primary
    Slider(
        value = value,
        onValueChange = { chosen ->
            if (steps > 0 && chosen != value) view.perform(Haptic.STEP)
            onValueChange(chosen)
        },
        modifier =
            modifier
                .height(MaterialTheme.foundation.spacing.touchTarget)
                // Material starts the track at the middle of the handle
                .bleed(HANDLE.width / 2)
                .semantics {
                    contentDescription = label
                    if (valueLabel != null) stateDescription = valueLabel
                },
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactions,
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = interactions,
                modifier =
                    Modifier.drawWithContent {
                        drawContent()
                        if (!focused) return@drawWithContent
                        // the handle gets narrower while it has the focus, its ring does not
                        val ring = Size(RING.width.toPx(), RING.height.toPx())
                        translate((size.width - ring.width) / 2, (size.height - ring.height) / 2) {
                            drawOutline(RING_SHAPE.createOutline(ring, layoutDirection, this), accent, style = Stroke(FOCUS_RING.toPx()))
                        }
                    },
                enabled = enabled,
                thumbSize = HANDLE,
            )
        },
        track = { state ->
            SliderDefaults.Track(
                sliderState = state,
                enabled = enabled,
                drawTick = { offset: Offset, color ->
                    if (steps < MOST_STOPS) drawCircle(color, radius = SliderDefaults.TickSize.toPx() / 2, center = offset)
                },
            )
        },
    )
}

/** A slider under what it sets, with its value at the end of the same line, which changes with the finger */
@Composable
fun LabelledSlider(
    label: String,
    value: Float,
    valueLabel: String?,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(label, Modifier.weight(1f).alignByBaseline(), foundation.colors.onBackground, style = foundation.type.rowTitle)
            if (valueLabel != null) {
                val figures = foundation.type.button.copy(fontFeatureSettings = "tnum")
                Text(valueLabel, Modifier.alignByBaseline(), foundation.colors.onBackground, style = figures)
            }
        }
        if (summary != null) Text(summary, color = foundation.colors.onBackgroundMuted, style = foundation.type.body)
        HayakiSlider(
            value = value,
            onValueChange = onValueChange,
            label = label,
            valueLabel = valueLabel,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
        )
    }
}

private const val MOST_STOPS = 12

private val HANDLE = DpSize(4.dp, 32.dp)

/** Around the handle, in the 6dp that the track leaves free on each side of it */
private val RING = DpSize(14.dp, 42.dp)
private val RING_SHAPE = RoundedCornerShape(7.dp)
